package com.nishiyu.enderframelib.api.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 設定ファイルの書き間違い・書き込みの失敗で、利用者の設定が消えないこと（EF1-4）。 */
class EnderConfigRecoveryTest {

    @EnderConfig(fileName = "recovery_cfg")
    public static class Cfg {
        @ConfigEntry public static volatile int count = 3;
        @ConfigEntry public static volatile String name = "x";
        @ConfigEntry public static volatile double ratio = 0.5;
    }

    @TempDir Path dir;
    private Supplier<Path> saved;

    @BeforeEach
    void save() {
        saved = EnderConfigManager.configDirProvider;
        EnderConfigManager.configDirProvider = () -> dir;
    }

    @AfterEach
    void restore() {
        EnderConfigManager.configDirProvider = saved;
        Cfg.count = 3;
        Cfg.name = "x";
        Cfg.ratio = 0.5;
    }

    private Path file() {
        return dir.resolve("recovery_cfg.json");
    }

    private Path broken() {
        return dir.resolve("recovery_cfg.json.broken");
    }

    @Test
    @DisplayName("読めない JSON は .broken に残してから既定値を書く")
    void brokenJsonIsKeptAside() throws Exception {
        String typo = "{\"General\": {\"count\": 42, \"name\": \"mine\" \"ratio\": 1}}";
        Files.writeString(file(), typo);
        EnderConfigManager.register("recovery_test", Cfg.class);
        assertTrue(Files.exists(broken()), "利用者の書いた内容が残っていない");
        assertEquals(typo, Files.readString(broken()));
        assertTrue(Files.readString(file()).contains("\"count\": 3"), "新しいファイルは既定値");
    }

    @Test
    @DisplayName("オブジェクトでない JSON も .broken に残す")
    void nonObjectJsonIsKeptAside() throws Exception {
        Files.writeString(file(), "[1, 2]");
        EnderConfigManager.register("recovery_test", Cfg.class);
        assertEquals("[1, 2]", Files.readString(broken()));
    }

    @Test
    @DisplayName("1 つの項目の型が違っても、残りの項目は読む")
    void oneBadEntryDoesNotDropTheRest() throws Exception {
        Files.writeString(file(), "{\"General\": {\"count\": [1, 2], \"name\": \"mine\", \"ratio\": 0.75}}");
        EnderConfigManager.register("recovery_test", Cfg.class);
        assertEquals(3, Cfg.count, "読めない項目だけが既定値");
        assertEquals("mine", Cfg.name);
        assertEquals(0.75, Cfg.ratio);
        assertTrue(Files.readString(broken()).contains("[1, 2]"), "書き換える前の内容を残す");
    }

    @Test
    @DisplayName("読めたときは .broken を作らない")
    void goodFileMakesNoCopy() throws Exception {
        Files.writeString(file(), "{\"General\": {\"count\": 7}}");
        EnderConfigManager.register("recovery_test", Cfg.class);
        assertEquals(7, Cfg.count);
        assertFalse(Files.exists(broken()));
    }

    @Test
    @DisplayName("書き込みの途中で失敗しても、前のファイルがそのまま残る")
    void failedWriteKeepsThePreviousFile() throws Exception {
        EnderConfigManager.register("recovery_test", Cfg.class);
        String before = Files.readString(file());
        Cfg.ratio = Double.NaN; // JSON に書けない値: 途中まで書いたところで失敗する
        EnderConfigManager.save("recovery_test");
        assertEquals(before, Files.readString(file()));
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(List.of(file()), files.toList(), "一時ファイルを残さない");
        }
    }
}
