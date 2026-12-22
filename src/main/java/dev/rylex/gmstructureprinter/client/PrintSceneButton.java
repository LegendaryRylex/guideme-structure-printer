package dev.rylex.gmstructureprinter.client;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import guideme.color.SymbolicColor;
import guideme.internal.GuideMEClient;
import guideme.scene.LytGuidebookScene;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class PrintSceneButton extends Button {
    private static final int SIZE = 16;
    private static final ResourceLocation ICON = GuideMeStructurePrinter.id("textures/gui/print_scene.png");
    private static final Component LABEL = Component.translatable("gmstructureprinter.scene.print");

    public PrintSceneButton(LytGuidebookScene scene) {
        super(0, 0, SIZE, SIZE, LABEL, button -> PrinterClient.printScene(scene), DEFAULT_NARRATION);
        setTooltip(Tooltip.create(LABEL));
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        SymbolicColor symbol = isHovered() ? SymbolicColor.ICON_BUTTON_HOVER : SymbolicColor.ICON_BUTTON_NORMAL;
        int color = symbol.resolve(GuideMEClient.currentLightDarkMode());
        graphics.setColor((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, 1);
        graphics.blit(ICON, getX(), getY(), 0, 0, SIZE, SIZE, SIZE, SIZE);
        graphics.setColor(1, 1, 1, 1);
    }
}
