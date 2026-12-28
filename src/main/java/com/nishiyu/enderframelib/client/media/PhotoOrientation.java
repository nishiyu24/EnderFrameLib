package com.nishiyu.enderframelib.client.media;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 写真の向き（EXIF の {@code Orientation}。EF3-16）。エンジンは、中身のまま渡した画像の向きは直すが、画素で渡した画像の向きは知りえない。読む所は
 * エンジンと同じ: JPEG の APP1 と、PNG の画素より前の {@code eXIf}。
 */
final class PhotoOrientation {
    /** 保存されたまま。 */
    static final int NONE = 1;

    private PhotoOrientation() {}

    /** 向き（1〜8）。持たない・読めないなら {@link #NONE}。 */
    static int of(byte[] file) {
        try {
            ByteBuffer in = ByteBuffer.wrap(file);
            int found = in.getShort(0) == (short) 0xFFD8 ? inJpeg(in) : in.getInt(0) == 0x89504E47 ? inPng(in) : NONE;
            return found >= 1 && found <= 8 ? found : NONE;
        } catch (IndexOutOfBoundsException e) {
            return NONE; // 途中で切れている
        }
    }

    private static int inJpeg(ByteBuffer in) {
        for (int at = 2; (in.get(at) & 0xFF) == 0xFF; ) {
            int marker = in.get(at + 1) & 0xFF;
            if (marker == 0xFF) { // 詰め物
                at++;
            } else if (marker == 0x01 || marker >= 0xD0 && marker <= 0xD8) { // 長さを持たない印
                at += 2;
            } else {
                int length = in.getShort(at + 2) & 0xFFFF;
                if (marker == 0xD9 || marker == 0xDA || length < 2) return NONE; // 画素が始まった
                if (marker == 0xE1 && length >= 8 && in.getInt(at + 4) == 0x45786966 && in.getShort(at + 8) == 0) return inTiff(in, at + 10, at + 2 + length); // "Exif\0\0"
                at += 2 + length;
            }
        }
        return NONE;
    }

    private static int inPng(ByteBuffer in) {
        for (long at = 8; at < in.limit(); at += 12 + (in.getInt((int) at) & 0xFFFFFFFFL)) {
            int name = in.getInt((int) at + 4);
            if (name == 0x49444154) return NONE; // IDAT
            if (name == 0x65584966) return inTiff(in, (int) at + 8, at + 8 + (in.getInt((int) at) & 0xFFFFFFFFL)); // eXIf
        }
        return NONE;
    }

    private static int inTiff(ByteBuffer file, int from, long to) {
        ByteBuffer in = file.slice(from, (int) Math.min(to, file.limit()) - from);
        short order = in.getShort(0);
        if (order != 0x4949 && order != 0x4D4D) return NONE;
        in.order(order == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int entries = in.getInt(4);
        if (in.getShort(2) != 42 || entries < 8) return NONE;
        for (int i = 0, n = in.getShort(entries) & 0xFFFF; i < n; i++) {
            int at = entries + 2 + i * 12;
            if (in.getShort(at) != 0x0112) continue;
            in.getInt(at + 8); // 項目の終わりまであるか
            return in.getShort(at + 2) == 3 && in.getInt(at + 4) != 0 ? in.getShort(at + 8) & 0xFFFF : NONE;
        }
        return NONE;
    }

    /** 見せるときに、幅と高さが入れ替わるか。 */
    static boolean swapsSides(int orientation) {
        return orientation >= 5;
    }

    /** 保存された画素を、見せる向きに並べ直す。 */
    static int[] turn(int[] stored, int width, int height, int orientation) {
        if (orientation == NONE) return stored;
        int[] out = new int[stored.length];
        int w = swapsSides(orientation) ? height : width, right = width - 1, bottom = height - 1;
        for (int i = 0; i < out.length; i++) {
            int x = i % w, y = i / w;
            out[i] = stored[switch (orientation) {
                case 2 -> y * width + right - x;
                case 3 -> (bottom - y) * width + right - x;
                case 4 -> (bottom - y) * width + x;
                case 5 -> x * width + y;
                case 6 -> (bottom - x) * width + y;
                case 7 -> (bottom - x) * width + right - y;
                default -> x * width + right - y;
            }];
        }
        return out;
    }
}
