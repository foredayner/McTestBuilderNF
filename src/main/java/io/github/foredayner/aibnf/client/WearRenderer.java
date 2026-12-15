package io.github.foredayner.aibnf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Draws worn AI equipment (helmets, hats, armour, back items, pants, shoes, and the accessories:
 * gloves, rings, bracelets, belts, necklaces) on players, zombies, armour stands and other biped
 * models, attached to the head, the torso, the legs or the arms so it follows their movement. Pants,
 * shoes and gloves are modelled for one limb and drawn on both, mirrored; rings and bracelets on one hand.
 *
 * <p>The AI designs with +Y up; entity models have +Y down, so the model is flipped on Y (which
 * also turns its faces inside out, hence a no-cull layer).
 *
 * <p>Pieces in Cosmetic Armor Reworked's cosmetic slots and in Curios slots are drawn too (see {@link WornGear}).
 *
 * <p>1.21.4 (Fabric) hooks this in as an armour renderer; on NeoForge it is an extra layer added
 * to every renderer that draws a humanoid model.
 */
public final class WearRenderer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {

    public WearRenderer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    /** Adds the layer to every player skin and every entity renderer with a humanoid model. */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<?> renderer = event.getSkin(skin);
            if (renderer instanceof LivingEntityRenderer living) {
                living.addLayer(new WearRenderer(living));
            }
        }
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            EntityRenderer<?> renderer;
            try {
                renderer = event.getRenderer((EntityType) type);
            } catch (ClassCastException exception) {
                continue;
            }
            if (renderer instanceof LivingEntityRenderer living && living.getModel() instanceof HumanoidModel) {
                living.addLayer(new WearRenderer(living));
            }
        }
    }

    @Override
    public void render(PoseStack matrices, MultiBufferSource vertexConsumers, int light, T entity, float limbSwing,
                       float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        for (WornGear.Piece piece : WornGear.of(entity)) {
            renderPiece(matrices, vertexConsumers, piece, light, getParentModel());
        }
    }

    /** One piece on the body part of its kind (whether it sits in an armour, cosmetic or Curios slot). */
    private static void renderPiece(PoseStack matrices, MultiBufferSource vertexConsumers, WornGear.Piece piece,
                                    int light, HumanoidModel<?> contextModel) {
        GearModelRenderer.Model model = GearModelRenderer.modelFor(piece.stack());
        if (model == null || model.parts().isEmpty()) {
            return;
        }
        switch (piece.kind().wear) {
            case LEGS, FEET -> {
                // One leg is modelled with +X on its outer side: the right leg (model -X) is drawn mirrored.
                drawOn(matrices, vertexConsumers, model, light, contextModel.rightLeg, -1.0F, 0, 0);
                drawOn(matrices, vertexConsumers, model, light, contextModel.leftLeg, 1.0F, 0, 0);
            }
            case ARMS -> {
                drawOnArm(matrices, vertexConsumers, model, light, contextModel, true);
                drawOnArm(matrices, vertexConsumers, model, light, contextModel, false);
            }
            case HAND -> drawOnArm(matrices, vertexConsumers, model, light, contextModel, !piece.secondSlot());
            case HEAD -> drawOn(matrices, vertexConsumers, model, light, contextModel.head, 1.0F, 0, 0);
            default -> drawOn(matrices, vertexConsumers, model, light, contextModel.body, 1.0F, 0, 0);
        }
    }

    /**
     * An arm piece, modelled like a leg (top centre of the arm at (0, 0, 0), +X outward). The arm's
     * pivot is the shoulder joint, 2 pixels below the top of the arm and 1 pixel inside its centre.
     */
    private static void drawOnArm(PoseStack matrices, MultiBufferSource vertexConsumers, GearModelRenderer.Model model,
                                  int light, HumanoidModel<?> contextModel, boolean right) {
        float out = right ? -1.0F : 1.0F;
        drawOn(matrices, vertexConsumers, model, light, right ? contextModel.rightArm : contextModel.leftArm, out,
            out / 16.0F, -2.0F / 16.0F);
    }

    private static void drawOn(PoseStack matrices, MultiBufferSource vertexConsumers, GearModelRenderer.Model model, int light,
                               ModelPart bone, float xScale, float dx, float dy) {
        if (!bone.visible) {
            return;
        }
        matrices.pushPose();
        bone.translateAndRotate(matrices);
        matrices.translate(dx, dy, 0.0F);
        matrices.scale(xScale, -1.0F, 1.0F);
        GearModelRenderer.draw(matrices, vertexConsumers, RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS),
            model, light, OverlayTexture.NO_OVERLAY, true);
        GearModelRenderer.drawAura(matrices, vertexConsumers, model, OverlayTexture.NO_OVERLAY);
        matrices.popPose();
    }
}
