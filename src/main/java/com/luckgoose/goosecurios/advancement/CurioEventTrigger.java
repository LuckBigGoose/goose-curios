package com.luckgoose.goosecurios.advancement;

import com.google.gson.JsonObject;
import com.luckgoose.goosecurios.GooseCuriosMod;
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.DeserializationContext;
import net.minecraft.advancements.critereon.SerializationContext;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;

/**
 * 通用饰品事件进度触发器：{@code goose_curios:curio_event}，JSON 中以 {@code "event"} 字段匹配事件名。
 */
public class CurioEventTrigger extends SimpleCriterionTrigger<CurioEventTrigger.Instance> {

    public static final ResourceLocation ID = new ResourceLocation(GooseCuriosMod.MOD_ID, "curio_event");

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    protected Instance createInstance(JsonObject json, ContextAwarePredicate player, DeserializationContext context) {
        return new Instance(player, GsonHelper.getAsString(json, "event"));
    }

    public void trigger(ServerPlayer player, String event) {
        this.trigger(player, instance -> instance.event.equals(event));
    }

    public static class Instance extends AbstractCriterionTriggerInstance {
        private final String event;

        public Instance(ContextAwarePredicate player, String event) {
            super(ID, player);
            this.event = event;
        }

        @Override
        public JsonObject serializeToJson(SerializationContext context) {
            JsonObject json = super.serializeToJson(context);
            json.addProperty("event", this.event);
            return json;
        }
    }
}
