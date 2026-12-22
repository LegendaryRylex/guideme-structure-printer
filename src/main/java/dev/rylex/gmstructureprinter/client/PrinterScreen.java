package dev.rylex.gmstructureprinter.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.rylex.gmstructureprinter.config.PrinterConfig;
import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.ItemTally;
import dev.rylex.gmstructureprinter.print.PrintMode;
import dev.rylex.gmstructureprinter.print.PrintPlan;
import dev.rylex.gmstructureprinter.print.PrintSettings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;

public final class PrinterScreen extends Screen {
    private static final int LIST_WIDTH = 140;
    private static final int ROW = 14;
    private static final int SLOT = 18;

    private static boolean browsing;
    private static String search = "";

    @Nullable
    private static SceneRef shown;

    @Nullable
    private final BlockPos printer;

    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int listTop;
    private int listBottom;
    private int viewLeft;
    private int viewTop;
    private int viewRight;
    private int viewBottom;
    private int costTop;

    private double listScroll;
    private double costScroll;
    private float yaw = 45;
    private float pitch = 30;
    private float zoom = 1;
    private boolean turning;

    @Nullable
    private Blueprint blueprint;

    @Nullable
    private PrintPlan plan;

    @Nullable
    private StructureMesh mesh;

    private List<ItemTally.Line> cost = List.of();
    private boolean gone;

    private Button savedTab;
    private Button browseTab;
    private Button position;
    private Button keep;
    private Button mode;
    private Button area;
    private Button payment;

    public PrinterScreen(@Nullable BlockPos printer) {
        super(Component.translatable("gmstructureprinter.gui.title"));
        this.printer = printer;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(width - 16, 420);
        panelHeight = Math.min(height - 16, 260);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int bottom = top + panelHeight;
        savedTab = addRenderableWidget(tab("gmstructureprinter.gui.saved", left + 8, false));
        browseTab = addRenderableWidget(tab("gmstructureprinter.gui.browse", left + 8 + LIST_WIDTH / 2, true));
        EditBox box = new EditBox(
                font, left + 9, top + 32, LIST_WIDTH - 2, 14, Component.translatable("gmstructureprinter.gui.search"));
        box.setHint(Component.translatable("gmstructureprinter.gui.search"));
        box.setValue(search);
        box.setResponder(value -> {
            search = value;
            listScroll = 0;
        });
        addRenderableWidget(box);
        listTop = top + 50;
        listBottom = bottom - 8;
        viewLeft = left + LIST_WIDTH + 14;
        viewRight = left + panelWidth - 8;
        viewTop = top + 8;
        costTop = bottom - 8 - 20 - 4 - 20 - 4 - SLOT * 2;
        viewBottom = costTop - 14;
        int span = viewRight - viewLeft;
        int third = (span - 8) / 3;
        int settingsY = bottom - 8 - 20 - 4 - 20;
        mode = addRenderableWidget(Button.builder(Component.empty(), button -> cycleMode())
                .bounds(viewLeft, settingsY, third, 20)
                .build());
        area = addRenderableWidget(Button.builder(Component.empty(), button -> {
                    PrintSettings settings = ClientSettings.settings();
                    change(settings.withWholeBox(!settings.wholeBox()));
                })
                .bounds(viewLeft + third + 4, settingsY, third, 20)
                .build());
        payment = addRenderableWidget(Button.builder(Component.empty(), button -> {
                    PrintSettings settings = ClientSettings.settings();
                    change(settings.withSubstitutes(!settings.substitutes()));
                })
                .bounds(viewLeft + (third + 4) * 2, settingsY, span - (third + 4) * 2, 20)
                .build());
        int half = (span - 4) / 2;
        position = addRenderableWidget(
                Button.builder(Component.translatable("gmstructureprinter.gui.position"), button -> place())
                        .bounds(viewLeft, bottom - 28, half, 20)
                        .build());
        keep = addRenderableWidget(Button.builder(Component.empty(), button -> toggleSaved())
                .bounds(viewLeft + half + 4, bottom - 28, span - half - 4, 20)
                .build());
        if (blueprint == null && shown != null) {
            select(shown);
        }
        refresh();
    }

    private Button tab(String key, int x, boolean browse) {
        return Button.builder(Component.translatable(key), button -> {
                    browsing = browse;
                    listScroll = 0;
                    refresh();
                })
                .bounds(x, top + 8, LIST_WIDTH / 2, 20)
                .build();
    }

    private void cycleMode() {
        PrintSettings settings = ClientSettings.settings();
        PrintMode next = settings.mode();
        do {
            next = PrintMode.values()[(next.ordinal() + 1) % PrintMode.values().length];
        } while (next != settings.mode() && !PrinterConfig.allows(next));
        change(settings.withMode(next));
    }

    private void change(PrintSettings settings) {
        ClientSettings.setSettings(settings);
        refresh();
    }

    private void refresh() {
        PrintSettings settings = ClientSettings.settings();
        savedTab.active = browsing;
        browseTab.active = !browsing;
        mode.setMessage(settings.mode().label());
        mode.setTooltip(Tooltip.create(settings.mode().description()));
        boolean wholeBox = settings.clearsWholeBox();
        area.active = settings.mode() == PrintMode.REPLACE;
        label(area, "gmstructureprinter.area." + (wholeBox ? "box" : "blocks"));
        payment.active = PrinterConfig.SUBSTITUTES_ENABLED.get();
        boolean swaps = settings.substitutes() && payment.active;
        label(payment, "gmstructureprinter.payment." + (swaps ? "substitutes" : "exact"));
        position.active = plan != null && !plan.units().isEmpty();
        keep.active = shown != null;
        boolean saved = shown != null && ClientSettings.isSaved(shown);
        keep.setMessage(
                Component.translatable(saved ? "gmstructureprinter.gui.remove" : "gmstructureprinter.gui.save"));
    }

    private static void label(Button button, String key) {
        button.setMessage(Component.translatable(key));
        button.setTooltip(Tooltip.create(Component.translatable(key + ".tooltip")));
    }

    private void place() {
        if (blueprint != null) {
            Blueprint chosen = blueprint;
            onClose();
            PrinterClient.position(chosen, printer);
        }
    }

    private void toggleSaved() {
        if (shown == null) {
            return;
        }
        if (ClientSettings.isSaved(shown)) {
            ClientSettings.remove(shown);
        } else {
            ClientSettings.save(shown);
        }
        refresh();
    }

    private void select(SceneRef ref) {
        dropMesh();
        shown = ref;
        costScroll = 0;
        zoom = 1;
        blueprint = GuideScenes.load(ref).orElse(null);
        gone = blueprint == null;
        if (blueprint != null) {
            plan = PrintPlan.of(blueprint, Rotation.NONE, Mirror.NONE);
            mesh = new StructureMesh(plan);
            cost = plan.cost().lines();
        }
    }

    private void dropMesh() {
        if (mesh != null) {
            mesh.close();
            mesh = null;
        }
        blueprint = null;
        plan = null;
        cost = List.of();
    }

    private List<SceneRef> entries() {
        String wanted = search.toLowerCase(Locale.ROOT);
        List<SceneRef> entries = new ArrayList<>();
        for (SceneRef ref : browsing ? GuideScenes.index() : ClientSettings.saved()) {
            if (ref.title().toLowerCase(Locale.ROOT).contains(wanted)
                    || ref.guide().toString().contains(wanted)) {
                entries.add(ref);
            }
        }
        if (browsing) {
            entries.sort(Comparator.comparing((SceneRef ref) -> ref.guide().toString())
                    .thenComparing(ref -> ref.title().toLowerCase(Locale.ROOT)));
        }
        return entries;
    }

    @Override
    public void tick() {
        if (browsing) {
            GuideScenes.indexSome();
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        Panels.window(graphics, left, top, panelWidth, panelHeight);
        Panels.inset(graphics, left + 8, listTop, LIST_WIDTH, listBottom - listTop, 0xFF202020);
        Panels.inset(graphics, viewLeft, viewTop, viewRight - viewLeft, viewBottom - viewTop, 0xFF303540);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderList(graphics, mouseX, mouseY);
        renderView(graphics);
        renderCost(graphics, mouseX, mouseY);
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        List<SceneRef> entries = entries();
        int x = left + 9;
        int listHeight = listBottom - listTop - 2;
        boolean loading = browsing && GuideScenes.readPages() < GuideScenes.totalPages();
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, entries.size() * ROW - listHeight));
        graphics.enableScissor(x, listTop + 1, x + LIST_WIDTH - 2, listBottom - 1);
        int y = listTop + 1 - (int) listScroll;
        SceneRef hovered = null;
        for (SceneRef ref : entries) {
            if (y + ROW > listTop && y < listBottom) {
                boolean over = isOverList(mouseX, mouseY) && mouseY >= y && mouseY < y + ROW;
                boolean current = shown != null && shown.isSameScene(ref);
                if (over || current) {
                    graphics.fill(x, y, x + LIST_WIDTH - 2, y + ROW, current ? 0xFF3C6E47 : 0xFF404040);
                }
                graphics.drawString(
                        font, font.plainSubstrByWidth(ref.title(), LIST_WIDTH - 8), x + 3, y + 3, Panels.LIGHT_TEXT);
                if (over) {
                    hovered = ref;
                }
            }
            y += ROW;
        }
        if (entries.isEmpty() && !loading) {
            graphics.drawWordWrap(
                    font,
                    Component.translatable(
                            browsing ? "gmstructureprinter.gui.empty.browse" : "gmstructureprinter.gui.empty.saved"),
                    x + 4,
                    listTop + 5,
                    LIST_WIDTH - 10,
                    Panels.FAINT_TEXT);
        }
        graphics.disableScissor();
        if (loading) {
            graphics.fill(x, listBottom - 13, x + LIST_WIDTH - 2, listBottom - 1, 0xFF000000);
            graphics.drawString(
                    font,
                    Component.translatable(
                            "gmstructureprinter.gui.loading", GuideScenes.readPages(), GuideScenes.totalPages()),
                    x + 3,
                    listBottom - 11,
                    Panels.FAINT_TEXT);
        }
        if (hovered != null) {
            graphics.renderComponentTooltip(
                    font,
                    List.of(
                            Component.literal(hovered.title()),
                            Component.literal(hovered.page().toString()).withStyle(ChatFormatting.GRAY)),
                    mouseX,
                    mouseY);
        }
    }

    private void renderView(GuiGraphics graphics) {
        if (gone) {
            graphics.drawWordWrap(
                    font,
                    Component.translatable("gmstructureprinter.gui.gone"),
                    viewLeft + 6,
                    viewTop + 6,
                    viewRight - viewLeft - 12,
                    Panels.LIGHT_TEXT);
        }
        if (mesh == null || plan == null || blueprint == null) {
            return;
        }
        Vec3i size = mesh.size();
        float across = (size.getX() + size.getZ()) * Mth.SQRT_OF_TWO / 2;
        float tall = size.getY() * Mth.cos(30 * Mth.DEG_TO_RAD) + across / 2;
        float scale = Math.min((viewRight - viewLeft) / across, (viewBottom - viewTop) / tall) * 0.92F * zoom;
        graphics.flush();
        graphics.enableScissor(viewLeft + 1, viewTop + 1, viewRight - 1, viewBottom - 1);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate((viewLeft + viewRight) / 2F, (viewTop + viewBottom) / 2F, 400);
        pose.scale(scale, -scale, scale);
        pose.mulPose(new Quaternionf().rotationX(pitch * Mth.DEG_TO_RAD));
        pose.mulPose(new Quaternionf().rotationY(yaw * Mth.DEG_TO_RAD));
        pose.translate(-size.getX() / 2F, -size.getY() / 2F, -size.getZ() / 2F);
        mesh.drawBlocks(
                new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose()),
                RenderSystem.getProjectionMatrix(),
                1);
        Lighting.setupLevel();
        mesh.drawBlockEntities(pose, graphics.bufferSource());
        graphics.flush();
        Lighting.setupFor3DItems();
        pose.popPose();
        graphics.disableScissor();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        graphics.drawString(
                font,
                Component.translatable(
                        "gmstructureprinter.gui.size",
                        size.getX(),
                        size.getY(),
                        size.getZ(),
                        blueprint.cells().size()),
                viewLeft,
                viewBottom + 3,
                Panels.TEXT,
                false);
    }

    private int columns() {
        return Math.max(1, (viewRight - viewLeft - 4) / SLOT);
    }

    private void renderCost(GuiGraphics graphics, int mouseX, int mouseY) {
        int columns = columns();
        int rows = Mth.positiveCeilDiv(cost.size(), columns);
        costScroll = Mth.clamp(costScroll, 0, Math.max(0, rows - 2));
        int first = (int) costScroll * columns;
        for (int i = first; i < Math.min(cost.size(), first + columns * 2); i++) {
            int x = viewLeft + (i - first) % columns * SLOT;
            int y = costTop + (i - first) / columns * SLOT;
            ItemTally.Line line = cost.get(i);
            if (line.count() == 1) {
                graphics.renderItem(line.item(), x + 1, y);
            } else {
                Panels.item(graphics, font, line.item(), x + 1, y, line.count());
            }
            if (mouseX >= x && mouseX < x + SLOT && mouseY >= y && mouseY < y + SLOT) {
                graphics.renderTooltip(
                        font,
                        Component.translatable(
                                "gmstructureprinter.line",
                                line.count(),
                                line.item().getHoverName()),
                        mouseX,
                        mouseY);
            }
        }
        if (rows > 2) {
            int height = SLOT * 2;
            int thumb = Math.max(4, height * 2 / rows);
            int top = costTop + (height - thumb) * (int) costScroll / (rows - 2);
            graphics.fill(viewRight - 3, costTop, viewRight, costTop + height, 0xFF8B8B8B);
            graphics.fill(viewRight - 3, top, viewRight, top + thumb, Panels.TEXT);
        }
        if (plan != null && !plan.skipped().isEmpty()) {
            Component note = Component.translatable("gmstructureprinter.gui.skipped");
            int count =
                    plan.skipped().values().stream().mapToInt(Integer::intValue).sum();
            Component text = note.copy().append(" " + count);
            int x = viewRight - font.width(text);
            graphics.drawString(font, text, x, viewBottom + 3, 0xFFA02020, false);
            if (mouseX >= x && mouseX < viewRight && mouseY >= viewBottom + 2 && mouseY < viewBottom + 13) {
                List<Component> lines = new ArrayList<>();
                lines.add(note);
                plan.skipped()
                        .forEach((block, amount) ->
                                lines.add(Component.translatable("gmstructureprinter.line", amount, block.getName())));
                graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            }
        }
    }

    private boolean isOverList(double x, double y) {
        return x >= left + 9 && x < left + 7 + LIST_WIDTH && y > listTop && y < listBottom - 1;
    }

    private boolean isOverView(double x, double y) {
        return x > viewLeft && x < viewRight && y > viewTop && y < viewBottom;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (isOverList(mouseX, mouseY)) {
            int index = (int) ((mouseY - listTop - 1 + listScroll) / ROW);
            List<SceneRef> entries = entries();
            if (index >= 0 && index < entries.size()) {
                select(entries.get(index));
                refresh();
            }
            return true;
        }
        if (isOverView(mouseX, mouseY)) {
            turning = true;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        turning = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (turning) {
            yaw += (float) dragX;
            pitch = Mth.clamp(pitch + (float) dragY, -90, 90);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isOverList(mouseX, mouseY)) {
            listScroll -= scrollY * ROW * 2;
        } else if (isOverView(mouseX, mouseY)) {
            zoom = Mth.clamp(zoom * (float) Math.pow(1.15, scrollY), 0.3F, 8);
        } else if (mouseX >= viewLeft && mouseY >= costTop && mouseY < costTop + SLOT * 2) {
            costScroll -= scrollY;
        }
        return true;
    }

    @Override
    public void removed() {
        dropMesh();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
