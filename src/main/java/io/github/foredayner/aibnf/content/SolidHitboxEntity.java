package io.github.foredayner.aibnf.content;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.level.Level;

/**
 * An invisible box around (part of) an AI object, like the vanilla interaction entity but
 * solid: players and mobs bump into it and can stand on it (as on a boat or a shulker). Its
 * size is the interaction's width (square footprint) and height.
 *
 * <p>Collision is worked out on each player's own computer, so it feels solid to players who
 * have this mod installed. A box summoned with {@code aib_pass:1b} (a curtain) can be walked
 * through but is still hit and mined like the others; that flag is synced to the players.
 */
public class SolidHitboxEntity extends Interaction {

    private static final EntityDataAccessor<Boolean> PASS = SynchedEntityData.defineId(SolidHitboxEntity.class, EntityDataSerializers.BOOLEAN);
    public static final String PASS_KEY = "aib_pass";

    public SolidHitboxEntity(EntityType<?> type, Level world) {
        super(type, world);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PASS, false);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        this.entityData.set(PASS, nbt.getBoolean(PASS_KEY));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag nbt) {
        super.addAdditionalSaveData(nbt);
        if (passable()) {
            nbt.putBoolean(PASS_KEY, true);
        }
    }

    /** Whether players walk through it. */
    public boolean passable() {
        return this.entityData.get(PASS);
    }

    @Override
    public boolean canBeCollidedWith() {
        return !passable();
    }
}
