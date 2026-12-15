package io.github.foredayner.aibnf.mixin;

import io.github.foredayner.aibnf.ai.build.DamageNumbers;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Hits from AI equipment with random damage or damage numbers: the damage is rolled before it
 * lands, and what it really took (after armour) is sent to the players who see the one hit.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityDamageMixin {

    @WrapMethod(method = "hurt")
    private boolean aib$rollAndShow(DamageSource source, float amount, Operation<Boolean> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!(self.level() instanceof ServerLevel world)) {
            return original.call(source, amount);
        }
        DamageNumbers.Hit hit = DamageNumbers.start(world, self, source, amount);
        if (hit == null) {
            return original.call(source, amount);
        }
        float before = self.getHealth() + self.getAbsorptionAmount();
        boolean landed = original.call(source, hit.amount());
        DamageNumbers.finish(world, self, source, hit, before, landed);
        return landed;
    }
}
