package io.github.foredayner.aibnf.content;

import io.github.foredayner.aibnf.ai.build.GearEffects;
import io.github.foredayner.aibnf.ai.build.Spark;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * An AI-modelled bow: works like a vanilla bow (drawing, power, enchantments). Plain arrows it
 * shoots take the arrow shape and the trail / landing effects ordered with the bow. A bow whose
 * shot is a beam shoots no arrow: a ray reaches at once (up to 64 blocks), stops at the first mob
 * or block and hits like an arrow with the same draw.
 */
public class GearBowItem extends BowItem implements GearItem {

    public GearBowItem(Properties settings) {
        super(settings);
    }

    @Override
    public GearKind kind() {
        return GearKind.BOW;
    }

    @Override
    public Projectile createProjectile(Level world, LivingEntity shooter, ItemStack weaponStack, ItemStack projectileStack,
                                              boolean critical) {
        if (!projectileStack.is(Items.ARROW)) {
            return super.createProjectile(world, shooter, weaponStack, projectileStack, critical); // tipped, spectral
        }
        AibArrowEntity arrow = new AibArrowEntity(world, shooter, projectileStack.copyWithCount(1), weaponStack);
        arrow.pickVariant(shooter);
        if (critical) {
            arrow.setCritArrow(true);
        }
        if (world instanceof ServerLevel server) {
            io.github.foredayner.aibnf.ai.build.ShotExtras.afterShot(server, shooter, arrow);
        }
        return arrow;
    }

    @Override
    public void releaseUsing(ItemStack stack, Level world, LivingEntity user, int remainingUseTicks) {
        Spark.Shot shot = GearEffects.of(stack).shot;
        if (shot == null || !shot.beam() || !(user instanceof Player player)) {
            super.releaseUsing(stack, world, user, remainingUseTicks);
            return;
        }
        ItemStack ammo = player.getProjectile(stack);
        if (ammo.isEmpty()) {
            return;
        }
        float pull = getPowerForTime(this.getUseDuration(stack, user) - remainingUseTicks);
        if (pull < 0.1F) {
            return;
        }
        List<ItemStack> loaded = draw(stack, ammo, player);
        if (world instanceof ServerLevel server && !loaded.isEmpty()) {
            fireBeam(server, player, stack, loaded.get(0), pull, shot);
            stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(player.getUsedItemHand()));
        }
        world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0F,
            1.0F / (world.getRandom().nextFloat() * 0.4F + 1.2F) + pull * 0.5F);
        player.awardStat(Stats.ITEM_USED.get(this));
    }

    /** Where a beam from the eyes along the look stops: the first block, or the first entity before it. */
    public static HitResult beamTarget(Level world, LivingEntity shooter) {
        Vec3 eye = shooter.getEyePosition();
        Vec3 look = shooter.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(Spark.Shot.RANGE));
        BlockHitResult block = world.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, shooter));
        Vec3 stop = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
        Entity vehicle = shooter.getVehicle();
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(shooter, eye, stop, shooter.getBoundingBox().expandTowards(stop.subtract(eye)).inflate(1.0),
            e -> !e.isSpectator() && e.isPickable() && e != vehicle, eye.distanceToSqr(stop));
        return entity != null ? entity : block;
    }

    public static void fireBeam(ServerLevel world, Player player, ItemStack bow, ItemStack ammo, float pull, Spark.Shot shot) {
        Vec3 look = player.getViewVector(1.0F);
        HitResult hit = beamTarget(world, player);
        Vec3 at = hit.getLocation();
        // An arrow that never flies: it carries the damage, the enchantments and the landing effects.
        AibArrowEntity arrow = new AibArrowEntity(world, player, ammo.copyWithCount(1), bow);
        arrow.setDeltaMovement(look.scale(pull * 3.0F));
        arrow.setCritArrow(pull >= 1.0F);
        arrow.setPos(at.subtract(look.scale(0.2)));
        Vec3 muzzle = player.getEyePosition().add(0, -0.18, 0).add(look.scale(0.6));
        GearEffects.beam(world, player, muzzle, at, shot);
        io.github.foredayner.aibnf.ai.build.ShotExtras.afterBeam(world, player, bow, muzzle, look, pull, shot, hit);
        if (hit instanceof EntityHitResult entityHit) {
            arrow.beamHit(entityHit);
        } else if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult blockHit) {
            arrow.beamHitBlock(blockHit);
        }
        arrow.discard();
    }
}
