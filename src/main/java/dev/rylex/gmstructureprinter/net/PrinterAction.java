package dev.rylex.gmstructureprinter.net;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PrinterAction(BlockPos printer, Kind kind) implements CustomPacketPayload {
    public enum Kind {
        PAUSE,
        RESUME,
        CANCEL
    }

    public static final Type<PrinterAction> TYPE = new Type<>(GuideMeStructurePrinter.id("printer_action"));
    public static final StreamCodec<ByteBuf, PrinterAction> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC,
            PrinterAction::printer,
            ByteBufCodecs.idMapper(i -> Kind.values()[Math.floorMod(i, Kind.values().length)], Kind::ordinal),
            PrinterAction::kind,
            PrinterAction::new);

    @Override
    public Type<PrinterAction> type() {
        return TYPE;
    }
}
