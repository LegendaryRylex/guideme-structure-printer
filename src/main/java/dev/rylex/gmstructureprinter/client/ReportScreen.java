package dev.rylex.gmstructureprinter.client;

import dev.rylex.gmstructureprinter.print.ItemTally;
import dev.rylex.gmstructureprinter.print.PrintMode;
import dev.rylex.gmstructureprinter.print.PrintReport;
import dev.rylex.gmstructureprinter.print.PrintRequest;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

public final class ReportScreen extends Screen {
    private static final int WIDTH = 240;
    private static final int ROW = 18;

    private record Row(ItemStack icon, FormattedCharSequence text, int height) {}

    private final PrintReport report;

    private final @Nullable PrintRequest pending;

    private final List<Row> rows = new ArrayList<>();
    private int left;
    private int top;
    private int bottom;
    private double scroll;

    public ReportScreen(PrintReport report, @Nullable PrintRequest pending) {
        super(Component.translatable(
                pending == null ? "gmstructureprinter.missing.title" : "gmstructureprinter.confirm.title"));
        this.report = report;
        this.pending = pending;
    }

    @Override
    protected void init() {
        rows.clear();
        for (ItemTally.Line line : report.items()) {
            addItem(line.item(), line.count(), line.item().getHoverName());
        }
        if (!report.positions().isEmpty() && pending != null) {
            boolean voids = pending.settings().mode() == PrintMode.OVERWRITE;
            addText(Component.translatable(
                    voids ? "gmstructureprinter.confirm.overwrite" : "gmstructureprinter.confirm.replace",
                    report.positions().size()));
        }
        if (!report.skipped().isEmpty()) {
            addText(Component.translatable("gmstructureprinter.confirm.skipped"));
            for (PrintReport.Skipped skipped : report.skipped()) {
                addItem(
                        new ItemStack(skipped.block()),
                        skipped.count(),
                        skipped.block().getName());
            }
        }
        int height = Math.min(contentHeight() + 64, this.height - 20);
        left = (width - WIDTH) / 2;
        top = (this.height - height) / 2;
        bottom = top + height;
        if (pending == null) {
            addRenderableWidget(Button.builder(CommonComponents.GUI_OK, button -> onClose())
                    .bounds(width / 2 - 50, bottom - 26, 100, 20)
                    .build());
        } else {
            addRenderableWidget(Button.builder(
                            Component.translatable("gmstructureprinter.confirm.print"), button -> confirm(pending))
                    .bounds(width / 2 - 104, bottom - 26, 100, 20)
                    .build());
            addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                    .bounds(width / 2 + 4, bottom - 26, 100, 20)
                    .build());
        }
    }

    private void confirm(PrintRequest request) {
        onClose();
        PrinterClient.send(request.confirmed(report.positions()));
    }

    private void addText(Component text) {
        for (FormattedCharSequence line : font.split(text, WIDTH - 20)) {
            rows.add(new Row(ItemStack.EMPTY, line, font.lineHeight + 2));
        }
    }

    private void addItem(ItemStack icon, int count, Component name) {
        rows.add(new Row(
                icon,
                Component.translatable("gmstructureprinter.line", count, name).getVisualOrderText(),
                ROW));
    }

    private int contentHeight() {
        return rows.stream().mapToInt(Row::height).sum();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        Panels.window(graphics, left, top, WIDTH, bottom - top);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.text(font, title, (width - font.width(title)) / 2, top + 9, Panels.TEXT, false);
        int viewTop = top + 24;
        int viewBottom = bottom - 32;
        scroll = Mth.clamp(scroll, 0, Math.max(0, contentHeight() - (viewBottom - viewTop)));
        graphics.enableScissor(left, viewTop, left + WIDTH, viewBottom);
        int y = viewTop - (int) scroll;
        for (Row row : rows) {
            int textX = left + 10;
            if (!row.icon().isEmpty()) {
                graphics.item(row.icon(), textX, y);
            }
            if (row.height() == ROW) {
                textX += 20;
            }
            graphics.text(font, row.text(), textX, y + (row.height() == ROW ? 4 : 0), Panels.TEXT, false);
            y += row.height();
        }
        graphics.disableScissor();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll -= scrollY * ROW;
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
