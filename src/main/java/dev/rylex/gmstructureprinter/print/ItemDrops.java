package dev.rylex.gmstructureprinter.print;

import net.minecraft.world.item.ItemStack;

@FunctionalInterface
public interface ItemDrops {
    void accept(ItemStack stack);
}
