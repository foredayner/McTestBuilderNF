package io.github.foredayner.aibnf.compat;

import io.github.foredayner.aibnf.AiBuildAssistantMod;
import java.lang.reflect.Method;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * Cosmetic Armor Reworked (and its fork): what a player shows in an armour slot. Read through its
 * public API by reflection, so the mod is not needed to build or run this one.
 */
public final class CosArmorCompat {

    public static final boolean LOADED = ModList.get() != null
        && (ModList.get().isLoaded("cosmeticarmorreworked") || ModList.get().isLoaded("cosmeticarmorreworkedforked"));

    private static Method stacksClient;
    private static Method getStack;
    private static Method isSkin;
    private static boolean broken;

    private CosArmorCompat() {
    }

    /**
     * The stack shown in this armour slot instead of the real one (EMPTY when the slot is hidden),
     * or null when the real one shows.
     */
    public static ItemStack shown(Player player, EquipmentSlot slot) {
        if (!LOADED || broken || !player.level().isClientSide()) {
            return null;
        }
        try {
            if (stacksClient == null) {
                Class<?> api = Class.forName("lain.mods.cos.api.CosArmorAPI");
                Class<?> stacks = Class.forName("lain.mods.cos.api.inventory.CAStacksBase");
                stacksClient = api.getMethod("getCAStacksClient", java.util.UUID.class);
                getStack = stacks.getMethod("getStackInSlot", int.class);
                isSkin = stacks.getMethod("isSkinArmor", int.class);
            }
            Object inv = stacksClient.invoke(null, player.getUUID());
            if (inv == null) {
                return null;
            }
            int index = slot.getIndex(); // feet 0, legs 1, chest 2, head 3, as in the mod
            if ((Boolean) isSkin.invoke(inv, index)) {
                return ItemStack.EMPTY;
            }
            ItemStack stack = (ItemStack) getStack.invoke(inv, index);
            return stack == null || stack.isEmpty() ? null : stack;
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            AiBuildAssistantMod.LOGGER.warn("Cosmetic Armor Reworked support is off: {}", e.toString());
            return null;
        }
    }

    /** Puts a stack in a player's cosmetic armour slot on the server (used by the client smoke test). */
    public static boolean setCosmetic(Player player, EquipmentSlot slot, ItemStack stack) {
        if (!LOADED) {
            return false;
        }
        try {
            Class<?> api = Class.forName("lain.mods.cos.api.CosArmorAPI");
            Class<?> stacks = Class.forName("lain.mods.cos.api.inventory.CAStacksBase");
            Object inv = api.getMethod("getCAStacks", java.util.UUID.class).invoke(null, player.getUUID());
            stacks.getMethod("setStackInSlot", int.class, ItemStack.class).invoke(inv, slot.getIndex(), stack);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            AiBuildAssistantMod.LOGGER.warn("Could not set a cosmetic armour slot: {}", e.toString());
            return false;
        }
    }
}
