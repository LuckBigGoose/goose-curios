package com.luckgoose.goosecurios.mixin.goety;

import com.Polarice3.Goety.common.entities.projectiles.AbstractBeam;
import com.luckgoose.goosecurios.event.NineCalamitiesVolleyManager;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Set;

/**
 * 九魔·九厄副魔杖光束（如腐化光束）上下文代理：
 * {@link AbstractBeam} 造成伤害时使用 {@code indirectMagic(owner, owner)} 且动态读取 {@code WandUtil} 附魔，
 * 在副光束结算 {@code damageEntities} 期间临时压入对应副魔杖上下文，使其正确享受副魔杖自身的魔力附魔、50% 副杖伤害倍率与独立无敌帧通道。
 */
@Pseudo
@Mixin(AbstractBeam.class)
public abstract class GoetyAbstractBeamSecondaryMixin {

    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/common/entities/projectiles/AbstractBeam;damageEntities(Ljava/util/Set;)V",
                    remap = false
            ),
            require = 0
    )
    private void goose_curios$wrapSecondaryBeamDamage(AbstractBeam beam, Set<LivingEntity> entities) {
        boolean entered = NineCalamitiesVolleyManager.enterSecondaryBeamDamageContext(beam);
        try {
            beam.damageEntities(entities);
        } finally {
            if (entered) {
                NineCalamitiesVolleyManager.exitSecondaryBeamDamageContext();
            }
        }
    }
}
