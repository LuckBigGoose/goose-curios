package com.luckgoose.goosecurios.advancement;

import com.google.gson.JsonObject;
import com.luckgoose.goosecurios.GooseCuriosMod;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.DeserializationContext;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.SerializationContext;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.storage.loot.LootContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 通用饰品事件进度触发器：{@code goose_curios:curio_event}，JSON 中以 {@code "event"} 字段匹配事件名。
 *
 * <p>按 {@code PlayerAdvancements -> event -> List<Listener>} 二级哈希索引：
 * 已完成或未注册的进度事件 O(1) 零分配短路（免构建 {@link LootContext} 与全量监听器扫描）。
 */
public class CurioEventTrigger implements CriterionTrigger<CurioEventTrigger.Instance> {

    public static final ResourceLocation ID = new ResourceLocation(GooseCuriosMod.MOD_ID, "curio_event");

    private final Map<PlayerAdvancements, Map<String, List<Listener<Instance>>>> listenersByPlayer =
            new IdentityHashMap<>();

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    public void addPlayerListener(PlayerAdvancements advancements, Listener<Instance> listener) {
        Map<String, List<Listener<Instance>>> byEvent =
                listenersByPlayer.computeIfAbsent(advancements, k -> new HashMap<>());
        List<Listener<Instance>> list =
                byEvent.computeIfAbsent(listener.getTriggerInstance().event, k -> new ArrayList<>(2));
        if (!list.contains(listener)) {
            list.add(listener);
        }
    }

    @Override
    public void removePlayerListener(PlayerAdvancements advancements, Listener<Instance> listener) {
        Map<String, List<Listener<Instance>>> byEvent = listenersByPlayer.get(advancements);
        if (byEvent == null) {
            return;
        }
        String event = listener.getTriggerInstance().event;
        List<Listener<Instance>> list = byEvent.get(event);
        if (list != null) {
            list.remove(listener);
            if (list.isEmpty()) {
                byEvent.remove(event);
            }
        }
        if (byEvent.isEmpty()) {
            listenersByPlayer.remove(advancements);
        }
    }

    @Override
    public void removePlayerListeners(PlayerAdvancements advancements) {
        listenersByPlayer.remove(advancements);
    }

    @Override
    public Instance createInstance(JsonObject json, DeserializationContext context) {
        ContextAwarePredicate player = EntityPredicate.fromJson(json, "player", context);
        return new Instance(player, GsonHelper.getAsString(json, "event"));
    }

    public boolean hasListener(ServerPlayer player, String event) {
        if (player == null || event == null || listenersByPlayer.isEmpty()) {
            return false;
        }
        Map<String, List<Listener<Instance>>> byEvent = listenersByPlayer.get(player.getAdvancements());
        if (byEvent == null) {
            return false;
        }
        List<Listener<Instance>> matched = byEvent.get(event);
        return matched != null && !matched.isEmpty();
    }

    public void trigger(ServerPlayer player, String event) {
        if (player == null || event == null || listenersByPlayer.isEmpty()) {
            return;
        }
        PlayerAdvancements advancements = player.getAdvancements();
        Map<String, List<Listener<Instance>>> byEvent = listenersByPlayer.get(advancements);
        if (byEvent == null) {
            return;
        }
        List<Listener<Instance>> matched = byEvent.get(event);
        if (matched == null || matched.isEmpty()) {
            return;
        }
        LootContext lootContext = null;
        List<Listener<Instance>> toGrant = null;
        for (int i = 0, n = matched.size(); i < n; i++) {
            Listener<Instance> listener = matched.get(i);
            ContextAwarePredicate pred = listener.getTriggerInstance().playerPredicate();
            if (pred != ContextAwarePredicate.ANY) {
                if (lootContext == null) {
                    lootContext = EntityPredicate.createContext(player, player);
                }
                if (!pred.matches(lootContext)) {
                    continue;
                }
            }
            if (toGrant == null) {
                toGrant = new ArrayList<>(n);
            }
            toGrant.add(listener);
        }
        if (toGrant != null) {
            for (int i = 0, n = toGrant.size(); i < n; i++) {
                toGrant.get(i).run(advancements);
            }
        }
    }

    public static class Instance extends AbstractCriterionTriggerInstance {
        private final String event;

        public Instance(ContextAwarePredicate player, String event) {
            super(ID, player);
            this.event = event;
        }

        public String event() {
            return event;
        }

        ContextAwarePredicate playerPredicate() {
            return this.getPlayerPredicate();
        }

        @Override
        public JsonObject serializeToJson(SerializationContext context) {
            JsonObject json = super.serializeToJson(context);
            json.addProperty("event", this.event);
            return json;
        }
    }
}
