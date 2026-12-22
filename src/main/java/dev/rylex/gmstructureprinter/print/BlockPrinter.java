package dev.rylex.gmstructureprinter.print;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import org.jspecify.annotations.Nullable;

public final class BlockPrinter {
    public enum Outcome {
        PLACED,
        ALREADY_DONE,
        MISSING_ITEMS,
        DENIED,
        IN_THE_WAY,
        ENTITY_IN_THE_WAY,
        NOT_LOADED
    }

    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private final ServerLevel level;
    private final ServerPlayer actor;
    private final PrintSettings settings;
    private final BlockPos origin;
    private final Set<BlockPos> confirmed;
    private final ItemSource items;
    private final ToolSource tools;
    private final ItemDrops drops;

    private final @Nullable BlockPos printer;

    public BlockPrinter(
            ServerLevel level,
            ServerPlayer actor,
            PrintSettings settings,
            BlockPos origin,
            Set<BlockPos> confirmed,
            ItemSource items,
            ToolSource tools,
            ItemDrops drops,
            @Nullable BlockPos printer) {
        this.level = level;
        this.actor = actor;
        this.settings = settings;
        this.origin = origin;
        this.confirmed = confirmed;
        this.items = items;
        this.tools = tools;
        this.drops = drops;
        this.printer = printer;
    }

    private boolean free() {
        return actor.hasInfiniteMaterials();
    }

    public static boolean mayTouch(ServerLevel level, ServerPlayer actor, BlockPos pos) {
        return actor.mayBuild() && level.isInWorldBounds(pos) && level.mayInteract(actor, pos);
    }

    public Outcome place(PrintPlan.Unit unit) {
        return place(unit, true);
    }

    public Outcome place(PrintPlan.Unit unit, boolean sound) {
        for (Cell cell : unit.cells()) {
            if (!level.isLoaded(origin.offset(cell.pos()))) {
                return Outcome.NOT_LOADED;
            }
        }
        if (SiteScan.isDone(level, unit, origin)) {
            return Outcome.ALREADY_DONE;
        }
        for (Cell cell : unit.cells()) {
            BlockPos pos = origin.offset(cell.pos());
            if (!mayTouch(level, actor, pos)) {
                return Outcome.DENIED;
            }
            if (!canClear(pos)) {
                return Outcome.IN_THE_WAY;
            }
            if (!level.isUnobstructed(cell.state(), pos, CollisionContext.empty())) {
                return Outcome.ENTITY_IN_THE_WAY;
            }
        }
        if (!free() && !ItemSource.covers(items.contents(), unit.price())) {
            return Outcome.MISSING_ITEMS;
        }
        for (Cell cell : unit.cells()) {
            BlockPos pos = origin.offset(cell.pos());
            BlockState existing = level.getBlockState(pos);
            if (!SiteScan.isReplaceable(existing) && !mayBreak(pos, existing)) {
                return Outcome.DENIED;
            }
        }
        if (!free() && !items.take(unit.price())) {
            return Outcome.MISSING_ITEMS;
        }
        List<Removal> removals = new ArrayList<>();
        try (DropCapture capture = DropCapture.begin()) {
            for (Cell cell : unit.cells()) {
                removals.add(remove(origin.offset(cell.pos())));
            }
            if (!putAll(unit) || isCancelled(removals)) {
                restore(removals);
                if (!free()) {
                    items.giveBack(unit.price());
                }
                return Outcome.DENIED;
            }
            commit(removals, capture);
        }
        for (Removal removal : removals) {
            BlockPos pos = removal.snapshot().getPos();
            BlockState before = removal.snapshot().getState();
            BlockState now = level.getBlockState(pos);
            now.onPlace(level, pos, before, false);
            level.markAndNotifyBlock(pos, level.getChunkAt(pos), before, now, QUIET, 512);
        }
        if (sound) {
            playSound(unit);
        }
        return Outcome.PLACED;
    }

    public void playSound(PrintPlan.Unit unit) {
        Cell cell = unit.cells().getFirst();
        BlockPos pos = origin.offset(cell.pos());
        SoundType type = cell.state().getSoundType(level, pos, actor);
        level.playSound(
                null,
                pos,
                type.getPlaceSound(),
                SoundSource.BLOCKS,
                (type.getVolume() + 1) / 2,
                type.getPitch() * 0.8F);
    }

    public Outcome clear(BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return Outcome.NOT_LOADED;
        }
        BlockState existing = level.getBlockState(pos);
        if (existing.isAir()) {
            return Outcome.ALREADY_DONE;
        }
        if (!mayTouch(level, actor, pos)) {
            return Outcome.DENIED;
        }
        if (!canClear(pos)) {
            return Outcome.IN_THE_WAY;
        }
        if (!mayBreak(pos, existing)) {
            return Outcome.DENIED;
        }
        try (DropCapture capture = DropCapture.begin()) {
            commit(List.of(remove(pos)), capture);
        }
        return Outcome.PLACED;
    }

    private boolean canClear(BlockPos pos) {
        BlockState existing = level.getBlockState(pos);
        if (existing.isAir()) {
            return true;
        }
        if (SiteScan.isProtected(level, pos, existing) || pos.equals(printer)) {
            return false;
        }
        if (SiteScan.isReplaceable(existing)) {
            return true;
        }
        if (settings.mode() == PrintMode.PLACE) {
            return false;
        }
        if (level.getBlockEntity(pos) != null && !confirmed.contains(pos)) {
            return false;
        }
        return settings.mode() != PrintMode.REPLACE || free() || tools.bestFor(existing) != null;
    }

    private boolean mayBreak(BlockPos pos, BlockState existing) {
        return !CommonHooks.fireBlockBreak(level, actor.gameMode.getGameModeForPlayer(), actor, pos, existing)
                .isCanceled();
    }

    private record Removal(BlockSnapshot snapshot, List<ItemStack> loot) {}

    private boolean yieldsDrops() {
        return settings.mode() == PrintMode.REPLACE && !free();
    }

    private Removal remove(BlockPos pos) {
        BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, pos, QUIET);
        BlockState existing = snapshot.getState();
        List<ItemStack> loot = List.of();
        if (yieldsDrops() && !SiteScan.isReplaceable(existing)) {
            ItemStack tool = tools.bestFor(existing);
            loot = Block.getDrops(
                    existing, level, pos, level.getBlockEntity(pos), actor, tool == null ? ItemStack.EMPTY : tool);
        }
        if (!existing.isAir()) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET);
        }
        return new Removal(snapshot, loot);
    }

    private boolean putAll(PrintPlan.Unit unit) {
        for (Cell cell : unit.cells()) {
            BlockPos pos = origin.offset(cell.pos());
            level.captureBlockSnapshots = true;
            boolean set;
            try {
                set = level.setBlock(pos, cell.state(), QUIET);
            } finally {
                level.captureBlockSnapshots = false;
                level.capturedBlockSnapshots.clear();
            }
            if (!set) {
                return false;
            }
            if (!cell.parts().isEmpty()) {
                BlockDataSupport support =
                        BlockDataSupport.Registry.find(cell.state().getBlock());
                if (support == null || !support.apply(level.getBlockEntity(pos), cell.parts(), actor)) {
                    return false;
                }
            }
        }
        Cell main = unit.cells().getFirst();
        if (unit.cells().size() == 1 && !main.state().hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            main.state()
                    .getBlock()
                    .setPlacedBy(
                            level,
                            origin.offset(main.pos()),
                            main.state(),
                            actor,
                            unit.price().getFirst().copy());
        }
        return true;
    }

    private boolean isCancelled(List<Removal> removals) {
        for (Removal removal : removals) {
            if (EventHooks.onBlockPlace(actor, removal.snapshot(), Direction.UP)) {
                return true;
            }
        }
        return false;
    }

    private void restore(List<Removal> removals) {
        level.restoringBlockSnapshots = true;
        try {
            for (Removal removal : removals.reversed()) {
                BlockPos pos = removal.snapshot().getPos();
                if (!level.getBlockState(pos).isAir()) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET);
                }
                removal.snapshot().restore(QUIET);
            }
        } finally {
            level.restoringBlockSnapshots = false;
        }
    }

    private void commit(List<Removal> removals, DropCapture capture) {
        if (!yieldsDrops()) {
            return;
        }
        for (Removal removal : removals) {
            BlockState before = removal.snapshot().getState();
            if (!SiteScan.isReplaceable(before)) {
                ItemStack tool = tools.bestFor(before);
                if (tool != null && !tool.isEmpty()) {
                    tool.mineBlock(level, before, removal.snapshot().getPos(), actor);
                }
            }
            removal.loot().forEach(drops::accept);
        }
        capture.items().forEach(drops::accept);
    }

    /** Runs once at the end, because blocks printed before their support would pop off if updated one by one. */
    public static void settle(ServerLevel level, Collection<BlockPos> changed) {
        for (BlockPos pos : changed) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            BlockState updated = Block.updateFromNeighbourShapes(state, level, pos);
            Block.updateOrDestroy(state, updated, level, pos, Block.UPDATE_ALL);
        }
        for (BlockPos pos : changed) {
            if (level.isLoaded(pos)) {
                BlockState state = level.getBlockState(pos);
                state.updateNeighbourShapes(level, pos, Block.UPDATE_ALL);
                level.updateNeighborsAt(pos, state.getBlock());
                if (state.hasAnalogOutputSignal()) {
                    level.updateNeighbourForOutputSignal(pos, state.getBlock());
                }
            }
        }
    }
}
