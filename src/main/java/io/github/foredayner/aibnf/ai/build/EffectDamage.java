package io.github.foredayner.aibnf.ai.build;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Effects that hurt (Spark.damage): when a layer starts (after its delay, and the swing), the
 * server looks for what its area (EffectArea) reaches and hurts it by that part of the weapon's
 * damage. Never the wielder, the one hit directly (it has its normal hit), the wielder's pets or
 * armour stands; players only when the server allows fighting them. One swing (or one landing)
 * hurts a target by at most half the weapon's damage, whatever the layers add up to.
 * Also runs small jobs a few ticks later (extra projectiles that go after the shot).
 */
public final class EffectDamage {

    private static final List<Hit> HITS = new ArrayList<>();
    private static final List<Object[]> LATER = new ArrayList<>();

    private EffectDamage() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer()));
    }

    /** Run something after some ticks on the server thread. */
    public static synchronized void later(int ticks, Runnable job) {
        LATER.add(new Object[] { new int[] { Math.max(0, ticks) }, job });
    }

    /** One swing or landing: who hurts, who was hit directly, the weapon's damage and what each target has taken. */
    public static final class Swing {
        final ServerLevel world;
        final LivingEntity attacker;
        final Entity direct;
        final double base;
        final Map<UUID, Double> used = new HashMap<>();

        Swing(ServerLevel world, LivingEntity attacker, Entity direct, double base) {
            this.world = world;
            this.attacker = attacker;
            this.direct = direct;
            this.base = base;
        }
    }

    private static final class Hit {
        final Swing swing;
        final EffectArea area;
        final double part;
        int wait;
        int age;
        final Set<UUID> done = new HashSet<>();

        Hit(Swing swing, EffectArea area, double part, int wait) {
            this.swing = swing;
            this.area = area;
            this.part = part;
            this.wait = wait;
        }
    }

    /** The damage of a melee weapon in this wielder's hand (its attack damage). */
    public static double weaponDamage(LivingEntity wielder) {
        return wielder.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? wielder.getAttributeValue(Attributes.ATTACK_DAMAGE)
            : 2;
    }

    public static Swing swing(ServerLevel world, LivingEntity attacker, Entity direct, double base) {
        return new Swing(world, attacker, direct, base);
    }

    /** A hurting layer of this swing: starting at origin along dir, after some ticks. */
    public static synchronized void add(Swing swing, Spark s, Vec3 origin, Vec3 dir, Vec3 wielderEyes, double scale, int afterTicks) {
        if (s.damage <= 0 || swing.attacker == null) {
            return;
        }
        EffectArea area = EffectArea.of(s, vec(origin), vec(dir), wielderEyes == null ? null : vec(wielderEyes), scale);
        if (area.kind == EffectArea.Kind.NONE) {
            return;
        }
        HITS.add(new Hit(swing, area, s.damage, afterTicks));
    }

    private static double[] vec(Vec3 v) {
        return new double[] { v.x, v.y, v.z };
    }

    private static synchronized void tick(MinecraftServer server) {
        if (!LATER.isEmpty()) {
            List<Runnable> due = new ArrayList<>();
            LATER.removeIf(job -> {
                int[] left = (int[]) job[0];
                if (left[0]-- <= 0) {
                    due.add((Runnable) job[1]);
                    return true;
                }
                return false;
            });
            for (Runnable r : due) {
                try {
                    r.run();
                } catch (RuntimeException exception) {
                    System.out.println("[AI] A later effect failed: " + exception.getMessage());
                }
            }
        }
        HITS.removeIf(hit -> {
            if (hit.wait > 0) {
                hit.wait--;
                return false;
            }
            if (hit.swing.attacker.isRemoved() || hit.swing.attacker.level() != hit.swing.world) {
                return true;
            }
            reach(hit);
            hit.age++;
            return hit.age >= hit.area.ticks;
        });
    }

    private static void reach(Hit hit) {
        double seconds = hit.age / 20.0;
        double[] b = hit.area.bound(seconds);
        AABB box = new AABB(b[0] - b[3], b[1] - b[3], b[2] - b[3], b[0] + b[3], b[1] + b[3], b[2] + b[3]);
        Swing swing = hit.swing;
        for (LivingEntity target : swing.world.getEntitiesOfClass(LivingEntity.class, box, e -> mayHurt(swing, e))) {
            if (hit.done.contains(target.getUUID())) {
                continue;
            }
            double[] p = { target.getX(), target.getY() + target.getBbHeight() / 2, target.getZ() };
            if (!hit.area.hits(p, target.getBbWidth() / 2, target.getBbHeight() / 2, seconds)) {
                continue;
            }
            hit.done.add(target.getUUID());
            double taken = swing.used.getOrDefault(target.getUUID(), 0.0);
            double part = Math.min(hit.part, Spark.MAX_DAMAGE - taken);
            if (part <= 0.001) {
                continue;
            }
            swing.used.put(target.getUUID(), taken + part);
            target.hurt(sourceOf(swing), (float) (part * swing.base));
        }
    }

    private static DamageSource sourceOf(Swing swing) {
        return swing.attacker instanceof Player player ? swing.world.damageSources().playerAttack(player)
            : swing.world.damageSources().mobAttack(swing.attacker);
    }

    /** Who an effect may hurt. */
    static boolean mayHurt(Swing swing, LivingEntity e) {
        if (!e.isAlive() || e.isSpectator() || e == swing.attacker || e == swing.direct || e instanceof ArmorStand) {
            return false;
        }
        if (e instanceof OwnableEntity pet && pet.getOwner() == swing.attacker) {
            return false;
        }
        if (e instanceof Player target) {
            return swing.attacker instanceof Player attacker && attacker.canHarmPlayer(target);
        }
        return true;
    }

    /** Tests: nothing waiting. */
    public static synchronized void clear() {
        HITS.clear();
        LATER.clear();
    }

    /** Tests: hurting layers still to check. */
    public static synchronized int pending() {
        return HITS.size();
    }
}
