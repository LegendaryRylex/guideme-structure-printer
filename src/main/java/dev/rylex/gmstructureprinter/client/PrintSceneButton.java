package dev.rylex.gmstructureprinter.client;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import guideme.color.SymbolicColor;
import guideme.internal.GuideMEClient;
import guideme.scene.LytGuidebookScene;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

public final class PrintSceneButton extends Button {
    private static final int SIZE = 16;
    private static final Identifier ICON = GuideMeStructurePrinter.id("textures/gui/print_scene.png");
    private static final Component LABEL = Component.translatable("gmstructureprinter.scene.print");

    public PrintSceneButton(LytGuidebookScene scene) {
        super(0, 0, SIZE, SIZE, LABEL, button -> PrinterClient.printScene(scene), DEFAULT_NARRATION);
        setTooltip(Tooltip.create(LABEL));
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        SymbolicColor symbol = isHovered() ? SymbolicColor.ICON_BUTTON_HOVER : SymbolicColor.ICON_BUTTON_NORMAL;
        int color = ARGB.opaque(symbol.resolve(GuideMEClient.currentLightDarkMode()));
        graphics.blit(RenderPipelines.GUI_TEXTURED, ICON, getX(), getY(), 0, 0, SIZE, SIZE, SIZE, SIZE, color);
    }
}
