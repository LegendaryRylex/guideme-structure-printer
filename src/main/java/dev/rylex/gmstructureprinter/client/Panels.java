package dev.rylex.gmstructureprinter.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

final class Panels {
    static final int TEXT = 0xFF404040;
    static final int LIGHT_TEXT = 0xFFFFFFFF;
    static final int FAINT_TEXT = 0xFFA0A0A0;

    private Panels() {}

    static void window(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, 0xFF000000);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF555555);
        graphics.fill(x + 1, y + 1, x + width - 2, y + height - 2, 0xFFFFFFFF);
        graphics.fill(x + 3, y + 3, x + width - 3, y + height - 3, 0xFFC6C6C6);
    }

    static void inset(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int fill) {
        graphics.fill(x, y, x + width, y + height, 0xFFFFFFFF);
        graphics.fill(x, y, x + width - 1, y + height - 1, 0xFF373737);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, fill);
    }

    static void item(GuiGraphicsExtractor graphics, Font font, ItemStack stack, int x, int y, int count) {
        graphics.item(stack, x, y);
        String text = Integer.toString(count);
        float scale = Math.min(1, 17F / font.width(text));
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + 17, y + 17);
        graphics.pose().scale(scale, scale);
        graphics.text(font, text, -font.width(text), -8, LIGHT_TEXT, true);
        graphics.pose().popMatrix();
    }
}
