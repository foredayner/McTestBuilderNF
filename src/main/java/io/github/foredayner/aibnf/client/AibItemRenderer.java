package io.github.foredayner.aibnf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.foredayner.aibnf.AiBuildAssistantMod;
import io.github.foredayner.aibnf.content.AibContent;
import io.github.foredayner.aibnf.content.GearItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/**
 * Draws the mod's code-drawn items: object items (their front picture), smooth display pieces
 * and equipment (the AI's 3D model). Their item models are {@code builtin/entity}, so the game
 * hands them to this renderer after applying the model's display transform.
 */
public final class AibItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static AibItemRenderer instance;

    private final ObjectIconRenderer objects = new ObjectIconRenderer();
    private final SmoothShapes smooth = new SmoothShapes();
    private final GearModelRenderer gear = new GearModelRenderer();

    private AibItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    static AibItemRenderer get() {
        if (instance == null) {
            instance = new AibItemRenderer();
        }
        return instance;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext mode, PoseStack matrices, MultiBufferSource buffers,
                             int light, int overlay) {
        boolean glint = stack.hasFoil();
        if (stack.getItem() instanceof GearItem) {
            gear.render(gear.extractArgument(stack), mode, matrices, buffers, light, overlay, glint);
        } else if (stack.is(AibContent.OBJECT_ITEM)) {
            objects.render(objects.extractArgument(stack), mode, matrices, buffers, light, overlay, glint);
        } else {
            smooth.render(smooth.extractArgument(stack), mode, matrices, buffers, light, overlay, glint);
        }
    }

    static void register(RegisterClientExtensionsEvent event) {
        IClientItemExtensions ext = new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return get();
            }
        };
        Item smoothItem = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(AiBuildAssistantMod.MOD_ID, "smooth"));
        event.registerItem(ext, AibContent.OBJECT_ITEM, smoothItem);
        event.registerItem(ext, AibContent.GEAR.values().toArray(Item[]::new));
    }
}
