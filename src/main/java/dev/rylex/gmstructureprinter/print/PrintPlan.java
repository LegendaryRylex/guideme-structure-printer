package dev.rylex.gmstructureprinter.print;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.MossyCarpetBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public record PrintPlan(Vec3i size, List<Unit> units, Map<Block, Integer> skipped) {
    /** Cells that share one item, such as both halves of a door, and so are paid for and placed together. */
    public record Unit(List<Cell> cells, List<ItemStack> price) {}

    public static PrintPlan of(Blueprint blueprint, Rotation rotation, Mirror mirror) {
        Vec3i size = blueprint.size();
        Map<BlockPos, Cell> cells = new LinkedHashMap<>();
        Map<BlockPos, List<ItemStack>> prices = new HashMap<>();
        Map<Block, Integer> skipped = new LinkedHashMap<>();
        for (Cell cell : blueprint.cells()) {
            BlockState original = cell.state();
            if (original.isAir() || growsBack(original)) {
                continue;
            }
            Optional<StateRules.Priced> priced = StateRules.price(original, cell.parts());
            if (priced.isEmpty()) {
                skipped.merge(original.getBlock(), 1, Integer::sum);
                continue;
            }
            BlockPos pos = turn(cell.pos(), size, rotation, mirror);
            BlockState state = priced.get().state().mirror(mirror).rotate(rotation);
            BlockDataSupport support = BlockDataSupport.Registry.find(state.getBlock());
            List<PartEntry> parts = support == null ? List.of() : support.transform(cell.parts(), mirror, rotation);
            cells.put(pos, new Cell(pos, state, parts));
            prices.put(pos, priced.get().price());
        }
        List<Unit> units = new ArrayList<>(cells.size());
        Set<BlockPos> used = new HashSet<>();
        for (Cell cell : cells.values()) {
            if (used.contains(cell.pos())) {
                continue;
            }
            Direction towards = otherHalf(cell.state());
            if (towards == null) {
                units.add(new Unit(List.of(cell), prices.get(cell.pos())));
                continue;
            }
            Cell other = cells.get(cell.pos().relative(towards));
            if (other == null
                    || other.state().getBlock() != cell.state().getBlock()
                    || otherHalf(other.state()) != towards.getOpposite()
                    || used.contains(other.pos())) {
                skipped.merge(cell.state().getBlock(), 1, Integer::sum);
                continue;
            }
            used.add(cell.pos());
            used.add(other.pos());
            units.add(new Unit(
                    isMain(cell.state()) ? List.of(cell, other) : List.of(other, cell), prices.get(cell.pos())));
        }
        units.sort(Comparator.comparingInt(
                        (Unit unit) -> unit.cells().getFirst().state().canOcclude() ? 0 : 1)
                .thenComparingInt(unit -> unit.cells().getFirst().pos().getY()));
        return new PrintPlan(turnedSize(size, rotation), List.copyOf(units), Map.copyOf(skipped));
    }

    private static boolean growsBack(BlockState state) {
        return state.getBlock() instanceof MossyCarpetBlock && !state.getValue(MossyCarpetBlock.BASE)
                || state.getBlock() instanceof PitcherCropBlock
                        && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
    }

    private static Direction otherHalf(BlockState state) {
        if (state.getBlock() instanceof PitcherCropBlock) {
            return null;
        }
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF).getDirectionToOther();
        }
        if (state.getBlock() instanceof BedBlock) {
            Direction facing = state.getValue(BedBlock.FACING);
            return state.getValue(BedBlock.PART) == BedPart.FOOT ? facing : facing.getOpposite();
        }
        return null;
    }

    private static boolean isMain(BlockState state) {
        return state.getBlock() instanceof BedBlock
                ? state.getValue(BedBlock.PART) == BedPart.FOOT
                : state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
    }

    public static Vec3i turnedSize(Vec3i size, Rotation rotation) {
        boolean quarter = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
        return quarter ? new Vec3i(size.getZ(), size.getY(), size.getX()) : size;
    }

    static BlockPos turn(BlockPos pos, Vec3i size, Rotation rotation, Mirror mirror) {
        int x = mirror == Mirror.FRONT_BACK ? size.getX() - 1 - pos.getX() : pos.getX();
        int z = mirror == Mirror.LEFT_RIGHT ? size.getZ() - 1 - pos.getZ() : pos.getZ();
        return switch (rotation) {
            case NONE -> new BlockPos(x, pos.getY(), z);
            case CLOCKWISE_90 -> new BlockPos(size.getZ() - 1 - z, pos.getY(), x);
            case CLOCKWISE_180 -> new BlockPos(size.getX() - 1 - x, pos.getY(), size.getZ() - 1 - z);
            case COUNTERCLOCKWISE_90 -> new BlockPos(z, pos.getY(), size.getX() - 1 - x);
        };
    }

    public ItemTally cost() {
        ItemTally tally = new ItemTally();
        for (Unit unit : units) {
            unit.price().forEach(stack -> tally.add(stack, stack.getCount()));
        }
        return tally;
    }
}
