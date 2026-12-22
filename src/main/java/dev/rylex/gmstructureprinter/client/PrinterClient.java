package dev.rylex.gmstructureprinter.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import dev.rylex.gmstructureprinter.block.PrinterBlockEntity;
import dev.rylex.gmstructureprinter.net.PrinterNetwork;
import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.PrintReport;
import dev.rylex.gmstructureprinter.print.PrintRequest;
import dev.rylex.gmstructureprinter.registry.PrinterRegistry;
import guideme.scene.LytGuidebookScene;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = GuideMeStructurePrinter.MOD_ID, value = Dist.CLIENT)
public final class PrinterClient {
    private static final float GHOST_ALPHA = 0.65F;
    private static final int MAX_MARKS = 512;
    private static final int LOCKED_COLOR = 0xFF4DFF66;
    private static final int FOLLOWING_COLOR = 0xFFFFFFFF;
    private static final int MARK_COLOR = 0xFFFF3333;
    private static final VoxelShape MARK = Shapes.create(-0.01, -0.01, -0.01, 1.01, 1.01, 1.01);

    private static @Nullable Blueprint selected;

    private static @Nullable Ghost ghost;

    private static @Nullable PrintRequest sent;

    private static boolean clickHeld;

    private PrinterClient() {}

    public static void init(ModContainer container) {
        ClientSettings.load();
        PrinterNetwork.onReport(PrinterClient::onReport);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    static void registerKeys(RegisterKeyMappingsEvent event) {
        PrinterKeys.register(event);
    }

    @SubscribeEvent
    static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(PrinterRegistry.PRINTER_MENU.get(), PrinterBlockScreen::new);
    }

    @SubscribeEvent
    static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(GuideMeStructurePrinter.id("ghost_help"), PrinterClient::renderHelp);
    }

    @SubscribeEvent
    static void registerReload(AddClientReloadListenersEvent event) {
        event.addListener(GuideMeStructurePrinter.id("guide_scenes"), (ResourceManagerReloadListener)
                manager -> GuideScenes.forgetIndex());
    }

    @SubscribeEvent
    static void registerPipelines(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(StructureMesh.PIPELINE);
    }

    @SubscribeEvent
    static void registerViews(RegisterPictureInPictureRenderersEvent event) {
        event.register(StructureView.class, StructureView.Renderer::new);
    }

    public static boolean isHoldingPrinter(LocalPlayer player) {
        return player.getMainHandItem().is(PrinterRegistry.PRINTER_ITEM.get())
                || player.getOffhandItem().is(PrinterRegistry.PRINTER_ITEM.get());
    }

    public static @Nullable Ghost visibleGhost() {
        return ghost != null && ghost.isShown() ? ghost : null;
    }

    public static void printScene(LytGuidebookScene scene) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        GuideScenes.locate(scene).ifPresent(ClientSettings::save);
        Blueprint blueprint = GuideScenes.read(scene);
        minecraft.setScreen(null);
        if (isHoldingPrinter(player)) {
            position(blueprint, null);
        } else {
            selected = blueprint;
            say(Component.translatable("gmstructureprinter.scene.saved"));
        }
    }

    public static void position(Blueprint blueprint, @Nullable BlockPos printer) {
        dropGhost();
        selected = blueprint;
        if (blueprint.isEmpty()) {
            say(PrintReport.of(PrintReport.Status.NOTHING_TO_PRINT).message());
            return;
        }
        ghost = new Ghost(blueprint, printer);
    }

    private static void dropGhost() {
        if (ghost != null) {
            ghost.close();
            ghost = null;
        }
    }

    private static void say(Component message) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.sendOverlayMessage(message);
        }
    }

    @SubscribeEvent
    static void onLogOut(ClientPlayerNetworkEvent.LoggingOut event) {
        dropGhost();
        selected = null;
        sent = null;
    }

    @SubscribeEvent
    static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (!event.isUseItem() || player == null || player.isSpectator()) {
            return;
        }
        Ghost shown = visibleGhost();
        boolean holding = isHoldingPrinter(player);
        if (shown == null && !holding) {
            return;
        }
        if (holding && player.isShiftKeyDown()) {
            consume(event, () -> minecraft.setScreen(new PrinterScreen(null)));
        } else if (shown != null) {
            consume(event, () -> {
                if (shown.isLocked()) {
                    send(shown.request());
                } else {
                    shown.lock();
                }
            });
        } else if (!(minecraft.hitResult instanceof BlockHitResult hit
                && player.level().getBlockEntity(hit.getBlockPos()) instanceof PrinterBlockEntity)) {
            consume(event, () -> {
                if (selected == null) {
                    minecraft.setScreen(new PrinterScreen(null));
                } else {
                    position(selected, null);
                }
            });
        }
    }

    private static void consume(InputEvent.InteractionKeyMappingTriggered event, Runnable action) {
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.getHand() == InteractionHand.MAIN_HAND && !clickHeld) {
            clickHeld = true;
            action.run();
        }
    }

    public static void send(PrintRequest request) {
        sent = request;
        ClientPacketDistributor.sendToServer(request);
    }

    private static void onReport(PrintReport report) {
        Minecraft minecraft = Minecraft.getInstance();
        if (report.status().isSuccess()) {
            dropGhost();
            say(report.message());
        } else if (report.status() == PrintReport.Status.CONFIRM && sent != null) {
            minecraft.setScreen(new ReportScreen(report, sent));
        } else if (report.status() == PrintReport.Status.MISSING_ITEMS) {
            minecraft.setScreen(new ReportScreen(report, null));
        } else {
            say(report.message().copy().withStyle(ChatFormatting.RED));
        }
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        clickHeld &= minecraft.options.keyUse.isDown();
        LocalPlayer player = minecraft.player;
        Ghost shown = visibleGhost();
        if (player == null || shown == null || minecraft.isPaused()) {
            return;
        }
        while (PrinterKeys.ROTATE.consumeClick()) {
            shown.rotate();
        }
        while (PrinterKeys.MIRROR.consumeClick()) {
            shown.mirror();
        }
        Direction ahead = player.getDirection();
        nudge(shown, PrinterKeys.FORWARD, ahead);
        nudge(shown, PrinterKeys.BACK, ahead.getOpposite());
        nudge(shown, PrinterKeys.LEFT, ahead.getCounterClockWise());
        nudge(shown, PrinterKeys.RIGHT, ahead.getClockWise());
        nudge(shown, PrinterKeys.UP, Direction.UP);
        nudge(shown, PrinterKeys.DOWN, Direction.DOWN);
        if (PrinterKeys.RELEASE.consumeClick()) {
            if (shown.isLocked()) {
                position(selected, shown.request().printer().orElse(null));
            } else {
                dropGhost();
                selected = null;
            }
            return;
        }
        shown.tick(player);
    }

    private static void nudge(Ghost shown, KeyMapping key, Direction direction) {
        while (key.consumeClick()) {
            shown.nudge(direction);
        }
    }

    @SubscribeEvent
    static void onSubmit(SubmitCustomGeometryEvent event) {
        Ghost shown = visibleGhost();
        if (shown == null) {
            return;
        }
        CameraRenderState camera = event.getLevelRenderState().cameraRenderState;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        moveTo(pose, shown.origin(), camera.pos);
        shown.mesh().submitBlockEntities(pose, event.getSubmitNodeCollector(), camera);
        pose.popPose();
    }

    private static void moveTo(PoseStack pose, BlockPos origin, Vec3 camera) {
        pose.translate(origin.getX() - camera.x, origin.getY() - camera.y, origin.getZ() - camera.z);
    }

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent.AfterTranslucentBlocks event) {
        Ghost shown = visibleGhost();
        if (shown == null) {
            return;
        }
        Vec3 camera = event.getLevelRenderState().cameraRenderState.pos;
        BlockPos origin = shown.origin();
        Vector3f offset = new Vector3f((float) (origin.getX() - camera.x), (float) (origin.getY() - camera.y), (float)
                (origin.getZ() - camera.z));
        shown.mesh().drawBlocks(RenderSystem.getModelViewMatrix(), offset, GHOST_ALPHA);
        MultiBufferSource.BufferSource buffers =
                Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderTypes.lines());
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        moveTo(pose, origin, camera);
        Vec3i size = shown.plan().size();
        outline(
                pose,
                lines,
                Shapes.create(0, 0, 0, size.getX(), size.getY(), size.getZ()),
                BlockPos.ZERO,
                shown.isLocked() ? LOCKED_COLOR : FOLLOWING_COLOR);
        List<BlockPos> marks = shown.obstacles();
        for (BlockPos mark : marks.subList(0, Math.min(marks.size(), MAX_MARKS))) {
            outline(pose, lines, MARK, mark.subtract(origin), MARK_COLOR);
        }
        pose.popPose();
        buffers.endBatch(RenderTypes.lines());
    }

    private static void outline(PoseStack pose, VertexConsumer lines, VoxelShape shape, BlockPos at, int color) {
        float width = Minecraft.getInstance().getWindow().getAppropriateLineWidth();
        ShapeRenderer.renderShape(pose, lines, shape, at.getX(), at.getY(), at.getZ(), color, width);
    }

    private static void renderHelp(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        Ghost shown = visibleGhost();
        if (shown == null || minecraft.options.hideGui || minecraft.screen != null) {
            return;
        }
        List<Component> lines = new ArrayList<>();
        if (!shown.obstacles().isEmpty()) {
            lines.add(Component.translatable(
                            "gmstructureprinter.report.in_the_way",
                            shown.obstacles().size())
                    .withStyle(ChatFormatting.RED));
        }
        lines.add(ClientSettings.settings()
                .mode()
                .label()
                .copy()
                .append(": ")
                .append(Component.translatable(
                        shown.isLocked() ? "gmstructureprinter.ghost.locked" : "gmstructureprinter.ghost.follow")));
        lines.add(Component.translatable(
                        "gmstructureprinter.ghost.keys",
                        PrinterKeys.ROTATE.getTranslatedKeyMessage(),
                        PrinterKeys.MIRROR.getTranslatedKeyMessage(),
                        PrinterKeys.RELEASE.getTranslatedKeyMessage())
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(
                        "gmstructureprinter.ghost.nudge",
                        PrinterKeys.UP.getTranslatedKeyMessage(),
                        PrinterKeys.DOWN.getTranslatedKeyMessage())
                .withStyle(ChatFormatting.GRAY));
        int lineHeight = minecraft.font.lineHeight + 2;
        int width = lines.stream().mapToInt(minecraft.font::width).max().orElse(0);
        int left = 6;
        int top = 7;
        graphics.fill(left - 3, top - 3, left + width + 3, top + lines.size() * lineHeight + 1, 0x90000000);
        for (Component line : lines) {
            graphics.text(minecraft.font, line, left, top, 0xFFFFFFFF);
            top += lineHeight;
        }
    }
}
