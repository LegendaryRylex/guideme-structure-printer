package dev.rylex.gmstructureprinter.print;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public record SiteScan(
        List<PrintPlan.Unit> pending,
        List<BlockPos> clears,
        List<BlockPos> protectedBlocks,
        List<BlockPos> inTheWay,
        List<BlockPos> blockEntities,
        List<BlockPos> needTool) {

    public static SiteScan of(
            Level level,
            PrintPlan plan,
            BlockPos origin,
            PrintSettings settings,
            @Nullable BlockPos printer,
            @Nullable ToolSource tools) {
        SiteScan scan = new SiteScan(
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>());
        Map<BlockPos, BlockState> occupied = new HashMap<>();
        Vec3i size = plan.size();
        for (BlockPos cursor :
                BlockPos.betweenClosed(origin, origin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            BlockState existing = level.getBlockState(cursor);
            if (existing.isAir()) {
                continue;
            }
            BlockPos pos = cursor.immutable();
            if (isProtected(level, pos, existing) || pos.equals(printer)) {
                scan.protectedBlocks.add(pos);
            }
            occupied.put(pos, existing);
        }
        Set<BlockPos> wanted = new HashSet<>();
        for (PrintPlan.Unit unit : plan.units()) {
            boolean done = isDone(level, unit, origin);
            if (!done) {
                scan.pending.add(unit);
            }
            for (Cell cell : unit.cells()) {
                BlockPos pos = origin.offset(cell.pos());
                wanted.add(pos);
                BlockState existing = occupied.get(pos);
                if (done || existing == null || isReplaceable(existing)) {
                    continue;
                }
                if (settings.mode() == PrintMode.PLACE) {
                    scan.inTheWay.add(pos);
                } else {
                    scan.addObstacle(level, pos, existing, settings, tools);
                }
            }
        }
        if (settings.clearsWholeBox()) {
            occupied.forEach((pos, existing) -> {
                if (!wanted.contains(pos) && !(existing.getBlock() instanceof LiquidBlock)) {
                    scan.clears.add(pos);
                    scan.addObstacle(level, pos, existing, settings, tools);
                }
            });
        }
        return scan;
    }

    private void addObstacle(
            Level level, BlockPos pos, BlockState existing, PrintSettings settings, @Nullable ToolSource tools) {
        if (level.getBlockEntity(pos) != null) {
            blockEntities.add(pos);
        }
        if (settings.mode() == PrintMode.REPLACE && tools != null && tools.bestFor(existing) == null) {
            needTool.add(pos);
        }
    }

    public static boolean isProtected(Level level, BlockPos pos, BlockState state) {
        return state.is(PrinterTags.PROTECTED) || state.getDestroySpeed(level, pos) < 0;
    }

    public static boolean isReplaceable(BlockState state) {
        return state.isAir() || state.canBeReplaced() && !state.hasBlockEntity();
    }

    public static boolean isDone(Level level, PrintPlan.Unit unit, BlockPos origin) {
        for (Cell cell : unit.cells()) {
            BlockPos pos = origin.offset(cell.pos());
            BlockState existing = level.getBlockState(pos);
            if (!StateRules.matches(existing, cell.state())) {
                return false;
            }
            if (!cell.parts().isEmpty()
                    && !cell.parts()
                            .equals(BlockDataSupport.Registry.readParts(
                                    existing.getBlock(), level.getBlockEntity(pos)))) {
                return false;
            }
        }
        return true;
    }
}
