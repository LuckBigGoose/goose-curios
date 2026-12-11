package com.luckgoose.goosecurios.compat.playbook;

import com.Polarice3.Goety.api.entities.IOwned;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.api.magic.ISummonSpell;
import com.Polarice3.Goety.common.entities.projectiles.GroundProjectile;
import com.Polarice3.Goety.common.entities.projectiles.SpellEntity;
import com.Polarice3.Goety.common.entities.projectiles.TangleEntity;
import com.Polarice3.Goety.common.entities.util.AbstractTrap;
import com.Polarice3.Goety.common.events.spell.BlockMagicEvent;
import com.Polarice3.Goety.common.events.spell.CastMagicEvent;
import com.Polarice3.Goety.common.events.spell.CastingMagicEvent;
import com.Polarice3.Goety.common.events.spell.TouchMagicEvent;
import com.Polarice3.Goety.utils.ModDamageSource;
import com.Polarice3.Goety.utils.NoKnockBackDamageSource;
import com.Polarice3.Goety.utils.SEHelper;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 诡厄巫法隔离桥接类（仅在确认加载 {@code goety} 时类加载）。
 */
public final class PlaybookGoetyBridge {

    private static final ResourceKey<DamageType> GOETY_SUMMON =
            ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("goety", "summon"));
    private static final ResourceKey<DamageType> GOETY_LOOT_EXPLODE_OWNED =
            ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("goety", "loot_explode_owned"));

    private static final Map<UUID, Long> RECENT_CAST_TICK = new ConcurrentHashMap<>();
    private static final ThreadLocal<Deque<ServerPlayer>> ACTIVE_SPELL_CASTERS = new ThreadLocal<>();

    private PlaybookGoetyBridge() {
    }

    static void registerEvents() {
        MinecraftForge.EVENT_BUS.register(new GoetyAsmListener());
    }

    /** ASM 生成事件监听器，替代 4 个 ConsumerEventHandler Lambda 监听以消除 EventBus.doCastFilter 开销。 */
    public static final class GoetyAsmListener {
        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.NORMAL)
        public void handleCastMagic(CastMagicEvent event) {
            onCastMagic(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.NORMAL)
        public void handleCastingMagic(CastingMagicEvent event) {
            onCastingMagic(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.NORMAL)
        public void handleTouchMagic(TouchMagicEvent event) {
            onTouchMagic(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.NORMAL)
        public void handleBlockMagic(BlockMagicEvent event) {
            onBlockMagic(event);
        }
    }

    private static void onCastMagic(CastMagicEvent event) {
        recordIfCombatSpell(event.getEntity(), event.getSpell());
    }

    private static void onCastingMagic(CastingMagicEvent event) {
        recordIfCombatSpell(event.getEntity(), event.getSpell());
    }

    private static void onTouchMagic(TouchMagicEvent event) {
        recordIfCombatSpell(event.getEntity(), event.getSpell());
    }

    private static void onBlockMagic(BlockMagicEvent event) {
        recordIfCombatSpell(event.getCaster(), event.getSpell());
    }

    private static void recordIfCombatSpell(LivingEntity caster, ISpell spell) {
        if (!(caster instanceof ServerPlayer player) || spell == null || spell instanceof ISummonSpell) {
            return;
        }
        if (PlaybookState.isServerEquipped(player.getUUID())) {
            RECENT_CAST_TICK.put(player.getUUID(), player.level().getGameTime());
        }
    }

    /**
     * 进入非召唤类 Goety 法术同步结算作用域（覆盖直接调用原版 {@code mobAttack / sonicBoom / flyIntoWall} 等伤害源的聚晶）。
     */
    public static boolean enterActiveSpellScope(@Nullable LivingEntity caster, @Nullable ISpell spell) {
        if (!(caster instanceof ServerPlayer player) || spell == null || spell instanceof ISummonSpell) {
            return false;
        }
        if (!PlaybookState.isServerEquipped(player.getUUID())) {
            return false;
        }
        RECENT_CAST_TICK.put(player.getUUID(), player.level().getGameTime());
        Deque<ServerPlayer> stack = ACTIVE_SPELL_CASTERS.get();
        if (stack == null) {
            stack = new ArrayDeque<>(2);
            ACTIVE_SPELL_CASTERS.set(stack);
        }
        stack.push(player);
        return true;
    }

    public static void exitActiveSpellScope() {
        Deque<ServerPlayer> stack = ACTIVE_SPELL_CASTERS.get();
        if (stack != null && !stack.isEmpty()) {
            stack.pop();
        }
    }

    static boolean isInActiveSpellScope(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        Deque<ServerPlayer> stack = ACTIVE_SPELL_CASTERS.get();
        return stack != null && !stack.isEmpty() && stack.peek() == player;
    }

    @Nullable
    static ServerPlayer getActiveSpellCaster() {
        Deque<ServerPlayer> stack = ACTIVE_SPELL_CASTERS.get();
        return stack != null && !stack.isEmpty() ? stack.peek() : null;
    }

    static void clearPlayer(UUID playerUuid) {
        RECENT_CAST_TICK.remove(playerUuid);
    }

    static void clearAll() {
        RECENT_CAST_TICK.clear();
        ACTIVE_SPELL_CASTERS.remove();
    }

    static boolean isGoetyWandItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof IWand;
    }

    static boolean isSummonOrOwnedDamage(DamageSource source) {
        if (source == null) {
            return false;
        }
        if (source.is(GOETY_SUMMON) || source.is(GOETY_LOOT_EXPLODE_OWNED)) {
            return true;
        }
        return source.getDirectEntity() instanceof IOwned;
    }

    /**
     * 补齐 Goety 专有伤害源的攻击者归属解析：
     * <ul>
     *   <li>{@link NoKnockBackDamageSource}（烈焰吐息、冰霜吐息、泡沫喷流、死咒、汲魂、虫群、狱火、酸池、冰花等）未重写
     *       {@code DamageSource#getEntity()}，须通过 {@code getOwner()} 与 {@code getDirectEntity()} 读取施法者；</li>
     *   <li>非 {@code Projectile} 法术实体（{@link SpellEntity} / {@link AbstractTrap} / {@link GroundProjectile} /
     *       {@link TangleEntity}）未将玩家写入 {@code getEntity()} 时通过实体归属解析；</li>
     *   <li>同步施法作用域内的无实体原版伤害（如念力撞墙 {@code flyIntoWall}）归属当前施法者。</li>
     * </ul>
     */
    @Nullable
    static ServerPlayer resolveAttackingPlayer(@Nullable DamageSource source) {
        if (source == null || isSummonOrOwnedDamage(source)) {
            return null;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof LivingEntity && !(direct instanceof ServerPlayer)) {
            return null;
        }
        if (source instanceof NoKnockBackDamageSource noKb) {
            Entity owner = noKb.getOwner();
            if (owner instanceof ServerPlayer player) {
                return player;
            }
            if (direct instanceof ServerPlayer player) {
                return player;
            }
        }
        if (direct instanceof SpellEntity spellEntity && spellEntity.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        if (direct instanceof AbstractTrap trap && trap.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        if (direct instanceof GroundProjectile groundProj && groundProj.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        if (direct instanceof TangleEntity tangle && tangle.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        if (source.getEntity() == null && direct == null) {
            return getActiveSpellCaster();
        }
        return null;
    }

    static boolean isGoetySpellDamage(ServerPlayer player, DamageSource source, long nowTick,
                                        @Nullable ResourceLocation damageKey,
                                        @Nullable String directEntityNs) {
        if (source == null || isSummonOrOwnedDamage(source)) {
            return false;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof LivingEntity && direct != player) {
            return false;
        }
        if (isInActiveSpellScope(player)) {
            return true;
        }
        if (source instanceof NoKnockBackDamageSource) {
            return true;
        }
        if (source instanceof ModDamageSource) {
            return !ModDamageSource.physicalAttacks(source);
        }
        if (damageKey != null && damageKey.getNamespace().startsWith("goety")
                && !damageKey.getPath().contains("summon")) {
            return true;
        }
        if (directEntityNs != null && directEntityNs.startsWith("goety")) {
            return true;
        }
        if (source.is(DamageTypeTags.WITCH_RESISTANT_TO)) {
            long lastCast = RECENT_CAST_TICK.getOrDefault(player.getUUID(), -10000L);
            return (nowTick - lastCast) >= 0L && (nowTick - lastCast) <= 5L;
        }
        return false;
    }

    static void restoreSoulEnergy(ServerPlayer player, int amount) {
        if (amount <= 0) {
            return;
        }
        try {
            SEHelper.increaseSouls(player, amount);
        } catch (Throwable ignored) {
        }
    }
}
