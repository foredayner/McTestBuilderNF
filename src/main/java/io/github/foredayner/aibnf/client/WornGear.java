package io.github.foredayner.aibnf.client;

import io.github.foredayner.aibnf.compat.CosArmorCompat;
import io.github.foredayner.aibnf.compat.CuriosCompat;
import io.github.foredayner.aibnf.content.GearItem;
import io.github.foredayner.aibnf.content.GearKind;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The AI pieces an entity shows as worn: its armour slots (or what Cosmetic Armor Reworked shows
 * there instead) and its visible Curios slots. Each piece is drawn on the body part of its kind,
 * whichever slot it is in.
 */
public final class WornGear {

    /** One worn piece; {@code key} tells the pieces of one wearer apart. */
    public record Piece(ItemStack stack, GearKind kind, String key) {
    }

    private static final EquipmentSlot[] ARMOR = { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };

    private WornGear() {
    }

    public static List<Piece> of(LivingEntity entity) {
        List<Piece> out = new ArrayList<>();
        for (EquipmentSlot slot : ARMOR) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (entity instanceof Player player && CosArmorCompat.LOADED) {
                ItemStack shown = CosArmorCompat.shown(player, slot);
                if (shown != null) {
                    stack = shown; // a cosmetic piece, or EMPTY when the slot is hidden
                }
            }
            if (stack.getItem() instanceof GearItem gear && gear.kind().slot == slot) {
                out.add(new Piece(stack, gear.kind(), slot.name()));
            }
        }
        if (CuriosCompat.LOADED) {
            CuriosCompat.visible(entity, (key, stack) -> {
                if (stack.getItem() instanceof GearItem gear && gear.kind().worn()) {
                    out.add(new Piece(stack, gear.kind(), "curios/" + key));
                }
            });
        }
        return out;
    }
}
