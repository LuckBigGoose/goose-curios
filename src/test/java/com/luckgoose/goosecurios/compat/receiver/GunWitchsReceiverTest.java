package com.luckgoose.goosecurios.compat.receiver;

import com.google.gson.JsonObject;
import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverState.BreechCastOutcome;
import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverState.Params;
import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverState.PlayerInstance;
import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverState.ReceiverGunCategory;
import com.luckgoose.goosecurios.network.ReceiverFxPacket;
import com.luckgoose.goosecurios.network.ReceiverSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.StringDecomposer;
import net.minecraft.world.damagesource.CombatRules;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GunWitchsReceiverTest {

    private final Params params = Params.defaults();

    @Test
    void offhandStaffBonusesBlacklistAndGunInfusionWorkAccurately() {
        assertFalse(GunWitchsReceiverState.isFocusAllowed("goety:zombie_focus", true, params.focusBlacklist()));
        assertFalse(GunWitchsReceiverState.isFocusAllowed("goety:ENDER_CHEST_FOCUS", false, params.focusBlacklist()));
        assertTrue(GunWitchsReceiverState.isFocusAllowed("goety:ice_spike_focus", false, params.focusBlacklist()));

        assertEquals(1.00D, GunWitchsReceiverState.computeOffhandCarrierMultiplier(false, false, params), 1.0E-5D);
        assertEquals(1.15D, GunWitchsReceiverState.computeOffhandCarrierMultiplier(true, false, params), 1.0E-5D);
        assertEquals(1.35D, GunWitchsReceiverState.computeOffhandCarrierMultiplier(true, true, params), 1.0E-5D);

        // 【枪伤融咒】55% 基础转化，同流派法杖额外 +25%（合计 80%）
        assertEquals(55.0F, GunWitchsReceiverState.computeFusedGunBonusDamage(100.0D, false, 1.0D, params), 1.0E-4F);
        assertEquals(80.0F, GunWitchsReceiverState.computeFusedGunBonusDamage(100.0D, true, 1.0D, params), 1.0E-4F);
    }

    @Test
    void spellWeightHeatRedlineBurnAndMeltdownBehaveProperlyInCY3() {
        // 轻型无冷却聚晶（魂弹 0/0）升温低，终极长冷却大招（60 读条 / 300 冷却）单发逼近上限，同流派法杖享 20% 散热减免
        double lightHeat = GunWitchsReceiverState.computeSpellHeatGain(0, 0, false, params);
        double mediumHeat = GunWitchsReceiverState.computeSpellHeatGain(20, 80, false, params);
        double staffMediumHeat = GunWitchsReceiverState.computeSpellHeatGain(20, 80, true, params);
        double ultimateHeat = GunWitchsReceiverState.computeSpellHeatGain(60, 400, false, params);

        assertEquals(7.0D, lightHeat, 1.0E-4D);
        assertTrue(mediumHeat > lightHeat && mediumHeat < ultimateHeat);
        assertEquals(mediumHeat * 0.80D, staffMediumHeat, 1.0E-4D);
        assertEquals(params.maxHeatPerSingleCast(), ultimateHeat, 1.0E-4D);

        PlayerInstance state = new PlayerInstance();
        // 连续释放 2 次终极聚晶（46% + 46% = 92%）：进入 >=60% 红温狂热区！
        BreechCastOutcome cast1 = state.evaluateAndAdvanceBreechCast(30, 60, 400, false, false, false, true, params);
        assertTrue(cast1.canCast());
        assertFalse(cast1.enteredRedline());
        assertEquals(0.0F, cast1.maxHpRatioToBurn(), 1.0E-4F);

        BreechCastOutcome cast2 = state.evaluateAndAdvanceBreechCast(30, 60, 400, false, false, false, true, params);
        assertTrue(cast2.canCast());
        assertTrue(cast2.enteredRedline());
        assertTrue(state.currentRedlineDamageMultiplier(params) > 1.25D);

        // 红温区内强行再射一发轻聚晶（92% + 7% = 99%）：倍燃灵魂 + 直接灼烧 6% 最大生命值！
        BreechCastOutcome redlineCast = state.evaluateAndAdvanceBreechCast(30, 0, 0, false, false, false, true, params);
        assertTrue(redlineCast.canCast());
        assertTrue(redlineCast.soulsToDeduct() > 300);
        assertEquals((float) params.redlineMaxHpBurnRatio(), redlineCast.maxHpRatioToBurn(), 1.0E-4F);

        // 贪枪打爆 100% 膛温 -> 触发【炸膛融毁】：反噬 25% 最大生命并锁枪 60 tick！
        BreechCastOutcome meltdown = state.evaluateAndAdvanceBreechCast(30, 20, 40, false, false, false, true, params);
        assertFalse(meltdown.canCast());
        assertTrue(meltdown.triggeredMeltdown());
        assertEquals((float) params.meltdownMaxHpBurnRatio(), meltdown.maxHpRatioToBurn(), 1.0E-4F);
        assertTrue(state.isMeltdownLocked());
    }

    @Test
    void sniperAdsRefundAndHeadshotVentWorkAcrossBoltAndSemiAutoGuns() {
        assertEquals(ReceiverGunCategory.SNIPER, ReceiverGunCategory.classify("sniper", 1, false, false, 50));
        assertEquals(ReceiverGunCategory.RPG, ReceiverGunCategory.classify("rifle", 1, true, false, 120));

        assertEquals(1.20D, GunWitchsReceiverState.computeSniperSpellMultiplier(0.0F, params), 1.0E-5D);
        assertEquals(2.10D, GunWitchsReceiverState.computeSniperSpellMultiplier(1.0F, params), 1.0E-5D);

        PlayerInstance state = new PlayerInstance();
        for (int i = 0; i < 24; i++) {
            state.tickSniperAds(true, true, 24);
        }
        assertEquals(1.0F, state.consumeSniperAdsRatio(), 1.0E-4F);

        // 半自动科幻狙爆头返还 50% 开镜充能并瞬间泄热
        state.evaluateAndAdvanceBreechCast(20, 40, 200, false, false, false, true, params);
        double heatBefore = state.breechHeat();
        state.ventHeat(params.sniperHeadshotHeatVent());
        state.refundSniperAdsHalf();
        assertTrue(state.breechHeat() < heatBefore);
        assertEquals(0.5F, state.sniperAdsRatio(), 1.0E-4F);
    }

    @Test
    void rapidRiflingMarksPistolQuickdrawDeadeyeAndShotgunArmorPenWorkCleanly() {
        PlayerInstance state = new PlayerInstance();
        UUID boss = UUID.randomUUID();

        // 步枪叠加蚀魔弹痕并汇总累计枪伤供异源破适应爆发
        assertFalse(state.onRapidFireHit(boss, false, 120.0D, 100L, ReceiverGunCategory.RIFLE, params).triggerSpellAndDetonate());
        assertFalse(state.onRapidFireHit(boss, true, 240.0D, 102L, ReceiverGunCategory.RIFLE, params).triggerSpellAndDetonate());
        var burst = state.onRapidFireHit(boss, false, 140.0D, 104L, ReceiverGunCategory.RIFLE, params);
        assertTrue(burst.triggerSpellAndDetonate());
        assertEquals(4, burst.currentMarkStacks());
        assertEquals(500.0D, burst.accumulatedBulletDamage(), 1.0E-4D);
        assertEquals(4, GunWitchsReceiverState.getRiflingMarkStacks(boss, 120L));

        // 手枪切枪触发【快拔死眼】（适配创造弹夹，不依赖空弹匣换弹！）
        state.onWeaponChecked("tacz:awm#0", ReceiverGunCategory.SNIPER, params);
        state.onWeaponChecked("emxarms:pistol#1", ReceiverGunCategory.PISTOL, params);
        assertTrue(state.isPistolQuickdrawReady());

        var qd = state.onPistolHit(true, params);
        assertTrue(qd.triggerSpell());
        assertTrue(qd.usedQuickdrawDeadeye());
        assertEquals(2.00D, qd.spellMultiplier(), 1.0E-5D);
        assertTrue(state.hasPistolFollowupBuff());
        assertTrue(state.consumePistolFollowupBuff());

        // 霰弹贴脸 50% 破甲反解原版 CombatRules 精度校验
        float raw = 100.0F;
        float armor = 24.0F;
        float toughness = 14.0F;
        float penPre = GunWitchsReceiverState.applyArmorPenetrationToPreArmorDamage(raw, armor, toughness, 0.50D);
        float actualPost = CombatRules.getDamageAfterAbsorb(penPre, armor, toughness);
        float expectedPost = CombatRules.getDamageAfterAbsorb(raw, armor * 0.50F, toughness * 0.50F);
        assertEquals(expectedPost, actualPost, 0.05F);
    }

    @Test
    void packetsRoundTripLocalizationParityAndReceiverAssetsAreValid() throws Exception {
        FriendlyByteBuf syncBuf = new FriendlyByteBuf(Unpooled.buffer());
        ReceiverSyncPacket origSync = new ReceiverSyncPacket(
                true, 0, true, true, 0.80F, true, 6, 0.65F, true, true, 0x6BE4FF, 0, 60);
        ReceiverSyncPacket.encode(origSync, syncBuf);
        assertEquals(origSync, ReceiverSyncPacket.decode(syncBuf));

        for (ReceiverFxPacket.Kind kind : ReceiverFxPacket.Kind.values()) {
            FriendlyByteBuf fxBuf = new FriendlyByteBuf(Unpooled.buffer());
            ReceiverFxPacket origFx = new ReceiverFxPacket(kind, 10.5D, 65.0D, -4.5D, 0xB44CFF, 2.4F);
            ReceiverFxPacket.encode(origFx, fxBuf);
            assertEquals(origFx, ReceiverFxPacket.decode(fxBuf));
        }

        JsonObject zh = GsonHelper.parse(Files.readString(
                Path.of("src/main/resources/assets/goose_curios/lang/zh_cn.json")));
        JsonObject en = GsonHelper.parse(Files.readString(
                Path.of("src/main/resources/assets/goose_curios/lang/en_us.json")));

        assertEquals("枪巫的机匣", zh.get("item.goose_curios.gun_witchs_receiver").getAsString());
        assertFalse(zh.get("tooltip.goose_curios.receiver.ability.2.shotgun").getAsString().contains("跳喷"));
        assertFalse(zh.get("tooltip.goose_curios.receiver.ability.2.pistol").getAsString().contains("末弹"));

        Map<String, Integer> expectedPlaceholders = Map.ofEntries(
                Map.entry("tooltip.goose_curios.receiver.ability.1.detail1", 0),
                Map.entry("tooltip.goose_curios.receiver.ability.1.detail2", 2),
                Map.entry("tooltip.goose_curios.receiver.ability.1.detail3", 2),
                Map.entry("tooltip.goose_curios.receiver.ability.2.sniper", 3),
                Map.entry("tooltip.goose_curios.receiver.ability.2.rapid", 3),
                Map.entry("tooltip.goose_curios.receiver.ability.2.shotgun", 3),
                Map.entry("tooltip.goose_curios.receiver.ability.2.pistol", 3),
                Map.entry("tooltip.goose_curios.receiver.ability.2.rpg", 2),
                Map.entry("tooltip.goose_curios.receiver.ability.3.detail1", 0),
                Map.entry("tooltip.goose_curios.receiver.ability.3.detail2", 3),
                Map.entry("tooltip.goose_curios.receiver.ability.3.detail3", 2),
                Map.entry("tooltip.goose_curios.receiver.ability.3.detail4", 2)
        );
        for (Map.Entry<String, Integer> e : expectedPlaceholders.entrySet()) {
            assertTrue(zh.has(e.getKey()), "Missing zh_cn key: " + e.getKey());
            assertTrue(en.has(e.getKey()), "Missing en_us key: " + e.getKey());
            assertEquals(e.getValue(), countPercentS(zh.get(e.getKey()).getAsString()), "zh_cn placeholder mismatch: " + e.getKey());
            assertEquals(e.getValue(), countPercentS(en.get(e.getKey()).getAsString()), "en_us placeholder mismatch: " + e.getKey());
        }

        // 校验详细物品提示的所有格式化参数均为带显式颜色的 Component（避免纯 String 在 Minecraft 1.20 丢失 §6/§a/§c 着色）
        List<Component> tooltip = new ArrayList<>();
        GunWitchsReceiverState.appendDetailedTooltip(tooltip, params);
        for (Component line : tooltip) {
            if (line.getContents() instanceof TranslatableContents tc) {
                String key = tc.getKey();
                assertTrue(zh.has(key), "Tooltip key missing in zh_cn: " + key);
                assertTrue(en.has(key), "Tooltip key missing in en_us: " + key);
                Object[] args = tc.getArgs();
                assertEquals(countPercentS(zh.get(key).getAsString()), args.length, "Arg count mismatch for " + key);
                for (Object arg : args) {
                    assertInstanceOf(Component.class, arg, "Expected colored Component arg in " + key);
                    Component compArg = (Component) arg;
                    assertNotNull(compArg.getStyle().getColor(), "Missing color on tooltip arg in " + key + ": " + compArg.getString());
                }
                if ("tooltip.goose_curios.receiver.ability.3.detail2".equals(key)) {
                    assertEquals(ChatFormatting.GOLD.getColor(), ((Component) args[0]).getStyle().getColor().getValue());
                    assertEquals(ChatFormatting.GREEN.getColor(), ((Component) args[1]).getStyle().getColor().getValue());
                    assertEquals(ChatFormatting.RED.getColor(), ((Component) args[2]).getStyle().getColor().getValue());
                }
                if ("tooltip.goose_curios.receiver.ability.3.detail3".equals(key)) {
                    assertEquals(ChatFormatting.RED.getColor(), ((Component) args[0]).getStyle().getColor().getValue());
                    assertEquals(ChatFormatting.GOLD.getColor(), ((Component) args[1]).getStyle().getColor().getValue());
                }
                if ("tooltip.goose_curios.receiver.ability.3.detail4".equals(key)) {
                    assertEquals(ChatFormatting.RED.getColor(), ((Component) args[0]).getStyle().getColor().getValue());
                    assertEquals(ChatFormatting.RED.getColor(), ((Component) args[1]).getStyle().getColor().getValue());
                }
            }
        }

        // 用真实 StringDecomposer + Language.getVisualOrder 端到端校验中英文每个数字/符号的最终着色
        Language prevLang = Language.getInstance();
        try {
            for (JsonObject dict : List.of(zh, en)) {
                Language.inject(new Language() {
                    @Override
                    public String getOrDefault(String id, String fallback) {
                        return dict.has(id) ? dict.get(id).getAsString() : fallback;
                    }

                    @Override
                    public boolean has(String id) {
                        return dict.has(id);
                    }

                    @Override
                    public boolean isDefaultRightToLeft() {
                        return false;
                    }

                    @Override
                    public FormattedCharSequence getVisualOrder(FormattedText text) {
                        return sink -> text.visit((style, str) -> StringDecomposer.iterateFormatted(str, style, sink)
                                ? Optional.empty() : FormattedText.STOP_ITERATION, Style.EMPTY).isEmpty();
                    }
                });
                List<Component> resolvedLines = new ArrayList<>();
                GunWitchsReceiverState.appendDetailedTooltip(resolvedLines, params);
                for (Component c : resolvedLines) {
                    Language.getInstance().getVisualOrder(c).accept((pos, style, cp) -> {
                        if (Character.isDigit(cp) || cp == '%' || cp == '+') {
                            String colorName = style.getColor() == null ? "NONE" : style.getColor().serialize();
                            assertTrue(Set.of("gold", "green", "red").contains(colorName),
                                    "Expected gold/green/red on '" + Character.toString(cp) + "' in: " + c.getString());
                        }
                        return true;
                    });
                }
            }
        } finally {
            Language.inject(prevLang);
        }

        Path png = Path.of("src/main/resources/assets/goose_curios/textures/item/gun_witchs_receiver.png");
        BufferedImage img = ImageIO.read(png.toFile());
        assertNotNull(img);
        assertEquals(32, img.getWidth());
        assertEquals(384, img.getHeight());
    }

    private static int countPercentS(String s) {
        int count = 0;
        int idx = 0;
        while ((idx = s.indexOf("%s", idx)) != -1) {
            count++;
            idx += 2;
        }
        return count;
    }
}
