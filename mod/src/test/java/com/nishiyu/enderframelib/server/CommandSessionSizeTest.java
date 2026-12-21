package com.nishiyu.enderframelib.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 書き換えのコマンド（{@code ef patch} ほか）は、操作するセッションの大きさを変えない。以前は引くたびに既定の 854×480 へ大きさを
 * 書き換え、768×512 で置いた世界の画面の文書が組み直されて、縦横の比の違う絵が画面にずれて貼られた（7H-7D の E-1・E-2）。
 */
class CommandSessionSizeTest {
    private static final String ID = "command_size_board";

    @AfterEach
    void tearDown() {
        WebSessionManager.removeStandaloneSession(ID);
    }

    @Test
    void editingASessionKeepsItsSize() {
        WebSessionManager.getOrCreateStandaloneSession(ID, 768, 512); // 画面を置いたときの大きさ
        WebSession edited = CommandArgs.sessionFor(ID);
        assertEquals(768, edited.getWidth());
        assertEquals(512, edited.getHeight());
    }

    @Test
    void aMissingSessionIsMadeAtTheDefaultSize() {
        WebSession made = CommandArgs.sessionFor(ID);
        assertEquals(EnderFrameCommands.DEFAULT_WIDTH, made.getWidth());
        assertEquals(EnderFrameCommands.DEFAULT_HEIGHT, made.getHeight());
    }
}
