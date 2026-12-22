package dev.rylex.gmstructureprinter.client;

import dev.rylex.gmstructureprinter.block.JobStatus;
import dev.rylex.gmstructureprinter.block.PrinterBlockEntity;
import dev.rylex.gmstructureprinter.block.PrinterMenu;
import dev.rylex.gmstructureprinter.net.PrinterAction;
import dev.rylex.gmstructureprinter.print.ItemTally;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

public final class PrinterBlockScreen extends AbstractContainerScreen<PrinterMenu> {
    private static final int BAR_Y = 42;
    private static final int MISSING_Y = 54;
    private static final int BUTTON_Y = 82;

    private Button choose;
    private Button pause;
    private Button cancel;

    public PrinterBlockScreen(PrinterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, DEFAULT_IMAGE_WIDTH, 200);
        inventoryLabelY = PrinterMenu.INVENTORY_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        choose = addRenderableWidget(Button.builder(
                        Component.translatable("gmstructureprinter.gui.choose"),
                        button -> minecraft.setScreen(new PrinterScreen(menu.pos())))
                .bounds(leftPos + 8, topPos + BUTTON_Y, 160, 20)
                .build());
        pause = addRenderableWidget(Button.builder(
                        Component.empty(),
                        button -> act(
                                view().status() == JobStatus.PAUSED
                                        ? PrinterAction.Kind.RESUME
                                        : PrinterAction.Kind.PAUSE))
                .bounds(leftPos + 8, topPos + BUTTON_Y, 78, 20)
                .build());
        cancel = addRenderableWidget(Button.builder(
                        Component.translatable("gmstructureprinter.gui.cancel"),
                        button -> act(PrinterAction.Kind.CANCEL))
                .bounds(leftPos + 90, topPos + BUTTON_Y, 78, 20)
                .build());
        containerTick();
    }

    private void act(PrinterAction.Kind kind) {
        ClientPacketDistributor.sendToServer(new PrinterAction(menu.pos(), kind));
    }

    private PrinterBlockEntity.View view() {
        return minecraft.level.getBlockEntity(menu.pos()) instanceof PrinterBlockEntity printer
                ? printer.view()
                : PrinterBlockEntity.View.IDLE;
    }

    private static boolean isRunning(JobStatus status) {
        return switch (status) {
            case IDLE, DONE, CANCELLED -> false;
            default -> true;
        };
    }

    @Override
    protected void containerTick() {
        JobStatus status = view().status();
        boolean running = isRunning(status);
        choose.visible = !running;
        pause.visible = running;
        cancel.visible = running;
        pause.setMessage(Component.translatable(
                status == JobStatus.PAUSED ? "gmstructureprinter.gui.resume" : "gmstructureprinter.gui.pause"));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        Panels.window(graphics, leftPos, topPos, imageWidth, imageHeight);
        for (Slot slot : menu.slots) {
            Panels.inset(graphics, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 0xFF8B8B8B);
        }
        PrinterBlockEntity.View view = view();
        if (view.total() > 0) {
            Panels.inset(graphics, leftPos + 8, topPos + BAR_Y, 160, 8, 0xFF8B8B8B);
            int filled = (int) (158L * view.done() / view.total());
            graphics.fill(leftPos + 9, topPos + BAR_Y + 1, leftPos + 9 + filled, topPos + BAR_Y + 7, 0xFF4CA64C);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractLabels(graphics, mouseX, mouseY);
        PrinterBlockEntity.View view = view();
        graphics.text(font, view.status().label(), 8, 19, Panels.TEXT, false);
        if (view.total() == 0) {
            return;
        }
        Component progress = Component.translatable("gmstructureprinter.job.progress", view.done(), view.total());
        graphics.text(font, progress, 8, 30, Panels.TEXT, false);
        if (view.denied() > 0) {
            graphics.text(
                    font,
                    Component.translatable("gmstructureprinter.job.denied", view.denied()),
                    8,
                    MISSING_Y + 18,
                    0xFFA02020,
                    false);
        }
        int x = 8;
        for (ItemTally.Line line : view.missing()) {
            Panels.item(graphics, font, line.item(), x, MISSING_Y, line.count());
            x += 18;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        int index = (mouseX - leftPos - 8) / 18;
        PrinterBlockEntity.View view = view();
        boolean overMissing = mouseX >= leftPos + 8 && isHovering(8, MISSING_Y, 162, 16, mouseX, mouseY);
        if (overMissing && index < view.missing().size()) {
            ItemTally.Line line = view.missing().get(index);
            graphics.setTooltipForNextFrame(
                    font,
                    Component.translatable(
                            "gmstructureprinter.line", line.count(), line.item().getHoverName()),
                    mouseX,
                    mouseY);
        } else if (hoveredSlot != null && hoveredSlot.index == 0 && !hoveredSlot.hasItem()) {
            graphics.setTooltipForNextFrame(
                    font, Component.translatable("gmstructureprinter.gui.tool"), mouseX, mouseY);
        }
    }
}
