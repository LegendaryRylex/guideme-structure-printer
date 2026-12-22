package dev.rylex.gmstructureprinter.print;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public record Cell(BlockPos pos, BlockState state, List<PartEntry> parts) {
    public Cell(BlockPos pos, BlockState state) {
        this(pos, state, List.of());
    }
}
