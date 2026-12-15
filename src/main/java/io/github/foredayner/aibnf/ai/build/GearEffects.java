package io.github.foredayner.aibnf.ai.build;

import io.github.foredayner.aibnf.content.GearItem;
import io.github.foredayner.aibnf.content.GearKind;
import io.github.foredayner.aibnf.network.AiNetworkPayloads;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Colour-dot effects of AI equipment. The effects are stored on the item; the server only tells
 * nearby players "these effects play here now" (on a swing, a mob's hit, an arrow landing), and
 * every player's game draws the dots. Effects while held or worn and arrow trails need no
 * messages at all: each game sees the equipment and draws them itself.
 */
public final class GearEffects {

    /** Item data key: the equipment's effects as JSON (Spark.Effects). */
    public static final String KEY = "aib_fx";

    private GearEffects() {
    }

    static void write(CompoundTag nbt, Spark.Effects fx) {
        if (fx != null && (!fx.isEmpty() || fx.axes != 0)) {
            nbt.putString(KEY, fx.toJson());
        }
    }

    /** The effects stored on a stack (empty if none). */
    public static Spark.Effects of(ItemStack stack) {
        CustomData data = stack == null ? null : stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(KEY)) {
            return new Spark.Effects();
        }
        return Spark.Effects.fromJson(data.copyTag().getString(KEY));
    }

    /** Last swing effect per player (server ticks), so a modified client cannot flood effects. */
    private static final Map<UUID, Integer> LAST_SWING = new HashMap<>();

    /**
     * A player swung an equipment weapon (told by their client when the attack key is pressed and
     * the attack is charged). Returns how many effects were sent.
     */
    public static int onSwing(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof GearItem gear) || gear.kind().worn()
            || gear.kind() == GearKind.BOW || !(player.level() instanceof ServerLevel world)) {
            return 0;
        }
        Spark.Effects fx = of(stack);
        if (fx.attack.isEmpty() && (fx.shot == null || !fx.shot.hasExtras())) {
            return 0;
        }
        int now = player.getServer() == null ? player.tickCount : player.getServer().getTickCount();
        int interval = Math.max(4, Math.round(player.getCurrentItemAttackStrengthDelay() * 0.8F));
        Integer last = LAST_SWING.get(player.getUUID());
        if (last != null && now - last >= 0 && now - last < interval) {
            return 0;
        }
        LAST_SWING.put(player.getUUID(), now);
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        double reach = player.entityInteractionRange();
        net.minecraft.world.phys.EntityHitResult aimed = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye,
            eye.add(look.scale(reach)), player.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0),
            e -> e instanceof LivingEntity && !e.isSpectator() && e.isPickable(), reach * reach);
        Entity hit = aimed == null ? null : aimed.getEntity();
        // A weapon may also send projectiles with each swing (ai.shot extras): they pass the one it hits.
        if (fx.shot != null && fx.shot.hasExtras()) {
            ShotExtras.fromSwing(world, player, stack, fx.shot, hit, swingTicks(player, stack));
        }
        return play(world, player, fx.attack, hit, look, sizeFor(stack), swingTicks(player, stack));
    }

    /**
     * How long the swing takes (ticks): the attack effects start when it is done. The normal
     * swing is 6 ticks (faster with Haste, slower with Mining Fatigue); an ordered sword motion
     * finishes its strike at about the same point of its own clock.
     */
    public static int swingTicks(LivingEntity wielder, ItemStack stack) {
        if (!io.github.foredayner.aibnf.content.GearMotions.of(stack).isEmpty() && stack.getItem() instanceof GearItem gear) {
            return io.github.foredayner.aibnf.content.GearMotions.strikeTicks(gear.kind(), lengthOf(stack));
        }
        if (net.minecraft.world.effect.MobEffectUtil.hasDigSpeed(wielder)) {
            return Math.max(1, 6 - (1 + net.minecraft.world.effect.MobEffectUtil.getDigSpeedAmplification(wielder)));
        }
        net.minecraft.world.effect.MobEffectInstance fatigue = wielder.getEffect(net.minecraft.world.effect.MobEffects.DIG_SLOWDOWN);
        if (fatigue != null) {
            return Math.min(30, 6 + (1 + fatigue.getAmplifier()) * 2);
        }
        return 6;
    }

    /** A mob hit {@code target} with an AI weapon (players get theirs when they swing). */
    public static int onHit(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!(target.level() instanceof ServerLevel world)) {
            return 0;
        }
        Spark.Effects fx = of(stack);
        return fx.attack.isEmpty() ? 0 : play(world, attacker, fx.attack, target, attacker.getViewVector(1.0F), sizeFor(stack),
            swingTicks(attacker, stack));
    }

    /** The damage of a fully drawn arrow, what a bow's hurting landing effects are a part of. */
    public static final double ARROW_DAMAGE = 6;

    /**
     * An arrow from an AI bow landed at {@code at}: the bow's attack effects play there (hurting
     * ones hurt what is around, not {@code direct}, the one the arrow hit).
     */
    public static int arrowImpact(ServerLevel world, io.github.foredayner.aibnf.content.AibArrowEntity arrow, Vec3 at, Entity direct) {
        Spark.Effects fx = of(arrow.bow());
        if (fx.attack.isEmpty()) {
            return 0;
        }
        Vec3 dir = arrow.getDeltaMovement().lengthSqr() < 1e-6 ? arrow.getViewVector(1.0F) : arrow.getDeltaMovement().normalize();
        EffectDamage.Swing swing = arrow.getOwner() instanceof LivingEntity owner
            ? EffectDamage.swing(world, owner, direct, ARROW_DAMAGE) : null;
        for (Spark s : fx.attack) {
            Vec3 o = switch (s.start) {
                case "above" -> at.add(0, 1.5, 0);
                default -> at;
            };
            send(world, o, dir, s, 1, io.github.foredayner.aibnf.network.Net.around(world, at, 64));
            if (s.lightning) {
                strike(world, at);
            }
            if (swing != null) {
                EffectDamage.add(swing, s, o, dir, null, 1, s.delay);
            }
        }
        return fx.attack.size();
    }

    /** A real lightning strike that only looks and sounds like one: no fire, no damage. */
    public static void strike(ServerLevel world, Vec3 at) {
        net.minecraft.world.entity.LightningBolt bolt = net.minecraft.world.entity.EntityType.LIGHTNING_BOLT.create(world);
        if (bolt != null) {
            bolt.setVisualOnly(true);
            bolt.moveTo(at);
            world.addFreshEntity(bolt);
        }
    }

    /** A shot that vanishes where it hits pops with a small burst in its colours. */
    public static void vanish(ServerLevel world, Entity shot, Vec3 at, Spark.Shot settings) {
        send(world, at, shot.getDeltaMovement().lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : shot.getDeltaMovement().normalize(),
            vanishBurst(settings), 1, io.github.foredayner.aibnf.network.Net.around(world, at, 64));
    }

    public static Spark vanishBurst(Spark.Shot settings) {
        Spark s = new Spark();
        s.shape = "sphere";
        s.look = "glow";
        s.color = settings.color;
        s.color2 = settings.color2;
        s.size = Math.max(0.25, (settings.size > 0 ? settings.size : 0.6) * 0.5);
        s.count = 28;
        s.dot = 0.08;
        s.start = "target";
        s.moves = new ArrayList<>(List.of("scatter", "fade"));
        s.speed = 2.5;
        s.drag = 0.5;
        s.vary = 0.4;
        s.ticks = 10;
        return s.clamped();
    }

    /** The light of a beam shot, from the bow to where it stopped, seen by everyone near either end. */
    public static void beam(ServerLevel world, LivingEntity shooter, Vec3 from, Vec3 to, Spark.Shot settings) {
        Vec3 d = to.subtract(from);
        if (d.lengthSqr() < 1e-6 || settings.opacity <= 0) {
            return; // an invisible beam: only what it hits shows
        }
        List<ServerPlayer> viewers = new ArrayList<>(io.github.foredayner.aibnf.network.Net.around(world, from, 96));
        for (ServerPlayer p : io.github.foredayner.aibnf.network.Net.around(world, to, 64)) {
            if (!viewers.contains(p)) {
                viewers.add(p);
            }
        }
        send(world, from, d.normalize(), beamSpark(settings, d.length()), 1, viewers);
    }

    public static Spark beamSpark(Spark.Shot settings, double length) {
        Spark s = new Spark();
        s.form = "beam";
        s.color = settings.color;
        s.color2 = settings.color2;
        s.width = settings.width;
        s.ticks = settings.ticks;
        s.reach = length;
        s.opacity = settings.opacity;
        s.moves = new ArrayList<>(List.of("fade"));
        return s.clamped();
    }

    /** Where each effect starts: at the weapon, on the target, on the ground under it, above it, or on the wielder. */
    private static int play(ServerLevel world, LivingEntity wielder, List<Spark> sparks, Entity target, Vec3 look, double scale,
                            int lead) {
        Vec3 eye = wielder.getEyePosition();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : flat.normalize();
        Vec3 targetCenter = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : eye.add(look.scale(2.5));
        Vec3 targetFeet = target != null ? target.position() : wielder.position().add(flat.scale(2.5));
        EffectDamage.Swing swing = EffectDamage.swing(world, wielder, target, EffectDamage.weaponDamage(wielder));
        List<ServerPlayer> viewers = new ArrayList<>(io.github.foredayner.aibnf.network.Net.tracking(wielder));
        if (wielder instanceof ServerPlayer self && !viewers.contains(self)) {
            viewers.add(self);
        }
        for (Spark s : sparks) {
            Vec3 o = switch (s.start) {
                case "target" -> targetCenter;
                case "ground" -> targetFeet.add(0, 0.05, 0);
                case "above" -> targetCenter.add(0, 1.5, 0);
                case "self" -> wielder.position().add(0, wielder.getBbHeight() * 0.5, 0);
                default -> eye.add(0, -0.35, 0).add(look.scale(1.2));
            };
            Spark late = s;
            if (lead > 0) {
                late = Spark.fromJson(s.toJson());
                late.lead = lead;
            }
            send(world, o, look, late, scale, viewers);
            if (s.lightning) {
                strike(world, targetFeet);
            }
            EffectDamage.add(swing, s, o, look, eye, scale, s.delay + lead);
        }
        return sparks.size();
    }

    private static void send(ServerLevel world, Vec3 at, Vec3 dir, Spark spark, double scale, Collection<ServerPlayer> to) {
        AiNetworkPayloads.SparkS2CPayload payload = new AiNetworkPayloads.SparkS2CPayload("[" + spark.toJson() + "]",
            at.x, at.y, at.z, (float) dir.x, (float) dir.y, (float) dir.z, (float) scale);
        for (ServerPlayer p : to) {
            if (p.serverLevel() == world && io.github.foredayner.aibnf.network.Net.canSend(p, AiNetworkPayloads.SparkS2CPayload.ID)) {
                io.github.foredayner.aibnf.network.Net.send(p, payload);
            }
        }
    }

    /** How long a weapon is (blocks, its pieces from bottom to top, not counting projectile shapes). */
    static double lengthOf(ItemStack stack) {
        BuildPlan model = GearItems.modelOf(stack);
        if (model == null || model.parts.isEmpty()) {
            return 1.5;
        }
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (BuildPlan.Part p : model.parts) {
            if (!BuildPlan.isArrow(p.group)) {
                low = Math.min(low, p.y - p.sy / 2);
                high = Math.max(high, p.y + p.sy / 2);
            }
        }
        return high > low ? high - low : 1.5;
    }

    /** Big weapons get bigger effects: about the weapon's length over a normal sword's (1-2.5x). */
    private static double sizeFor(ItemStack stack) {
        BuildPlan model = GearItems.modelOf(stack);
        if (model == null || model.parts.isEmpty()) {
            return 1;
        }
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (BuildPlan.Part p : model.parts) {
            if (!BuildPlan.isArrow(p.group)) {
                low = Math.min(low, p.y - p.sy / 2);
                high = Math.max(high, p.y + p.sy / 2);
            }
        }
        return high > low ? Math.max(1, Math.min(2.5, (high - low) / 1.5)) : 1;
    }
}
