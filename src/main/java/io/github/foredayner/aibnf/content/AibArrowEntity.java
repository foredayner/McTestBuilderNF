package io.github.foredayner.aibnf.content;

import io.github.foredayner.aibnf.ai.build.GearEffects;
import io.github.foredayner.aibnf.ai.build.Spark;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * An arrow shot from an AI bow. It carries the bow (synced to clients, which draw the bow's
 * arrow shape and trail) and plays the bow's attack effects where it lands.
 * Otherwise a normal arrow: damage, pickup and enchantments are vanilla.
 */
public class AibArrowEntity extends AbstractArrow {

    private static final EntityDataAccessor<ItemStack> BOW = SynchedEntityData.defineId(AibArrowEntity.class, EntityDataSerializers.ITEM_STACK);
    /** Which of the bow's arrow shapes, or which letter of its text, this one is. */
    private static final EntityDataAccessor<Integer> VARIANT = SynchedEntityData.defineId(AibArrowEntity.class, EntityDataSerializers.INT);
    /** An extra projectile's way of flying (Motion as JSON); empty for the main shot. */
    private static final EntityDataAccessor<String> EXTRA = SynchedEntityData.defineId(AibArrowEntity.class, EntityDataSerializers.STRING);
    private static final com.google.gson.Gson GSON = new com.google.gson.Gson();
    /** Shots taken in turn ("cycle"): the last one per shooter. */
    private static final java.util.Map<java.util.UUID, Integer> TURNS = new java.util.HashMap<>();
    private boolean landed;
    /** The bow's shot settings, read once per bow stack. */
    private ItemStack shotOf;
    private Spark.Shot shot;
    /** Client only: how far a tumbling shot has turned (kept when it sticks). */
    public float spin;

    public AibArrowEntity(EntityType<? extends AibArrowEntity> type, Level world) {
        super(type, world);
    }

    public AibArrowEntity(Level world, LivingEntity owner, ItemStack stack, ItemStack bow) {
        super(AibContent.ARROW, owner, world, stack, bow);
        this.entityData.set(BOW, bow.copyWithCount(1));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BOW, ItemStack.EMPTY);
        builder.define(VARIANT, 0);
        builder.define(EXTRA, "");
    }

    /** True once it has hit a block or an entity (its landing effect has played). */
    public boolean hasLanded() {
        return landed;
    }

    /** The bow this arrow was shot from (empty if unknown). */
    public ItemStack bow() {
        return this.entityData.get(BOW);
    }

    /** Which arrow shape or letter it is (0 = the first). */
    public int variant() {
        return this.entityData.get(VARIANT);
    }

    /** How many shapes or letters the bow shoots from. */
    public static int choices(ItemStack bow) {
        Spark.Shot s = bow.isEmpty() ? null : GearEffects.of(bow).shot;
        if (s != null && s.letters().length > 0) {
            return s.letters().length;
        }
        io.github.foredayner.aibnf.ai.build.BuildPlan model = io.github.foredayner.aibnf.ai.build.GearItems.modelOf(bow);
        return model == null ? 1 : Math.max(1, model.arrowShapes());
    }

    /** Pick this shot's shape or letter: at random, or the next one in turn for this shooter. */
    public void pickVariant(LivingEntity shooter) {
        int n = choices(bow());
        if (n <= 1) {
            return;
        }
        Spark.Shot s = shot();
        int v;
        if (s != null && "cycle".equals(s.order) && shooter != null) {
            synchronized (TURNS) {
                v = (TURNS.getOrDefault(shooter.getUUID(), -1) + 1) % n;
                TURNS.put(shooter.getUUID(), v);
            }
        } else {
            v = this.random.nextInt(n);
        }
        this.entityData.set(VARIANT, v);
    }

    /**
     * How an extra projectile flies (both the server and every game steer it the same way, so it
     * needs no extra messages): spiral round the line of the main shot, arc or home into a point
     * or an entity; other paths fly like an arrow.
     */
    public static final class Motion {
        public String path = "";
        /** spiral: the main shot's velocity (the line it turns round); whether it falls. */
        public double bx, by, bz;
        public boolean gravity = true;
        public double radius;
        /** spiral: radians per tick, and where it starts round the line. */
        public double rate;
        public double phase;
        /** arc / homing: where it goes, or what it follows (-1 = none). */
        public double tx, ty, tz;
        public int target = -1;
        /** Drawn size (0 = as the main shot). */
        public double size;
    }

    private String motionJson;
    private Motion motion;
    /** Spiral: the line's velocity now; ticks steered. */
    private Vec3 base;
    private int steered;
    private boolean arrived;
    /** Server: the one a melee weapon hit directly (its extras pass through it). */
    private java.util.UUID passThrough;

    /** Make this an extra projectile of a shot (or a swing). */
    public void makeExtra(Motion m, Entity skip, int variant) {
        this.entityData.set(EXTRA, GSON.toJson(m));
        this.entityData.set(VARIANT, Math.max(0, variant));
        this.passThrough = skip == null ? null : skip.getUUID();
        this.pickup = Pickup.CREATIVE_ONLY;
        refreshDimensions();
    }

    /** An extra projectile: it hurts half as much and plays no landing effects of its own. */
    public boolean isExtra() {
        return motion() != null;
    }

    public Motion motion() {
        if (this.entityData == null) {
            return null;
        }
        String json = this.entityData.get(EXTRA);
        if (!json.equals(motionJson)) {
            motionJson = json;
            try {
                motion = json.isEmpty() ? null : GSON.fromJson(json, Motion.class);
            } catch (RuntimeException exception) {
                motion = null;
            }
        }
        return motion;
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        return super.canHitEntity(entity) && (passThrough == null || !passThrough.equals(entity.getUUID()));
    }

    /** How it flies (from the bow; null = like a normal arrow). An extra may be drawn at its own size. */
    public Spark.Shot shot() {
        if (this.entityData == null) {
            return null; // still being made
        }
        ItemStack b = bow();
        Motion m = motion();
        if (b != shotOf) {
            shotOf = b;
            Spark.Effects fx = b.isEmpty() ? null : GearEffects.of(b);
            shot = fx == null ? null : fx.shot;
            axes = fx == null ? 0 : fx.axes;
            sizedShot = null;
        }
        if (shot != null && m != null && m.size > 0) {
            if (sizedShot == null) {
                sizedShot = Spark.Effects.fromJson("{\"shot\":" + GSON.toJson(shot) + "}").shot;
                sizedShot.size = m.size;
                sizedShot.clamped();
            }
            return sizedShot;
        }
        return shot;
    }

    private Spark.Shot sizedShot;
    private int axes;

    /** How its shape is turned (Spark.Effects.axes): 0 for designs made before flat shapes flew flat. */
    public int axes() {
        shot();
        return axes;
    }

    /** Steer an extra along its path (before it moves this tick). */
    private void steer(Motion m) {
        switch (m.path) {
            case "spiral" -> {
                if (base == null) {
                    base = new Vec3(m.bx, m.by, m.bz);
                }
                Vec3 d = base.lengthSqr() < 1e-8 ? new Vec3(0, 0, 1) : base.normalize();
                Vec3 u = d.cross(new Vec3(0, 1, 0));
                u = u.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : u.normalize();
                Vec3 v = d.cross(u).normalize();
                double a0 = m.phase + steered * m.rate, a1 = a0 + m.rate;
                Vec3 off0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0))).scale(m.radius);
                Vec3 off1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1))).scale(m.radius);
                setDeltaMovement(base.add(off1.subtract(off0)));
                base = base.scale(0.99).add(0, m.gravity ? -0.05 : 0, 0);
            }
            case "arc", "homing" -> {
                Vec3 goal = new Vec3(m.tx, m.ty, m.tz);
                if (m.target >= 0) {
                    Entity t = level().getEntity(m.target);
                    if (t != null && t.isAlive()) {
                        goal = t.position().add(0, t.getBbHeight() / 2, 0);
                    }
                }
                Vec3 to = goal.subtract(position());
                double speed = Math.max(0.6, getDeltaMovement().length());
                double dist = to.length();
                if (arrived || dist < 1e-3) {
                    return;
                }
                if ("arc".equals(m.path) && dist < Math.max(1.5, speed)) {
                    arrived = true; // at the spot: fly on straight (past it if the target moved)
                }
                // Curving in: gently from afar, firmly when close, so it reaches the spot.
                double k = "homing".equals(m.path) ? Math.max(0.25, speed * 1.2 / dist)
                    : Math.max(0.08 + steered * 0.04, speed * 1.2 / dist);
                k = Math.min(1, k);
                setDeltaMovement(getDeltaMovement().scale(1 - k).add(to.scale(speed * k / dist)));
            }
            default -> {
            }
        }
        steered++;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (BOW.equals(data)) {
            refreshDimensions();
        }
    }

    /** A bigger shot has a bigger box (about half its drawn size). */
    @Override
    public EntityDimensions getDimensions(Pose pose) {
        Spark.Shot s = shot();
        if (s == null || s.size <= 0) {
            return super.getDimensions(pose);
        }
        float h = (float) s.hitbox();
        return EntityDimensions.fixed(h, h);
    }

    @Override
    protected double getDefaultGravity() {
        Motion m = motion();
        if (m != null && (m.path.equals("spiral") || m.path.equals("arc") || m.path.equals("homing"))) {
            return 0; // steered: its path has its own fall
        }
        Spark.Shot s = shot();
        return s != null && !s.gravity ? 0 : super.getDefaultGravity();
    }

    @Override
    public void tick() {
        Motion m = motion();
        if (m != null && isFlying()) {
            steer(m);
        }
        super.tick();
        Spark.Shot s = shot();
        // Without gravity it would fly on for ever (and extras never stay long).
        if (!level().isClientSide && isFlying() && this.tickCount > 200 && (s != null && !s.gravity || m != null)) {
            discard();
        }
        if (!level().isClientSide && m != null && !isFlying() && this.tickCount > 100) {
            discard(); // extras stuck somewhere do not stay
        }
    }

    /** A bigger shot hits what its box touches, not only what its middle passes through. */
    @Override
    protected EntityHitResult findHitEntity(Vec3 from, Vec3 to) {
        Spark.Shot s = shot();
        if (s == null || s.size <= 0) {
            return super.findHitEntity(from, to);
        }
        double margin = Math.max(0.3, s.hitbox() / 2);
        EntityHitResult best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity e : level().getEntities(this, getBoundingBox().expandTowards(getDeltaMovement()).inflate(1 + margin), this::canHitEntity)) {
            Optional<Vec3> at = e.getBoundingBox().inflate(margin).clip(from, to);
            if (at.isPresent() && from.distanceToSqr(at.get()) < bestDistance) {
                bestDistance = from.distanceToSqr(at.get());
                best = new EntityHitResult(e, at.get());
            }
        }
        return best;
    }

    /** A beam shot reached an entity: it is hit like by this arrow (vanilla damage, enchantments, knockback). */
    public void beamHit(EntityHitResult hit) {
        onHitEntity(hit);
    }

    /** A beam shot reached a block: only the landing effects. */
    public void beamHitBlock(BlockHitResult hit) {
        land(hit.getLocation());
    }

    @Override
    protected ItemStack getDefaultPickupItem() {
        return new ItemStack(Items.ARROW);
    }

    /** In flight (not stuck in a block): the client draws the bow's trail behind it. */
    public boolean isFlying() {
        return !this.inGround && !landed;
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        Vec3 at = hit.getEntity().position(); // effects are placed from the feet of what was hit
        hitDirect = hit.getEntity();
        if (isExtra() && !level().isClientSide) {
            // Extras land together with the main shot: each one counts (no short invulnerability after a hit).
            hit.getEntity().invulnerableTime = 0;
        }
        super.onHitEntity(hit);
        land(at);
    }

    /** What the arrow hit directly (its landing effects do not hurt it again). */
    private Entity hitDirect;

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        land(hit.getLocation());
    }

    private void land(Vec3 at) {
        if (landed || !(level() instanceof ServerLevel world)) {
            return;
        }
        landed = true;
        Spark.Shot s = shot();
        if (isExtra()) {
            // Extras never stay: they cannot be picked up, and a stuck one would only hang there.
            if (s != null && s.vanishes() && !s.beam()) {
                GearEffects.vanish(world, this, position(), s);
            }
            discard();
            return;
        }
        GearEffects.arrowImpact(world, this, at, hitDirect);
        // Extras that burst out where it lands.
        io.github.foredayner.aibnf.ai.build.ShotExtras.split(world, this, at.add(0, 0.3, 0));
        if (s != null && s.vanishes() && !s.beam()) {
            GearEffects.vanish(world, this, position(), s);
            discard();
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag nbt) {
        super.addAdditionalSaveData(nbt);
        if (!bow().isEmpty()) {
            nbt.put("aib_bow", bow().save(level().registryAccess()));
        }
        nbt.putBoolean("aib_landed", landed);
        nbt.putInt("aib_variant", variant());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        if (nbt.contains("aib_bow")) {
            ItemStack.parse(level().registryAccess(), nbt.get("aib_bow")).ifPresent(s -> this.entityData.set(BOW, s));
        }
        landed = nbt.getBoolean("aib_landed");
        this.entityData.set(VARIANT, nbt.getInt("aib_variant"));
    }
}
