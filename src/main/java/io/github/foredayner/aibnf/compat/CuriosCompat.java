package io.github.foredayner.aibnf.compat;

import java.util.function.BiConsumer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * Curios API: AI worn pieces can go in Curios slots (see data/curios/tags/item) and are drawn and
 * play their effects there like in the armour slots. Only {@link CuriosAccess} touches Curios
 * classes, and only when Curios is loaded.
 */
public final class CuriosCompat {

    public static final boolean LOADED = ModList.get() != null && ModList.get().isLoaded("curios");

    private CuriosCompat() {
    }

    /** Every visible Curios stack of the entity (a cosmetic stack in place of the real one), with a slot key. */
    public static void visible(LivingEntity entity, BiConsumer<String, ItemStack> out) {
        if (LOADED) {
            CuriosAccess.visible(entity, out);
        }
    }

    /** Puts a stack in the first empty slot of a Curios type; false without Curios or without a free slot. */
    public static boolean equipInFreeSlot(LivingEntity entity, String slot, ItemStack stack) {
        return LOADED && slot != null && CuriosAccess.equipInFreeSlot(entity, slot, stack);
    }

    /** Puts a stack in a Curios slot; false without Curios or without that slot. */
    public static boolean equip(LivingEntity entity, String slot, int index, ItemStack stack) {
        return LOADED && CuriosAccess.equip(entity, slot, index, stack);
    }
}
