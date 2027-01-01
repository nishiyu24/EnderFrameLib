package com.nishiyu.enderframelib.network;

import com.nishiyu.enderframelib.api.HudOptions;
import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.Map;

/**
 * クライアントへ届くパケットの受け手（EF8-3）。通信の定義はクライアントの実装を知らないので、クライアントの初期化が
 * {@link EnderFrameNetwork#receiveOnClient} で渡す。呼ぶのは Minecraft のスレッド。
 */
public interface ClientReceiver {

    /** ページと値の全体が届いた。 */
    void openUi(OpenUiS2CPacket packet);

    /** アイテムの枠のあるページのメニューが開いた。 */
    void openMenu(OpenMenuS2CPacket packet);

    /** 値の差分が届いた。 */
    void changeState(String instanceId, CompoundTag changed, List<String> removed);

    /** サーバーがこの UI を閉じた・もう見せない。 */
    void closeUi(String instanceId);

    /** サーバーが出した HUD の、出し方が届いた。 */
    void hudOptions(String instanceId, HudOptions options);

    /** サーバーが出した HUD を消す（空なら、サーバーが出したもの全部）。 */
    void clearHud(String instanceId);

    /** ホログラムを出す（同じ ID は置き換える）。 */
    void showHologram(HologramS2CPacket hologram);

    /** ホログラムを消す（空なら全部）。 */
    void removeHologram(String id);

    /** 頼んだエンティティとブロックの値の、変わった分が届いた。 */
    void entityValues(EntityValuesS2CPacket packet);

    /** 頼んだ画像の 1 切れか、渡した画像が替わった知らせが届いた。 */
    void image(ImageS2CPacket packet);

    /** このアイテム（{@link com.nishiyu.enderframelib.api.ItemText} の形）を作るレシピを、レシピの MOD で開く。 */
    void showRecipes(String item);

    /** チャンネルの値が届いた。 */
    void pubSub(String channel, boolean full, Map<String, Object> data);
}
