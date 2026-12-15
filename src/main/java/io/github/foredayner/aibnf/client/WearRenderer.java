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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Draws worn AI equipment (helmets, hats, armour, back items, pants, shoes) on players, zombies,
 * armour stands and other biped models, attached to the head, the torso or both legs so it follows
 * their movement. Pants and shoes are modelled for one leg and drawn on both, mirrored.
 *
 * <p>The AI designs with +Y up; entity models have +Y down, so the model is flipped on Y (which
 * also turns its faces inside out, hence a no-cull layer).
 *
 * <p>1.21.4 (Fabric) hooks this in as an armour renderer; on NeoForge it is an extra layer added
 * to every renderer that draws a humanoid model.
 */
public final class WearRenderer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {

    private static final EquipmentSlot[] SLOTS = { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };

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
        for (EquipmentSlot slot : SLOTS) {
            renderSlot(matrices, vertexConsumers, entity.getItemBySlot(slot), slot, light, getParentModel());
        }
    }

    private static void renderSlot(PoseStack matrices, MultiBufferSource vertexConsumers, ItemStack stack, EquipmentSlot slot,
                                   int light, HumanoidModel<?> contextModel) {
        if (!(stack.getItem() instanceof io.github.foredayner.aibnf.content.GearItem gear) || gear.kind().slot != slot) {
            return;
        }
        GearModelRenderer.Model model = GearModelRenderer.modelFor(stack);
        if (model == null || model.parts().isEmpty()) {
            return;
        }
        if (slot == EquipmentSlot.LEGS || slot == EquipmentSlot.FEET) {
            // One leg is modelled with +X on its outer side: the right leg (model -X) is drawn mirrored.
            drawOn(matrices, vertexConsumers, model, light, contextModel.rightLeg, -1.0F);
            drawOn(matrices, vertexConsumers, model, light, contextModel.leftLeg, 1.0F);
            return;
        }
        drawOn(matrices, vertexConsumers, model, light, slot == EquipmentSlot.HEAD ? contextModel.head : contextModel.body, 1.0F);
    }

    private static void drawOn(PoseStack matrices, MultiBufferSource vertexConsumers, GearModelRenderer.Model model, int light,
                               ModelPart bone, float xScale) {
        if (!bone.visible) {
            return;
        }
        matrices.pushPose();
        bone.translateAndRotate(matrices);
        matrices.scale(xScale, -1.0F, 1.0F);
        GearModelRenderer.draw(matrices, vertexConsumers, RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS),
            model, light, OverlayTexture.NO_OVERLAY, true);
        GearModelRenderer.drawAura(matrices, vertexConsumers, model, OverlayTexture.NO_OVERLAY);
        matrices.popPose();
    }
}
