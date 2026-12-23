package com.nishiyu.enderframelib.network;

import io.netty.buffer.ByteBufInputStream;
import io.netty.buffer.ByteBufOutputStream;
import io.netty.buffer.ByteBufUtil;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.VarInt;
import org.jetbrains.annotations.ApiStatus;

/**
 * パケットの中の NBT の読み書きと、その上限（MOD の改善計画の EF1-3）。
 *
 * <p>Minecraft の書き方は、文字列 1 つが 65,535 バイト・読む側の勘定が 2 MiB・深さが 512 を超えると例外になる。例外は通信のスレッドで出る
 * ので送る側では受けられず、受け手が切断される。ここでは文字列の長さと件数を VarInt で書き（65,535 バイトの上限が無い）、上限を
 * {@link WireLimit} に明示する。送る側は {@link #measure} で先に大きさを確かめ、超えるものを送らない。</p>
 */
@ApiStatus.Internal
public final class WireTags {

    private WireTags() {}

    // ------------------------------------------------------------------ 大きさ

    /** {@link #write} が書くバイト数・タグの数・深さ。 */
    public static WireSize measure(Tag tag) {
        Meter meter = new Meter();
        meter.bytes = 1;
        meter.payload(tag, 1);
        return new WireSize(meter.bytes, meter.tags, meter.depth);
    }

    private static final class Meter {
        long bytes, tags;
        int depth;

        void payload(Tag tag, int level) {
            tags++;
            depth = Math.max(depth, level);
            switch (tag) {
                case CompoundTag c -> {
                    bytes += VarInt.getByteSize(c.size());
                    for (String key : c.getAllKeys()) {
                        string(key);
                        bytes++;
                        payload(c.get(key), level + 1);
                    }
                }
                case ListTag list -> {
                    bytes += 1 + VarInt.getByteSize(list.size());
                    for (int i = 0; i < list.size(); i++) payload(list.get(i), level + 1);
                }
                case StringTag s -> string(s.getAsString());
                case ByteArrayTag a -> bytes += 4L + a.size();
                case IntArrayTag a -> bytes += 4L + 4L * a.size();
                case LongArrayTag a -> bytes += 4L + 8L * a.size();
                default -> bytes += switch (tag.getId()) {
                    case Tag.TAG_BYTE -> 1;
                    case Tag.TAG_SHORT -> 2;
                    case Tag.TAG_INT, Tag.TAG_FLOAT -> 4;
                    case Tag.TAG_LONG, Tag.TAG_DOUBLE -> 8;
                    default -> 0;
                };
            }
        }

        private void string(String s) {
            int length = ByteBufUtil.utf8Bytes(s);
            bytes += VarInt.getByteSize(length) + (long) length;
        }
    }

    // ------------------------------------------------------------------ 書く

    /** 型 1 バイトと中身を書く。 */
    public static void write(FriendlyByteBuf buf, Tag tag) {
        buf.writeByte(tag.getId());
        writePayload(buf, tag);
    }

    private static void writePayload(FriendlyByteBuf buf, Tag tag) {
        switch (tag) {
            case CompoundTag c -> {
                buf.writeVarInt(c.size());
                for (String key : c.getAllKeys()) {
                    writeString(buf, key);
                    write(buf, c.get(key));
                }
            }
            case ListTag list -> {
                buf.writeByte(list.getElementType());
                buf.writeVarInt(list.size());
                for (int i = 0; i < list.size(); i++) writePayload(buf, list.get(i));
            }
            case StringTag s -> writeString(buf, s.getAsString());
            default -> {
                try {
                    tag.write(new ByteBufOutputStream(buf));
                } catch (IOException e) {
                    throw new EncoderException("cannot write a tag of type " + tag.getId(), e);
                }
            }
        }
    }

    private static void writeString(FriendlyByteBuf buf, String s) {
        buf.writeVarInt(ByteBufUtil.utf8Bytes(s));
        ByteBufUtil.writeUtf8(buf, s);
    }

    // ------------------------------------------------------------------ 読む

    /** {@link #write} の書いたタグ 1 つを、上限 {@code limit} の中で読む。 */
    public static Tag read(FriendlyByteBuf buf, WireLimit limit) {
        return new Reader(buf, limit).next();
    }

    /** 1 つのパケットのタグを、合わせて 1 つの上限の中で読む。 */
    static final class Reader {
        private final FriendlyByteBuf buf;
        private final WireLimit limit;
        private final int end;
        private final NbtAccounter arrays;
        private int tags;

        Reader(FriendlyByteBuf buf, WireLimit limit) {
            this.buf = buf;
            this.limit = limit;
            this.end = (int) Math.min(buf.writerIndex(), (long) buf.readerIndex() + limit.bytes());
            this.arrays = NbtAccounter.create(16L * limit.tags() + 2L * limit.bytes()); // 数・配列の分だけ（件数と実際の長さは下で見る）
        }

        Tag next() {
            return tag(buf.readByte(), 1);
        }

        private Tag tag(byte type, int level) {
            if (++tags > limit.tags()) throw new DecoderException("more than " + limit.tags() + " tags in one packet");
            if (level > limit.depth()) throw new DecoderException("tags nested deeper than " + limit.depth());
            Tag tag = switch (type) {
                case Tag.TAG_COMPOUND -> compound(level);
                case Tag.TAG_LIST -> list(level);
                case Tag.TAG_STRING -> StringTag.valueOf(string());
                case Tag.TAG_BYTE, Tag.TAG_SHORT, Tag.TAG_INT, Tag.TAG_LONG, Tag.TAG_FLOAT, Tag.TAG_DOUBLE,
                     Tag.TAG_BYTE_ARRAY, Tag.TAG_INT_ARRAY, Tag.TAG_LONG_ARRAY -> other(type);
                default -> throw new DecoderException("unexpected tag type " + type);
            };
            if (buf.readerIndex() > end) throw new DecoderException("more than " + limit.bytes() + " bytes of tags in one packet");
            return tag;
        }

        private CompoundTag compound(int level) {
            int size = count();
            CompoundTag tag = new CompoundTag();
            for (int i = 0; i < size; i++) {
                String key = string();
                tag.put(key, tag(buf.readByte(), level + 1));
            }
            return tag;
        }

        private ListTag list(int level) {
            byte type = buf.readByte();
            int size = count();
            ListTag list = new ListTag();
            for (int i = 0; i < size; i++) list.add(tag(type, level + 1));
            return list;
        }

        private Tag other(byte type) {
            if (type >= Tag.TAG_BYTE_ARRAY && type != Tag.TAG_STRING) requireArray(type);
            try {
                return TagTypes.getType(type).load(new ByteBufInputStream(buf), arrays);
            } catch (IOException e) {
                throw new DecoderException("cannot read a tag of type " + type, e);
            }
        }

        /** 配列の長さが残りに収まるかを、場所を取る前に確かめる。 */
        private void requireArray(byte type) {
            int length = buf.getInt(buf.readerIndex());
            int width = type == Tag.TAG_BYTE_ARRAY ? 1 : type == Tag.TAG_INT_ARRAY ? 4 : 8;
            if (length < 0 || (long) length * width > end - buf.readerIndex()) throw new DecoderException("array of " + length + " does not fit");
        }

        /** 件数（中身は 1 件 1 バイト以上なので、残りのバイト数を超えない）。 */
        private int count() {
            int count = buf.readVarInt();
            if (count < 0 || count > end - buf.readerIndex()) throw new DecoderException("count of " + count + " does not fit");
            return count;
        }

        private String string() {
            int length = buf.readVarInt();
            if (length < 0 || length > end - buf.readerIndex()) throw new DecoderException("string of " + length + " bytes does not fit");
            String s = buf.toString(buf.readerIndex(), length, StandardCharsets.UTF_8);
            buf.skipBytes(length);
            return s;
        }
    }
}
