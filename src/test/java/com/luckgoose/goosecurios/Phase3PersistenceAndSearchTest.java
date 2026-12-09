package com.luckgoose.goosecurios;

import com.luckgoose.goosecurios.client.LovinsWrathHuntRows;
import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.data.LovinsWrathSavedData;
import com.luckgoose.goosecurios.item.BondWillItem;
import com.luckgoose.goosecurios.item.BookburnerTongueStudItem;
import com.luckgoose.goosecurios.item.CyberPsychosisItem;
import com.luckgoose.goosecurios.item.GunWitchsReceiverItem;
import com.luckgoose.goosecurios.item.IaijutsuIroncladItem;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.item.NineDemonsNineCalamitiesRingItem;
import com.luckgoose.goosecurios.item.ThousandMasksPlaybookItem;
import com.luckgoose.goosecurios.item.UndertakerLanternItem;
import com.luckgoose.goosecurios.network.LovinsWrathProgressPacket;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import com.luckgoose.goosecurios.util.PinyinUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

/**
 * Phase 3 正确性与性能不变量测试：
 * - LovinsWrath 稀疏 NBT 与预计算键（GrowthTarget / Milestone）
 * - LovinsWrathSavedData / ProgressPacket 单次快照与无冗余拷贝
 * - PinyinUtil ASCII 快速路径与 SearchForms 单次查询等价性
 * - LovinsWrathHuntRows 零分配里程碑筛选与预计算进度排序
 * - BondWillConfig / CyberPsychosisConfig / GooseClientConfig 缓存与失效
 * - 全部 9 个饰品 getName(ItemStack) 静态缓存与未注册 WIP 配置的 Tooltip 安全降级
 */
public class Phase3PersistenceAndSearchTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void milestoneAndGrowthTargetPrecomputedKeysMatchEqualityAndSparseRead() {
        LovinsWrathMilestones.Milestone m1 = new LovinsWrathMilestones.Milestone(25, 3);
        LovinsWrathMilestones.Milestone m2 = new LovinsWrathMilestones.Milestone(25, 3);
        LovinsWrathMilestones.Milestone m3 = new LovinsWrathMilestones.Milestone(50, 5);
        assertEquals("25", m1.killsKey());
        assertSame(m1.killsKey(), m1.killsKey());
        assertEquals(m1, m2);
        assertEquals(m1.hashCode(), m2.hashCode());
        assertNotEquals(m1, m3);
        assertEquals("Milestone[kills=25, wrath=3]", m1.toString());

        ResourceLocation zombieId = new ResourceLocation("minecraft", "zombie");
        LovinsWrathConfig.GrowthTarget t1 = new LovinsWrathConfig.GrowthTarget(zombieId, false, List.of(m1, m3));
        LovinsWrathConfig.GrowthTarget t2 = new LovinsWrathConfig.GrowthTarget(zombieId, false, List.of(m2, m3));
        assertEquals("minecraft:zombie", t1.key());
        assertSame(t1.key(), t1.key(), "key() should return precomputed String");
        assertEquals(t1, t2);
        assertEquals(t1.hashCode(), t2.hashCode());

        LovinsWrathConfig.GrowthTarget tagTarget = new LovinsWrathConfig.GrowthTarget(
                new ResourceLocation("forge", "bosses"), true, List.of(m1));
        assertEquals("#forge:bosses", tagTarget.key());
        assertSame(tagTarget.key(), tagTarget.key());

        // 稀疏读不能向空 CompoundTag 写入任何子条目
        CompoundTag emptyProgress = new CompoundTag();
        assertEquals(0, LovinsWrathMilestones.kills(emptyProgress, t1.key()));
        assertFalse(LovinsWrathMilestones.isClaimed(emptyProgress, t1.key(), m1.kills()));
        assertTrue(emptyProgress.isEmpty(), "Sparse reads must not materialize empty sub-tags");

        // 有进度条目时能精确读取
        CompoundTag targetEntry = new CompoundTag();
        targetEntry.putInt("kills", 30);
        CompoundTag claimed = new CompoundTag();
        claimed.putBoolean("25", true);
        targetEntry.put("claimed", claimed);
        emptyProgress.put(t1.key(), targetEntry);
        assertEquals(30, LovinsWrathMilestones.kills(emptyProgress, t1.key()));
        assertTrue(LovinsWrathMilestones.isClaimed(emptyProgress, t1.key(), 25));
        assertFalse(LovinsWrathMilestones.isClaimed(emptyProgress, t1.key(), 50));
    }

    @Test
    void savedDataSparseRecalculateAndPacketSplitPreserveProgress() {
        UUID playerId = UUID.randomUUID();
        LovinsWrathConfig.acceptServerConfig("{\"growth_targets\":[{\"id\":\"minecraft:zombie\",\"kills\":10,\"wrath\":2}]}");
        try {
            LovinsWrathSavedData data = new LovinsWrathSavedData();
            data.ensurePlayer(playerId);

            CompoundTag fullSnap = data.snapshot(playerId, -1L, true);
            assertTrue(fullSnap.isEmpty(), "Fresh player snapshot must remain sparse without untouched target entries");
        } finally {
            LovinsWrathConfig.clearServerConfig();
        }

        // 拆分超过单包 64 条上限的进度数据不得丢失条目且保持每包边界正确
        CompoundTag payload = new CompoundTag();
        for (int i = 0; i < 80; i++) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("kills", i + 1);
            payload.put("minecraft:mob_" + i, entry);
        }
        List<LovinsWrathProgressPacket> packets = LovinsWrathProgressPacket.split(
                playerId, -1L, 5L, "rev1", true, 10, 2, payload);
        assertEquals(2, packets.size());
        assertFalse(packets.get(0).last());
        assertTrue(packets.get(1).last());
        CompoundTag merged = new CompoundTag();
        for (LovinsWrathProgressPacket p : packets) {
            for (String key : p.progress().getAllKeys()) {
                merged.put(key, p.progress().getCompound(key));
            }
        }
        assertEquals(80, merged.size());
        assertEquals(80, merged.getCompound("minecraft:mob_79").getInt("kills"));
    }

    @Test
    void pinyinAsciiFastPathAndSearchFormsParity() {
        assertFalse(PinyinUtil.containsHan(""));
        assertFalse(PinyinUtil.containsHan("Zombie_King 123 !@#"));
        assertTrue(PinyinUtil.containsHan("末影龙"));
        assertTrue(PinyinUtil.containsHan("boss \u3400 test")); // CJK Extension A

        PinyinUtil.SearchForms asciiForms = PinyinUtil.searchForms("Wither Skeleton");
        assertEquals("wither skeleton", asciiForms.full());
        assertEquals("wither skeleton", asciiForms.initials());

        String han = "末影龙";
        PinyinUtil.SearchForms hanForms = PinyinUtil.searchForms(han);
        assertEquals(PinyinUtil.toPinyin(han), hanForms.full());
        assertEquals(PinyinUtil.toPinyinInitials(han), hanForms.initials());
        assertFalse(hanForms.full().isEmpty());
        assertFalse(hanForms.initials().isEmpty());
    }

    @Test
    void huntRowsZeroAllocFilterAndInProgressSortParity() {
        LovinsWrathMilestones.Milestone m10 = new LovinsWrathMilestones.Milestone(10, 1);
        LovinsWrathMilestones.Milestone m20 = new LovinsWrathMilestones.Milestone(20, 2);

        LovinsWrathConfig.GrowthTarget tLow = new LovinsWrathConfig.GrowthTarget(
                new ResourceLocation("minecraft", "zombie"), false, List.of(m10, m20));
        LovinsWrathConfig.GrowthTarget tHigh = new LovinsWrathConfig.GrowthTarget(
                new ResourceLocation("minecraft", "skeleton"), false, List.of(m10));
        LovinsWrathConfig.GrowthTarget tDone = new LovinsWrathConfig.GrowthTarget(
                new ResourceLocation("minecraft", "creeper"), false, List.of(m10));

        CompoundTag progress = new CompoundTag();
        CompoundTag lowTag = new CompoundTag();
        lowTag.putInt("kills", 2); // 20%
        progress.put(tLow.key(), lowTag);

        CompoundTag highTag = new CompoundTag();
        highTag.putInt("kills", 8); // 80%
        progress.put(tHigh.key(), highTag);

        CompoundTag doneTag = new CompoundTag();
        doneTag.putInt("kills", 10);
        CompoundTag doneClaimed = new CompoundTag();
        doneClaimed.putBoolean("10", true);
        doneTag.put("claimed", doneClaimed);
        progress.put(tDone.key(), doneTag);

        List<LovinsWrathConfig.GrowthTarget> all = List.of(tLow, tHigh, tDone);
        // filter == 1 (未完成，按完成度降序)
        List<LovinsWrathConfig.GrowthTarget> pending = LovinsWrathHuntRows.targets(all, progress, 1);
        assertEquals(List.of(tHigh, tLow), pending);
        // filter == 2 (已完成)
        List<LovinsWrathConfig.GrowthTarget> completed = LovinsWrathHuntRows.targets(all, progress, 2);
        assertEquals(List.of(tDone), completed);
        // ID 关键字搜索命中
        List<LovinsWrathConfig.GrowthTarget> byId = LovinsWrathHuntRows.targets(
                all, progress, 0, Set.of(), "skeleton", Function.identity());
        assertEquals(List.of(tHigh), byId);
    }

    @Test
    void configCachesAndCurioItemStaticNamesAndWipTooltipFallback() {
        BondWillConfig.invalidateCache();
        assertEquals(BondWillConfig.Params.defaults(), BondWillConfig.Params.fromConfig());
        assertEquals(4, BondWillConfig.timeStopScanInterval());

        CyberPsychosisConfig.invalidateCache();
        assertEquals(CyberPsychosisConfig.Params.defaults(), CyberPsychosisConfig.Params.fromConfig());

        GooseClientConfig.refreshCache();
        assertTrue(GooseClientConfig.bondWillHeadshotGuide());
        assertEquals(80.0D, GooseClientConfig.bondWillHeadshotGuideMaxDistance());
        assertFalse(GooseClientConfig.iaijutsuHitlagEnabled());
        assertTrue(GooseClientConfig.playbookHudEnabled());
        assertEquals(0, GooseClientConfig.playbookHudYOffset());

        List<Item> items = List.of(
                mock(BondWillItem.class, CALLS_REAL_METHODS),
                mock(BookburnerTongueStudItem.class, CALLS_REAL_METHODS),
                mock(CyberPsychosisItem.class, CALLS_REAL_METHODS),
                mock(GunWitchsReceiverItem.class, CALLS_REAL_METHODS),
                mock(IaijutsuIroncladItem.class, CALLS_REAL_METHODS),
                mock(LovinsWrathItem.class, CALLS_REAL_METHODS),
                mock(NineDemonsNineCalamitiesRingItem.class, CALLS_REAL_METHODS),
                mock(ThousandMasksPlaybookItem.class, CALLS_REAL_METHODS),
                mock(UndertakerLanternItem.class, CALLS_REAL_METHODS)
        );
        for (Item item : items) {
            Component first = item.getName(ItemStack.EMPTY);
            Component second = item.getName(ItemStack.EMPTY);
            assertNotSame(first, second, item.getClass().getSuperclass().getSimpleName() + ".getName must return isolated MutableComponent");
            assertSame(first.getStyle(), second.getStyle(), item.getClass().getSuperclass().getSimpleName() + ".getName should share immutable static Style");
            assertNotNull(first.getStyle().getColor(), item.getClass().getSuperclass().getSimpleName() + " should preserve styled color");
        }
        LovinsWrathItem lovinItem = mock(LovinsWrathItem.class, CALLS_REAL_METHODS);
        assertEquals(ChatFormatting.DARK_RED.getColor(),
                lovinItem.getName(ItemStack.EMPTY).getStyle().getColor().getValue());

        // 未注册 TOML 的 WIP 饰品 Tooltip 降级读取默认值，绝不因 SPEC 未加载抛出异常
        List<Component> undertakerTip = new ArrayList<>();
        UndertakerLanternItem undertaker = mock(UndertakerLanternItem.class, CALLS_REAL_METHODS);
        assertDoesNotThrow(() -> undertaker.appendHoverText(ItemStack.EMPTY, null, undertakerTip, TooltipFlag.NORMAL));
        assertFalse(undertakerTip.isEmpty());

        List<Component> receiverTip = new ArrayList<>();
        GunWitchsReceiverItem receiver = mock(GunWitchsReceiverItem.class, CALLS_REAL_METHODS);
        assertDoesNotThrow(() -> receiver.appendHoverText(ItemStack.EMPTY, null, receiverTip, TooltipFlag.NORMAL));
        assertFalse(receiverTip.isEmpty());
    }
}
