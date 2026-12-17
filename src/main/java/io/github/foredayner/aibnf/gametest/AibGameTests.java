package io.github.foredayner.aibnf.gametest;

import io.github.foredayner.aibnf.ai.build.BuildPlan;
import io.github.foredayner.aibnf.ai.build.BuildRecord;
import io.github.foredayner.aibnf.ai.build.UndoService;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Real-server checks of the build pipeline: review + dry run place nothing, placing matches the
 * script, a saved build turns with the player, undo restores the area, and objects are display
 * entities that undo removes.
 */
@GameTestHolder(io.github.foredayner.aibnf.AiBuildAssistantMod.MOD_ID)
@PrefixGameTestTemplate(false)
public class AibGameTests {

    private static final String EMPTY_STRUCTURE = "empty";

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new GameTestAssertException(message);
        }
    }

    private static ServerPlayer opPlayer(GameTestHelper context, BlockPos at, float yaw) {
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        // The GameTest server gives new operators level 0; set level 4 directly.
        player.getServer().getPlayerList().getOps().add(
            new net.minecraft.server.players.ServerOpListEntry(player.getGameProfile(), 4, false));
        player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
        return player;
    }

    private static final String SMALL =
        "ai.placeBox(0, 0, -4, 3, 2, 3, 'stone_bricks')\n"
            + "ai.placeBlock(1, 2, -3, 'oak_stairs[facing=north]')\n";

    /** Every library prop runs, is made of pieces only, and fits the blocks it says it takes. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void randomDamageRollsEveryHit(GameTestHelper context) {
        var world = context.getLevel();
        var attacker = context.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, 1, 2, 1);
        var target = context.spawn(net.minecraft.world.entity.EntityType.IRON_GOLEM, 3, 2, 3);
        attacker.setNoAi(true);
        target.setNoAi(true);
        net.minecraft.world.item.ItemStack sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK);
        net.minecraft.nbt.CompoundTag nbt = new net.minecraft.nbt.CompoundTag();
        nbt.putString(io.github.foredayner.aibnf.ai.build.GearEffects.KEY, "{\"randomDamage\":true,\"damageNumbers\":true}");
        sword.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(nbt));
        attacker.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, sword);
        check(io.github.foredayner.aibnf.ai.build.GearEffects.of(sword).randomDamage, "the stick has random damage");
        java.util.Set<Integer> seen = new java.util.TreeSet<>();
        for (int i = 0; i < 60; i++) {
            target.setHealth(target.getMaxHealth());
            target.invulnerableTime = 0;
            float before = target.getHealth();
            target.hurt(world.damageSources().mobAttack(attacker), 9f);
            float taken = before - target.getHealth();
            int roll = Math.round(taken);
            check(Math.abs(taken - roll) < 0.01 && roll >= 0 && roll <= 9, "a hit of 9 does a whole 0-9: " + taken);
            seen.add(roll);
        }
        check(seen.size() >= 5, "the rolls vary: " + seen);
        // A hit with an ordinary stick is not rolled.
        attacker.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK));
        target.setHealth(target.getMaxHealth());
        target.invulnerableTime = 0;
        target.hurt(world.damageSources().mobAttack(attacker), 9f);
        check(Math.abs(target.getMaxHealth() - target.getHealth() - 9f) < 0.01, "a plain hit does all its damage");
        context.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void everyLibraryPropFitsItsBlocks(GameTestHelper context) {
        var all = io.github.foredayner.aibnf.ai.build.PropLibrary.all();
        check(all.size() >= 21, "the library's props, got " + all.size());
        check(io.github.foredayner.aibnf.ai.build.PropLibrary.all("1920s").size() == 10, "ten 1920s props");
        check(io.github.foredayner.aibnf.ai.build.PropLibrary.all("joseon").size() == 10, "ten Joseon props");
        check(io.github.foredayner.aibnf.ai.build.PropLibrary.all("medieval").size() == 10, "ten medieval props");
        check(io.github.foredayner.aibnf.ai.build.PropLibrary.all("postwar").size() == 10, "ten postwar props");
        check(io.github.foredayner.aibnf.ai.build.PropLibrary.all("contemporary_west").size() == 5, "five western props of today");
        check(io.github.foredayner.aibnf.ai.build.PropLibrary.all("contemporary_east").size() == 7, "seven Korean props of today");
        for (var def : all) {
            BuildPlan plan = io.github.foredayner.aibnf.ai.build.PropLibrary.plan(def);
            check(plan.ops.isEmpty() && !plan.parts.isEmpty(), def.id() + ": pieces only");
            check(plan.parts.size() <= 150, def.id() + ": at most 150 pieces, got " + plan.parts.size());
            double[] b = plan.partBounds();
            check(b[3] - b[0] <= def.w() + 0.15, def.id() + String.format(": %.2f wide for %d blocks", b[3] - b[0], def.w()));
            check(b[5] - b[2] <= def.d() + 0.05, def.id() + String.format(": %.2f deep for %d block", b[5] - b[2], def.d()));
            check(b[5] <= 0.05 && b[1] >= -0.01 && b[4] <= 2.6, def.id() + ": back at z = 0, between the floor and 2.6 up: "
                + java.util.Arrays.toString(b));
        }
        context.succeed();
    }

    /** Props come with the building, each removable on its own, and go when the building goes. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void buildingPropsArePlacedAndRemoved(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        String script = "ai.placeFloor(0, -1, 0, 6, 5, 'stone')\n"
            + "ai.placeWall(0, 0, 4, 3, 6, 'x', 'stone')\n"
            + "ai.prop('sofa', 0, 0, 3, 'north')\n"
            + "ai.prop('floor_lamp', 4, 0, 3, 'north')\n";
        BuildPlan plan = Demo.plan(world, origin, player, script);
        check(plan.props.size() == 2, "two props recorded, got " + plan.props.size());
        BuildRecord record = Demo.place(player, origin, plan, 0, "room");
        String tag = "aib_" + record.id;
        AABB area = new AABB(origin).inflate(8);
        context.runAfterDelay(5, () -> {
            var parts = world.getEntities(EntityType.BLOCK_DISPLAY, area, e -> e.getTags().contains(tag)).size()
                + world.getEntities(EntityType.ITEM_DISPLAY, area, e -> e.getTags().contains(tag)).size();
            check(parts > 20, "the props' pieces carry the building's tag, got " + parts);
            var boxes = world.getEntitiesOfClass(io.github.foredayner.aibnf.content.SolidHitboxEntity.class, area,
                e -> e.getTags().contains(tag) && e.getTags().contains("aib_obj"));
            check(boxes.size() == 2, "each prop is its own object, got " + boxes.size());
            check(world.getBlockState(origin.offset(4, 1, 3)).is(Blocks.LIGHT), "the lamp's light is above its foot");
            // The sofa stands in x 0..2 with its back against the wall at z = 4.
            var sofa = boxes.stream().filter(e -> "소파".equals(e.getCustomName().getString())).findFirst().orElseThrow();
            String sofaTag = io.github.foredayner.aibnf.ai.build.ObjectService.objectTag(sofa);
            check(sofaTag != null && sofaTag.startsWith("aib_prop_"), "the sofa's own tag: " + sofaTag);
            var sofaParts = world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, area, e -> e.getTags().contains(sofaTag));
            for (var e : sofaParts) {
                double x = e.getX() - origin.getX(), z = e.getZ() - origin.getZ();
                check(x > -0.1 && x < 3.1 && z > 2.9 && z < 4.1, "sofa piece in its blocks: " + x + ", " + z);
            }
            io.github.foredayner.aibnf.ai.build.ObjectService.removeByEntity(player, sofa.getId());
            context.runAfterDelay(2, () -> {
                check(world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, area, e -> e.getTags().contains(sofaTag)).isEmpty(),
                    "the sofa alone was removed");
                check(world.getEntitiesOfClass(io.github.foredayner.aibnf.content.SolidHitboxEntity.class, area,
                    e -> e.getTags().contains(tag)).size() > 0, "the lamp stays");
                io.github.foredayner.aibnf.api.AiBuildApi.removeTagged(world, tag);
                context.runAfterDelay(2, () -> {
                    check(world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, area, e -> e.getTags().contains(tag)).isEmpty(),
                        "removing the building removes its props");
                    context.succeed();
                });
            });
        });
    }

    /**
     * Presets by hand: a curtain clicked on a 2 x 2 window covers it from its lowest pane and is walked
     * through; a lamp set on the floor lights it; mined, each comes back as its preset and the light goes.
     */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400)
    public void presetsAreSetByHandAndMinedBack(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        for (int x = 0; x < 5; x++) {
            world.setBlockAndUpdate(origin.offset(x, -1, 2), Blocks.STONE.defaultBlockState());
            for (int y = 0; y < 4; y++) {
                boolean pane = (x == 1 || x == 2) && (y == 1 || y == 2);
                world.setBlockAndUpdate(origin.offset(x, y, 4), pane ? Blocks.GLASS.defaultBlockState() : Blocks.STONE.defaultBlockState());
            }
        }
        var curtainDef = io.github.foredayner.aibnf.ai.build.PropLibrary.get("curtain");
        var lampDef = io.github.foredayner.aibnf.ai.build.PropLibrary.get("floor_lamp");
        BlockPos pane = origin.offset(2, 2, 4); // the upper right pane, clicked from the room (its north face)
        check(io.github.foredayner.aibnf.ai.build.ObjectItems.useProp(player, io.github.foredayner.aibnf.ai.build.ObjectItems.propStack(curtainDef), pane,
            net.minecraft.core.Direction.NORTH, net.minecraft.world.phys.Vec3.atCenterOf(pane)), "the curtain goes on the window");
        check(!io.github.foredayner.aibnf.ai.build.ObjectItems.useProp(player, io.github.foredayner.aibnf.ai.build.ObjectItems.propStack(lampDef), pane,
            net.minecraft.core.Direction.NORTH, net.minecraft.world.phys.Vec3.atCenterOf(pane)), "a lamp does not go on a wall");
        BlockPos floor = origin.offset(4, -1, 2);
        check(io.github.foredayner.aibnf.ai.build.ObjectItems.useProp(player, io.github.foredayner.aibnf.ai.build.ObjectItems.propStack(lampDef), floor,
            net.minecraft.core.Direction.UP, net.minecraft.world.phys.Vec3.atCenterOf(floor).add(0, 0.5, 0)), "the lamp goes on the floor");
        AABB area = new AABB(origin).inflate(8);
        // Placing shares the server's queue with the other tests: give it time.
        context.runAfterDelay(200, () -> {
            var curtain = world.getEntitiesOfClass(io.github.foredayner.aibnf.content.SolidHitboxEntity.class, area,
                e -> e.getTags().contains(io.github.foredayner.aibnf.ai.api.MinecraftAI.PROP_TAG + "curtain"));
            check(!curtain.isEmpty(), "the curtain has hitboxes");
            for (var box : curtain) {
                check(box.passable() && !box.canBeCollidedWith(), "the curtain is walked through");
            }
            String tag = io.github.foredayner.aibnf.ai.build.ObjectService.objectTag(curtain.get(0));
            java.util.List<net.minecraft.world.entity.Entity> pieces = new java.util.ArrayList<>(
                world.getEntities(EntityType.BLOCK_DISPLAY, area, e -> e.getTags().contains(tag)));
            pieces.addAll(world.getEntities(EntityType.ITEM_DISPLAY, area, e -> e.getTags().contains(tag))); // painted
            check(!pieces.isEmpty(), "the curtain's pieces");
            for (var e : pieces) {
                double x = e.getX() - origin.getX(), y = e.getY() - origin.getY(), z = e.getZ() - origin.getZ();
                check(x > 0.9 && x < 3.1 && y > 0.9 && y < 3.2 && z > 3.5 && z < 4.05, "curtain piece over the window: " + x + ", " + y + ", " + z);
            }
            var lamp = world.getEntitiesOfClass(io.github.foredayner.aibnf.content.SolidHitboxEntity.class, area,
                e -> e.getTags().contains(io.github.foredayner.aibnf.ai.api.MinecraftAI.PROP_TAG + "floor_lamp"));
            check(!lamp.isEmpty() && lamp.get(0).canBeCollidedWith(), "the lamp is solid");
            check(world.getBlockState(origin.offset(4, 1, 2)).is(Blocks.LIGHT), "the lamp lights its block");
            io.github.foredayner.aibnf.ai.build.ObjectItems.breakObject(player, curtain.get(0).getId(), true);
            io.github.foredayner.aibnf.ai.build.ObjectItems.breakObject(player, lamp.get(0).getId(), true);
            context.runAfterDelay(2, () -> {
                check(world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, area,
                    e -> e.getTags().contains(io.github.foredayner.aibnf.ai.api.MinecraftAI.PROP_TAG + "curtain")).isEmpty(), "the curtain is mined");
                check(!world.getBlockState(origin.offset(4, 1, 2)).is(Blocks.LIGHT), "the lamp's light went with it");
                var drops = world.getEntities(EntityType.ITEM, area, e -> true);
                check(drops.stream().anyMatch(e -> io.github.foredayner.aibnf.ai.build.ObjectItems.propOf(e.getItem()) == curtainDef), "the curtain item comes back");
                check(drops.stream().anyMatch(e -> io.github.foredayner.aibnf.ai.build.ObjectItems.propOf(e.getItem()) == lampDef), "the lamp item comes back");
                context.succeed();
            });
        });
    }

    /** Props in a block or of another period are taken out; an empty inside gets its period's basics along the walls. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void propsAreCheckedAndEmptyRoomsFurnished(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 180f);
        String shell = "ai.placeBox(0, 0, -9, 9, 6, 9, 'stone_bricks')\n"
            + "ai.placeBlock(4, 1, -1, 'oak_door[facing=south]')\n";
        BuildPlan a = Demo.plan(world, origin, player, shell
            + "ai.prop('sofa', 1, 1, -1, 'north')\n"          // in the front wall
            + "ai.prop('armchair', 1, 1, -8, 'south')\n"      // fine: its back on the back wall
            + "ai.prop('gramophone', 5, 1, -8, 'south')\n");  // a 1920s prop in a contemporary house
        var notes = io.github.foredayner.aibnf.ai.build.PropFitter.fit(a, "contemporary", false, null);
        check(a.props.size() == 1 && "armchair".equals(a.props.get(0).id), "only the armchair stays: " + notes);
        BuildPlan b = Demo.plan(world, origin, player, shell);
        b.props.clear();
        io.github.foredayner.aibnf.ai.build.PropFitter.fit(b, "1920s", true, null);
        check(b.props.size() >= 2, "an empty 1920s inside is furnished: " + b.props.size());
        // Korea today: its own basics (low table, cushions), not the shared armchair.
        BuildPlan east = Demo.plan(world, origin, player, shell);
        io.github.foredayner.aibnf.ai.build.PropFitter.fit(east, "contemporary,contemporary_east", true, null);
        check(!east.props.isEmpty() && east.props.stream().allMatch(p -> p.id.equals("low_table") || p.id.equals("floor_cushion")),
            "Korean basics: " + east.props.stream().map(p -> p.id).toList());
        // Joseon: a folding screen goes in even when the AI furnished the room with something else.
        BuildPlan joseon = Demo.plan(world, origin, player, shell + "ai.prop('deungjan', 2, 1, -5, 'north')\n");
        io.github.foredayner.aibnf.ai.build.PropFitter.fit(joseon, "joseon", true, null);
        check(joseon.props.stream().anyMatch(p -> p.id.equals("byeongpung")), "a 병풍 is set: "
            + joseon.props.stream().map(p -> p.id).toList());
        check(joseon.props.stream().anyMatch(p -> p.id.equals("deungjan")), "the AI's lamp stays");
        for (BuildPlan.Prop p : b.props) {
            var def = io.github.foredayner.aibnf.ai.build.PropLibrary.get(p.id);
            check(def != null && "1920s".equals(def.era()) && def.fill(), "a 1920s basic: " + p.id);
            check(p.x >= 1 && p.x <= 7 && p.z >= -8 && p.z <= -2 && p.y == 1, "inside, on the floor: " + p.x + "," + p.y + "," + p.z);
        }
        context.succeed();
    }

    /** The building parts set stairs, doors and shutters the right way round. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void buildingHelpersPlaceTheirParts(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = opPlayer(context, origin, 0f);
        String script = "ai.wallMix(0, 0, 0, 3, 5, 'x', ['stone_bricks': 50, 'cobblestone': 50])\n"
            + "ai.door(2, 0, 0, 'north', 'spruce')\n"
            + "ai.window(0, 1, 0, 1, 1, 'north', 'spruce')\n"
            + "ai.roofGable(0, 4, 2, 5, 3, 'dark_oak', 'x', 'spruce_planks')\n";
        BuildPlan plan = Demo.plan(world, origin, player, script);
        Demo.place(player, origin, plan, 0, "parts");
        context.runAfterDelay(5, () -> {
            check(world.getBlockState(origin.offset(2, 0, 0)).is(Blocks.SPRUCE_DOOR), "door lower half");
            check(world.getBlockState(origin.offset(2, 1, 0)).is(Blocks.SPRUCE_DOOR), "door upper half");
            check(world.getBlockState(origin.offset(0, 1, 0)).is(Blocks.GLASS_PANE), "window pane");
            check(world.getBlockState(origin.offset(0, 0, -1)).is(Blocks.SPRUCE_SLAB), "sill outside (north)");
            BlockState low = world.getBlockState(origin.offset(1, 4, 1));
            check(low.is(Blocks.DARK_OAK_STAIRS) && low.getValue(StairBlock.FACING) == Direction.SOUTH, "north eave climbs south: " + low);
            BlockState high = world.getBlockState(origin.offset(1, 4, 5));
            check(high.is(Blocks.DARK_OAK_STAIRS) && high.getValue(StairBlock.FACING) == Direction.NORTH, "south eave climbs north: " + high);
            check(world.getBlockState(origin.offset(1, 6, 3)).is(Blocks.DARK_OAK_SLAB), "slab ridge");
            check(world.getBlockState(origin.offset(0, 5, 3)).is(Blocks.SPRUCE_PLANKS), "gable end filled");
            int stone = 0, cobble = 0;
            for (int x = 0; x < 5; x++) {
                for (int y = 0; y < 3; y++) {
                    BlockState s = world.getBlockState(origin.offset(x, y, 0));
                    stone += s.is(Blocks.STONE_BRICKS) ? 1 : 0;
                    cobble += s.is(Blocks.COBBLESTONE) ? 1 : 0;
                }
            }
            check(stone > 0 && cobble > 0, "the wall mixes both blocks: " + stone + " / " + cobble);
            context.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void dryRunPlacesNothingThenBuildThenUndo(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(3, 1, 7));
        ServerPlayer player = opPlayer(context, origin, 180f); // facing north

        BuildPlan plan = Demo.plan(world, origin, player, SMALL);
        check(plan.ops.size() == 2, "expected 2 recorded commands, got " + plan.ops.size());
        check(world.getBlockState(origin.offset(0, 0, -4)).isAir(), "dry run must not place blocks");

        Demo.place(player, origin, plan, 0, "small");
        check(world.getBlockState(origin.offset(0, 0, -4)).is(Blocks.STONE_BRICKS), "box corner placed");
        BlockState stairs = world.getBlockState(origin.offset(1, 2, -3));
        check(stairs.is(Blocks.OAK_STAIRS) && stairs.getValue(StairBlock.FACING) == Direction.NORTH, "stairs face north: " + stairs);

        UndoService.undo(player);
        check(world.getBlockState(origin.offset(0, 0, -4)).isAir(), "undo removed the box");
        check(world.getBlockState(origin.offset(1, 2, -3)).isAir(), "undo removed the stairs");
        context.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void savedBuildTurnsWithThePlayer(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(3, 1, 3));
        ServerPlayer player = opPlayer(context, origin, 180f);
        BuildPlan plan = Demo.plan(world, origin, player, SMALL);
        check("north".equals(plan.facing), "recorded facing north, got " + plan.facing);

        // Rebuilt by someone facing east: one quarter turn clockwise.
        int turns = BuildPlan.turnsBetween(plan.facing, "east");
        Demo.place(player, origin, plan, turns, "turned");
        check(world.getBlockState(origin.offset(4, 0, 0)).is(Blocks.STONE_BRICKS), "box now east of the player");
        BlockState stairs = world.getBlockState(origin.offset(3, 2, 1));
        check(stairs.is(Blocks.OAK_STAIRS) && stairs.getValue(StairBlock.FACING) == Direction.EAST, "stairs turned east: " + stairs);
        UndoService.undo(player);
        check(world.getBlockState(origin.offset(4, 0, 0)).isAir(), "undo after a turned rebuild");
        context.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void objectsAreDisplayEntitiesAndUndoRemovesThem(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = opPlayer(context, origin, 0f);
        BuildPlan plan = Demo.plan(world, origin, player, Demo.APPLE);
        int n = plan.parts.size();
        check(n >= 6 && n <= 120, "a smooth sphere + stem + leaf is a few dozen merged parts, got " + n);
        check(plan.parts.stream().anyMatch(p -> p.block.equals("minecraft:lime_concrete") && p.yaw == 30), "the exact leaf piece stays as it is");
        check(plan.ops.isEmpty(), "objects place no blocks");

        BuildRecord record = Demo.place(player, origin, plan, 0, "apple");
        String tag = "aib_" + record.id;
        AABB area = new AABB(origin).inflate(6);
        int count = world.getEntities(EntityType.BLOCK_DISPLAY, area, e -> e.getTags().contains(tag)).size();
        check(count == n, n + " display entities summoned, got " + count);

        var solid = world.getEntitiesOfClass(io.github.foredayner.aibnf.content.SolidHitboxEntity.class, area, e -> e.getTags().contains(tag));
        check(!solid.isEmpty() && solid.size() <= 60, "solid hitboxes follow the shape, got " + solid.size());
        var hitboxes = solid.stream().filter(e -> e.getTags().contains("aib_obj")).toList();
        check(hitboxes.size() == 1, "one hitbox carries the object's name, got " + hitboxes.size());
        check(hitboxes.get(0).getCustomName() != null && "apple".equals(hitboxes.get(0).getCustomName().getString()),
            "hitbox carries the title");
        var listed = io.github.foredayner.aibnf.ai.build.ObjectService.nearby(player);
        // Other tests place objects close by at the same time: look for this one.
        check(listed.stream().anyMatch(o -> o.tag.equals(tag) && o.parts == n && "apple".equals(o.name)), "nearby list finds it");

        // Delete key path: remove by the hitbox entity id.
        io.github.foredayner.aibnf.ai.build.ObjectService.removeByEntity(player, hitboxes.get(0).getId());
        context.runAfterDelay(2, () -> {
            int left = world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, area, e -> e.getTags().contains(tag)).size();
            check(left == 0, "removing the object took every part and the hitbox, " + left + " left");
            context.succeed();
        });
    }

    /** Painted pieces are item displays of a dyed cube (see-through ones a paler item); colours are for pieces only. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void paintedPiecesAreDyedItemDisplays(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(3, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        BuildPlan plan = Demo.plan(world, origin, player, Demo.PAINTED);
        check(plan.parts.stream().allMatch(p -> io.github.foredayner.aibnf.ai.build.Paint.valid(p.block)), "every piece is a stored colour");
        check(plan.parts.stream().anyMatch(p -> p.block.equals("#eef2ff/50")), "the ghost keeps its opacity");
        check(plan.parts.stream().anyMatch(p -> "sphere".equals(p.shape) && p.block.equals("#1c1c2e")),
            "a sphere in a solid colour is one smooth piece");
        check(plan.parts.stream().noneMatch(p -> p.shape != null && p.block.contains("/")), "see-through colours stay in steps");
        check(io.github.foredayner.aibnf.ai.build.RebuildService.validate(plan) == null, "a painted design can be placed again from the 보관함");
        BuildRecord record = Demo.place(player, origin, plan, 1, "painted");
        String tag = "aib_" + record.id;
        AABB area = new AABB(origin).inflate(8);
        var shown = world.getEntities(EntityType.ITEM_DISPLAY, area, e -> e.getTags().contains(tag));
        check(shown.size() == plan.parts.size(), plan.parts.size() + " painted pieces, got " + shown.size());
        java.util.List<net.minecraft.nbt.CompoundTag> items = shown.stream()
            .map(e -> e.saveWithoutId(new net.minecraft.nbt.CompoundTag()).getCompound("item")).toList();
        check(items.stream().anyMatch(i -> "aibuildassistantnf:smooth".equals(i.getString("id"))),
            "smooth pieces are the mod's smooth item: " + items);
        check(items.stream().anyMatch(i -> "aibuildassistantnf:paint_50".equals(i.getString("id"))),
            "see-through pieces show the 50% item: " + items.get(0));
        check(items.stream().anyMatch(i -> {
            net.minecraft.nbt.CompoundTag c = i.getCompound("components");
            int rgb = c.contains("minecraft:dyed_color", net.minecraft.nbt.Tag.TAG_COMPOUND)
                ? c.getCompound("minecraft:dyed_color").getInt("rgb") : c.getInt("minecraft:dyed_color");
            return rgb == 0xe74c3c;
        }), "pieces are dyed in their colour: " + items.get(0));
        check(io.github.foredayner.aibnf.ai.build.ObjectService.nearby(player).stream().anyMatch(o -> o.tag.equals(tag)), "nearby finds painted objects");
        check(!io.github.foredayner.aibnf.ai.script.ScriptLinter.lint("ai.placeBlock('#ff0000', 0, 0, 2)").isEmpty(), "real blocks cannot be colours");
        check(!io.github.foredayner.aibnf.ai.script.ScriptLinter.lint("ai.addPart('#ff00', 0, 0, 2, 1, 1, 1)").isEmpty(), "a bad colour is reported");
        check(io.github.foredayner.aibnf.ai.script.ScriptLinter.lint("ai.addPart('#ff0000/50', 0, 0, 2, 1, 1, 1)").isEmpty(), "a good colour passes");
        context.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void objectsCanBePlacedBigger(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(2, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f); // facing south
        BuildPlan plan = Demo.plan(world, origin, player, Demo.APPLE);
        BuildRecord record = BuildRecord.create("apple", "TEST", "script", plan);

        BuildRecord big = io.github.foredayner.aibnf.ai.build.RebuildService.withScale(player, record, 300);
        check(big != null && big != record, "x3 is allowed for a small apple");
        check(big.id.endsWith("_x300") && big.scale == 3, "scaled copy has its own id and scale: " + big.id);
        check(record.plan.parts.get(0).sx * 3 == big.plan.parts.get(0).sx, "parts are three times bigger");
        double[] a = record.plan.partBounds();
        double[] b = big.plan.partBounds();
        check(Math.abs(b[1] - a[1]) < 1e-6, "still on the ground: " + a[1] + " -> " + b[1]);
        check(Math.abs(b[2] - a[2]) < 1e-6, "near (north) edge keeps its gap: " + a[2] + " -> " + b[2]);
        check(Math.abs((b[4] - b[1]) - 3 * (a[4] - a[1])) < 1e-4, "three times taller");
        check(io.github.foredayner.aibnf.ai.build.RebuildService.withScale(player, record, 5000) == null, "x50 is refused");

        Demo.place(player, origin, big.plan, 0, "big apple");
        AABB area = new AABB(origin).inflate(8);
        var hitbox = world.getEntitiesOfClass(io.github.foredayner.aibnf.content.SolidHitboxEntity.class, area, e -> true);
        check(!hitbox.isEmpty(), "solid hitboxes placed");
        AABB solid = hitbox.stream().map(net.minecraft.world.entity.Entity::getBoundingBox).reduce(AABB::minmax).get();
        check(solid.getYsize() > 1.5, "hitboxes grew with the object: " + solid);
        var parts = world.getEntities(EntityType.BLOCK_DISPLAY, area, e -> e.getTags().contains("aib"));
        check(parts.size() == big.plan.parts.size(), big.plan.parts.size() + " parts, got " + parts.size());
        for (var part : parts) {
            // The culling box is display data, not the entity's own size: read it back as NBT.
            var nbt = part.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            check(nbt.getFloat("width") > 0.2f && nbt.getFloat("height") > 0.2f, "display culling box is set: " + nbt.getFloat("width"));
        }
        context.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void promptExamplesPassTheReviewAndDryRun(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 90f); // facing west: objects still use their own frame
        for (String example : new String[] {
            io.github.foredayner.aibnf.ai.AiController.EXAMPLE_DUCK, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_LAMP, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_CHAIR }) {
            BuildPlan plan = Demo.plan(world, origin, player, example);
            check(plan.ops.isEmpty() && !plan.parts.isEmpty(), "an object");
            check(plan.parts.size() <= BuildPlan.MAX_PARTS, "within the part limit: " + plan.parts.size());
            check(io.github.foredayner.aibnf.ai.AiController.roundProblem(plan, null) == null, "within the round-piece limit: " + plan.rounds);
            check("south".equals(plan.facing), "objects are designed facing south (+Z), got " + plan.facing);
            double[] b = plan.partBounds();
            check(Math.abs((b[0] + b[3]) / 2) < 0.2, "centred on x = 0: " + b[0] + ".." + b[3]);
            check(b[1] > -0.05 && b[1] < 0.1, "stands on y = 0: " + b[1]);
        }
        context.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void gearIsAnItemWithItsModelAndIronStats(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        for (String example : new String[] { io.github.foredayner.aibnf.ai.AiController.EXAMPLE_SWORD, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_AXE }) {
            BuildPlan plan = Demo.plan(world, origin, player, example, true);
            String problem = io.github.foredayner.aibnf.ai.AiController.gearProblem(plan);
            check(problem == null, "example fits the hand: " + problem);
            check(io.github.foredayner.aibnf.ai.AiController.roundProblem(plan, io.github.foredayner.aibnf.content.GearKind.SWORD) == null, "a few round pieces: " + plan.rounds);
            check(plan.parts.stream().filter(q -> q.shape != null).count() <= 1, "a blade of boxes, at most a round pommel");
        }
        StringBuilder balls = new StringBuilder(io.github.foredayner.aibnf.ai.AiController.EXAMPLE_SWORD);
        for (int i = 0; i < 13; i++) {
            balls.append("ai.addSphere('#ffcc00', 0, ").append(0.3 + i * 0.06).append(", 0, 0.03)\n");
        }
        BuildPlan beads = Demo.plan(world, origin, player, balls.toString(), true);
        check(io.github.foredayner.aibnf.ai.AiController.roundProblem(beads, io.github.foredayner.aibnf.content.GearKind.SWORD) != null, "too many round pieces are sent back");
        BuildPlan sword = Demo.plan(world, origin, player, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_SWORD);
        BuildRecord record = BuildRecord.create("long sword", "TEST", "script", sword);
        record.kind = "gear";
        record.gear = "sword";
        io.github.foredayner.aibnf.ai.build.BlueprintStore.give(player, record);
        net.minecraft.world.item.ItemStack stack = net.minecraft.world.item.ItemStack.EMPTY;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).getItem() instanceof io.github.foredayner.aibnf.content.GearItem) {
                stack = player.getInventory().getItem(i);
            }
        }
        check(!stack.isEmpty(), "the player got the equipment item");
        check(((io.github.foredayner.aibnf.content.GearItem) stack.getItem()).kind() == io.github.foredayner.aibnf.content.GearKind.SWORD, "a sword");
        BuildPlan model = io.github.foredayner.aibnf.ai.build.GearItems.modelOf(stack);
        check(model != null && model.parts.size() == sword.parts.size(), "the item carries the whole model");
        check(stack.getMaxDamage() == new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD).getMaxDamage(), "iron sword durability");
        check(stack.has(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS), "it has attack damage");
        check(stack.is(net.minecraft.tags.ItemTags.SWORDS), "it counts as a sword (enchantments)");
        check(stack.getMaxStackSize() == 1, "does not stack");
        // Worn equipment: the examples stay on the head / torso; a helmet is a head item with iron armour.
        BuildPlan helmet = Demo.plan(world, origin, player, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_HELMET, true);
        check(io.github.foredayner.aibnf.ai.AiController.roundProblem(helmet, io.github.foredayner.aibnf.content.GearKind.HELMET) == null, "mascot head rounds: " + helmet.rounds);
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(helmet, io.github.foredayner.aibnf.content.GearKind.HELMET) == null,
            "helmet example fits: " + io.github.foredayner.aibnf.ai.AiController.gearProblem(helmet, io.github.foredayner.aibnf.content.GearKind.HELMET));
        check(helmet.parts.size() <= BuildPlan.MAX_PARTS, "mask within the part limit: " + helmet.parts.size());
        check(helmet.parts.stream().anyMatch(q -> Math.abs((q.x - q.sx / 2) * 16 - Math.round((q.x - q.sx / 2) * 16)) > 1e-6
            || Math.abs(q.sx * 16 - Math.round(q.sx * 16)) > 1e-6), "the mask uses the finer equipment grid");
        BuildPlan hat = Demo.plan(world, origin, player, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_HAT, true);
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(hat, io.github.foredayner.aibnf.content.GearKind.HAT) == null,
            "hat example fits: " + io.github.foredayner.aibnf.ai.AiController.gearProblem(hat, io.github.foredayner.aibnf.content.GearKind.HAT));
        // Big only when asked: the balloon passes with ai.oversize(), fails without it, and nothing passes 5 blocks.
        BuildPlan balloon = Demo.plan(world, origin, player, Demo.BALLOON, true);
        check(balloon.oversize, "oversize recorded");
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(balloon, io.github.foredayner.aibnf.content.GearKind.BACK) == null,
            "a big balloon fits when asked: " + io.github.foredayner.aibnf.ai.AiController.gearProblem(balloon, io.github.foredayner.aibnf.content.GearKind.BACK));
        BuildPlan small = Demo.plan(world, origin, player, Demo.BALLOON.replace("ai.oversize()\n", ""), true);
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(small, io.github.foredayner.aibnf.content.GearKind.BACK) != null, "not big unless asked");
        BuildPlan huge = Demo.plan(world, origin, player, "ai.oversize()\nai.addEllipsoid('red_concrete', 0, 4, 0, 3.5, 3, 3)\n", true);
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(huge, io.github.foredayner.aibnf.content.GearKind.BACK) != null, "at most 5 blocks");
        BuildPlan wings = Demo.plan(world, origin, player, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_WINGS, true);
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(wings, io.github.foredayner.aibnf.content.GearKind.BACK) == null,
            "wings example fits: " + io.github.foredayner.aibnf.ai.AiController.gearProblem(wings, io.github.foredayner.aibnf.content.GearKind.BACK));
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(wings, io.github.foredayner.aibnf.content.GearKind.HELMET) != null, "wings are too wide for a head");
        // Pants and shoes: one leg, drawn on both; they go in the leg and foot slots.
        BuildPlan pants = Demo.plan(world, origin, player, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_PANTS, true);
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(pants, io.github.foredayner.aibnf.content.GearKind.PANTS) == null,
            "pants example fits: " + io.github.foredayner.aibnf.ai.AiController.gearProblem(pants, io.github.foredayner.aibnf.content.GearKind.PANTS));
        BuildPlan shoes = Demo.plan(world, origin, player, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_SHOES, true);
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(shoes, io.github.foredayner.aibnf.content.GearKind.SHOES) == null,
            "shoes example fits: " + io.github.foredayner.aibnf.ai.AiController.gearProblem(shoes, io.github.foredayner.aibnf.content.GearKind.SHOES));
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(wings, io.github.foredayner.aibnf.content.GearKind.SHOES) != null, "wings are not shoes");
        for (var kind : new io.github.foredayner.aibnf.content.GearKind[] { io.github.foredayner.aibnf.content.GearKind.PANTS, io.github.foredayner.aibnf.content.GearKind.SHOES }) {
            BuildRecord r = BuildRecord.create(kind.id(), "TEST", "script", kind == io.github.foredayner.aibnf.content.GearKind.PANTS ? pants : shoes);
            r.kind = "gear";
            r.gear = kind.id();
            var eq = net.minecraft.world.item.Equipable.get(io.github.foredayner.aibnf.ai.build.GearItems.stackFor(r));
            check(eq != null && eq.getEquipmentSlot() == kind.slot, kind + " goes in its slot: " + (eq == null ? null : eq.getEquipmentSlot()));
        }
        // Accessories: modelled on one arm or on the torso, no armour slot, each in its own Curios slot.
        String[][] accessories = {
            { "gloves", io.github.foredayner.aibnf.ai.AiController.EXAMPLE_GLOVES, "hands" },
            { "ring", io.github.foredayner.aibnf.ai.AiController.EXAMPLE_RING, "ring" },
            { "bracelet", Demo.BRACELET, "bracelet" },
            { "belt", Demo.BELT, "belt" },
            { "necklace", Demo.NECKLACE, "necklace" },
            { "charm", Demo.CHARM, "charm" } };
        for (String[] a : accessories) {
            var kind = io.github.foredayner.aibnf.content.GearKind.of(a[0]);
            check(kind.id().equals(a[0]) && kind.accessory() && a[2].equals(kind.curios), a[0] + " is an accessory for the " + a[2] + " slot");
            BuildPlan plan = Demo.plan(world, origin, player, a[1], true);
            check(io.github.foredayner.aibnf.ai.AiController.gearProblem(plan, kind) == null,
                a[0] + " example fits: " + io.github.foredayner.aibnf.ai.AiController.gearProblem(plan, kind));
            BuildRecord r = BuildRecord.create(a[0], "TEST", "script", plan);
            r.kind = "gear";
            r.gear = a[0];
            net.minecraft.world.item.ItemStack st = io.github.foredayner.aibnf.ai.build.GearItems.stackFor(r);
            check(st.getItem() instanceof io.github.foredayner.aibnf.content.GearAccessoryItem, a[0] + " item");
            check(net.minecraft.world.item.Equipable.get(st) == null, a[0] + " has no armour slot");
            check(st.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("curios", a[2]))), a[0] + " is tagged for curios:" + a[2]);
        }
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(wings, io.github.foredayner.aibnf.content.GearKind.RING) != null, "wings are not a ring");
        BuildRecord helm = BuildRecord.create("helm", "TEST", "script", helmet);
        helm.kind = "gear";
        helm.gear = "helmet";
        net.minecraft.world.item.ItemStack helmStack = io.github.foredayner.aibnf.ai.build.GearItems.stackFor(helm);
        var equippable = net.minecraft.world.item.Equipable.get(helmStack);
        check(equippable != null && equippable.getEquipmentSlot() == net.minecraft.world.entity.EquipmentSlot.HEAD, "a helmet goes on the head");
        check(helmStack.is(net.minecraft.tags.ItemTags.HEAD_ARMOR), "counts as head armour (enchantments)");
        check(helmStack.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS) != null
            && !helmStack.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS).modifiers().isEmpty(), "it gives armour");

        // Effects and movement: recorded, carried by the item, and dropped when the order did not ask.
        BuildPlan fx = Demo.plan(world, origin, player, """
            ai.addCapsule('oak_planks', 0, -0.1, 0, 0, 1.4, 0, 0.04)
            ai.mirrorOn()
            ai.groupStart('gem')
            ai.addSphere('amethyst_block', 0.12, 1.45, 0, 0.06)
            ai.groupEnd()
            ai.mirrorOff()
            ai.animate('gem', 'spin', 0.12, 1.45, 0, 'y', 0.5, 0)
            ai.glow('gem')
            ai.effect('attack', [shape: 'heart', fill: true, color: '#ff66cc', size: 0.45, moves: ['forward', 'fade'], speed: 7])
            ai.effect('idle', [shape: 'burst', color: '#33ccff', size: 0.3, count: 6, moves: ['rise', 'fade'], every: 6])
            ai.aura('#ffdd66', 0.6)
            ai.effect('attack', [shape: 'points', points: [[0, 1], [1, 0], [0, -1], [-1, 0], [0, 1]], color: '#ffffff', plane: 'flat', start: 'ground'])
            """);
        check(fx.aura != null && fx.aura.color == 0xffdd66, "aura recorded");
        check(fx.fx.attack.size() == 2 && "points".equals(fx.fx.attack.get(1).shape) && fx.fx.attack.get(1).points.size() == 5,
            "a second attack effect with its own points plays together");
        check("flat".equals(fx.fx.attack.get(1).plane) && "ground".equals(fx.fx.attack.get(1).start), "its settings are kept");
        check(fx.fx.attack.get(0).dots().size() == fx.fx.attack.get(0).count, "a filled heart has its dots");
        check(fx.parts.stream().anyMatch(q -> q.group > 0), "group parts are marked");
        check(fx.anims.size() == 4, "spin + glow for the gem and its mirrored twin, got " + fx.anims.size());
        check("heart".equals(fx.fx.attack.get(0).shape) && fx.fx.attack.get(0).color == 0xff66cc
            && fx.fx.idle.size() == 1 && fx.fx.idle.get(0).color == 0x33ccff, "effects recorded");
        BuildRecord fxRecord = BuildRecord.create("staff", "TEST", "script", fx);
        fxRecord.kind = "gear";
        fxRecord.gear = "staff";
        net.minecraft.world.item.ItemStack fxStack = io.github.foredayner.aibnf.ai.build.GearItems.stackFor(fxRecord);
        check(io.github.foredayner.aibnf.ai.build.GearEffects.of(fxStack).attack.size() == 2, "attack effects on the item");
        check(io.github.foredayner.aibnf.ai.build.GearItems.modelOf(fxStack).anims.size() == 4, "movements ride in the model");
        check(io.github.foredayner.aibnf.ai.build.GearItems.modelOf(fxStack).aura != null, "the aura rides in the model");
        check(io.github.foredayner.aibnf.ai.build.GearEffects.of(fxStack).idle.size() == 1, "idle effect on the item");
        io.github.foredayner.aibnf.ai.AiController.applyEffectRequest(fx, io.github.foredayner.aibnf.content.GearKind.STAFF, "", "");
        check(fx.fx.isEmpty() && fx.anims.isEmpty() && fx.aura == null,
            "empty effect fields = no effects at all");
        try {
            Demo.plan(world, origin, player, "ai.addSphere('stone', 0, 0.5, 0, 0.2)\nai.effect('attack', [shape: 'nuke'])");
            throw new GameTestAssertException("an unknown shape should be refused");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().contains("unknown shape"), expected.getMessage());
        }

        // A greatsword taller than the player is fine without asking.
        BuildPlan great = Demo.plan(world, origin, player, Demo.GREATSWORD, true);
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(great, io.github.foredayner.aibnf.content.GearKind.SWORD) == null,
            "a greatsword fits: " + io.github.foredayner.aibnf.ai.AiController.gearProblem(great, io.github.foredayner.aibnf.content.GearKind.SWORD));
        check(great.partBounds()[4] - great.partBounds()[1] > 2.5, "it really is long");

        // Too long for the hand: refused with a reason the AI can fix.
        BuildPlan pole = Demo.plan(world, origin, player, "ai.addCapsule('oak_planks', 0, 0, 0, 0, 4, 0, 0.05)");
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(pole) != null, "a 4-block pole is too long");
        context.succeed();
    }

    /** A sword's attack effect plays when it is swung (in front of the player), even at nothing. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void swingingASwordPlaysItsAttackEffect(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(4, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f); // facing south (+Z)
        BuildPlan plan = Demo.plan(world, origin, player, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_SWORD
            + "\nai.effect('attack', [shape: 'magic_circle', color: '#9933ff', size: 1.5, plane: 'flat', start: 'ground', moves: ['spin', 'fade']])\n", true);
        plan.motion = "thrust";
        BuildRecord record = BuildRecord.create("swing test", "TEST", "script", plan);
        record.kind = "gear";
        record.gear = "sword";
        net.minecraft.world.item.ItemStack sword = io.github.foredayner.aibnf.ai.build.GearItems.stackFor(record);
        check("thrust".equals(io.github.foredayner.aibnf.content.GearMotions.of(sword)), "the sword keeps its attack motion");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, sword);
        check(io.github.foredayner.aibnf.ai.build.GearEffects.onSwing(player) == 1, "the swing plays the attack effect");
        check(io.github.foredayner.aibnf.ai.build.GearEffects.onSwing(player) == 0, "a second swing too soon is ignored");
        // The effect waits for the swing to finish.
        int strike = io.github.foredayner.aibnf.ai.build.GearEffects.swingTicks(player, sword);
        check(strike >= 4 && strike <= 8, "an ordered motion strikes when its blade comes down (" + strike + " ticks)");
        check(io.github.foredayner.aibnf.content.GearMotions.strikeTicks(io.github.foredayner.aibnf.content.GearKind.HAMMER, 1.5)
            > io.github.foredayner.aibnf.content.GearMotions.strikeTicks(io.github.foredayner.aibnf.content.GearKind.SWORD, 0.8), "a hammer strikes later than a dagger");
        net.minecraft.world.item.ItemStack plain = net.minecraft.world.item.Items.IRON_SWORD.getDefaultInstance();
        check(io.github.foredayner.aibnf.ai.build.GearEffects.swingTicks(player, plain) == 6, "a normal swing takes 6 ticks");
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DIG_SPEED, 100, 1));
        check(io.github.foredayner.aibnf.ai.build.GearEffects.swingTicks(player, plain) == 4, "Haste II makes the swing shorter");
        context.succeed();
    }

    /** The pixel art examples pass the review and fit their kind (the AI copies their style). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pixelArtExamplesFitTheirKinds(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = opPlayer(context, origin, 0f);
        String[][] cases = {
            { io.github.foredayner.aibnf.ai.AiController.EXAMPLE_PIXEL_SWORD, "sword" },
            { io.github.foredayner.aibnf.ai.AiController.EXAMPLE_PIXEL_STAFF, "staff" },
            { io.github.foredayner.aibnf.ai.AiController.EXAMPLE_PIXEL_HELMET, "helmet" },
            { io.github.foredayner.aibnf.ai.AiController.EXAMPLE_PIXEL_WINGS, "back" },
            { io.github.foredayner.aibnf.ai.AiController.EXAMPLE_PIXEL_PANTS, "pants" } };
        for (String[] c : cases) {
            BuildPlan plan = Demo.plan(world, origin, player, c[0], true);
            check(!plan.parts.isEmpty() && plan.parts.size() <= BuildPlan.MAX_PARTS, c[1] + ": " + plan.parts.size() + " pieces");
            String problem = io.github.foredayner.aibnf.ai.AiController.gearProblem(plan, io.github.foredayner.aibnf.content.GearKind.of(c[1]));
            check(problem == null, c[1] + ": " + problem);
        }
        check(io.github.foredayner.aibnf.ai.AiController.pixelOf("gear:sword:pixel") && !io.github.foredayner.aibnf.ai.AiController.pixelOf("gear:sword"), "pixel mode");
        check(io.github.foredayner.aibnf.ai.AiController.gearPrompt("검", io.github.foredayner.aibnf.content.GearKind.SWORD, "", "", true).system().contains("ai.pixelArt"),
            "the pixel order gets the pixel art guide");
        context.succeed();
    }

    /** The shared 보관함 and 작업 일지: kept with the world, one journal entry per request. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void sharedHistoryAndJournal(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = opPlayer(context, origin, 0f);
        var server = world.getServer();
        BuildRecord record = BuildRecord.create("shared test", "TEST", "script",
            Demo.plan(world, origin, player, io.github.foredayner.aibnf.ai.AiController.EXAMPLE_DUCK));
        record.id = "77" + (System.nanoTime() % 100000);
        record.owner = "Mina";
        io.github.foredayner.aibnf.ai.build.SharedHistory.save(server, record);
        boolean found = false;
        for (BuildRecord r : io.github.foredayner.aibnf.ai.build.SharedHistory.list(server, 500)) {
            if (r.id.equals(record.id)) {
                found = "Mina".equals(r.owner);
            }
        }
        check(found, "a kept design comes back with who made it");
        check(io.github.foredayner.aibnf.ai.build.SharedHistory.delete(server, record.id), "anyone can delete it");
        check(!io.github.foredayner.aibnf.ai.build.SharedHistory.delete(server, record.id), "deleted once");
        check(!io.github.foredayner.aibnf.ai.build.SharedHistory.validId("../x"), "ids cannot reach other files");

        io.github.foredayner.aibnf.ai.WorkJournal.Job job = io.github.foredayner.aibnf.ai.WorkJournal.start(player, "푸른 검", "gear:sword", "불꽃", "", "slash");
        check(job.summary().endsWith("님이 장비(검)를 요청했어요"), "one line per request: " + job.summary());
        check(job.model.equals(java.util.Objects.toString(io.github.foredayner.aibnf.config.AiBuilderConfig.get().modelName, "")), "it records the model that was asked");
        io.github.foredayner.aibnf.ai.WorkJournal.log(player, "[AI] Asking the AI to fix it (retry 1/2)...");
        check(io.github.foredayner.aibnf.ai.WorkJournal.WORKING.equals(job.status), "still working");
        io.github.foredayner.aibnf.ai.WorkJournal.log(player, "[AI] 완성! Size: 1 x 1 x 1");
        check(io.github.foredayner.aibnf.ai.WorkJournal.DONE.equals(job.status) && job.lines.size() == 2, "the finish ends it, with its messages");
        io.github.foredayner.aibnf.ai.WorkJournal.log(player, "[AI] later message");
        check(job.lines.size() == 2, "messages after the end are not added");
        io.github.foredayner.aibnf.ai.WorkJournal.Job failed = io.github.foredayner.aibnf.ai.WorkJournal.start(player, "집", "build", "", "", "");
        io.github.foredayner.aibnf.ai.WorkJournal.log(player, "[AI] Error: timeout");
        check(io.github.foredayner.aibnf.ai.WorkJournal.FAILED.equals(failed.status) && failed.summary().endsWith("건물을 요청했어요"), "an error ends it as failed");
        check(io.github.foredayner.aibnf.ai.WorkJournal.jobs().contains(job), "kept in the journal");
        context.succeed();
    }

    /** An AI bow shoots arrows that carry the bow (for their shape) and land like normal arrows. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
    public void bowShootsItsOwnArrows(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = opPlayer(context, origin, 0f);
        BuildPlan plan = Demo.plan(world, origin, player, Demo.BOW, true);
        check(io.github.foredayner.aibnf.ai.AiController.gearProblem(plan, io.github.foredayner.aibnf.content.GearKind.BOW) == null,
            "the bow fits: " + io.github.foredayner.aibnf.ai.AiController.gearProblem(plan, io.github.foredayner.aibnf.content.GearKind.BOW));
        check(plan.fx.trail.size() == 1 && plan.fx.attack.size() == 1, "trail and landing effect recorded");
        check(plan.parts.stream().anyMatch(p -> p.group == BuildPlan.ARROW_GROUP), "arrow pieces recorded");
        io.github.foredayner.aibnf.ai.AiController.applyEffectRequest(plan, io.github.foredayner.aibnf.content.GearKind.BOW, "불꽃 화살", "");
        check(plan.fx.trail.size() == 1, "the arrow effect field keeps the trail");
        BuildRecord record = BuildRecord.create("bow test", "TEST", "script", plan);
        record.kind = "gear";
        record.gear = "bow";
        net.minecraft.world.item.ItemStack bow = io.github.foredayner.aibnf.ai.build.GearItems.stackFor(record);
        check(bow.getItem() instanceof net.minecraft.world.item.BowItem, "it is a bow");
        check(bow.is(net.minecraft.tags.ItemTags.BOW_ENCHANTABLE), "takes bow enchantments");
        var arrow = ((io.github.foredayner.aibnf.content.GearBowItem) bow.getItem()).createProjectile(world, player, bow,
            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), false);
        check(arrow instanceof io.github.foredayner.aibnf.content.AibArrowEntity, "plain arrows become AI arrows");
        io.github.foredayner.aibnf.content.AibArrowEntity aib = (io.github.foredayner.aibnf.content.AibArrowEntity) arrow;
        check(io.github.foredayner.aibnf.ai.build.GearItems.modelOf(aib.bow()) != null, "the arrow carries the bow's model");
        var tipped = ((io.github.foredayner.aibnf.content.GearBowItem) bow.getItem()).createProjectile(world, player, bow,
            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SPECTRAL_ARROW), false);
        check(!(tipped instanceof io.github.foredayner.aibnf.content.AibArrowEntity), "other arrows stay vanilla");
        aib.moveTo(origin.getX() + 0.5, origin.getY() + 2, origin.getZ() + 0.5, 0, 0);
        aib.setDeltaMovement(0, -1, 0.3);
        world.addFreshEntity(aib);
        context.runAfterDelay(40, () -> {
            check(aib.hasLanded(), "the arrow landed (and played its landing effect)");
            context.succeed();
        });
    }

    private static net.minecraft.world.item.ItemStack bowWith(GameTestHelper context, ServerPlayer player, BlockPos origin, String shot) {
        BuildPlan plan = Demo.plan(context.getLevel(), origin, player, Demo.BOW + shot, true);
        BuildRecord record = BuildRecord.create("bow test", "TEST", "script", plan);
        record.kind = "gear";
        record.gear = "bow";
        return io.github.foredayner.aibnf.ai.build.GearItems.stackFor(record);
    }

    /** Orders travel as a packet: cut to safe lengths, checked like /aibuild, and kept with the design for 다시/고쳐서 주문. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void ordersAreCheckedAndKeptForReordering(GameTestHelper context) {
        io.github.foredayner.aibnf.ai.AiOrder order = new io.github.foredayner.aibnf.ai.AiOrder();
        order.prompt = "검".repeat(500);
        order.fxHit = "불".repeat(200);
        order.fxIdle = "  빛나는 칼날  ";
        order.mode = "gear:hammer:pixel";
        order.motion = "smash";
        order.baseScript = "ai.addPart('#ffffff', 0, 0, 0, 1, 1, 1)";
        io.github.foredayner.aibnf.ai.AiOrder back = io.github.foredayner.aibnf.ai.AiOrder.fromGzip(order.toGzip());
        check(back != null, "an order survives the packet");
        check(back.prompt.length() == io.github.foredayner.aibnf.ai.AiOrder.MAX_PROMPT, "the description is cut to " + io.github.foredayner.aibnf.ai.AiOrder.MAX_PROMPT);
        check(back.fxHit.length() == 60 && "빛나는 칼날".equals(back.fxIdle), "effect fields are cut to 60 and trimmed");
        check("gear:hammer:pixel".equals(back.mode) && "smash".equals(back.motion), "mode and motion are kept");
        check(back.isRevision(), "with a script it is a change of an earlier design");
        io.github.foredayner.aibnf.ai.AiOrder bad = new io.github.foredayner.aibnf.ai.AiOrder();
        bad.mode = "../../x";
        bad.motion = "explode";
        bad.cleaned();
        check("build".equals(bad.mode) && bad.motion.isEmpty(), "unknown modes and motions are made safe");
        check(io.github.foredayner.aibnf.ai.AiOrder.fromGzip(new byte[] { 1, 2, 3 }) == null, "junk is not an order");

        // Only operators may order (the same check as /aibuild).
        ServerPlayer guest = context.makeMockServerPlayerInLevel();
        check(!io.github.foredayner.aibnf.network.AiNetworking.allowed(guest), "a player who is not an operator may not order");
        ServerPlayer player = opPlayer(context, context.absolutePos(new BlockPos(1, 1, 1)), 0f);
        check(io.github.foredayner.aibnf.network.AiNetworking.allowed(player), "an operator may");

        // 고쳐서 주문: the AI gets the old script and only the change.
        io.github.foredayner.aibnf.ai.AiPrompt base = io.github.foredayner.aibnf.ai.AiController.gearPrompt("푸른 검", io.github.foredayner.aibnf.content.GearKind.SWORD);
        io.github.foredayner.aibnf.ai.AiPrompt revise = io.github.foredayner.aibnf.ai.AiController.revisePrompt(base, "ai.addPart('#0000ff', 0, 0, 0, 1, 1, 1) // 100%",
            "칼날을 빨갛게");
        check(revise.user().contains("ai.addPart('#0000ff', 0, 0, 0, 1, 1, 1) // 100%") && revise.user().contains("칼날을 빨갛게"),
            "the old script and the change are in the request");
        check(revise.user().indexOf("CHANGES AN EARLIER DESIGN") < revise.user().lastIndexOf("Write the Groovy script"),
            "before the closing instruction");

        // A kept design keeps its order and script, and the world can give it back by id.
        BuildPlan plan = Demo.plan(context.getLevel(), player.blockPosition(), player, Demo.LED_SWORD, true);
        BuildRecord record = BuildRecord.create("LED 검", "TEST", "script", plan);
        record.kind = "gear";
        record.gear = "sword";
        record.fxIdle = "LED처럼 색이 흐름";
        record.motion = "slash";
        record.script = Demo.LED_SWORD;
        io.github.foredayner.aibnf.ai.build.SharedHistory.save(context.getLevel().getServer(), record);
        BuildRecord kept = io.github.foredayner.aibnf.ai.build.SharedHistory.get(context.getLevel().getServer(), record.id);
        check(kept != null && kept.revisable() && "slash".equals(kept.motion) && "LED처럼 색이 흐름".equals(kept.fxIdle),
            "the kept record has its order and script");
        check(!BuildRecord.fromJson("{\"plan\":{\"ops\":[]}}").revisable(), "older records cannot be revised");
        io.github.foredayner.aibnf.ai.build.SharedHistory.delete(context.getLevel().getServer(), record.id);

        // Colour waves are recorded on the item; every held weapon and tool takes a motion (not bows or worn gear).
        BuildPlan.Anim wave = plan.anims.stream().filter(a -> "color".equals(a.type)).findFirst().orElse(null);
        check(wave != null && wave.colors.length == 4 && "down".equals(wave.flow), "the colour wave is recorded");
        check(io.github.foredayner.aibnf.content.GearMotions.applies(io.github.foredayner.aibnf.content.GearKind.SPEAR)
            && io.github.foredayner.aibnf.content.GearMotions.applies(io.github.foredayner.aibnf.content.GearKind.PICKAXE)
            && !io.github.foredayner.aibnf.content.GearMotions.applies(io.github.foredayner.aibnf.content.GearKind.BOW)
            && !io.github.foredayner.aibnf.content.GearMotions.applies(io.github.foredayner.aibnf.content.GearKind.HELMET), "motions for held weapons and tools");
        context.succeed();
    }

    /** A keyboard bow: letters (shot text) taken in turn, and a bow with two shapes shooting both. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void bowShootsLettersAndSeveralShapes(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        net.minecraft.world.item.ItemStack keys = bowWith(context, player, origin,
            "ai.shot([text: 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', order: 'cycle', facing: 'fixed'])\n");
        check(io.github.foredayner.aibnf.content.AibArrowEntity.choices(keys) == 26, "26 letters to shoot");
        StringBuilder spelled = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            var a = (io.github.foredayner.aibnf.content.AibArrowEntity) ((io.github.foredayner.aibnf.content.GearBowItem) keys.getItem()).createProjectile(world, player,
                keys, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), false);
            spelled.append((char) ('A' + a.variant()));
        }
        check("ABC".equals(spelled.toString()), "in turn: " + spelled);
        BuildPlan two = Demo.plan(world, origin, player, "ai.addPart('oak_planks', -0.05, -0.6, -0.05, 0.1, 1.2, 0.1)\n"
            + "ai.arrowStart(1)\nai.addSphere('#ff4080', 0, 0.3, 0, 0.2)\nai.arrowEnd()\n"
            + "ai.arrowStart(2)\nai.addPart('#ffd030', -0.15, 0.15, -0.15, 0.3, 0.3, 0.3)\nai.arrowEnd()\n", true);
        check(two.arrowShapes() == 2, "two arrow shapes, got " + two.arrowShapes());
        check(io.github.foredayner.aibnf.ai.AiController.effectProblem(two, io.github.foredayner.aibnf.content.GearKind.BOW, "하트와 별", "") == null,
            "shapes alone answer the arrow line");
        context.succeed();
    }

    private static net.minecraft.world.item.ItemStack gearWith(GameTestHelper context, ServerPlayer player, BlockPos origin, String kind,
                                                       String script) {
        BuildPlan plan = Demo.plan(context.getLevel(), origin, player, script, true);
        BuildRecord record = BuildRecord.create(kind + " test", "TEST", "script", plan);
        record.kind = "gear";
        record.gear = kind;
        return io.github.foredayner.aibnf.ai.build.GearItems.stackFor(record);
    }

    /** A hurting shockwave: the golem beside the one hit is hurt (by at most half), the one hit is not hurt again. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void hurtingEffectsSpareTheOneHit(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        net.minecraft.world.item.ItemStack sword = gearWith(context, player, origin, "sword",
            "ai.addPart('iron_block', -0.04, 0, -0.04, 0.08, 1.2, 0.08)\n"
                + "ai.effect('attack', [form: 'shockwave', size: 3, width: 0.4, damage: 0.5, start: 'target', ticks: 10])\n"
                + "ai.effect('attack', [shape: 'burst', size: 2, damage: 0.4, start: 'target'])\n");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, sword);
        var hit = context.spawn(net.minecraft.world.entity.EntityType.IRON_GOLEM, new BlockPos(1, 1, 4));
        var beside = context.spawn(net.minecraft.world.entity.EntityType.IRON_GOLEM, new BlockPos(3, 1, 4));
        hit.setNoAi(true);
        beside.setNoAi(true);
        double weapon = io.github.foredayner.aibnf.ai.build.EffectDamage.weaponDamage(player);
        io.github.foredayner.aibnf.ai.build.GearEffects.onHit(sword, hit, player);
        check(io.github.foredayner.aibnf.ai.build.EffectDamage.pending() >= 2, "the hurting layers wait for the swing");
        context.runAfterDelay(30, () -> {
            check(hit.getHealth() == hit.getMaxHealth(), "the one hit directly is not hurt by its effects");
            float lost = beside.getMaxHealth() - beside.getHealth();
            check(lost > 0, "the golem beside it is hurt");
            check(lost <= weapon * 0.5 + 0.01, "by at most half the weapon's damage (" + lost + " of " + weapon + ")");
            context.succeed();
        });
    }

    /** Extra projectiles: a fan of three with a bow shot (half damage, no pickup), and a wave sent with a sword's swing. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void extraProjectilesGoWithShotsAndSwings(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        net.minecraft.world.item.ItemStack bow = bowWith(context, player, origin,
            "ai.shot([extra: [[count: 3, path: 'spread', angle: 20], [count: 2, path: 'spiral']]])\n");
        var main = (io.github.foredayner.aibnf.content.AibArrowEntity) ((io.github.foredayner.aibnf.content.GearBowItem) bow.getItem()).createProjectile(world, player, bow,
            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), false);
        main.moveTo(origin.getX() + 0.5, origin.getY() + 1.5, origin.getZ() + 0.5, 0, 0);
        main.setDeltaMovement(0, 0.2, 0.6);
        world.addFreshEntity(main);
        net.minecraft.world.item.ItemStack sword = gearWith(context, player, origin, "sword",
            "ai.addPart('iron_block', -0.04, 0, -0.04, 0.08, 1.2, 0.08)\n"
                + "ai.arrowStart(1)\nai.addPart('#a0e0ff', -0.5, 0, -0.05, 1, 0.2, 0.1)\nai.arrowEnd()\n"
                + "ai.shot([extra: [[count: 1, path: 'trail']], gravity: false, hit: 'vanish'])\n");
        check(io.github.foredayner.aibnf.ai.build.GearEffects.of(sword).shot != null, "a sword keeps the projectiles it sends");
        io.github.foredayner.aibnf.ai.build.ShotExtras.fromSwing(world, player, sword, io.github.foredayner.aibnf.ai.build.GearEffects.of(sword).shot, null, 0);
        context.runAfterDelay(6, () -> {
            java.util.List<io.github.foredayner.aibnf.content.AibArrowEntity> extras = world.getEntitiesOfClass(io.github.foredayner.aibnf.content.AibArrowEntity.class,
                new net.minecraft.world.phys.AABB(origin).inflate(16), io.github.foredayner.aibnf.content.AibArrowEntity::isExtra);
            long fromBow = extras.stream().filter(a -> a.bow().getItem() instanceof net.minecraft.world.item.BowItem).count();
            long fromSword = extras.size() - fromBow;
            check(fromBow == 5, "three in a fan and two spiralling, got " + fromBow);
            check(fromSword == 1, "the sword sent its wave, got " + fromSword);
            check(extras.stream().allMatch(a -> a.pickup != net.minecraft.world.entity.projectile.AbstractArrow.Pickup.ALLOWED),
                "extras cannot be picked up");
            context.succeed();
        });
    }

    /** A beam with three arrows curving in: they go over the top (never into the ground), all hurt, and none is left. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120)
    public void beamExtrasCurveInHurtAndVanish(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        net.minecraft.world.item.ItemStack bow = bowWith(context, player, origin,
            "ai.shot([kind: 'beam', extra: [[count: 3, path: 'arc']]])\n");
        var golem = context.spawn(net.minecraft.world.entity.EntityType.IRON_GOLEM, new BlockPos(1, 1, 7));
        golem.setNoAi(true);
        io.github.foredayner.aibnf.ai.build.Spark.Shot shot = io.github.foredayner.aibnf.ai.build.GearEffects.of(bow).shot;
        for (int i = 0; i < 3; i++) {
            net.minecraft.world.phys.Vec3[] go = io.github.foredayner.aibnf.ai.build.ShotExtras.startForTests(shot.extras.get(0), i, net.minecraft.world.phys.Vec3.ZERO, new net.minecraft.world.phys.Vec3(0, 0, 1.5));
            check(go[1].y >= -1e-6, "arc " + i + " leaves over the top or to the side, not down: " + go[1]);
        }
        io.github.foredayner.aibnf.content.GearBowItem.fireBeam(world, player, bow, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), 1.0F, shot);
        context.runAfterDelay(60, () -> {
            float lost = golem.getMaxHealth() - golem.getHealth();
            // The beam alone does 6-10; three extras at half add 9 more.
            check(lost >= 13, "the extras hurt too, despite the hit just before (lost " + lost + ")");
            long left = world.getEntitiesOfClass(io.github.foredayner.aibnf.content.AibArrowEntity.class, new net.minecraft.world.phys.AABB(origin).inflate(20),
                io.github.foredayner.aibnf.content.AibArrowEntity::isExtra).size();
            check(left == 0, "no extra is left stuck or hanging, got " + left);
            context.succeed();
        });
    }

    /** A bubble wand: a big shot that flies straight (no gravity) and pops where it hits. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
    public void bowBubbleFliesStraightAndPops(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        net.minecraft.world.item.ItemStack bow = bowWith(context, player, origin,
            "ai.shot([facing: 'fixed', hit: 'vanish', gravity: false, size: 1.6, color: '#c0f0ff'])\n");
        io.github.foredayner.aibnf.ai.build.Spark.Shot shot = io.github.foredayner.aibnf.ai.build.GearEffects.of(bow).shot;
        check(shot != null && "fixed".equals(shot.facing) && shot.vanishes() && !shot.gravity, "the shot is kept on the bow");
        var aib = (io.github.foredayner.aibnf.content.AibArrowEntity) ((io.github.foredayner.aibnf.content.GearBowItem) bow.getItem()).createProjectile(world, player, bow,
            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), false);
        check(Math.abs(aib.getBbWidth() - 0.8F) < 0.01F, "a 1.6-block shot has a 0.8 box, got " + aib.getBbWidth());
        world.setBlockAndUpdate(context.absolutePos(new BlockPos(1, 3, 6)), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        double y0 = origin.getY() + 2;
        aib.moveTo(origin.getX() + 0.5, y0, origin.getZ() + 0.5, 0, 0);
        aib.setDeltaMovement(0, 0, 0.4);
        world.addFreshEntity(aib);
        context.runAfterDelay(5, () -> check(Math.abs(aib.getY() - y0) < 0.01, "no gravity: it flies straight, y " + aib.getY()));
        context.runAfterDelay(40, () -> {
            check(aib.hasLanded() && aib.isRemoved(), "it hit the stone and vanished");
            context.succeed();
        });
    }

    /** A beam bow: the ray stops at the first mob (never goes through) and hurts it like an arrow. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void bowBeamStopsAtTheFirstMob(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f); // looking south (+z)
        net.minecraft.world.item.ItemStack bow = bowWith(context, player, origin,
            "ai.shot([kind: 'beam', color: '#ff4040', width: 0.2, ticks: 6])\n");
        io.github.foredayner.aibnf.ai.build.Spark.Shot shot = io.github.foredayner.aibnf.ai.build.GearEffects.of(bow).shot;
        check(shot != null && shot.beam(), "a beam shot");
        var near = context.spawn(net.minecraft.world.entity.EntityType.IRON_GOLEM, new BlockPos(1, 1, 4));
        var far = context.spawn(net.minecraft.world.entity.EntityType.IRON_GOLEM, new BlockPos(1, 1, 7));
        near.setNoAi(true);
        far.setNoAi(true);
        var target = io.github.foredayner.aibnf.content.GearBowItem.beamTarget(world, player);
        check(target instanceof net.minecraft.world.phys.EntityHitResult hit && hit.getEntity() == near,
            "the beam reaches the nearer golem first, got " + target);
        io.github.foredayner.aibnf.content.GearBowItem.fireBeam(world, player, bow, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), 1.0F, shot);
        check(near.getHealth() < near.getMaxHealth(), "the first golem is hurt");
        check(far.getHealth() == far.getMaxHealth(), "the one behind it is not (no piercing)");
        // An invisible beam hits just the same.
        net.minecraft.world.item.ItemStack hidden = bowWith(context, player, origin, "ai.shot([kind: 'beam', opacity: 0])\n");
        io.github.foredayner.aibnf.ai.build.Spark.Shot invisible = io.github.foredayner.aibnf.ai.build.GearEffects.of(hidden).shot;
        check(invisible.opacity == 0, "an invisible beam is kept");
        float before = near.getHealth();
        near.invulnerableTime = 0;
        io.github.foredayner.aibnf.content.GearBowItem.fireBeam(world, player, hidden, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), 1.0F,
            invisible);
        check(near.getHealth() < before || near.isDeadOrDying(), "the invisible beam hurts too");
        check(far.getHealth() == far.getMaxHealth(), "and stops at the first golem too");
        context.succeed();
    }

    /**
     * The API other mods use: a building designed for a site (front on z = -1) is checked against
     * the site and its marked spots, then placed turned so its front faces east, with the marked
     * spots reported in world positions.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void apiPlacesASiteBuildingTurnedWithItsMarks(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 180f); // the design frame looks north
        BuildPlan plan = Demo.plan(world, origin, player,
            "ai.placeBox(0, 0, -6, 5, 3, 5, 'oak_planks')\n"
                + "ai.placeBlock(2, 0, -1, 'oak_door[facing=south,half=lower]')\n"
                + "ai.placeBlock(2, 1, -1, 'oak_door[facing=south,half=upper]')\n"
                + "ai.placeBlock(2, 1, -4, 'bookshelf')\n"
                + "ai.mark('clue:diary', 2, 1, -4)\n");
        check(plan.marks.size() == 1 && "clue:diary".equals(plan.marks.get(0).name), "the mark is recorded");
        io.github.foredayner.aibnf.api.AiBuildApi.Site site = new io.github.foredayner.aibnf.api.AiBuildApi.Site(6, 7, 8);
        check(io.github.foredayner.aibnf.api.AiBuildApi.siteProblemForTests(plan, site) == null, "it fits the site");
        check(io.github.foredayner.aibnf.api.AiBuildApi.siteProblemForTests(plan, new io.github.foredayner.aibnf.api.AiBuildApi.Site(3, 7, 8)) != null,
            "a narrower site is refused");
        check(io.github.foredayner.aibnf.api.AiBuildApi.missingMarksForTests(plan, java.util.List.of("clue:diary")) == null, "the wanted mark is there");
        check(io.github.foredayner.aibnf.api.AiBuildApi.missingMarksForTests(plan, java.util.List.of("npc:mayor")) != null, "a missing mark is reported");

        io.github.foredayner.aibnf.config.AiBuilderConfig.get().ticksPerBlock = 1;
        BlockPos siteMin = context.absolutePos(new BlockPos(1, 1, 1));
        var placed = io.github.foredayner.aibnf.api.AiBuildApi.placeBuilding(world, plan, siteMin, site, "east", "aib_api_test",
            java.util.UUID.randomUUID(), null);
        check(placed.min().getX() == siteMin.getX() && placed.min().getZ() == siteMin.getZ(), "the footprint starts at the site corner");
        int[] size = io.github.foredayner.aibnf.api.AiBuildApi.footprint(site, "east");
        check(placed.max().getX() - placed.min().getX() + 1 == size[0] && placed.max().getZ() - placed.min().getZ() + 1 == size[1],
            "the footprint is turned: " + size[0] + "x" + size[1]);
        BlockPos diary = placed.marks().get("clue:diary").get(0);
        check(world.getBlockState(diary).is(Blocks.BOOKSHELF), "the marked spot is where the script put the bookshelf");
        int[] d = BuildPlan.rotate(2, -1, placed.turns());
        BlockPos door = placed.origin().offset(d[0], 0, d[1]);
        check(world.getBlockState(door).is(Blocks.OAK_DOOR), "the door was placed");
        check(door.getX() == placed.max().getX(), "the front (door) is on the east side");
        check(world.getBlockState(door).getValue(net.minecraft.world.level.block.DoorBlock.FACING) == Direction.EAST, "the door turned east");
        context.succeed();
    }

    /** 소품: 안함 — a design with colours or library furniture is sent back; one of blocks passes. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void blocksOnlyOrdersRefuseColoursAndFurniture(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        BuildPlan painted = Demo.plan(world, origin, player, Demo.PAINTED);
        check(io.github.foredayner.aibnf.ai.AiController.blocksOnlyProblemForTests(painted) != null, "colours are refused");
        BuildPlan room = Demo.plan(world, origin, player, "ai.placeFloor(0, -1, 0, 4, 4, 'stone')\nai.prop('sofa', 0, 0, 2, 'north')\n");
        check(io.github.foredayner.aibnf.ai.AiController.blocksOnlyProblemForTests(room) != null, "library furniture is refused");
        BuildPlan blocks = Demo.plan(world, origin, player, Demo.APPLE);
        check(io.github.foredayner.aibnf.ai.AiController.blocksOnlyProblemForTests(blocks) == null, "a design of blocks passes");
        io.github.foredayner.aibnf.ai.AiOrder order = io.github.foredayner.aibnf.ai.AiOrder.fromJson("{\"prompt\":\"x\",\"blocksOnly\":true}");
        check(order != null && order.blocksOnly, "the order carries 소품: 안함");
        context.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void reviewRejectsBadScriptsBeforeRunning(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 1));
        ServerPlayer player = opPlayer(context, origin, 0f);
        try {
            Demo.plan(world, origin, player, "ai.placeBox(0,0,0,'stone')");
            throw new GameTestAssertException("a wrong argument count should be rejected");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().contains("placeBox got 4"), expected.getMessage());
        }
        context.succeed();
    }

    /**
     * Two operators build at the same time with slow placement. Each queued command must still run
     * as its own player at its own spot, and undo must stop only the undoing player's build.
     */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
    public void twoPlayersBuildAtOnceWithoutMixingUp(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos a = context.absolutePos(new BlockPos(2, 1, 7));
        BlockPos b = context.absolutePos(new BlockPos(7, 1, 7));
        ServerPlayer alice = opPlayer(context, a, 180f);
        ServerPlayer bob = opPlayer(context, b, 180f);
        check(!alice.getUUID().equals(bob.getUUID()), "two different players");
        BuildPlan planA = Demo.plan(world, a, alice, SMALL);
        BuildPlan planB = Demo.plan(world, b, bob, SMALL);
        BuildPlan planC = Demo.plan(world, a, alice, SMALL);

        io.github.foredayner.aibnf.config.AiBuilderConfig.get().ticksPerBlock = 2;
        // Alice starts, then Bob starts before Alice's commands have run (this used to make
        // Alice's remaining commands run as Bob).
        UndoService.capture(alice, planA, a, 0, "aib_twoA", "A");
        io.github.foredayner.aibnf.ai.api.MinecraftAI.init(world, a, alice.getYRot(), alice.getXRot(), alice);
        io.github.foredayner.aibnf.ai.api.MinecraftAI.executePlan(planA, a, 0, "aib_twoA", "A");
        UndoService.capture(bob, planB, b, 0, "aib_twoB", "B");
        io.github.foredayner.aibnf.ai.api.MinecraftAI.init(world, b, bob.getYRot(), bob.getXRot(), bob);
        io.github.foredayner.aibnf.ai.api.MinecraftAI.executePlan(planB, b, 0, "aib_twoB", "B");
        check(world.getBlockState(a.offset(0, 0, -4)).isAir() && world.getBlockState(b.offset(0, 0, -4)).isAir(),
            "slow placement has not run yet");
        // Alice undoes right away: her build stops, Bob's keeps going.
        UndoService.undo(alice);
        check(io.github.foredayner.aibnf.ai.build.BuildTaskQueue.pendingCount() > 0, "Bob's build is still queued");

        context.runAtTickTime(40, () -> {
            check(world.getBlockState(b.offset(0, 0, -4)).is(Blocks.STONE_BRICKS), "Bob's box was built at Bob's spot");
            check(world.getBlockState(b.offset(1, 2, -3)).is(Blocks.OAK_STAIRS), "Bob's stairs too");
            check(world.getBlockState(a.offset(0, 0, -4)).isAir(), "Alice's cancelled build did not appear");
            // Now both build at once again; both finish, each at their own place.
            UndoService.capture(alice, planC, a, 0, "aib_twoC", "C");
            io.github.foredayner.aibnf.ai.api.MinecraftAI.init(world, a, alice.getYRot(), alice.getXRot(), alice);
            io.github.foredayner.aibnf.ai.api.MinecraftAI.executePlan(planC, a, 0, "aib_twoC", "C");
            io.github.foredayner.aibnf.ai.api.MinecraftAI.init(world, b, bob.getYRot(), bob.getXRot(), bob);
        });
        context.runAtTickTime(80, () -> {
            check(world.getBlockState(a.offset(0, 0, -4)).is(Blocks.STONE_BRICKS), "Alice's second build finished");
            check(world.getBlockState(a.offset(1, 2, -3)).is(Blocks.OAK_STAIRS), "with its stairs");
            io.github.foredayner.aibnf.config.AiBuilderConfig.get().ticksPerBlock = 1;
            context.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void onlyOperatorsCanUseTheWorkshop(GameTestHelper context) {
        ServerPlayer guest = context.makeMockServerPlayerInLevel();
        check(!io.github.foredayner.aibnf.network.AiNetworking.allowed(guest), "a non-operator is turned away");
        ServerPlayer op = opPlayer(context, context.absolutePos(new BlockPos(1, 1, 1)), 0f);
        check(io.github.foredayner.aibnf.network.AiNetworking.allowed(op), "an operator may use it");
        var root = context.getLevel().getServer().getCommands().getDispatcher().getRoot().getChild("aibuild");
        check(root != null, "/aibuild exists");
        check(!root.canUse(guest.createCommandSourceStack()), "/aibuild is hidden from non-operators");
        check(root.canUse(op.createCommandSourceStack()), "/aibuild works for operators");
        context.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void blueprintPaperBuildsWhereClicked(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(4, 1, 6));
        ServerPlayer player = opPlayer(context, origin, 180f); // facing north
        BuildPlan plan = Demo.plan(world, origin, player, SMALL);
        BuildRecord record = BuildRecord.create("blueprint", "TEST", "script", plan);
        io.github.foredayner.aibnf.config.AiBuilderConfig.get().ticksPerBlock = 1;

        io.github.foredayner.aibnf.ai.build.BlueprintStore.give(player, record);
        net.minecraft.world.item.ItemStack paper = net.minecraft.world.item.ItemStack.EMPTY;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (io.github.foredayner.aibnf.ai.build.BlueprintStore.idOf(player.getInventory().getItem(i)) != null) {
                paper = player.getInventory().getItem(i);
            }
        }
        check(!paper.isEmpty(), "the player got a blueprint paper");
        check(record.id.equals(io.github.foredayner.aibnf.ai.build.BlueprintStore.idOf(paper)), "paper points at the record");

        BlockPos target = origin.offset(0, 0, -2);
        check(io.github.foredayner.aibnf.ai.build.BlueprintStore.use(player, paper, target.below(), Direction.NORTH), "side click handled");
        check(world.getBlockState(target).isAir(), "clicking the side of a block builds nothing");
        check(io.github.foredayner.aibnf.ai.build.BlueprintStore.use(player, paper, target.below(), Direction.UP), "blueprint use handled");
        // The middle of the box's near (south) edge lands on the target; the box runs north from it.
        check(world.getBlockState(target).is(Blocks.STONE_BRICKS), "near edge sits on the clicked spot");
        check(world.getBlockState(target.offset(-1, 0, -2)).is(Blocks.STONE_BRICKS), "far corner north of it");
        check(world.getBlockState(target.offset(0, 0, 1)).isAir(), "nothing behind the clicked spot");
        check(!paper.isEmpty(), "creative players keep the paper");
        UndoService.undo(player);
        check(world.getBlockState(target).isAir(), "undo removes a blueprint build too");
        context.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void objectItemSitsOnTheClickedBlockAndMinesBack(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = opPlayer(context, origin, 0f); // facing south
        BuildRecord record = BuildRecord.create("apple", "TEST", "script", Demo.plan(world, origin, player, Demo.APPLE));
        record.icon = new int[16 * 16];
        record.icon[200] = 0xFFCC2222;

        io.github.foredayner.aibnf.ai.build.BlueprintStore.give(player, record);
        net.minecraft.world.item.ItemStack item = net.minecraft.world.item.ItemStack.EMPTY;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (io.github.foredayner.aibnf.ai.build.ObjectItems.idOf(player.getInventory().getItem(i)) != null) {
                item = player.getInventory().getItem(i);
            }
        }
        check(!item.isEmpty() && item.is(io.github.foredayner.aibnf.content.AibContent.OBJECT_ITEM), "an object comes as an object item");
        check(io.github.foredayner.aibnf.ai.build.BlueprintStore.idOf(item) == null, "not a blueprint paper");
        var data = item.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA).copyTag();
        check(data.getIntArray("aib_icon").length == 256 && data.getIntArray("aib_icon")[200] == 0xFFCC2222, "the icon picture rides on the item");

        // The mock player is always in creative: the item is kept (survival takes one, like blocks).
        BlockPos clicked = origin.offset(0, -1, 3);
        int before = item.getCount();
        check(io.github.foredayner.aibnf.ai.build.ObjectItems.use(player, item, clicked), "placed from the item");
        check(item.getCount() == before, "creative keeps the item");
        net.minecraft.world.item.ItemStack placedFrom = item;

        context.runAfterDelay(60, () -> {
            AABB area = new AABB(clicked).inflate(4);
            var boxes = world.getEntitiesOfClass(io.github.foredayner.aibnf.content.SolidHitboxEntity.class, area, e -> true);
            check(!boxes.isEmpty(), "solid hitboxes placed");
            AABB all = boxes.stream().map(net.minecraft.world.entity.Entity::getBoundingBox).reduce(AABB::minmax).get();
            check(Math.abs(all.minY - (clicked.getY() + 1)) < 0.05, "sits on top of the clicked block: " + all.minY);
            check(Math.abs(all.getCenter().x - (clicked.getX() + 0.5)) < 0.15
                && Math.abs(all.getCenter().z - (clicked.getZ() + 0.5)) < 0.15, "centred over the clicked block: " + all.getCenter());
            check(!world.getEntityCollisions(player, all.deflate(0.02)).isEmpty(), "the object is solid");
            check(boxes.stream().allMatch(b -> b.getTags().contains("aibid_" + record.id)), "hitboxes know which item to drop");

            io.github.foredayner.aibnf.ai.build.ObjectItems.breakObject(player, boxes.get(0).getId(), true); // as in survival
            context.runAfterDelay(2, () -> {
                int left = world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, area,
                    e -> e.getTags().contains("aib")).size();
                check(left == 0, "mining removed every part and hitbox, " + left + " left");
                var drops = world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area, e -> true);
                check(drops.size() == 1 && record.id.equals(io.github.foredayner.aibnf.ai.build.ObjectItems.idOf(drops.get(0).getItem())),
                    "mining drops the object item, got " + drops.size());
                check(placedFrom.getCount() == before, "count unchanged");
                context.succeed();
            });
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void readyMadeEffectsUseRealSoundsAndWorkFromAScript(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = opPlayer(context, origin, 0f);
        for (var e : io.github.foredayner.aibnf.ai.build.EffectPresets.all().entrySet()) {
            for (var s : io.github.foredayner.aibnf.ai.build.EffectPresets.build(e.getKey(), null)) {
                check(s.sound.isEmpty() || net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.containsKey(
                    net.minecraft.resources.ResourceLocation.withDefaultNamespace(s.sound)), e.getKey() + ": no sound " + s.sound);
            }
        }
        BuildPlan plan = Demo.plan(world, origin, player, """
            ai.addCapsule('iron_block', 0, -0.1, 0, 0, 1.2, 0, 0.04)
            ai.preset('attack', 'lightning')
            ai.preset('attack', 'fire_slash', [scale: 1.2, sound: ''])
            ai.preset('idle', 'flame_aura')
            """, true);
        check(plan.fx.attack.size() == io.github.foredayner.aibnf.ai.build.Spark.MAX_ATTACK, "layers up to the limit: " + plan.fx.attack.size());
        check(plan.fx.idle.size() == 2, "the idle preset's two layers");
        boolean wrong = false;
        try {
            Demo.plan(world, origin, player, "ai.addCapsule('iron_block', 0, -0.1, 0, 0, 1.2, 0, 0.04)\nai.preset('idle', 'holy')\n", true);
        } catch (RuntimeException expected) {
            wrong = true;
        }
        check(wrong, "an attack preset is refused for 'idle'");
        context.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 600)
    public void anObjectStillBeingPlacedCannotBeMinedAndRemovingItStopsIt(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = opPlayer(context, origin, 0f);
        // 64 small cubes: placed 8 at a time, so it takes several ticks to appear.
        String cubes = "for (int i = 0; i < 8; i++) {\n for (int j = 0; j < 8; j++) {\n"
            + "  ai.addRoundBox('red_concrete', i * 0.3, 0, j * 0.3, 0.2, 0.2, 0.2, 0.02)\n }\n}\n";
        BuildRecord record = BuildRecord.create("cubes", "TEST", "script", Demo.plan(world, origin, player, cubes));
        check(record.plan.parts.size() > 40, "an object of several batches: " + record.plan.parts.size());
        io.github.foredayner.aibnf.ai.build.BlueprintStore.give(player, record);
        net.minecraft.world.item.ItemStack item = net.minecraft.world.item.ItemStack.EMPTY;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (io.github.foredayner.aibnf.ai.build.ObjectItems.idOf(player.getInventory().getItem(i)) != null) {
                item = player.getInventory().getItem(i);
            }
        }
        BlockPos clicked = origin.offset(0, -1, 3);
        // Placed through the queue a batch at a time (other tests may have left it placing at once).
        io.github.foredayner.aibnf.config.AiBuilderConfig.get().ticksPerBlock = 2;
        check(io.github.foredayner.aibnf.ai.build.ObjectItems.use(player, item, clicked), "placed from the item");
        AABB area = new AABB(clicked).inflate(4);
        // The build queue is shared with the other tests running alongside, so wait for this one to start.
        whenTrue(context, 100, () -> !world.getEntitiesOfClass(io.github.foredayner.aibnf.content.SolidHitboxEntity.class, area, e -> true).isEmpty(),
            "the hitboxes come first", () -> {
            var boxes = world.getEntitiesOfClass(io.github.foredayner.aibnf.content.SolidHitboxEntity.class, area, e -> true);
            String tag = io.github.foredayner.aibnf.ai.build.ObjectService.objectTag(boxes.get(0));
            check(io.github.foredayner.aibnf.ai.build.ObjectBuilds.building(tag), "it is still being placed");
            io.github.foredayner.aibnf.ai.build.ObjectItems.breakObject(player, boxes.get(0).getId(), true);
            check(!boxes.get(0).isRemoved(), "it cannot be mined while being placed");
            check(world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area, e -> true).isEmpty(), "and nothing drops");
            io.github.foredayner.aibnf.ai.build.ObjectService.removeByTag(player, tag); // Delete / the nearby list while it is placed
            context.runAfterDelay(40, () -> {
                int left = world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, area, e -> e.getTags().contains(tag)).size();
                check(left == 0, "the parts still waiting were not placed, " + left + " left");
                check(!io.github.foredayner.aibnf.ai.build.ObjectBuilds.building(tag), "no longer being placed");
                context.succeed();
            });
        });
    }

    /** Runs {@code then} on the first tick {@code ready} holds; fails after {@code ticks} ticks without it. */
    private static void whenTrue(GameTestHelper context, int ticks, java.util.function.BooleanSupplier ready, String what, Runnable then) {
        context.runAfterDelay(1, () -> {
            if (ready.getAsBoolean()) {
                then.run();
            } else {
                check(ticks > 1, what);
                whenTrue(context, ticks - 1, ready, what, then);
            }
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void placedBuildsShowTheirFrontToThePlayer(GameTestHelper context) {
        ServerLevel world = context.getLevel();
        BlockPos origin = context.absolutePos(new BlockPos(1, 1, 4));
        ServerPlayer player = opPlayer(context, origin, 0f); // designed facing south: door on the near side
        BuildPlan plan = Demo.plan(world, origin, player, Demo.HOUSE);
        check("south".equals(plan.facing), "designed facing south, got " + plan.facing);
        BuildRecord record = BuildRecord.create("house", "TEST", "script", plan);
        io.github.foredayner.aibnf.config.AiBuilderConfig.get().ticksPerBlock = 1;

        player.setYRot(-90f); // now facing east
        io.github.foredayner.aibnf.ai.build.RebuildService.placeInFront(player, record);
        BlockState door = world.getBlockState(origin.offset(4, 0, 0));
        check(door.is(Blocks.OAK_DOOR), "door on the side nearest the player, got " + door);
        check(door.getValue(net.minecraft.world.level.block.DoorBlock.FACING) == Direction.WEST, "door faces back toward the player: " + door);
        check(world.getBlockState(origin.offset(4, 1, 3)).is(Blocks.STONE_BRICKS), "the house is east of the player");
        UndoService.undo(player);
        context.succeed();
    }
}
