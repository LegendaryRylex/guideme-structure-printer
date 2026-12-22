package dev.rylex.gmstructureprinter.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Right-clicks are handled on the client, which only sends the finished print request. */
public final class HandheldPrinterItem extends Item {
    public HandheldPrinterItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.gmstructureprinter.handheld_structure_printer.tooltip")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.gmstructureprinter.handheld_structure_printer.tooltip.open")
                .withStyle(ChatFormatting.GRAY));
    }
}
