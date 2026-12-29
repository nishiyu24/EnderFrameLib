package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 内包したエンジンの版の起動時の照合（{@link EngineVersions}。M6f-7H-7B）。 */
class EngineVersionsTest {

    private static Map<String, Optional<String>> loaded(String core, String gl, String lwjgl) {
        return Map.of("bulix-core", Optional.ofNullable(core), "bulix-gl", Optional.ofNullable(gl), "bulix-lwjgl", Optional.ofNullable(lwjgl));
    }

    @Test
    void oneVersionPasses() {
        assertEquals(List.of(), EngineVersions.problems(loaded("2.0.1", "2.0.1", "2.0.1")));
    }

    @Test
    void aNewerCoreWithOlderDevicesIsStopped() {
        List<String> problems = EngineVersions.problems(loaded("2.1.0", "2.0.0", "2.0.0"));
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("bulix-core 2.1.0") && problems.get(0).contains("bulix-gl 2.0.0"), problems.get(0));
    }

    @Test
    void anOldJarWithoutAVersionNextToAVersionedOneIsStopped() {
        // rc.3 までの JAR は版を持たない。版を持つ JAR と混ざったら同じ版ではない
        assertEquals(1, EngineVersions.problems(loaded("2.0.0", null, null)).size());
    }

    @Test
    void jarsWithoutVersionsCannotBeCheckedAndPass() {
        assertEquals(List.of(), EngineVersions.problems(loaded(null, null, null)));
    }

    @Test
    void aMissingArtifactIsStopped() {
        List<String> problems = EngineVersions.problems(Map.of("bulix-core", Optional.of("2.0.0"), "bulix-gl", Optional.of("2.0.0")));
        assertEquals(List.of("bulix-lwjgl is not loaded"), problems);
    }

    @Test
    void theVersionsAreReadWithoutNamedModulesToo() {
        // Minecraft 26 と単体試験では、エンジンが名前の無いモジュールにある
        Map<String, Optional<String>> loaded = EngineVersions.loaded();
        assertEquals(Set.of("bulix-core", "bulix-gl", "bulix-lwjgl"), loaded.keySet());
        assertTrue(loaded.values().stream().allMatch(Optional::isPresent), "版の無い成果物: " + loaded);
        EngineVersions.check();
    }
}
