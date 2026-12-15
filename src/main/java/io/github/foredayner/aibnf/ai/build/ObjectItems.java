package io.github.foredayner.aibnf.ai.build;

import io.github.foredayner.aibnf.content.AibContent;
import io.github.foredayner.aibnf.content.SolidHitboxEntity;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.AABB;

/**
 * Objects as items: handing one out, setting it down on a block, and mining it back.
 *
 * <p>The object itself is saved with the world (ai_builder/blueprints/<id>.json, like
 * blueprints); the item holds its id and a 16 x 16 picture for the icon. A placed object's
 * hitboxes carry "aibid_<id>" so mining it gives the same item back.
 */
public final class ObjectItems {

    public static final String KEY = "aib_object";
    /** On a furniture preset item: which library prop (PropLibrary id). */
    public static final String PROP_KEY = "aib_prop";
    public static final String ICON = "aib_icon";
    public static final String ID_TAG = "aibid_";
    private static final Pattern ID = Pattern.compile("^[0-9a-z_]{1,40}$");
    /** How far (from the eyes) a player may mine an object. */
    private static final double REACH = 7;

    private ObjectItems() {
    }

    public static ItemStack stackFor(BuildRecord record) {
        ItemStack stack = new ItemStack(AibContent.OBJECT_ITEM);
        CompoundTag nbt = new CompoundTag();
        nbt.putString(KEY, record.id);
        if (record.icon != null && record.icon.length == 16 * 16) {
            nbt.putIntArray(ICON, record.icon);
        }
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(nbt));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(RebuildService.title(record))
            .setStyle(Style.EMPTY.withItalic(false).withColor(ChatFormatting.WHITE)));
        double[] b = record.plan.partBounds();
        Style lore = Style.EMPTY.withItalic(false).withColor(ChatFormatting.GRAY);
        stack.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal(String.format(Locale.ROOT, "AI 소품 · 크기 %.1f × %.1f × %.1f", b[3] - b[0], b[4] - b[1], b[5] - b[2])).setStyle(lore),
            Component.literal("블록 윗면을 우클릭하면 그 위에 놓여요").setStyle(lore),
            Component.literal("돌처럼 캐면 다시 아이템이 돼요").setStyle(lore))));
        return stack;
    }

    /** A furniture preset from the prop library as an item (소품 프리셋). */
    public static ItemStack propStack(PropLibrary.Def def) {
        ItemStack stack = new ItemStack(AibContent.OBJECT_ITEM);
        CompoundTag nbt = new CompoundTag();
        nbt.putString(PROP_KEY, def.id());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(nbt));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(def.name()).setStyle(Style.EMPTY.withItalic(false).withColor(ChatFormatting.WHITE)));
        Style lore = Style.EMPTY.withItalic(false).withColor(ChatFormatting.GRAY);
        stack.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("소품 프리셋 · " + def.w() + "칸").setStyle(lore))));
        return stack;
    }

    /** How a preset is set down (for its item's text and the preset list). */
    public static String howToPlace(PropLibrary.Def def) {
        return switch (def.mount()) {
            case "window" -> "창문(2×2)이나 벽을 우클릭하면 그 창을 덮어요";
            case "wall" -> "벽 옆면을 우클릭하면 벽에 걸려요";
            case "ceiling" -> "천장 아랫면을 우클릭하면 매달려요";
            case "top" -> "탁자 윗면을 우클릭하면 그 위에 놓여요";
            default -> "블록 윗면을 우클릭하면 그 위에 놓여요";
        };
    }

    /** The library prop on a preset item, or null. */
    public static PropLibrary.Def propOf(ItemStack stack) {
        if (stack == null || AibContent.OBJECT_ITEM == null || !stack.is(AibContent.OBJECT_ITEM)) {
            return null;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? null : PropLibrary.get(data.copyTag().getString(PROP_KEY));
    }

    /**
     * Right-click with a preset: where it goes depends on how it is mounted (on the top of a block,
     * on a wall's side, under a ceiling, over a window). Its front looks at the player, or out of the
     * wall. False (with a hint) when that face does not suit it.
     */
    public static boolean useProp(ServerPlayer player, ItemStack stack, BlockPos clicked, net.minecraft.core.Direction side,
                                  net.minecraft.world.phys.Vec3 hit) {
        PropLibrary.Def def = propOf(stack);
        if (def == null) {
            return false;
        }
        if (!io.github.foredayner.aibnf.ai.api.MinecraftAI.canExecuteBuildCommands(player)) {
            player.displayClientMessage(Component.literal("치트(OP 권한 2)가 켜져 있어야 놓을 수 있어요").withStyle(ChatFormatting.RED), true);
            return false;
        }
        ServerLevel world = player.serverLevel();
        boolean onWall = side.getAxis().isHorizontal();
        String mount = def.mount();
        boolean wallMount = "wall".equals(mount) || "window".equals(mount);
        if (wallMount != onWall || "ceiling".equals(mount) != (side == net.minecraft.core.Direction.DOWN)
            || (!wallMount && !"ceiling".equals(mount) && side != net.minecraft.core.Direction.UP)) {
            player.displayClientMessage(Component.literal(howToPlace(def)).withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        String facing;
        BlockPos at;
        double y = 0;
        if (wallMount) {
            // In the block in front of the clicked wall, its front looking out of the wall.
            facing = side.getSerializedName();
            boolean alongX = side.getAxis() == net.minecraft.core.Direction.Axis.Z;
            BlockPos start = clicked;
            if ("window".equals(mount)) {
                // Over the window: from its lowest pane, starting at the left of the 2 panes around the click.
                BlockPos prev = alongX ? clicked.west() : clicked.north();
                if (glass(world, clicked) && glass(world, prev)) {
                    start = prev;
                }
                for (int i = 0; i < 4 && glass(world, start) && glass(world, start.below()); i++) {
                    start = start.below();
                }
            } else {
                // On the wall at its own height above the floor in front of the wall.
                start = clicked;
                for (int i = 0; i < 6 && !world.getBlockState(start.relative(side).below()).isRedstoneConductor(world, start.relative(side).below()); i++) {
                    start = start.below();
                }
            }
            at = start.relative(side);
        } else if ("ceiling".equals(mount)) {
            facing = facingToward(player);
            at = clicked.below();
        } else {
            facing = facingToward(player);
            at = clicked.above();
            y = Math.min(0, hit.y - at.getY()); // a slab or carpet: stand on its top
            // Wide props are centred on the clicked block.
            int back = (def.w() - 1) / 2;
            at = "north".equals(facing) || "south".equals(facing) ? at.west(back) : at.north(back);
        }
        BuildPlan plan = new BuildPlan();
        plan.props.add(new BuildPlan.Prop(def.id(), 0, y, 0, facing));
        io.github.foredayner.aibnf.ai.api.MinecraftAI.executePlanAsServer(world, plan, at, 0, null, def.name(), List.of());
        world.playSound(null, at, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1.0F, 0.9F);
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        return true;
    }

    private static boolean glass(ServerLevel world, BlockPos pos) {
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(world.getBlockState(pos).getBlock()).getPath();
        return id.contains("glass");
    }

    /** The way a prop's front looks so that it faces the player. */
    private static String facingToward(ServerPlayer player) {
        return player.getDirection().getOpposite().getSerializedName();
    }

    /** The library prop a placed hitbox belongs to, or null. */
    public static PropLibrary.Def propId(Entity entity) {
        for (String t : entity.getTags()) {
            if (t.startsWith(io.github.foredayner.aibnf.ai.api.MinecraftAI.PROP_TAG)) {
                return PropLibrary.get(t.substring(io.github.foredayner.aibnf.ai.api.MinecraftAI.PROP_TAG.length()));
            }
        }
        return null;
    }

    /** A lamp's hidden light blocks go with it. */
    public static void clearLights(ServerLevel world, List<Entity> removed) {
        for (Entity e : removed) {
            if (!(e instanceof SolidHitboxEntity)) {
                continue;
            }
            PropLibrary.Def def = propId(e);
            if (def == null || def.light() <= 0) {
                continue;
            }
            AABB box = e.getBoundingBox().inflate(1.5);
            for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
                if (world.getBlockState(p).is(net.minecraft.world.level.block.Blocks.LIGHT)) {
                    world.setBlockAndUpdate(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    /** The saved object id on an object item, or null. */
    public static String idOf(ItemStack stack) {
        if (stack == null || AibContent.OBJECT_ITEM == null || !stack.is(AibContent.OBJECT_ITEM)) {
            return null;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        String id = data.copyTag().getString(KEY);
        return ID.matcher(id).matches() ? id : null;
    }

    /** Right-click on the top of {@code clicked}: set the object down there. True if placed. */
    public static boolean use(ServerPlayer player, ItemStack stack, BlockPos clicked) {
        String id = idOf(stack);
        if (id == null) {
            return false;
        }
        BuildRecord record = BlueprintStore.load(player.getServer(), id);
        if (record == null || !record.plan.isObject() || RebuildService.validate(record.plan) != null) {
            player.displayClientMessage(Component.literal("이 소품의 내용을 이 월드에서 찾을 수 없어요").withStyle(ChatFormatting.RED), true);
            return false;
        }
        RebuildService.placeObjectOn(player, record, clicked);
        player.serverLevel().playSound(null, clicked.above(), SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1.0F, 0.9F);
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        return true;
    }

    /** The saved object a placed hitbox belongs to, or null (objects placed before items existed). */
    public static String savedId(Entity entity) {
        for (String t : entity.getTags()) {
            if (t.startsWith(ID_TAG)) {
                String id = t.substring(ID_TAG.length());
                return ID.matcher(id).matches() ? id : null;
            }
        }
        return null;
    }

    /**
     * The player finished mining an object (the client times it like stone). Removes every part
     * and hitbox and drops the object item, except in creative mode (like blocks).
     */
    public static void breakObject(ServerPlayer player, int entityId) {
        breakObject(player, entityId, !player.isCreative());
    }

    /** drop: whether the item comes out (not in creative). */
    public static void breakObject(ServerPlayer player, int entityId, boolean drop) {
        ServerLevel world = player.serverLevel();
        Entity target = world.getEntity(entityId);
        if (!(target instanceof SolidHitboxEntity) || target.isRemoved() || player.isSpectator()) {
            return;
        }
        if (target.getBoundingBox().distanceToSqr(player.getEyePosition()) > REACH * REACH) {
            return;
        }
        String tag = ObjectService.objectTag(target);
        if (ObjectBuilds.building(tag)) {
            player.displayClientMessage(Component.literal("아직 만드는 중이에요. 다 나타난 뒤에 캐 주세요.").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        String id = savedId(target);
        PropLibrary.Def prop = propId(target);
        if (tag == null || (id == null && prop == null)) {
            player.displayClientMessage(Component.literal("이 소품은 캐서 가져갈 수 없어요 (Delete 키로 지울 수 있어요)").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        List<Entity> all = world.getEntitiesOfClass(Entity.class, target.getBoundingBox().inflate(48),
            e -> e.getTags().contains(tag));
        double x = 0, y = Double.MAX_VALUE, z = 0;
        int n = 0;
        for (Entity e : all) {
            if (e instanceof SolidHitboxEntity) {
                x += e.getX();
                z += e.getZ();
                y = Math.min(y, e.getY());
                n++;
            }
            e.discard();
        }
        if (n == 0) {
            x = target.getX();
            y = target.getY();
            z = target.getZ();
        } else {
            x /= n;
            z /= n;
        }
        clearLights(world, all);
        world.playSound(null, BlockPos.containing(x, y, z), SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1.0F, 0.8F);
        if (!drop) {
            return;
        }
        BuildRecord record = id == null ? null : BlueprintStore.load(world.getServer(), id);
        ItemStack back = record != null ? stackFor(record) : prop != null ? propStack(prop) : null;
        if (back != null) {
            ItemEntity item = new ItemEntity(world, x, y + 0.25, z, back);
            item.setDefaultPickUpDelay();
            world.addFreshEntity(item);
        }
    }
}
