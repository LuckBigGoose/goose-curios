package com.luckgoose.goosecurios.advancement;

import com.luckgoose.goosecurios.init.ModItems;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

/**
 * 饰品成就入口。玩法代码只需调用 {@link #trigger(ServerPlayer, String)} 并传入下列事件常量。
 */
public final class GooseAdvancements {

    private static final Logger LOGGER = LoggerFactory.getLogger(GooseAdvancements.class);

    public static final CurioEventTrigger CURIO_EVENT = new CurioEventTrigger();

    // 寸鞘·明镜见切
    public static final String IAIJUTSU_PERFECT_PARRY = "iaijutsu.perfect_parry";
    public static final String IAIJUTSU_FULL_MOMENTUM = "iaijutsu.full_momentum";
    public static final String IAIJUTSU_REFLECT_KILL = "iaijutsu.reflect_kill";
    public static final String IAIJUTSU_PARRY_CHAIN = "iaijutsu.parry_chain";
    public static final String IAIJUTSU_ONE_THOUGHT = "iaijutsu.one_thought";
    public static final String IAIJUTSU_UNMOVING = "iaijutsu.unmoving";
    public static final String IAIJUTSU_GUARD_BROKEN = "iaijutsu.guard_broken";
    // 承载着邦德的意志
    public static final String BOND_TIME_STOP = "bond.time_stop";
    public static final String BOND_UNSEEN_KILL = "bond.unseen_kill";
    public static final String BOND_CURTAIN_CALL = "bond.curtain_call";
    public static final String BOND_EXPOSED = "bond.exposed";
    // 赛博精神病
    public static final String CYBER_FIRST_HEADSHOT = "cyber.first_headshot";
    public static final String CYBER_FOOT_HEADSHOT = "cyber.foot_headshot";
    public static final String CYBER_PEAK_PARANOIA = "cyber.peak_paranoia";
    public static final String CYBER_FORSAKEN = "cyber.forsaken";
    // 九魔·九厄
    public static final String NINE_BLOOD_OATH = "nine.blood_oath";
    public static final String NINE_RESONANCE = "nine.resonance";
    public static final String NINE_NINE_WANDS = "nine.nine_wands";
    public static final String NINE_OATHBREAKER = "nine.oathbreaker";
    // 罪业怒火
    public static final String LOVIN_SHED = "lovin.shed";
    public static final String LOVIN_FIRST_MILESTONE = "lovin.first_milestone";
    public static final String LOVIN_ALL_MILESTONES = "lovin.all_milestones";
    public static final String LOVIN_BACKLASH = "lovin.backlash";
    // 焚书者的舌钉
    public static final String BOOKBURNER_INSTANT = "bookburner.instant";
    public static final String BOOKBURNER_BORROWED = "bookburner.borrowed";
    public static final String BOOKBURNER_POINT_BLANK = "bookburner.point_blank";
    public static final String BOOKBURNER_SELF_IMMOLATION = "bookburner.self_immolation";
    // 倦怠剧场的千面戏谱
    public static final String PLAYBOOK_CURTAIN_UP = "playbook.curtain_up";
    public static final String PLAYBOOK_OVATION = "playbook.ovation";
    public static final String PLAYBOOK_ALL_MASKS = "playbook.all_masks";
    public static final String PLAYBOOK_BORED = "playbook.bored";
    // 跨饰品
    public static final String CROSS_ENCORE_IAI = "cross.encore_iai";
    // 佩戴/直装饰品获得判定（兼容整合包强制直装入 Curios 槽位的绑定饰品）
    public static final String OBTAIN_NINE = "obtain.nine_demons_nine_calamities";
    public static final String OBTAIN_CYBER = "obtain.cyber_psychosis";
    public static final String OBTAIN_BOND = "obtain.bond_will";
    public static final String OBTAIN_LOVIN = "obtain.lovins_wrath";
    public static final String OBTAIN_IAIJUTSU = "obtain.iaijutsu_ironclad";
    public static final String OBTAIN_BOOKBURNER = "obtain.bookburner_tongue_stud";
    public static final String OBTAIN_PLAYBOOK = "obtain.thousand_masks_playbook";

    /** "强敌"判定阈值：最大生命值不低于该值，或为 Boss。 */
    public static final float STRONG_ENEMY_MAX_HEALTH = 100.0F;

    private GooseAdvancements() {
    }

    /** 必须在 {@code FMLCommonSetupEvent#enqueueWork} 中调用，避免并发 mod 构造阶段操作非线程安全的 {@link CriteriaTriggers}。 */
    public static void register() {
        CriteriaTriggers.register(CURIO_EVENT);
        LOGGER.debug("Registered advancement trigger {}", CurioEventTrigger.ID);
    }

    public static boolean hasPendingListener(ServerPlayer player, String event) {
        if (player == null || event == null) {
            return false;
        }
        try {
            return CURIO_EVENT.hasListener(player, event);
        } catch (Exception ignored) {
            return false;
        }
    }

    public static void trigger(ServerPlayer player, String event) {
        if (player == null) {
            return;
        }
        try {
            CURIO_EVENT.trigger(player, event);
        } catch (Exception e) {
            LOGGER.warn("Failed to trigger advancement event {}", event, e);
        }
    }

    /** 便捷重载：非服务端玩家时静默忽略。 */
    public static void trigger(Entity entity, String event) {
        if (entity instanceof ServerPlayer serverPlayer) {
            trigger(serverPlayer, event);
        }
    }

    public static boolean isStrongEnemy(net.minecraft.world.entity.LivingEntity target) {
        if (target == null) {
            return false;
        }
        return target.getMaxHealth() >= STRONG_ENEMY_MAX_HEALTH
                || target.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES);
    }

    public static String obtainEventForStack(ItemStack stack) {
        return switch (com.luckgoose.goosecurios.util.CurioPresenceIndex.bitForItem(stack)) {
            case com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_NINE_CALAMITIES -> OBTAIN_NINE;
            case com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_CYBER_PSYCHOSIS -> OBTAIN_CYBER;
            case com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_BOND_WILL -> OBTAIN_BOND;
            case com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_LOVINS_WRATH -> OBTAIN_LOVIN;
            case com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_IAIJUTSU_IRONCLAD -> OBTAIN_IAIJUTSU;
            case com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_BOOKBURNER -> OBTAIN_BOOKBURNER;
            case com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_PLAYBOOK -> OBTAIN_PLAYBOOK;
            default -> null;
        };
    }

    public static void triggerObtainedForStack(ServerPlayer player, ItemStack stack) {
        if (player == null) {
            return;
        }
        String event = obtainEventForStack(stack);
        if (event != null) {
            trigger(player, event);
        }
    }

    /** 扫描玩家当前 Curios 槽位并为已佩戴的正式饰品补发获得成就，兼容直接写入 Curios 槽位的任务奖励。 */
    public static void triggerEquippedCurios(ServerPlayer player) {
        if (player == null) {
            return;
        }
        CuriosApi.getCuriosInventory(player).ifPresent(handler ->
                handler.getCurios().values().forEach(stacksHandler -> {
                    var stacks = stacksHandler.getStacks();
                    for (int i = 0; i < stacks.getSlots(); i++) {
                        triggerObtainedForStack(player, stacks.getStackInSlot(i));
                    }
                })
        );
    }

    /** 监听饰品变动与登录事件，确保跳过普通背包直接装备到 Curios 槽位的饰品也能正常点亮进度。 */
    public static final class ObtainEvents {
        @SubscribeEvent
        public void onCurioChange(CurioChangeEvent event) {
            if (event.getEntity() instanceof ServerPlayer player && !event.getTo().isEmpty()) {
                triggerObtainedForStack(player, event.getTo());
            }
        }

        @SubscribeEvent
        public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                triggerEquippedCurios(player);
            }
        }
    }
}
