package io.github.foredayner.aibnf.ai.build;

import io.github.foredayner.aibnf.content.AibArrowEntity;
import io.github.foredayner.aibnf.network.AiNetworkPayloads;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import java.util.HashSet;
import java.util.Set;

/**
 * Server side of the two weapon traits (Spark.Effects.randomDamage / damageNumbers): which weapon
 * a hit came from, the roll, and the number sent to the players who see the one hit.
 */
public final class DamageNumbers {

    private DamageNumbers() {
    }

    /** A hit by a weapon with a trait: its damage after the roll (-1 = not rolled) and whether to show it. */
    public record Hit(float amount, int roll, boolean show) {
    }

    /** The effects of the AI weapon a hit came from: its arrow's bow, or what the attacker swung; null for anything else. */
    public static Spark.Effects weaponOf(DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (direct instanceof AibArrowEntity arrow) {
            ItemStack bow = arrow.bow();
            return bow.isEmpty() ? null : GearEffects.of(bow);
        }
        if (source.getEntity() instanceof LivingEntity attacker && direct == attacker) {
            ItemStack held = attacker.getMainHandItem();
            return held.isEmpty() ? null : GearEffects.of(held);
        }
        return null;
    }

    /** Before the damage lands: null when no trait applies, else the (rolled) damage. */
    public static Hit start(ServerLevel world, LivingEntity target, DamageSource source, float amount) {
        Spark.Effects fx = weaponOf(source);
        if (fx == null || !fx.randomDamage && !fx.damageNumbers) {
            return null;
        }
        int roll = fx.randomDamage ? world.random.nextInt(10) : -1;
        float rolled = roll < 0 ? amount : amount * DamageTraits.scale(roll);
        return new Hit(rolled, roll, fx.damageNumbers);
    }

    /** After it landed (or not): what it took goes up over the one hit; a roll of 0 shows as a miss. */
    public static void finish(ServerLevel world, LivingEntity target, DamageSource source, Hit hit, float before, boolean landed) {
        if (!hit.show()) {
            return;
        }
        float taken = Math.max(0, before - (target.getHealth() + target.getAbsorptionAmount()));
        if (!landed && hit.roll() != 0) {
            return; // it did not land (still hurt from the last hit, blocked): nothing to show
        }
        AiNetworkPayloads.DamageNumberS2CPayload payload = new AiNetworkPayloads.DamageNumberS2CPayload(target.getId(),
            hit.roll() == 0 ? 0 : taken, (byte) hit.roll());
        Set<ServerPlayer> to = new HashSet<>(io.github.foredayner.aibnf.network.Net.tracking(target));
        if (target instanceof ServerPlayer self) {
            to.add(self);
        }
        if (source.getEntity() instanceof ServerPlayer attacker) {
            to.add(attacker);
        }
        for (ServerPlayer player : to) {
            if (io.github.foredayner.aibnf.network.Net.canSend(player, AiNetworkPayloads.DamageNumberS2CPayload.ID)) {
                io.github.foredayner.aibnf.network.Net.send(player, payload);
            }
        }
    }
}
