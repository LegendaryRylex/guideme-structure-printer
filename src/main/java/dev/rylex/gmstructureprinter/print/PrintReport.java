package dev.rylex.gmstructureprinter.print;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.block.Block;

public record PrintReport(
        Status status,
        int placed,
        int denied,
        List<ItemTally.Line> items,
        List<BlockPos> positions,
        List<Skipped> skipped)
        implements CustomPacketPayload {
    public static final Type<PrintReport> TYPE = new Type<>(GuideMeStructurePrinter.id("print_report"));

    public enum Status {
        PRINTED,
        STARTED,
        CONFIRM,
        MISSING_ITEMS,
        IN_THE_WAY,
        PROTECTED,
        NEEDS_TOOL,
        ENTITY_IN_THE_WAY,
        NO_PERMISSION,
        TOO_BIG,
        OUT_OF_RANGE,
        NOTHING_TO_PRINT,
        UNKNOWN_STRUCTURE,
        DISABLED,
        NO_PRINTER,
        BUSY;

        static final StreamCodec<ByteBuf, Status> STREAM_CODEC =
                ByteBufCodecs.idMapper(i -> values()[Math.floorMod(i, values().length)], Status::ordinal);

        public boolean isSuccess() {
            return this == PRINTED || this == STARTED;
        }

        public String key() {
            return "gmstructureprinter.report." + name().toLowerCase(Locale.ROOT);
        }
    }

    public record Skipped(Block block, int count) {
        static final StreamCodec<RegistryFriendlyByteBuf, Skipped> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.registry(Registries.BLOCK),
                Skipped::block,
                ByteBufCodecs.VAR_INT,
                Skipped::count,
                Skipped::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, PrintReport> STREAM_CODEC = StreamCodec.composite(
            Status.STREAM_CODEC,
            PrintReport::status,
            ByteBufCodecs.VAR_INT,
            PrintReport::placed,
            ByteBufCodecs.VAR_INT,
            PrintReport::denied,
            ItemTally.Line.STREAM_CODEC.apply(ByteBufCodecs.list()),
            PrintReport::items,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()),
            PrintReport::positions,
            Skipped.STREAM_CODEC.apply(ByteBufCodecs.list()),
            PrintReport::skipped,
            PrintReport::new);

    public static PrintReport of(Status status) {
        return new PrintReport(status, 0, 0, List.of(), List.of(), List.of());
    }

    public static PrintReport at(Status status, List<BlockPos> positions) {
        return new PrintReport(status, 0, 0, List.of(), capped(positions), List.of());
    }

    static List<BlockPos> capped(List<BlockPos> positions) {
        return List.copyOf(positions.subList(0, Math.min(positions.size(), PrintRequest.MAX_POSITIONS)));
    }

    static List<Skipped> skipped(Map<Block, Integer> skipped) {
        return skipped.entrySet().stream()
                .map(entry -> new Skipped(entry.getKey(), entry.getValue()))
                .toList();
    }

    public Component message() {
        return switch (status) {
            case PRINTED ->
                denied == 0
                        ? Component.translatable(status.key(), placed)
                        : Component.translatable(status.key() + ".denied", placed, denied);
            case IN_THE_WAY, PROTECTED, NEEDS_TOOL -> Component.translatable(status.key(), positions.size());
            default -> Component.translatable(status.key());
        };
    }

    @Override
    public Type<PrintReport> type() {
        return TYPE;
    }
}
