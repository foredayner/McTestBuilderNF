package io.github.foredayner.aibnf.ai.build;

import io.github.foredayner.aibnf.ai.api.MinecraftAI;
import io.github.foredayner.aibnf.network.AiNetworking;
import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Placed objects in the world: every display entity of one object (and its invisible
 * interaction hitbox) shares a tag "aib_<id>_<time>". Removing an object removes all of them.
 */
public final class ObjectService {

    public static final double NEARBY_RADIUS = 48;
    private static final double REACH = 8;
    private static final Pattern TAG = Pattern.compile("^aib_[0-9a-z_]{1,60}$");

    /** One placed object, for the nearby list. */
    public static final class Nearby {
        public String tag;
        public String name;
        public double x;
        public double y;
        public double z;
        public double distance;
        public int parts;
    }

    private ObjectService() {
    }

    /** The object tag on an entity, or null. */
    public static String objectTag(Entity entity) {
        // A building's furniture also carries the building's tag: the piece of furniture is the object.
        for (String t : entity.getTags()) {
            if (t.startsWith("aib_prop_") && TAG.matcher(t).matches()) {
                return t;
            }
        }
        for (String t : entity.getTags()) {
            if (!t.equals("aib_obj") && !t.equals("aib_box") && !t.equals(io.github.foredayner.aibnf.ai.api.MinecraftAI.PASS_TAG) && TAG.matcher(t).matches()) {
                return t;
            }
        }
        return null;
    }

    /** Delete key while aiming at an object's hitbox. */
    public static void removeByEntity(ServerPlayer player, int entityId) {
        Entity target = player.serverLevel().getEntity(entityId);
        if (!(target instanceof Interaction) || objectTag(target) == null
            || !(target.getTags().contains("aib_obj") || target.getTags().contains("aib_box"))) {
            AiNetworking.sendLog(player, "[History] 이건 AI로 놓은 소품이 아니에요.");
            return;
        }
        if (target.distanceToSqr(player) > REACH * REACH) {
            AiNetworking.sendLog(player, "[History] 너무 멀어요. 소품에 더 가까이 가서 지워 주세요.");
            return;
        }
        remove(player, objectTag(target));
    }

    /** "제거" in the nearby list. */
    public static void removeByTag(ServerPlayer player, String tag) {
        if (tag == null || !TAG.matcher(tag).matches()) {
            return;
        }
        remove(player, tag);
    }

    private static void remove(ServerPlayer player, String tag) {
        if (tag == null) {
            return;
        }
        if (!MinecraftAI.canExecuteBuildCommands(player)) {
            AiNetworking.sendLog(player, "[History] 치트(OP 권한 2)가 켜져 있어야 지울 수 있어요.");
            return;
        }
        ServerLevel world = player.serverLevel();
        ObjectBuilds.cancel(tag); // still being placed: its remaining parts are not placed
        AABB area = new AABB(player.blockPosition()).inflate(NEARBY_RADIUS + 16);
        List<Entity> found = world.getEntitiesOfClass(Entity.class, area, e -> e.getTags().contains(tag));
        String name = null;
        for (Entity e : found) {
            if (e instanceof Interaction && e.hasCustomName()) {
                name = e.getCustomName().getString();
            }
            if (e.getTags().contains("aib_box")) {
                clearLights(world, e.getBoundingBox().inflate(1.5));
            }
            e.discard();
        }
        ObjectItems.clearLights(world, found);
        if (found.isEmpty()) {
            AiNetworking.sendLog(player, "[History] 지울 소품을 찾지 못했어요 (이미 지워졌을 수 있어요).");
        } else {
            AiNetworking.sendLog(player, "[History] \"" + (name == null || name.isBlank() ? "소품" : name) + "\"을(를) 지웠어요.");
        }
        sendNearby(player);
    }

    /** A lamp's hidden light block goes with the lamp. */
    private static void clearLights(ServerLevel world, AABB box) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = (int) Math.floor(box.minX); x <= (int) Math.floor(box.maxX); x++) {
            for (int y = (int) Math.floor(box.minY); y <= (int) Math.floor(box.maxY); y++) {
                for (int z = (int) Math.floor(box.minZ); z <= (int) Math.floor(box.maxZ); z++) {
                    if (world.getBlockState(pos.set(x, y, z)).is(net.minecraft.world.level.block.Blocks.LIGHT)) {
                        world.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
    }

    /** List objects near the player (also ones placed before hitboxes existed). */
    public static List<Nearby> nearby(ServerPlayer player) {
        ServerLevel world = player.serverLevel();
        AABB area = new AABB(player.blockPosition()).inflate(NEARBY_RADIUS);
        Map<String, List<Entity>> groups = new LinkedHashMap<>();
        List<Entity> pieces = new ArrayList<>(world.getEntities(EntityType.BLOCK_DISPLAY, area, e -> e.getTags().contains("aib")));
        pieces.addAll(world.getEntities(EntityType.ITEM_DISPLAY, area, e -> e.getTags().contains("aib"))); // painted pieces
        for (Entity e : pieces) {
            String tag = objectTag(e);
            if (tag != null) {
                groups.computeIfAbsent(tag, k -> new ArrayList<>()).add(e);
            }
        }
        Map<String, String> names = new LinkedHashMap<>();
        for (Entity e : world.getEntitiesOfClass(Interaction.class, area, e -> e.getTags().contains("aib_obj"))) {
            String tag = objectTag(e);
            if (tag != null && e.hasCustomName()) {
                names.put(tag, e.getCustomName().getString());
            }
        }
        List<Nearby> out = new ArrayList<>();
        for (Map.Entry<String, List<Entity>> g : groups.entrySet()) {
            Vec3 sum = Vec3.ZERO;
            for (Entity e : g.getValue()) {
                sum = sum.add(e.position());
            }
            Vec3 c = sum.scale(1.0 / g.getValue().size());
            Nearby n = new Nearby();
            n.tag = g.getKey();
            n.name = names.getOrDefault(g.getKey(), "");
            n.x = c.x;
            n.y = c.y;
            n.z = c.z;
            n.distance = Math.sqrt(c.distanceToSqr(player.position()));
            n.parts = g.getValue().size();
            out.add(n);
        }
        out.sort(Comparator.comparingDouble(n -> n.distance));
        return out.size() > 30 ? new ArrayList<>(out.subList(0, 30)) : out;
    }

    public static void sendNearby(ServerPlayer player) {
        AiNetworking.sendNearby(player, new Gson().toJson(nearby(player)));
    }
}
