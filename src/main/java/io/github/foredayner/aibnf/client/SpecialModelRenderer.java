package io.github.foredayner.aibnf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * An item drawn by code instead of a baked model (1.21.4 has "special" item models for this;
 * on 1.21.1 {@link AibItemRenderer} calls these from NeoForge's custom item renderer).
 */
public interface SpecialModelRenderer<T> {

    T extractArgument(ItemStack stack);

    void render(T argument, ItemDisplayContext mode, PoseStack matrices, MultiBufferSource vertexConsumers,
                int light, int overlay, boolean glint);
}
