package io.github.foredayner.aibnf.content;

import io.github.foredayner.aibnf.compat.CuriosCompat;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * An AI accessory (gloves, ring, bracelet, belt, necklace). It has no armour slot: with Curios
 * installed it goes in its own Curios slot (see data/curios/tags/item), and right-click puts it in
 * the first free one. Drawn on the wearer by WearRenderer.
 */
public class GearAccessoryItem extends GearToolItem {

    public GearAccessoryItem(GearKind kind, Properties settings) {
        super(kind, settings);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!CuriosCompat.LOADED) {
            if (!world.isClientSide) {
                player.displayClientMessage(Component.literal("장신구는 Curios 칸에 착용해요 (Curios 모드 필요)"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (world.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (!CuriosCompat.equipInFreeSlot(player, kind().curios, stack.copyWithCount(1))) {
            player.displayClientMessage(Component.literal("빈 " + kind().korean + " 칸이 없어요"), true);
            return InteractionResultHolder.fail(stack);
        }
        world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(),
            SoundSource.PLAYERS, 1.0F, 1.0F);
        stack.consume(1, player);
        return InteractionResultHolder.consume(stack);
    }
}
