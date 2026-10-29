package com.luckgoose.goosecurios.config;

import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class LovinsWrathLanguageTest {
    @Test
    void minecraftCanLoadBothLanguagesAndEveryLovinKeyHasATranslation() throws Exception {
        Path directory = Path.of("src/main/resources/assets/goose_curios/lang");
        var chinese = GsonHelper.parse(Files.readString(directory.resolve("zh_cn.json")));
        var english = GsonHelper.parse(Files.readString(directory.resolve("en_us.json")));
        var keys = chinese.keySet().stream().filter(key -> key.contains("lovins_wrath")).collect(Collectors.toSet());
        assertEquals(keys, english.keySet().stream().filter(key -> key.contains("lovins_wrath")).collect(Collectors.toSet()));
        for (String key : keys) {
            assertFalse(chinese.get(key).getAsString().isBlank(), key);
            assertFalse(english.get(key).getAsString().isBlank(), key);
            assertEquals(chinese.get(key).getAsString().split("%s", -1).length,
                    english.get(key).getAsString().split("%s", -1).length, key);
        }
    }
}
