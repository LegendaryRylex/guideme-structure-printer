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
        ListTag paletteTag = tag.contains("palettes", Tag.TAG_LIST)
                ? tag.getList("palettes", Tag.TAG_LIST).getList(0)
                : tag.getList("palette", Tag.TAG_COMPOUND);
        List<BlockState> palette = new ArrayList<>();
        for (int i = 0; i < paletteTag.size(); i++) {
            palette.add(NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), paletteTag.getCompound(i)));
        }
        List<Cell> cells = new ArrayList<>();
        for (Tag entry : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) entry;
            BlockState state = palette.get(block.getInt("state"));
            if (state.isAir() || state.is(Blocks.STRUCTURE_VOID)) {
                continue;
            }
            ListTag at = block.getList("pos", Tag.TAG_INT);
            BlockPos pos = new BlockPos(at.getInt(0), at.getInt(1), at.getInt(2));
            BlockEntity blockEntity = null;
            if (block.contains("nbt", Tag.TAG_COMPOUND) && BlockDataSupport.Registry.find(state.getBlock()) != null) {
                blockEntity = BlockEntity.loadStatic(pos, state, block.getCompound("nbt"), registries);
            }
            cells.add(new Cell(pos, state, BlockDataSupport.Registry.readParts(state.getBlock(), blockEntity)));
        }
        return Blueprint.of(cells);
    }
}
