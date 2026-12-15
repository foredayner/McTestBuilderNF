package io.github.foredayner.aibnf.client;

import io.github.foredayner.aibnf.AiBuildAssistantMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.DyedItemColor;

/**
 * Smooth round pieces (BuildPlan.Part shape): a sphere (ellipsoid), a cylinder or a cone, drawn as
 * a fine mesh instead of many small boxes. In the world each is an item display of the mod's
 * "smooth" item, which this renderer draws; equipment and the 3D pictures draw the same mesh.
 * The shape spans -0.5..0.5 on each axis of its piece (sizes come from the scale).
 */
public final class SmoothShapes implements SpecialModelRenderer<SmoothShapes.Look> {

    public static final ResourceLocation TYPE_ID = ResourceLocation.fromNamespaceAndPath(AiBuildAssistantMod.MOD_ID, "smooth_shape");
    private static final ResourceLocation PAINT_SPRITE = ResourceLocation.fromNamespaceAndPath(AiBuildAssistantMod.MOD_ID, "block/paint");
    private static final int STACKS = 14;
    private static final int SLICES = 24;

    /** What a smooth display item shows: its shape, taper and colour. */
    public record Look(String shape, float taper, int argb) {
    }


    @Override
    public Look extractArgument(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag nbt = data == null ? new CompoundTag() : data.copyTag();
        String shape = nbt.getString("aib_shape");
        float taper = nbt.contains("aib_taper") ? nbt.getFloat("aib_taper") : 1;
        DyedItemColor dye = stack.get(DataComponents.DYED_COLOR);
        int rgb = dye == null ? 0xFFFFFF : dye.rgb();
        return new Look(shape.isEmpty() ? "sphere" : shape, taper, 0xFF000000 | rgb);
    }

    @Override
    public void render(Look look, ItemDisplayContext mode, PoseStack matrices, MultiBufferSource vertexConsumers,
                       int light, int overlay, boolean glint) {
        if (look == null) {
            return;
        }
        matrices.pushPose();
        matrices.translate(0.5F, 0.5F, 0.5F); // item models span 0..1; the shape is centred
        draw(matrices.last(), vertexConsumers.getBuffer(Sheets.cutoutBlockSheet()), look.shape(), look.taper(),
            1, 1, 1, look.argb(), light, overlay);
        matrices.popPose();
    }

    static TextureAtlasSprite paintSprite() {
        return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(PAINT_SPRITE);
    }

    /**
     * The shape centred on the current origin, sx x sy x sz big (1 x 1 x 1 when the matrix scales
     * it), in the block-atlas layer (the white paint sprite, tinted).
     */
    static void draw(PoseStack.Pose e, VertexConsumer b, String shape, float taper, float sx, float sy, float sz, int argb,
                     int light, int overlay) {
        TextureAtlasSprite sprite = paintSprite();
        float u = (sprite.getU0() + sprite.getU1()) / 2, v = (sprite.getV0() + sprite.getV1()) / 2;
        if ("cylinder".equals(shape) || "cone".equals(shape)) {
            frustum(e, b, "cylinder".equals(shape) ? 1 : Math.max(0, Math.min(1, taper)), sx, sy, sz, argb, light, overlay, u, v);
        } else {
            sphere(e, b, sx, sy, sz, argb, light, overlay, u, v);
        }
    }

    /** Rings x slices for a big, a middle and a small round piece (blocks across, as drawn). */
    private static final int[][] LOD = { { STACKS, SLICES }, { 9, 16 }, { 6, 10 } };
    /** Unit sphere and circle points per level, worked out once: {x, y, z} per vertex, and {cos, sin} per slice. */
    private static final float[][][] SPHERE = new float[LOD.length][][];
    private static final float[][][] CIRCLE = new float[LOD.length][][];

    static {
        for (int l = 0; l < LOD.length; l++) {
            int st = LOD[l][0], sl = LOD[l][1];
            float[][] pts = new float[(st + 1) * (sl + 1)][];
            for (int i = 0; i <= st; i++) {
                double t = Math.PI * i / st;
                for (int j = 0; j <= sl; j++) {
                    double f = 2 * Math.PI * j / sl;
                    pts[i * (sl + 1) + j] = new float[] { (float) (Math.sin(t) * Math.cos(f)), (float) Math.cos(t), (float) (Math.sin(t) * Math.sin(f)) };
                }
            }
            SPHERE[l] = pts;
            float[][] c = new float[sl + 1][];
            for (int j = 0; j <= sl; j++) {
                double f = 2 * Math.PI * j / sl;
                c[j] = new float[] { (float) Math.cos(f), (float) Math.sin(f) };
            }
            CIRCLE[l] = c;
        }
    }

    /** Which level of detail: by how big the piece really is (its size times the matrix's scale). */
    static int lod(PoseStack.Pose e, float sx, float sy, float sz) {
        org.joml.Vector3f scale = e.pose().getScale(new org.joml.Vector3f());
        float size = Math.max(sx * scale.x, Math.max(sy * scale.y, sz * scale.z));
        return size >= 0.45F ? 0 : size >= 0.14F ? 1 : 2;
    }

    private static void sphere(PoseStack.Pose e, VertexConsumer b, float sx, float sy, float sz, int argb, int light, int overlay,
                               float u, float v) {
        int l = lod(e, sx, sy, sz);
        int st = LOD[l][0], sl = LOD[l][1];
        float[][] unit = SPHERE[l];
        float[][] p = new float[unit.length][];
        float[][] n = new float[unit.length][];
        for (int k = 0; k < unit.length; k++) {
            float x = unit[k][0], y = unit[k][1], z = unit[k][2];
            p[k] = new float[] { x * sx / 2, y * sy / 2, z * sz / 2 };
            // The normal of an ellipsoid: the sphere's, divided by the stretch.
            n[k] = normal(x / sx, y / sy, z / sz);
        }
        for (int i = 0; i < st; i++) {
            for (int j = 0; j < sl; j++) {
                int a = i * (sl + 1) + j, c = a + sl + 1;
                quad(e, b, p[a], n[a], p[c], n[c], p[c + 1], n[c + 1], p[a + 1], n[a + 1], argb, light, overlay, u, v);
            }
        }
    }

    /** An upright cut cone: bottom radius 1/2, top radius taper/2 (a cylinder at taper 1), with its ends closed. */
    private static void frustum(PoseStack.Pose e, VertexConsumer b, float taper, float sx, float sy, float sz, int argb, int light,
                                int overlay, float u, float v) {
        int l = lod(e, sx, sx > sz ? sx : sz, sz);
        int sl = LOD[l][1];
        float[][] circle = CIRCLE[l];
        float hy = sy / 2;
        float slope = (1 - taper) / 2 * Math.max(sx, sz) / Math.max(1e-4F, sy);
        float[] down = { 0, -1, 0 }, up = { 0, 1, 0 };
        float[] cb = { 0, -hy, 0 }, ct = { 0, hy, 0 };
        for (int j = 0; j < sl; j++) {
            float c0 = circle[j][0], s0 = circle[j][1], c1 = circle[j + 1][0], s1 = circle[j + 1][1];
            float[] b0 = { c0 * sx / 2, -hy, s0 * sz / 2 }, b1 = { c1 * sx / 2, -hy, s1 * sz / 2 };
            float[] t0 = { c0 * sx / 2 * taper, hy, s0 * sz / 2 * taper }, t1 = { c1 * sx / 2 * taper, hy, s1 * sz / 2 * taper };
            float[] n0 = normal(c0 / sx, slope / Math.max(sx, sz), s0 / sz), n1 = normal(c1 / sx, slope / Math.max(sx, sz), s1 / sz);
            quad(e, b, b0, n0, t0, n0, t1, n1, b1, n1, argb, light, overlay, u, v);
            // The ends.
            quad(e, b, cb, down, b0, down, b1, down, b1, down, argb, light, overlay, u, v);
            if (taper > 0) {
                quad(e, b, ct, up, t1, up, t0, up, t0, up, argb, light, overlay, u, v);
            }
        }
    }

    private static float[] normal(float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        return l < 1e-6F ? new float[] { 0, 1, 0 } : new float[] { x / l, y / l, z / l };
    }

    /** A quad drawn from both sides (so its winding never hides it). */
    private static void quad(PoseStack.Pose e, VertexConsumer b, float[] p0, float[] n0, float[] p1, float[] n1, float[] p2, float[] n2,
                             float[] p3, float[] n3, int argb, int light, int overlay, float u, float v) {
        vert(e, b, p0, n0, argb, light, overlay, u, v);
        vert(e, b, p1, n1, argb, light, overlay, u, v);
        vert(e, b, p2, n2, argb, light, overlay, u, v);
        vert(e, b, p3, n3, argb, light, overlay, u, v);
        vert(e, b, p3, n3, argb, light, overlay, u, v);
        vert(e, b, p2, n2, argb, light, overlay, u, v);
        vert(e, b, p1, n1, argb, light, overlay, u, v);
        vert(e, b, p0, n0, argb, light, overlay, u, v);
    }

    private static void vert(PoseStack.Pose e, VertexConsumer b, float[] p, float[] n, int argb, int light, int overlay, float u, float v) {
        b.addVertex(e, p[0], p[1], p[2]).setColor(argb).setUv(u, v).setOverlay(overlay).setLight(light).setNormal(e, n[0], n[1], n[2]);
    }
}
