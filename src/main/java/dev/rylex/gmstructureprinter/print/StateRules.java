package dev.rylex.gmstructureprinter.print;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BambooLeaves;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.WallSide;

public final class StateRules {
    /** Decided by the blocks next to it, so it says nothing about what was printed. */
    private static final Set<Class<?>> NEIGHBOUR_TYPES = Set.of(
            StairsShape.class,
            WallSide.class,
            RedstoneSide.class,
            ChestType.class,
            NoteBlockInstrument.class,
            DripstoneThickness.class,
            BambooLeaves.class,
            RailShape.class);

    private static final Set<Class<?>> SHAPE_TYPES = Set.of(
            Direction.class,
            Direction.Axis.class,
            Half.class,
            DoubleBlockHalf.class,
            BedPart.class,
            SlabType.class,
            DoorHingeSide.class,
            AttachFace.class,
            BellAttachType.class,
            FrontAndTop.class,
            ComparatorMode.class);

    private static final Set<Property<?>> NEIGHBOUR_PROPERTIES = Set.of(
            BlockStateProperties.UP,
            BlockStateProperties.DOWN,
            BlockStateProperties.NORTH,
            BlockStateProperties.EAST,
            BlockStateProperties.SOUTH,
            BlockStateProperties.WEST,
            BlockStateProperties.IN_WALL,
            BlockStateProperties.SNOWY);

    private static final Set<Property<?>> SHAPE_PROPERTIES = Set.of(
            BlockStateProperties.OPEN,
            BlockStateProperties.HANGING,
            BlockStateProperties.INVERTED,
            BlockStateProperties.ROTATION_16,
            BlockStateProperties.DELAY,
            BlockStateProperties.NOTE);

    private static final Set<Property<?>> FROM_OTHER_MODS = new HashSet<>();

    private static final Set<IntegerProperty> COUNTS = Set.of(
            BlockStateProperties.CANDLES,
            BlockStateProperties.PICKLES,
            BlockStateProperties.FLOWER_AMOUNT,
            BlockStateProperties.SEGMENT_AMOUNT,
            BlockStateProperties.EGGS,
            BlockStateProperties.LAYERS);

    /** Survival players can't hold these as items, so they cost what they drop. */
    private static final Map<Block, Item> PAID_AS = Map.of(Blocks.FARMLAND, Items.DIRT, Blocks.DIRT_PATH, Items.DIRT);

    private StateRules() {}

    /** Only for properties that never change what the block is worth or what it holds. */
    public static void keep(Property<?> property) {
        FROM_OTHER_MODS.add(property);
    }

    public record Priced(BlockState state, List<ItemStack> price) {}

    public static Optional<Priced> price(BlockState original, List<PartEntry> parts) {
        Block block = original.getBlock();
        if (original.is(PrinterTags.NEVER_PRINT)) {
            return Optional.empty();
        }
        BlockDataSupport support = BlockDataSupport.Registry.find(block);
        if (support != null) {
            return support.price(parts)
                    .filter(price -> !price.isEmpty())
                    .map(price -> new Priced(clean(original, block), price));
        }
        if (block instanceof FlowerPotBlock pot && pot.getPotted() != Blocks.AIR) {
            Item plant = pot.getPotted().asItem();
            return plant == Items.AIR
                    ? Optional.empty()
                    : Optional.of(new Priced(
                            block.defaultBlockState(), List.of(new ItemStack(Items.FLOWER_POT), new ItemStack(plant))));
        }
        if (!(block.asItem() instanceof BlockItem item)) {
            return Optional.empty();
        }
        boolean wallVariant = item instanceof StandingAndWallBlockItem;
        BlockState state = clean(original, item.getBlock() == block || wallVariant ? block : item.getBlock());
        int count = count(state);
        if (count < 1) {
            return Optional.empty();
        }
        return Optional.of(new Priced(state, List.of(new ItemStack(PAID_AS.getOrDefault(block, item), count))));
    }

    public static BlockState clean(BlockState original, Block target) {
        BlockState state = target.defaultBlockState();
        for (Property<?> property : state.getProperties()) {
            if (keeps(property) && original.hasProperty(property)) {
                state = copy(original, state, property);
            }
        }
        if (target instanceof LeavesBlock && state.hasProperty(BlockStateProperties.PERSISTENT)) {
            state = state.setValue(BlockStateProperties.PERSISTENT, true);
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> property) {
        return to.setValue(property, from.getValue(property));
    }

    private static boolean keeps(Property<?> property) {
        return NEIGHBOUR_TYPES.contains(property.getValueClass())
                || SHAPE_TYPES.contains(property.getValueClass())
                || NEIGHBOUR_PROPERTIES.contains(property)
                || SHAPE_PROPERTIES.contains(property)
                || FROM_OTHER_MODS.contains(property)
                || property instanceof IntegerProperty number && COUNTS.contains(number);
    }

    private static boolean dependsOnNeighbours(Block block, Property<?> property) {
        if (block instanceof VineBlock || block instanceof MultifaceBlock) {
            return false;
        }
        return NEIGHBOUR_TYPES.contains(property.getValueClass()) || NEIGHBOUR_PROPERTIES.contains(property);
    }

    private static int count(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof VineBlock || block instanceof MultifaceBlock) {
            int faces = 0;
            for (Property<Boolean> face : PipeBlock.PROPERTY_BY_DIRECTION.values()) {
                if (state.hasProperty(face) && state.getValue(face)) {
                    faces++;
                }
            }
            return faces;
        }
        int count = 1;
        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty number && COUNTS.contains(number)) {
                count *= state.getValue(number);
            } else if (SlabType.DOUBLE.equals(state.getValue(property))) {
                count *= 2;
            }
        }
        return count;
    }

    public static boolean matches(BlockState existing, BlockState wanted) {
        if (existing.getBlock() != wanted.getBlock()) {
            return false;
        }
        for (Property<?> property : wanted.getProperties()) {
            if (keeps(property)
                    && !dependsOnNeighbours(wanted.getBlock(), property)
                    && !BlockStateProperties.OPEN.equals(property)
                    && !existing.getValue(property).equals(wanted.getValue(property))) {
                return false;
            }
        }
        return true;
    }

    public static BlockState fingerprint(BlockState cleaned) {
        BlockState state = cleaned.getBlock().defaultBlockState();
        for (Property<?> property : state.getProperties()) {
            if (keeps(property) && !dependsOnNeighbours(cleaned.getBlock(), property)) {
                state = copy(cleaned, state, property);
            }
        }
        return state;
    }
}
