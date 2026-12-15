package io.github.foredayner.aibnf.client;

import io.github.foredayner.aibnf.AiBuildAssistantMod;
import io.github.foredayner.aibnf.ai.build.BuildPlan;
import io.github.foredayner.aibnf.ai.build.BuildRecord;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaternionf;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 3D pictures of saved designs (objects, equipment and buildings), seen from the front-left and
 * above. A picture is drawn once into an image off screen and kept as a texture, so a full 보관함
 * costs no more than flat pictures; pictures not drawn yet are made a few per frame (buildings one
 * at a time) so opening a page never stalls. Objects and equipment can also be drawn live (the
 * detail view, turned with the mouse).
 */
public final class Preview3d {

    /** Pixels of a kept picture (square). */
    public static final int THUMB = 128;
    public static final int BIG = 256;
    /** The usual view: 30 degrees from above, 35 to the side. */
    public static final float PITCH = 30;
    public static final float YAW = 35;
    private static final int MAX_KEPT = 240;
    /** Buildings with more visible blocks than this are drawn from their outermost blocks only. */
    private static final int MAX_BLOCKS = 60_000;
    private static final long FRAME_BUDGET_NS = 6_000_000;

    private record Pending(String key, BuildRecord record, int px) {
    }

    private static final LinkedHashMap<String, ResourceLocation> KEPT = new LinkedHashMap<>(64, 0.75F, true);
    private static final ArrayDeque<Pending> QUEUE = new ArrayDeque<>();
    private static final java.util.Set<String> QUEUED = new java.util.HashSet<>();
    private static int made;

    private Preview3d() {
    }

    /**
     * Draw the kept 3D picture of a design in a screen box, or queue it (and draw nothing yet).
     * {@code px}: THUMB for grid cells, BIG for the detail view.
     */
    public static boolean drawKept(GuiGraphics ctx, BuildRecord record, int x, int y, int size, int px) {
        if (record == null || record.plan == null) {
            return false;
        }
        String key = record.id + "@" + px;
        ResourceLocation id = KEPT.get(key);
        if (id == null) {
            // Asked for this frame: made at its end (pictures of pages no longer shown are not made).
            if (QUEUED.add(key)) {
                QUEUE.add(new Pending(key, record, px));
            }
            return false;
        }
        RenderSystem.enableBlend();
        ctx.blit(id, x, y, size, size, 0, 0, px, px, px, px);
        RenderSystem.disableBlend();
        return true;
    }

    /**
     * Make the pictures the last frame asked for, within this frame's time (at least one); call at
     * the start of each frame, before anything is drawn. The rest are asked for again if still on screen.
     */
    public static void work(GuiGraphics ctx) {
        if (QUEUE.isEmpty()) {
            return;
        }
        long start = System.nanoTime();
        boolean first = true;
        while (!QUEUE.isEmpty() && (first || System.nanoTime() - start < FRAME_BUDGET_NS)) {
            Pending p = QUEUE.poll();
            QUEUED.remove(p.key());
            boolean big = !p.record().plan.isObject() && p.record().plan.ops.size() > 400;
            if (big && !first) {
                QUEUE.addFirst(p); // a big building takes a frame of its own
                QUEUED.add(p.key());
                break;
            }
            first = false;
            long t0 = System.nanoTime();
            try {
                keep(p.key(), render(p.record().plan, p.px()));
                debug("made " + p.key() + " in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
            } catch (RuntimeException e) {
                System.out.println("[ERROR] 3D picture of " + p.record().id + " failed: " + e.getMessage());
                keep(p.key(), null);
            }
        }
        if (!QUEUE.isEmpty()) {
            debug(QUEUE.size() + " left for the next frame");
        }
        // Left for the next frame to ask again (kept here only so tests can finish them).
        MISSED.clear();
        MISSED.addAll(QUEUE);
        QUEUE.clear();
        QUEUED.clear();
    }

    private static final List<Pending> MISSED = new ArrayList<>();

    private static void debug(String s) {
        if (System.getProperty("fabric.client.gametest") != null || Boolean.getBoolean("aib.debug3d")) {
            System.out.println("[3D] " + s);
        }
    }

    /** Forget a design's pictures (deleted or changed). */
    public static void forget(String recordId) {
        for (String key : new ArrayList<>(KEPT.keySet())) {
            if (key.startsWith(recordId + "@")) {
                ResourceLocation id = KEPT.remove(key);
                if (id != null) {
                    Minecraft.getInstance().getTextureManager().release(id);
                }
            }
        }
    }

    private static void keep(String key, NativeImage image) {
        if (image == null) {
            image = new NativeImage(1, 1, true); // nothing to show: an empty picture, not tried again
        }
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(AiBuildAssistantMod.MOD_ID, "preview3d/" + (made++));
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
        KEPT.put(key, id);
        while (KEPT.size() > MAX_KEPT) {
            Map.Entry<String, ResourceLocation> oldest = KEPT.entrySet().iterator().next();
            KEPT.remove(oldest.getKey());
            Minecraft.getInstance().getTextureManager().release(oldest.getValue());
        }
    }

    // ---------------------------------------------------------------- drawing

    /** The design drawn once off screen into a px x px image (transparent around it). */
    static NativeImage render(BuildPlan plan, int px) {
        Minecraft client = Minecraft.getInstance();
        TextureTarget fb = new TextureTarget(px, px, true, Minecraft.ON_OSX);
        com.mojang.blaze3d.pipeline.RenderTarget main = client.mainRenderTarget;
        // The game's render layers draw into "the main buffer": for this picture, that is ours.
        client.mainRenderTarget = fb;
        // A clipped part of the screen (a scrolling list) must not clip the picture.
        boolean scissor = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
        int[] box = new int[4];
        org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_SCISSOR_BOX, box);
        RenderSystem.disableScissor();
        try {
            fb.setClearColor(0, 0, 0, 0);
            fb.clear(Minecraft.ON_OSX);
            fb.bindWrite(true);
            // The screen's own projection stays: it spans the window in GUI units, which now fill this
            // picture, so a px x px drawing is stretched to those units.
            float guiW = client.getWindow().getWidth() / (float) client.getWindow().getGuiScale();
            float guiH = client.getWindow().getHeight() / (float) client.getWindow().getGuiScale();
            MultiBufferSource.BufferSource buffers = client.renderBuffers().bufferSource();
            PoseStack m = new PoseStack();
            m.scale(guiW / px, guiH / px, 1);
            Lighting.setupFor3DItems();
            try {
                if (plan.isObject()) {
                    drawParts(m, buffers, plan, px / 2.0F, px / 2.0F, px, YAW, PITCH, 1);
                } else {
                    drawBuilding(m, buffers, plan, px);
                }
                buffers.endBatch();
            } finally {
                Lighting.setupForFlatItems();
            }
            // Read it back with its transparency (a screenshot would make the background black).
            NativeImage image = new NativeImage(px, px, false);
            RenderSystem.bindTexture(fb.getColorTextureId());
            image.downloadTexture(0, false);
            image.flipY();
            return image;
        } finally {
            client.mainRenderTarget = main;
            fb.destroyBuffers();
            main.bindWrite(true);
            if (scissor) {
                RenderSystem.enableScissor(box[0], box[1], box[2], box[3]);
            }
        }
    }

    /** An object's or equipment's pieces in 3D in a screen box (live: for the detail view, turned by the mouse). */
    public static void drawLive(GuiGraphics ctx, BuildPlan plan, int x, int y, int size, float yaw, float pitch, float zoom) {
        if (plan == null || plan.parts.isEmpty()) {
            return;
        }
        ctx.flush();
        PoseStack m = ctx.pose();
        m.pushPose();
        m.translate(0, 0, 150);
        Lighting.setupFor3DItems();
        drawParts(m, ctx.bufferSource(), plan, x + size / 2.0F, y + size / 2.0F, size, yaw, pitch, zoom);
        ctx.flush();
        Lighting.setupForFlatItems();
        m.popPose();
    }

    /** Pieces centred on (cx, cy), fitted into size, seen from yaw / pitch degrees. */
    private static void drawParts(PoseStack m, MultiBufferSource buffers, BuildPlan plan, float cx, float cy, int size,
                                  float yaw, float pitch, float zoom) {
        double[] b = plan.partBounds();
        float scale = fit(b, size) * zoom;
        m.pushPose();
        m.translate(cx, cy, 0);
        m.scale(scale, -scale, scale);
        m.mulPose(new Quaternionf().rotateX((float) Math.toRadians(pitch)));
        m.mulPose(new Quaternionf().rotateY((float) Math.toRadians(180 + yaw)));
        m.translate((float) -(b[0] + b[3]) / 2, (float) -(b[1] + b[4]) / 2, (float) -(b[2] + b[5]) / 2);
        GearModelRenderer.drawPlan(m, buffers, plan, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        m.popPose();
    }

    /** Blocks per screen pixel so the whole box shows, turned and tilted, inside size. */
    private static float fit(double[] b, int size) {
        double w = b[3] - b[0], h = b[4] - b[1], d = b[5] - b[2];
        double across = Math.sqrt(w * w + d * d);
        double span = Math.max(across, h * 0.87 + across * 0.5);
        return (float) (size * 0.9 / Math.max(0.3, span));
    }

    /** A building's blocks (its outside: blocks with an open side) and its furniture, in the objects' frame. */
    private static void drawBuilding(PoseStack m, MultiBufferSource buffers, BuildPlan plan, int px) {
        // Turned so that the player faced +Z like an object's designer: its front looks back at the viewer.
        int turns = BuildPlan.turnsBetween(plan.facing, "south");
        Map<Long, BlockState> blocks = blocks(plan, turns);
        if (blocks.isEmpty() && (plan.props == null || plan.props.isEmpty())) {
            return;
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long k : blocks.keySet()) {
            int x = kx(k), y = ky(k), z = kz(k);
            minX = Math.min(minX, x); maxX = Math.max(maxX, x);
            minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        }
        if (blocks.isEmpty()) {
            minX = minY = minZ = 0;
            maxX = maxY = maxZ = 1;
        }
        double[] b = { minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1 };
        float scale = fit(b, px);
        m.pushPose();
        m.translate(px / 2.0F, px / 2.0F, 0);
        m.scale(scale, -scale, scale);
        m.mulPose(new Quaternionf().rotateX((float) Math.toRadians(PITCH)));
        m.mulPose(new Quaternionf().rotateY((float) Math.toRadians(180 + YAW)));
        m.translate((float) -(b[0] + b[3]) / 2, (float) -(b[1] + b[4]) / 2, (float) -(b[2] + b[5]) / 2);
        var renderer = Minecraft.getInstance().getBlockRenderer();
        int drawn = 0;
        for (Map.Entry<Long, BlockState> e : blocks.entrySet()) {
            long k = e.getKey();
            int x = kx(k), y = ky(k), z = kz(k);
            if (!open(blocks, x, y, z)) {
                continue; // inside the walls: never seen
            }
            if (++drawn > MAX_BLOCKS) {
                break;
            }
            m.pushPose();
            m.translate(x, y, z);
            renderer.renderSingleBlock(e.getValue(), m, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            m.popPose();
        }
        // Library furniture, where the building puts it.
        if (plan.props != null) {
            for (BuildPlan.Prop prop : plan.props) {
                io.github.foredayner.aibnf.ai.build.PropLibrary.Placed placed;
                try {
                    placed = io.github.foredayner.aibnf.ai.build.PropLibrary.place(prop);
                } catch (RuntimeException ex) {
                    continue;
                }
                if (placed == null) {
                    continue;
                }
                BuildPlan turned = io.github.foredayner.aibnf.ai.api.MinecraftAI.turned(placed.plan(), turns);
                GearModelRenderer.drawPlan(m, buffers, turned, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
        }
        m.popPose();
    }

    private static boolean open(Map<Long, BlockState> blocks, int x, int y, int z) {
        int[][] sides = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 }, { 0, 0, -1 } };
        for (int[] s : sides) {
            BlockState n = blocks.get(key(x + s[0], y + s[1], z + s[2]));
            if (n == null || !n.canOcclude() || !n.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) {
                return true;
            }
        }
        return false;
    }

    /** The blocks a building's commands leave, turned by quarter turns. */
    static Map<Long, BlockState> blocks(BuildPlan plan, int turns) {
        Map<Long, BlockState> out = new HashMap<>();
        Map<String, BlockState> states = new HashMap<>();
        for (BuildPlan.Op op : plan.ops) {
            int[] a = BuildPlan.rotate(op.x1, op.z1, turns);
            int[] c = BuildPlan.rotate(op.x2, op.z2, turns);
            int x0 = Math.min(a[0], c[0]), x1 = Math.max(a[0], c[0]);
            int y0 = Math.min(op.y1, op.y2), y1 = Math.max(op.y1, op.y2);
            int z0 = Math.min(a[1], c[1]), z1 = Math.max(a[1], c[1]);
            boolean air = op.isAir();
            BlockState state = air ? null : states.computeIfAbsent(op.block, s -> parse(s, turns));
            if (!air && state == null) {
                continue;
            }
            String mode = "set".equals(op.kind) ? "replace" : op.mode;
            long volume = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
            if (air && volume > 200_000) {
                final int fx0 = x0, fx1 = x1, fy0 = y0, fy1 = y1, fz0 = z0, fz1 = z1;
                out.keySet().removeIf(k -> kx(k) >= fx0 && kx(k) <= fx1 && ky(k) >= fy0 && ky(k) <= fy1 && kz(k) >= fz0 && kz(k) <= fz1);
                continue;
            }
            boolean shellOnly = "outline".equals(mode) || "hollow".equals(mode) || volume > 200_000;
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        boolean shell = x == x0 || x == x1 || y == y0 || y == y1 || z == z0 || z == z1;
                        long k = key(x, y, z);
                        if (!shell && shellOnly) {
                            if ("hollow".equals(mode)) {
                                out.remove(k);
                            }
                            continue;
                        }
                        if ("keep".equals(mode) && out.containsKey(k)) {
                            continue;
                        }
                        if (air) {
                            out.remove(k);
                        } else {
                            out.put(k, state);
                        }
                    }
                }
            }
        }
        return out;
    }

    private static BlockState parse(String block, int turns) {
        try {
            String turned = io.github.foredayner.aibnf.ai.api.MinecraftAI.turnBlockState(block, turns);
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), turned, false).blockState();
        } catch (Exception e) {
            return null;
        }
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
    }

    private static int kx(long k) { return (int) (k << 1 >> 43); }
    private static int ky(long k) { return (int) (k << 22 >> 43); }
    private static int kz(long k) { return (int) (k << 43 >> 43); }

    /** Tests: how many pictures wait to be made. */
    public static int pendingForTests() {
        return QUEUE.size();
    }

    /** Tests: make every waiting picture now. */
    public static void finishForTests() {
        debug("finishing " + MISSED.size() + " missed and " + QUEUE.size() + " queued");
        List<Pending> all = new ArrayList<>(MISSED);
        all.addAll(QUEUE);
        MISSED.clear();
        QUEUE.clear();
        QUEUED.clear();
        for (Pending p : all) {
            try {
                keep(p.key(), render(p.record().plan, p.px()));
            } catch (RuntimeException e) {
                keep(p.key(), null);
            }
        }
    }
}
