package dev.rylex.gmstructureprinter.print;

import io.netty.handler.codec.DecoderException;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public record Blueprint(Vec3i size, List<Cell> cells) {
    public static final int MAX_SIDE = 256;
    public static final int MAX_CELLS = 262144;
    public static final int MAX_PARTS = 16;
    public static final Blueprint EMPTY = new Blueprint(Vec3i.ZERO, List.of());

    public static final StreamCodec<RegistryFriendlyByteBuf, Blueprint> STREAM_CODEC =
            StreamCodec.of(Blueprint::encode, Blueprint::decode);

    public static Blueprint of(Collection<Cell> source) {
        if (source.isEmpty()) {
            return EMPTY;
        }
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (Cell cell : source) {
            BlockPos pos = cell.pos();
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        Vec3i size = new Vec3i(maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);
        List<Cell> cells = new ArrayList<>(source.size());
        for (Cell cell : source) {
            cells.add(new Cell(cell.pos().offset(-minX, -minY, -minZ), cell.state(), cell.parts()));
        }
        cells.sort(Comparator.comparingLong(cell -> index(cell.pos(), size)));
        return new Blueprint(size, List.copyOf(cells));
    }

    public boolean isEmpty() {
        return cells.isEmpty();
    }

    public int longestSide() {
        return Math.max(size.getX(), Math.max(size.getY(), size.getZ()));
    }

    private static long index(BlockPos pos, Vec3i size) {
        return ((long) pos.getY() * size.getZ() + pos.getZ()) * size.getX() + pos.getX();
    }

    private static BlockPos position(long index, Vec3i size) {
        int x = (int) (index % size.getX());
        long rest = index / size.getX();
        return new BlockPos(x, (int) (rest / size.getZ()), (int) (rest % size.getZ()));
    }

    private static void encode(RegistryFriendlyByteBuf buf, Blueprint blueprint) {
        Vec3i size = blueprint.size;
        buf.writeVarInt(size.getX());
        buf.writeVarInt(size.getY());
        buf.writeVarInt(size.getZ());
        Object2IntLinkedOpenHashMap<BlockState> palette = blueprint.palette();
        buf.writeVarInt(palette.size());
        for (BlockState state : palette.keySet()) {
            buf.writeVarInt(Block.getId(state));
        }
        buf.writeVarInt(blueprint.cells.size());
        long previous = -1;
        for (Cell cell : blueprint.cells) {
            long index = index(cell.pos(), size);
            buf.writeVarInt((int) (index - previous));
            previous = index;
            buf.writeVarInt(palette.getInt(cell.state()) << 1 | (cell.parts().isEmpty() ? 0 : 1));
            if (!cell.parts().isEmpty()) {
                buf.writeVarInt(cell.parts().size());
                for (PartEntry part : cell.parts()) {
                    PartEntry.STREAM_CODEC.encode(buf, part);
                }
            }
        }
    }

    private static Blueprint decode(RegistryFriendlyByteBuf buf) {
        Vec3i size = new Vec3i(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        require(validSide(size.getX()) && validSide(size.getY()) && validSide(size.getZ()), "size");
        long volume = (long) size.getX() * size.getY() * size.getZ();
        int paletteSize = buf.readVarInt();
        require(paletteSize >= 0 && paletteSize <= buf.readableBytes(), "palette");
        List<BlockState> palette = new ArrayList<>(paletteSize);
        for (int i = 0; i < paletteSize; i++) {
            BlockState state = Block.BLOCK_STATE_REGISTRY.byId(buf.readVarInt());
            require(state != null, "block state");
            palette.add(state);
        }
        int count = buf.readVarInt();
        require(count >= 0 && count <= MAX_CELLS && count <= volume && count <= buf.readableBytes(), "cell count");
        List<Cell> cells = new ArrayList<>(count);
        long index = -1;
        for (int i = 0; i < count; i++) {
            int step = buf.readVarInt();
            index += step;
            require(step > 0 && index < volume, "position");
            int entry = buf.readVarInt();
            require(entry >= 0 && entry >> 1 < paletteSize, "palette index");
            List<PartEntry> parts = List.of();
            if ((entry & 1) == 1) {
                int partCount = buf.readVarInt();
                require(partCount > 0 && partCount <= MAX_PARTS, "part count");
                PartEntry[] read = new PartEntry[partCount];
                for (int p = 0; p < partCount; p++) {
                    read[p] = PartEntry.STREAM_CODEC.decode(buf);
                }
                parts = List.of(read);
            }
            cells.add(new Cell(position(index, size), palette.get(entry >> 1), parts));
        }
        return new Blueprint(size, List.copyOf(cells));
    }

    private static boolean validSide(int side) {
        return side >= 0 && side <= MAX_SIDE;
    }

    private static void require(boolean valid, String what) {
        if (!valid) {
            throw new DecoderException("Invalid structure " + what);
        }
    }

    private Object2IntLinkedOpenHashMap<BlockState> palette() {
        Object2IntLinkedOpenHashMap<BlockState> palette = new Object2IntLinkedOpenHashMap<>();
        for (Cell cell : cells) {
            palette.putIfAbsent(cell.state(), palette.size());
        }
        return palette;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("size", new int[] {size.getX(), size.getY(), size.getZ()});
        Object2IntLinkedOpenHashMap<BlockState> palette = palette();
        ListTag states = new ListTag();
        palette.keySet().forEach(state -> states.add(NbtUtils.writeBlockState(state)));
        tag.put("palette", states);
        int[] packed = new int[cells.size() * 2];
        ListTag parts = new ListTag();
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            packed[i * 2] = (int) index(cell.pos(), size);
            packed[i * 2 + 1] = palette.getInt(cell.state());
            if (!cell.parts().isEmpty()) {
                CompoundTag entry = new CompoundTag();
                entry.putInt("cell", i);
                ListTag list = new ListTag();
                cell.parts().forEach(part -> list.add(part.save()));
                entry.put("parts", list);
                parts.add(entry);
            }
        }
        tag.putIntArray("cells", packed);
        tag.put("parts", parts);
        return tag;
    }

    public static Blueprint load(CompoundTag tag, HolderGetter<Block> blocks) {
        int[] dims = tag.getIntArray("size").orElse(new int[0]);
        int[] packed = tag.getIntArray("cells").orElse(new int[0]);
        if (dims.length != 3 || packed.length == 0) {
            return EMPTY;
        }
        Vec3i size = new Vec3i(dims[0], dims[1], dims[2]);
        List<BlockState> palette = new ArrayList<>();
        for (Tag state : tag.getListOrEmpty("palette")) {
            palette.add(NbtUtils.readBlockState(blocks, (CompoundTag) state));
        }
        List<Cell> cells = new ArrayList<>(packed.length / 2);
        for (int i = 0; i < packed.length; i += 2) {
            cells.add(new Cell(position(packed[i], size), palette.get(packed[i + 1])));
        }
        for (Tag entry : tag.getListOrEmpty("parts")) {
            CompoundTag partTag = (CompoundTag) entry;
            List<PartEntry> parts = new ArrayList<>();
            for (Tag part : partTag.getListOrEmpty("parts")) {
                parts.add(PartEntry.load((CompoundTag) part));
            }
            int cell = partTag.getIntOr("cell", 0);
            cells.set(cell, new Cell(cells.get(cell).pos(), cells.get(cell).state(), List.copyOf(parts)));
        }
        return new Blueprint(size, List.copyOf(cells));
    }
}
