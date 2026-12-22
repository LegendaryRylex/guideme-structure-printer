package dev.rylex.gmstructureprinter.print;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PrintRequest(
        Optional<BlockPos> printer,
        Blueprint blueprint,
        BlockPos origin,
        PrintSettings settings,
        boolean skipsConfirmed,
        List<BlockPos> confirmedBlockEntities)
        implements CustomPacketPayload {
    public static final int MAX_POSITIONS = 4096;
    public static final Type<PrintRequest> TYPE = new Type<>(GuideMeStructurePrinter.id("print_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PrintRequest> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC),
            PrintRequest::printer,
            Blueprint.STREAM_CODEC,
            PrintRequest::blueprint,
            BlockPos.STREAM_CODEC,
            PrintRequest::origin,
            PrintSettings.STREAM_CODEC,
            PrintRequest::settings,
            ByteBufCodecs.BOOL,
            PrintRequest::skipsConfirmed,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_POSITIONS)),
            PrintRequest::confirmedBlockEntities,
            PrintRequest::new);

    public PrintRequest confirmed(List<BlockPos> blockEntities) {
        return new PrintRequest(printer, blueprint, origin, settings, true, blockEntities);
    }

    @Override
    public Type<PrintRequest> type() {
        return TYPE;
    }
}
