package io.github.foredayner.aibnf.client;

import io.github.foredayner.aibnf.ai.build.Spark;
import io.github.foredayner.aibnf.content.AibArrowEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * Arrows from AI bows: drawn with the arrow shape designed with the bow, or as a normal arrow when
 * the bow has none. The bow's shot settings say how it turns (along its flight, tumbling, or kept
 * upright) and how big it is drawn.
 */
public class AibArrowRenderer extends ArrowRenderer<AibArrowEntity> {

    private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/projectiles/arrow.png");
    /** Tumbling: degrees per tick (about two turns a second). */
    private static final float SPIN = 36.0F;

    /** What one frame draws (1.21.4 keeps this in a render state; here it is filled per frame). */
    public static class State {
        AibArrowEntity entity;
        float partialTick;
        float xRot;
        float yRot;
        GearModelRenderer.Model arrow;
        String facing = "flight";
        float size;
        float box;
        float spin;
        /** A letter shot (the bow's shot text), or null. */
        String letter;
        int color;
        int color2 = -1;
        int axes;
        String model = "";
        float tilt;
        String orient = "";
        float thickness;
    }

    private final Font font;

    public AibArrowRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.font = context.getFont();
    }

    @Override
    public ResourceLocation getTextureLocation(AibArrowEntity entity) {
        return TEXTURE;
    }

    @Override
    public void render(AibArrowEntity entity, float entityYaw, float partialTick, PoseStack matrices,
                       MultiBufferSource vertexConsumers, int light) {
        State state = new State();
        updateRenderState(entity, state, partialTick);
        render(state, matrices, vertexConsumers, light);
    }

    private void updateRenderState(AibArrowEntity entity, State state, float tickDelta) {
        state.entity = entity;
        state.partialTick = tickDelta;
        state.xRot = net.minecraft.util.Mth.lerp(tickDelta, entity.xRotO, entity.getXRot());
        state.yRot = net.minecraft.util.Mth.lerp(tickDelta, entity.yRotO, entity.getYRot());
        GearModelRenderer.Model bow = GearModelRenderer.modelFor(entity.bow());
        state.arrow = bow == null ? null : bow.arrow(entity.variant());
        Spark.Shot shot = entity.shot();
        int[] letters = shot == null ? new int[0] : shot.letters();
        state.letter = letters.length == 0 ? null : new String(Character.toChars(letters[Math.floorMod(entity.variant(), letters.length)]));
        state.color = shot == null ? 0xFFFFFF : shot.color;
        state.color2 = shot == null ? -1 : shot.color2;
        state.axes = entity.axes();
        state.model = shot == null ? "" : shot.model;
        state.tilt = shot == null ? 0 : (float) shot.tilt;
        state.orient = shot == null || shot.orient == null ? "" : shot.orient;
        state.thickness = shot == null ? 0.06F : (float) shot.thickness;
        state.facing = shot == null ? "flight" : shot.facing;
        state.size = shot == null ? 0 : (float) shot.size;
        state.box = shot == null || shot.size <= 0 ? 0 : (float) shot.hitbox();
        if (entity.isFlying()) {
            entity.spin = (entity.tickCount + tickDelta) * SPIN; // it stops turning where it sticks
        }
        state.spin = entity.spin;
    }

    private void render(State state, PoseStack matrices, MultiBufferSource vertexConsumers, int light) {
        if (state.letter != null) {
            renderLetter(state, matrices, vertexConsumers);
            return;
        }
        boolean builtIn = !state.model.isEmpty();
        boolean shape = builtIn || state.arrow != null && !state.arrow.parts().isEmpty();
        float length = builtIn ? 1 : shape ? state.arrow.reach() : 0.5F;
        float k = state.size > 0 && length > 0.05F ? state.size / length : 1;
        matrices.pushPose();
        // A bigger shot has a bigger box: draw it round the box's middle.
        matrices.translate(0, state.box / 2, 0);
        if (shape && (builtIn || state.axes >= 2)) {
            renderFlat(state, matrices, vertexConsumers, light, builtIn, length, k);
            matrices.popPose();
            return;
        }
        if (!shape) {
            matrices.scale(k, k, k);
            super.render(state.entity, state.yRot, state.partialTick, matrices, vertexConsumers, light);
            matrices.popPose();
            return;
        }
        // Same turn as a vanilla arrow (which lies along +X, pointing where it flies); the AI's arrow points up (+Y).
        matrices.mulPose(Axis.YP.rotationDegrees(state.yRot - 90.0F));
        switch (state.facing) {
            case "fixed" -> {
                // Upright as designed, only turned to face the way it goes.
            }
            case "spin" -> {
                matrices.mulPose(Axis.ZP.rotationDegrees(-state.spin));
                matrices.mulPose(Axis.ZP.rotationDegrees(-90.0F));
            }
            default -> {
                matrices.mulPose(Axis.ZP.rotationDegrees(state.xRot));
                matrices.mulPose(Axis.ZP.rotationDegrees(-90.0F));
            }
        }
        matrices.scale(k, k, k);
        matrices.translate(0, -length * ("flight".equals(state.facing) ? 0.6F : 0.5F), 0);
        GearModelRenderer.draw(matrices, vertexConsumers, Sheets.cutoutBlockSheet(), state.arrow, light,
            OverlayTexture.NO_OVERLAY);
        matrices.popPose();
    }

    /**
     * Designs made since flat shapes fly flat: the shape's y points where it flies, its x stays side
     * to side and its z up, so a crescent wave or a shuriken made lying flat flies flat (tilt turns it
     * round its flight). spin = turning flat like a shuriken, tumble = end over end, roll = round its
     * flight, fixed = level, flight = along its flight.
     */
    private void renderFlat(State state, PoseStack matrices, MultiBufferSource vertexConsumers, int light, boolean builtIn,
                            float length, float k) {
        matrices.mulPose(Axis.YP.rotationDegrees(state.yRot - 90.0F));
        switch (state.facing) {
            case "spin" -> matrices.mulPose(Axis.YP.rotationDegrees(-state.spin));
            case "tumble" -> matrices.mulPose(Axis.ZP.rotationDegrees(-state.spin));
            case "fixed" -> {
            }
            default -> matrices.mulPose(Axis.ZP.rotationDegrees(state.xRot));
        }
        // The shape's y along +x (where it flies), its x to the side, its z up.
        matrices.mulPose(Axis.ZP.rotationDegrees(-90.0F));
        matrices.mulPose(Axis.YP.rotationDegrees(-90.0F));
        float roll = state.tilt + ("roll".equals(state.facing) ? state.spin : 0);
        if (roll != 0) {
            matrices.mulPose(Axis.YP.rotationDegrees(roll));
        }
        // Facing the way it goes: the shape's forward (y) turned up, so it shows its face from behind (가로);
        // 세로 turns it a quarter more round its flight, so it spreads up and down.
        if ("vertical".equals(state.orient)) {
            matrices.mulPose(Axis.YP.rotationDegrees(90.0F));
        }
        if ("horizontal".equals(state.orient) || "vertical".equals(state.orient)) {
            matrices.mulPose(Axis.XP.rotationDegrees(90.0F));
        }
        if (builtIn) {
            ProjectileShapes.draw(matrices, vertexConsumers, state.model, state.size > 0 ? state.size : 0.8F, state.color, state.color2,
                state.thickness);
            return;
        }
        matrices.scale(k, k, k);
        matrices.translate(0, -length * ("flight".equals(state.facing) || "roll".equals(state.facing) ? 0.6F : 0.5F), 0);
        GearModelRenderer.draw(matrices, vertexConsumers, Sheets.cutoutBlockSheet(), state.arrow, light,
            OverlayTexture.NO_OVERLAY);
    }

    /**
     * A letter in the game's font, a few layers deep so it has some thickness, lit so it reads in
     * the dark. Upright letters ("fixed") turn to face whoever looks; others turn like an arrow.
     */
    private void renderLetter(State state, PoseStack matrices, MultiBufferSource vertexConsumers) {
        float size = state.size > 0 ? state.size : 0.6F;
        matrices.pushPose();
        matrices.translate(0, Math.max(state.box, 0.5F) / 2, 0);
        switch (state.facing) {
            case "fixed" -> matrices.mulPose(this.entityRenderDispatcher.cameraOrientation());
            case "spin" -> {
                matrices.mulPose(Axis.YP.rotationDegrees(state.yRot - 90.0F));
                matrices.mulPose(Axis.ZP.rotationDegrees(-state.spin));
            }
            default -> {
                matrices.mulPose(Axis.YP.rotationDegrees(state.yRot - 90.0F));
                matrices.mulPose(Axis.ZP.rotationDegrees(state.xRot));
            }
        }
        float k = size / 8.0F; // the font is about 8 pixels high
        matrices.scale(k, -k, k);
        float x = -this.font.width(state.letter) / 2.0F + 0.5F;
        int light = LightTexture.FULL_BRIGHT;
        int front = 0xFF000000 | state.color;
        int side = 0xFF000000 | darker(state.color);
        for (int face = 0; face < 2; face++) {
            matrices.pushPose();
            if (face == 1) {
                matrices.mulPose(Axis.YP.rotationDegrees(180.0F));
            }
            // Back layers first, darker: the letter's thickness.
            for (int layer = 3; layer >= 0; layer--) {
                matrices.pushPose();
                matrices.translate(0, 0, layer * 0.25F);
                this.font.drawInBatch(state.letter, x, -4.0F, layer == 0 ? front : side, false, matrices.last().pose(),
                    vertexConsumers, Font.DisplayMode.NORMAL, 0, light);
                matrices.popPose();
            }
            matrices.popPose();
        }
        matrices.popPose();
    }

    private static int darker(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return ((r * 6 / 10) << 16) | ((g * 6 / 10) << 8) | (b * 6 / 10);
    }
}
