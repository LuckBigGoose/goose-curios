package com.luckgoose.goosecurios.compat.playbook;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.eventbus.api.Event;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Supplier;

/**
 * RoughBlade（兼容 {@code rough_blade} 与 {@code legendary_slash} 两个包名/版本）软桥接类：
 * 提供剑意恢复/快照，以及寸鞘·明镜见切完美反击 SA 的 SA 2.0 增幅态（{@code boost2/boost3}、震荡波、
 * 技能提示与 {@code OnCharge2} 事件，不触发 4 tick 延迟二次重放）。
 */
public final class PlaybookRoughBladeBridge {

    public static final String BOOST2_TAG = "boost2";
    public static final String BOOST3_TAG = "boost3";
    public static final int SA_20_BOOST2_TICKS = 16;
    public static final int SA_20_BOOST3_TICKS = (int) (SA_20_BOOST2_TICKS * 1.33F);
    public static final int SA_20_CHARGE_TICKS = 25;
    public static final float SA_20_SHOCKWAVE_RADIUS = 3.0F;

    private static final double FALLBACK_MAX_POWER = 200.0D;
    private static final String[][] CANDIDATE_BINDINGS = {
            {"net.exmo.rough_blade", "net.exmo.rough_blade.network.LSVARB", "net.exmo.rough_blade.init.RBAttribute"},
            {"net.exmo.legendary_slash", "net.exmo.legendary_slash.network.LSVARB", "net.exmo.legendary_slash.init.LSAttribute"}
    };

    private static volatile boolean initialized;
    private static volatile boolean available;
    private static Capability<?> playerVarsCap;
    private static Supplier<?> maxSlashPowerSupplier;
    private static Field simpleVarsField;
    private static Method syncPlayerVarsMethod;
    private static Field varNameField;
    private static Method varGetValueMethod;
    private static Method varSetValueMethod;
    @Nullable
    private static Supplier<?> powerModeConfigSupplier;
    @Nullable
    private static Method sendSkillInfoMessageMethod;
    @Nullable
    private static Constructor<?> onCharge2Constructor;

    private PlaybookRoughBladeBridge() {
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }
        synchronized (PlaybookRoughBladeBridge.class) {
            if (initialized) {
                return;
            }
            try {
                for (String[] binding : CANDIDATE_BINDINGS) {
                    if (tryBind(binding[0], binding[1], binding[2])) {
                        available = true;
                        return;
                    }
                }
                available = false;
            } finally {
                initialized = true;
            }
        }
    }

    private static boolean tryBind(String basePkg, String varbClassName, String attrClassName) {
        try {
            Class<?> lsvarb = Class.forName(varbClassName);
            Field capField = lsvarb.getField("PLAYER_VARIABLES_CAPABILITY");
            Capability<?> cap = (Capability<?>) capField.get(null);
            if (cap == null) {
                return false;
            }

            Class<?> playerVarsClass = Class.forName(varbClassName + "$PlayerVariables");
            Field varsField = playerVarsClass.getField("playerSimpleVars");
            Method syncMethod = playerVarsClass.getMethod("syncPlayerVariables", Entity.class);

            Class<?> simpleVarClass = Class.forName(varbClassName + "$playerSimpleVar");
            Field nameField = simpleVarClass.getField("name");
            Method getValMethod = simpleVarClass.getMethod("getValue");
            Method setValMethod = simpleVarClass.getMethod("setValue", Object.class);

            Supplier<?> maxSupplier = null;
            try {
                Class<?> attrClass = Class.forName(attrClassName);
                Field maxField = attrClass.getField("Max_Slash_Power");
                Object obj = maxField.get(null);
                if (obj instanceof Supplier<?> supplier) {
                    maxSupplier = supplier;
                }
            } catch (Throwable ignored) {
            }

            Supplier<?> powerSupplier = null;
            try {
                Class<?> configClass = Class.forName(basePkg + ".Config");
                Field powerField = configClass.getField("POWER");
                Object obj = powerField.get(null);
                if (obj instanceof Supplier<?> supplier) {
                    powerSupplier = supplier;
                }
            } catch (Throwable ignored) {
            }

            Method skillMsgMethod = null;
            try {
                Class<?> handleCls = Class.forName(basePkg + ".content.SlashAttackHandle");
                skillMsgMethod = handleCls.getMethod("sendSkillInfoMessage", ServerPlayer.class, Component.class);
            } catch (Throwable ignored) {
            }

            Constructor<?> charge2Ctor = null;
            try {
                Class<?> onCharge2Cls = Class.forName(basePkg + ".events.OnCharge2");
                for (Constructor<?> ctor : onCharge2Cls.getConstructors()) {
                    Class<?>[] params = ctor.getParameterTypes();
                    if (params.length == 4
                            && Player.class.isAssignableFrom(params[0])
                            && params[2] == int.class) {
                        charge2Ctor = ctor;
                        break;
                    }
                }
            } catch (Throwable ignored) {
            }

            playerVarsCap = cap;
            simpleVarsField = varsField;
            syncPlayerVarsMethod = syncMethod;
            varNameField = nameField;
            varGetValueMethod = getValMethod;
            varSetValueMethod = setValMethod;
            maxSlashPowerSupplier = maxSupplier;
            powerModeConfigSupplier = powerSupplier;
            sendSkillInfoMessageMethod = skillMsgMethod;
            onCharge2Constructor = charge2Ctor;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 当前运行环境是否已加载无锋道（{@code rough_blade} / {@code legendary_slash}）。
     */
    public static boolean isAvailable() {
        ensureInit();
        return available;
    }

    /**
     * 无锋道剑意与蓄力 SA 2.0 体系是否处于开启状态（对齐 {@code Config.POWER.get()}）。
     * 未安装无锋道时返回 {@code false}；若配置项尚未加载或旧版本无此字段，默认按开启处理。
     */
    public static boolean isPowerModeEnabled() {
        ensureInit();
        if (!available) {
            return false;
        }
        Supplier<?> supplier = powerModeConfigSupplier;
        if (supplier == null) {
            return true;
        }
        try {
            Object val = supplier.get();
            return !(val instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * 写入无锋道 SA 2.0 增幅态标记（{@code boost2 = 16}，{@code boost3 = 21}），
     * 供无锋道 {@code Slash2DamageBoostMixin} / 实体变色 Mixin 与 {@code damageBoost2AndGuard} 读取。
     */
    public static void applySa20BoostTags(@Nullable LivingEntity entity) {
        if (entity == null) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        if (data == null) {
            return;
        }
        data.putInt(BOOST2_TAG, SA_20_BOOST2_TICKS);
        data.putInt(BOOST3_TAG, SA_20_BOOST3_TICKS);
    }

    /**
     * 清除无锋道 SA 2.0 残留增幅态标记，避免精准反击或迅冲斩回退误继承红/粉变色或免剑意消耗。
     */
    public static void clearSa20BoostTags(@Nullable LivingEntity entity) {
        if (entity == null) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        if (data == null) {
            return;
        }
        data.remove(BOOST2_TAG);
        data.remove(BOOST3_TAG);
    }

    /**
     * 构造无锋道 SA 2.0 深红加粗技能提示文本（{@code "<SA 名称> 2.0"}）。
     */
    @Nullable
    public static MutableComponent buildSa20SkillMessage(@Nullable Component baseDescription) {
        if (baseDescription == null) {
            return null;
        }
        return baseDescription.copy()
                .append(" 2.0")
                .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
    }

    /**
     * 触发无锋道 SA 2.0 的 3 格震荡波（跳过自身、友军与归属宠物/女仆）。
     */
    public static void triggerSa20Shockwave(@Nullable LivingEntity caster, float radius) {
        if (caster == null || radius <= 0.0F || !(caster.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 center = caster.position().add(0.0D, 1.0D, 0.0D);
        AABB area = new AABB(
                center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, area,
                e -> isValidShockwaveTarget(caster, e));
        for (int i = 0, n = targets.size(); i < n; i++) {
            LivingEntity target = targets.get(i);
            Vec3 delta = target.position().subtract(center);
            if (delta.lengthSqr() > 1.0E-6D) {
                Vec3 dir = delta.normalize();
                target.knockback(1.5D, dir.x, dir.z);
            }
            level.sendParticles(ParticleTypes.CRIT,
                    target.getX(), target.getY() + 1.0D, target.getZ(),
                    5, 0.15D, 0.15D, 0.15D, 0.1D);
        }
    }

    static boolean isValidShockwaveTarget(LivingEntity caster, LivingEntity candidate) {
        if (candidate == caster || !candidate.isAlive() || candidate.isSpectator() || candidate.isAlliedTo(caster)) {
            return false;
        }
        if (candidate instanceof OwnableEntity ownable && caster.getUUID().equals(ownable.getOwnerUUID())) {
            return false;
        }
        return true;
    }

    /**
     * 为完美格挡反击激活无锋道 SA 2.0 增幅态（方案 B：保留单次释放，不触发 4 tick 延迟二次重放）：
     * <ol>
     *   <li>写入 {@code boost2 = 16} / {@code boost3 = 21}（需在主 SA 释放前调用，确保首帧实体同步继承变色与增伤）</li>
     *   <li>发送无锋道深红加粗 {@code "<SA名称> 2.0"} 技能提示与音效</li>
     *   <li>释放 3 格震荡波</li>
     *   <li>向 Forge 事件总线派发 {@code OnCharge2(player, state, 25, arts)} 以兼容无锋道及附属的 2.0 专属钩子</li>
     * </ol>
     */
    public static boolean activatePerfectCounterSa20(@Nullable LivingEntity wearer,
                                                     @Nullable Object bladeState,
                                                     @Nullable Object slashArts,
                                                     @Nullable Component slashArtsDescription) {
        if (!(wearer instanceof ServerPlayer player)) {
            return false;
        }
        if (!isPowerModeEnabled()) {
            return false;
        }
        applySa20BoostTags(player);

        MutableComponent skillMsg = buildSa20SkillMessage(slashArtsDescription);
        if (skillMsg != null && sendSkillInfoMessageMethod != null) {
            try {
                sendSkillInfoMessageMethod.invoke(null, player, skillMsg);
            } catch (Throwable ignored) {
            }
        }
        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 1.5F);

        triggerSa20Shockwave(player, SA_20_SHOCKWAVE_RADIUS);

        if (onCharge2Constructor != null && bladeState != null && slashArts != null) {
            try {
                Class<?>[] paramTypes = onCharge2Constructor.getParameterTypes();
                if (paramTypes[0].isInstance(player)
                        && paramTypes[1].isInstance(bladeState)
                        && paramTypes[3].isInstance(slashArts)) {
                    Object evObj = onCharge2Constructor.newInstance(player, bladeState, SA_20_CHARGE_TICKS, slashArts);
                    if (evObj instanceof Event event) {
                        MinecraftForge.EVENT_BUS.post(event);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return true;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void restoreSwordIntent(ServerPlayer player, double maxRatio) {
        if (player == null || maxRatio <= 0.0D) {
            return;
        }
        ensureInit();
        if (!available || playerVarsCap == null) {
            return;
        }
        try {
            Object vars = player.getCapability((Capability) playerVarsCap, null).orElse(null);
            if (vars == null) {
                return;
            }
            Object rawList = simpleVarsField.get(vars);
            if (!(rawList instanceof List<?> list) || list.isEmpty()) {
                return;
            }

            Object targetVar = null;
            for (Object entry : list) {
                if (entry != null && "slash_sa_power".equals(varNameField.get(entry))) {
                    targetVar = entry;
                    break;
                }
            }
            if (targetVar == null) {
                return;
            }

            double maxPower = FALLBACK_MAX_POWER;
            if (maxSlashPowerSupplier != null) {
                Object attrObj = maxSlashPowerSupplier.get();
                if (attrObj instanceof Attribute attr && player.getAttributes().hasAttribute(attr)) {
                    double attrVal = player.getAttributeValue(attr);
                    if (attrVal > 0.0D) {
                        maxPower = attrVal;
                    }
                }
            }

            Object curObj = varGetValueMethod.invoke(targetVar);
            int curPower = curObj instanceof Number n ? n.intValue() : 0;
            int cap = (int) Math.round(maxPower);
            if (curPower >= cap) {
                return;
            }
            int nextPower = computeRestoredSwordIntent(curPower, maxPower, maxRatio);
            if (nextPower <= curPower) {
                return;
            }
            varSetValueMethod.invoke(targetVar, nextPower);
            syncPlayerVarsMethod.invoke(vars, player);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 读取玩家当前无锋道剑意值（{@code slash_sa_power}）；未加载无锋道或非服务端玩家时返回 {@code -1}。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static int snapshotSwordIntent(@Nullable LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) {
            return -1;
        }
        ensureInit();
        if (!available || playerVarsCap == null) {
            return -1;
        }
        try {
            Object vars = player.getCapability((Capability) playerVarsCap, null).orElse(null);
            Object targetVar = findSwordIntentVar(vars);
            if (targetVar == null) {
                return -1;
            }
            Object curObj = varGetValueMethod.invoke(targetVar);
            return curObj instanceof Number n ? n.intValue() : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    /**
     * 若玩家无锋道剑意低于快照值，则恢复至快照值并同步客户端（不压低已增加的剑意）。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void restoreSwordIntentIfDecreased(@Nullable LivingEntity entity, int savedPower) {
        if (savedPower < 0 || !(entity instanceof ServerPlayer player)) {
            return;
        }
        ensureInit();
        if (!available || playerVarsCap == null) {
            return;
        }
        try {
            Object vars = player.getCapability((Capability) playerVarsCap, null).orElse(null);
            Object targetVar = findSwordIntentVar(vars);
            if (targetVar == null) {
                return;
            }
            Object curObj = varGetValueMethod.invoke(targetVar);
            int curPower = curObj instanceof Number n ? n.intValue() : 0;
            if (curPower < savedPower) {
                varSetValueMethod.invoke(targetVar, savedPower);
                syncPlayerVarsMethod.invoke(vars, player);
            }
        } catch (Throwable ignored) {
        }
    }

    @Nullable
    private static Object findSwordIntentVar(@Nullable Object vars) throws Exception {
        if (vars == null) {
            return null;
        }
        Object rawList = simpleVarsField.get(vars);
        if (!(rawList instanceof List<?> list) || list.isEmpty()) {
            return null;
        }
        for (Object entry : list) {
            if (entry != null && "slash_sa_power".equals(varNameField.get(entry))) {
                return entry;
            }
        }
        return null;
    }

    static int computeRestoredSwordIntent(int curPower, double maxPower, double maxRatio) {
        int cap = (int) Math.round(maxPower);
        if (curPower >= cap || maxRatio <= 0.0D) {
            return curPower;
        }
        int gain = Math.max(1, (int) Math.round(maxPower * maxRatio));
        return Math.min(cap, curPower + gain);
    }
}
