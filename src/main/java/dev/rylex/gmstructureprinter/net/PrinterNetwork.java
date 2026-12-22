package dev.rylex.gmstructureprinter.net;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import dev.rylex.gmstructureprinter.block.PrinterBlockEntity;
import dev.rylex.gmstructureprinter.block.PrinterMenu;
import dev.rylex.gmstructureprinter.print.PrintReport;
import dev.rylex.gmstructureprinter.print.PrintRequest;
import dev.rylex.gmstructureprinter.print.PrintService;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@EventBusSubscriber(modid = GuideMeStructurePrinter.MOD_ID)
public final class PrinterNetwork {
    private static Consumer<PrintReport> reportListener = report -> {};

    private PrinterNetwork() {}

    public static void onReport(Consumer<PrintReport> listener) {
        reportListener = listener;
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(PrintRequest.TYPE, PrintRequest.STREAM_CODEC, PrinterNetwork::handleRequest);
        registrar.playToServer(PrinterAction.TYPE, PrinterAction.STREAM_CODEC, PrinterNetwork::handleAction);
        registrar.playToClient(
                PrintReport.TYPE,
                PrintReport.STREAM_CODEC,
                (report, context) -> context.enqueueWork(() -> reportListener.accept(report)));
    }

    private static void handleRequest(PrintRequest request, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                context.reply(PrintService.handle(player, request));
            }
        });
    }

    private static void handleAction(PrinterAction action, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().containerMenu instanceof PrinterMenu menu
                    && menu.pos().equals(action.printer())
                    && menu.stillValid(context.player())
                    && context.player().level().getBlockEntity(action.printer())
                            instanceof PrinterBlockEntity printer) {
                switch (action.kind()) {
                    case PAUSE -> printer.setPaused(true);
                    case RESUME -> printer.setPaused(false);
                    case CANCEL -> printer.cancel();
                }
            }
        });
    }
}
