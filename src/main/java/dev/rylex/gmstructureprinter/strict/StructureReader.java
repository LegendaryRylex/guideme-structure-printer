package dev.rylex.gmstructureprinter.strict;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.rylex.gmstructureprinter.print.BlockDataSupport;
import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.Cell;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class StructureReader {
    private StructureReader() {}

    public static CompoundTag parse(String fileName, byte[] bytes) throws IOException, CommandSyntaxException {
        return fileName.endsWith(".snbt")
                ? NbtUtils.snbtToStructure(new String(bytes, StandardCharsets.UTF_8))
                : NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.unlimitedHeap());
    }

    public static Blueprint read(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag paletteTag = tag.getList("palettes")
                .map(all -> all.getListOrEmpty(0))
                .orElseGet(() -> tag.getListOrEmpty("palette"));
        List<BlockState> palette = new ArrayList<>();
        for (int i = 0; i < paletteTag.size(); i++) {
            palette.add(NbtUtils.readBlockState(
                    registries.lookupOrThrow(Registries.BLOCK), paletteTag.getCompoundOrEmpty(i)));
        }
        List<Cell> cells = new ArrayList<>();
        for (Tag entry : tag.getListOrEmpty("blocks")) {
            CompoundTag block = (CompoundTag) entry;
            BlockState state = palette.get(block.getIntOr("state", 0));
            if (state.isAir() || state.is(Blocks.STRUCTURE_VOID)) {
                continue;
            }
            ListTag at = block.getListOrEmpty("pos");
            BlockPos pos = new BlockPos(at.getIntOr(0, 0), at.getIntOr(1, 0), at.getIntOr(2, 0));
            BlockEntity blockEntity = null;
            if (block.contains("nbt") && BlockDataSupport.Registry.find(state.getBlock()) != null) {
                blockEntity = BlockEntity.loadStatic(pos, state, block.getCompoundOrEmpty("nbt"), registries);
            }
            cells.add(new Cell(pos, state, BlockDataSupport.Registry.readParts(state.getBlock(), blockEntity)));
        }
        return Blueprint.of(cells);
    }
}
