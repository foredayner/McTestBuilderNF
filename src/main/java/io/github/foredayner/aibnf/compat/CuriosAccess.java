package io.github.foredayner.aibnf.compat;

import java.util.function.BiConsumer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

/** Calls into Curios; loaded only through {@link CuriosCompat} when Curios is installed. */
final class CuriosAccess {

    private CuriosAccess() {
    }

    static void visible(LivingEntity entity, BiConsumer<String, ItemStack> out) {
        CuriosApi.getCuriosInventory(entity).ifPresent(inv -> {
            for (var entry : inv.getCurios().entrySet()) {
                ICurioStacksHandler handler = entry.getValue();
                IDynamicStackHandler stacks = handler.getStacks();
                IDynamicStackHandler cosmetic = handler.hasCosmetic() ? handler.getCosmeticStacks() : null;
                for (int i = 0; i < stacks.getSlots(); i++) {
                    if (i < handler.getRenders().size() && !handler.getRenders().get(i)) {
                        continue; // the player turned this slot's look off
                    }
                    ItemStack stack = stacks.getStackInSlot(i);
                    if (cosmetic != null && i < cosmetic.getSlots() && !cosmetic.getStackInSlot(i).isEmpty()) {
                        stack = cosmetic.getStackInSlot(i);
                    }
                    if (!stack.isEmpty()) {
                        out.accept(entry.getKey() + "/" + i, stack);
                    }
                }
            }
        });
    }

    static boolean equipInFreeSlot(LivingEntity entity, String slot, ItemStack stack) {
        return CuriosApi.getCuriosInventory(entity).map(inv -> {
            ICurioStacksHandler handler = inv.getCurios().get(slot);
            if (handler == null) {
                return false;
            }
            IDynamicStackHandler stacks = handler.getStacks();
            for (int i = 0; i < stacks.getSlots(); i++) {
                if (stacks.getStackInSlot(i).isEmpty()) {
                    stacks.setStackInSlot(i, stack);
                    return true;
                }
            }
            return false;
        }).orElse(false);
    }

    /** Puts a stack in a Curios slot (used by the client smoke test). */
    static boolean equip(LivingEntity entity, String slot, int index, ItemStack stack) {
        return CuriosApi.getCuriosInventory(entity).map(inv -> {
            if (!inv.getCurios().containsKey(slot)) {
                return false;
            }
            inv.setEquippedCurio(slot, index, stack);
            return true;
        }).orElse(false);
    }
}
