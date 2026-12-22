package dev.rylex.gmstructureprinter.block;

import com.google.common.collect.Maps;
import com.mojang.serialization.MapCodec;
import dev.rylex.gmstructureprinter.registry.PrinterRegistry;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public final class PrinterBlock extends BaseEntityBlock {
    public static final MapCodec<PrinterBlock> CODEC = simpleCodec(PrinterBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty PRINTING = BooleanProperty.create("printing");

    private static final double[][] NORTH_BOXES = {
        {0, 0, 0, 16, 2, 16},
        {1, 2, 1, 15, 8, 15},
        {0, 8, 0, 16, 10, 16},
        {1, 10, 2, 15, 12, 6},
        {1, 10, 6, 15, 14, 10},
        {1, 10, 10, 15, 15.5, 13}
    };
    private static final Map<Direction, VoxelShape> SHAPES =
            Maps.immutableEnumMap(Maps.toMap(Direction.Plane.HORIZONTAL, PrinterBlock::shapeFacing));

    public PrinterBlock(Properties properties) {
        super(properties);
        registerDefaultState(
                stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PRINTING, false));
    }

    private static VoxelShape shapeFacing(Direction facing) {
        VoxelShape shape = Shapes.empty();
        for (double[] box : NORTH_BOXES) {
            double x1 = box[0];
            double z1 = box[2];
            double x2 = box[3];
            double z2 = box[5];
            VoxelShape part =
                    switch (facing) {
                        case EAST -> box(16 - z2, box[1], x1, 16 - z1, box[4], x2);
                        case SOUTH -> box(16 - x2, box[1], 16 - z2, 16 - x1, box[4], 16 - z1);
                        case WEST -> box(z1, box[1], 16 - x2, z2, box[4], 16 - x1);
                        default -> box(x1, box[1], z1, x2, box[4], z2);
                    };
            shape = Shapes.or(shape, part);
        }
        return shape;
    }

    @Override
    protected MapCodec<PrinterBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PRINTING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PrinterBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide()
                ? null
                : createTickerHelper(
                        type,
                        PrinterRegistry.PRINTER_BLOCK_ENTITY.get(),
                        (tickLevel, pos, tickState, printer) -> printer.serverTick());
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof PrinterBlockEntity printer) {
            printer.welcome(player);
            player.openMenu(printer, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof PrinterBlockEntity printer) {
            printer.spillContents();
        }
        super.onRemove(state, level, pos, newState, moving);
    }
}
