package com.luckgoose.goosecurios.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PinyinUtilTest {
    @AfterEach
    void tearDown() {
        PinyinUtil.clearCacheForTesting();
    }

    @Test
    void convertsChineseToFullPinyinAndInitials() {
        assertEquals("jiangshi", PinyinUtil.toPinyin("僵尸"));
        assertEquals("js", PinyinUtil.toPinyinInitials("僵尸"));
        assertEquals("moyinglong", PinyinUtil.toPinyin("末影龙"));
        assertEquals("myl", PinyinUtil.toPinyinInitials("末影龙"));
        assertEquals("jianshouzhe", PinyinUtil.toPinyin("监守者"));
        assertEquals("jsz", PinyinUtil.toPinyinInitials("监守者"));
        assertEquals("guiewufa", PinyinUtil.toPinyin("诡厄巫法"));
        assertEquals("gewf", PinyinUtil.toPinyinInitials("诡厄巫法"));
    }

    @Test
    void convertsDiaeresisUtoVAndPreservesNonHanCharacters() {
        assertEquals("nvwu", PinyinUtil.toPinyin("女巫"));
        assertEquals("nw", PinyinUtil.toPinyinInitials("女巫"));
        assertEquals("lvbaoshi", PinyinUtil.toPinyin("绿宝石"));
        assertEquals("lbs", PinyinUtil.toPinyinInitials("绿宝石"));
        assertEquals("mcjiangshi_01", PinyinUtil.toPinyin("MC僵尸_01"));
        assertEquals("mcjs_01", PinyinUtil.toPinyinInitials("MC僵尸_01"));
    }

    @Test
    void handlesEmptyNullAndPureAsciiWithoutPollutingCache() {
        PinyinUtil.clearCacheForTesting();
        assertFalse(PinyinUtil.containsHan(null));
        assertFalse(PinyinUtil.containsHan(""));
        assertFalse(PinyinUtil.containsHan("minecraft:zombie"));
        assertTrue(PinyinUtil.containsHan("僵尸"));

        assertEquals("", PinyinUtil.toPinyin(null));
        assertEquals("", PinyinUtil.toPinyin(""));
        assertEquals("minecraft:zombie", PinyinUtil.toPinyin("Minecraft:Zombie"));
        assertEquals("minecraft:zombie", PinyinUtil.toPinyinInitials("Minecraft:Zombie"));
        assertEquals(0, PinyinUtil.cacheSizeForTesting());
    }

    @Test
    void boundsCacheSizeAtCacheLimit() {
        PinyinUtil.clearCacheForTesting();
        for (int i = 0; i < PinyinUtil.CACHE_LIMIT + 32; i++) {
            assertEquals("jiangshi" + i, PinyinUtil.toPinyin("僵尸" + i));
        }
        assertEquals(PinyinUtil.CACHE_LIMIT, PinyinUtil.cacheSizeForTesting());
    }
}
