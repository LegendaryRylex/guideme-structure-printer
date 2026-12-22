package dev.rylex.gmstructureprinter.block;

import dev.rylex.gmstructureprinter.config.PrinterConfig;
import dev.rylex.gmstructureprinter.print.BlockPrinter;
import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.Cell;
import dev.rylex.gmstructureprinter.print.ItemDrops;
import dev.rylex.gmstructureprinter.print.ItemSource;
import dev.rylex.gmstructureprinter.print.ItemTally;
import dev.rylex.gmstructureprinter.print.Payment;
import dev.rylex.gmstructureprinter.print.PrintPlan;
import dev.rylex.gmstructureprinter.print.PrintRequest;
import dev.rylex.gmstructureprinter.print.PrintService;
import dev.rylex.gmstructureprinter.print.PrintSettings;
import dev.rylex.gmstructureprinter.print.SiteScan;
import dev.rylex.gmstructureprinter.print.ToolSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.FallingBlock;
import org.jetbrains.annotations.Nullable;

final class PrintJob {
    private static final int ATTEMPTS_PER_TICK = 64;
    private static final int SETTLE_PER_TICK = 1024;
    private static final int RETRY_TICKS = 20;

    final UUID owner;
    final String ownerName;
    private final Blueprint blueprint;
    private final PrintSettings settings;
    private final BlockPos origin;
    private final Set<BlockPos> confirmed;
    private final PrintPlan plan;

    private boolean cleared;
    private int denied;
    private int total;

    @Nullable
    private Deque<PrintPlan.Unit> pending;

    private Deque<BlockPos> clears = new ArrayDeque<>();
    private final Set<BlockPos> pendingPositions = new HashSet<>();
    private final List<BlockPos> changed = new ArrayList<>();
    private ItemTally needs = new ItemTally();
    private int settled;
    private int sinceProgress;
    private int waitTicks;
    private JobStatus blockedBy = JobStatus.PRINTING;

    PrintJob(ServerPlayer player, PrintRequest request, SiteScan scan) {
        this(
                player.getUUID(),
                player.getGameProfile().getName(),
                request.blueprint(),
                request.settings(),
                request.origin(),
                Set.copyOf(request.confirmedBlockEntities()));
        begin(scan);
    }

    private PrintJob(
            UUID owner,
            String ownerName,
            Blueprint blueprint,
            PrintSettings settings,
            BlockPos origin,
            Set<BlockPos> confirmed) {
        this.owner = owner;
        this.ownerName = ownerName;
        this.blueprint = blueprint;
        this.settings = settings;
        this.origin = origin;
        this.confirmed = confirmed;
        this.plan = PrintPlan.of(blueprint, settings.rotation(), settings.mirror());
        this.total = plan.units().size();
    }

    private void begin(SiteScan scan) {
        pending = new ArrayDeque<>(scan.pending());
        clears = cleared ? new ArrayDeque<>() : new ArrayDeque<>(scan.clears());
        for (PrintPlan.Unit unit : scan.pending()) {
            unit.price().forEach(stack -> needs.add(stack, stack.getCount()));
            unit.cells().forEach(cell -> pendingPositions.add(origin.offset(cell.pos())));
        }
        plan.units().forEach(unit -> unit.cells().forEach(cell -> changed.add(origin.offset(cell.pos()))));
        changed.addAll(clears);
    }

    int total() {
        return total;
    }

    int done() {
        return pending == null ? 0 : total - pending.size();
    }

    int denied() {
        return denied;
    }

    ItemTally missing(ItemTally available) {
        ItemTally missing = new ItemTally();
        needs.forEach((item, count) -> {
            int shortfall = count - available.get(item);
            if (shortfall > 0) {
                missing.add(item, shortfall);
            }
        });
        return missing;
    }

    JobStatus tick(
            ServerLevel level,
            ServerPlayer actor,
            BlockPos printerPos,
            ItemSource items,
            ToolSource tools,
            ItemDrops drops) {
        if (pending == null) {
            begin(SiteScan.of(level, plan, origin, settings, printerPos, null));
        }
        if (waitTicks > 0) {
            waitTicks--;
            return blockedBy;
        }
        BlockPrinter printer =
                new BlockPrinter(level, actor, settings, origin, confirmed, items, tools, drops, printerPos);
        int budget = PrinterConfig.BLOCK_SPEED.get();
        while (budget > 0 && !clears.isEmpty()) {
            BlockPrinter.Outcome outcome = printer.clear(clears.peek());
            if (outcome == BlockPrinter.Outcome.NOT_LOADED || outcome == BlockPrinter.Outcome.IN_THE_WAY) {
                return waitFor(outcome);
            }
            clears.poll();
            if (outcome == BlockPrinter.Outcome.PLACED) {
                budget--;
            } else if (outcome == BlockPrinter.Outcome.DENIED) {
                denied++;
            }
        }
        if (!clears.isEmpty()) {
            return JobStatus.PRINTING;
        }
        cleared = true;
        if (pending.isEmpty()) {
            return settle(level);
        }
        return printUnits(level, actor, printer, items, budget);
    }

    private JobStatus printUnits(
            ServerLevel level, ServerPlayer actor, BlockPrinter printer, ItemSource items, int budget) {
        boolean free = actor.hasInfiniteMaterials();
        ItemTally available = free ? new ItemTally() : items.contents();
        boolean sound = true;
        for (int attempt = 0; attempt < ATTEMPTS_PER_TICK && budget > 0 && !pending.isEmpty(); attempt++) {
            PrintPlan.Unit unit = pending.poll();
            BlockPrinter.Outcome outcome = attempt(level, printer, unit, available, free, sound);
            switch (outcome) {
                case PLACED -> {
                    finish(unit);
                    budget--;
                    sound = false;
                    sinceProgress = 0;
                    if (!free) {
                        available = items.contents();
                    }
                }
                case ALREADY_DONE -> {
                    finish(unit);
                    sinceProgress = 0;
                }
                case DENIED -> {
                    finish(unit);
                    denied++;
                    sinceProgress = 0;
                }
                default -> {
                    pending.addLast(unit);
                    blockedBy = statusOf(outcome);
                    if (++sinceProgress >= pending.size()) {
                        sinceProgress = 0;
                        waitTicks = RETRY_TICKS;
                        return blockedBy;
                    }
                }
            }
        }
        return JobStatus.PRINTING;
    }

    private BlockPrinter.Outcome attempt(
            ServerLevel level,
            BlockPrinter printer,
            PrintPlan.Unit unit,
            ItemTally available,
            boolean free,
            boolean sound) {
        if (wouldFall(level, unit)) {
            return BlockPrinter.Outcome.MISSING_ITEMS;
        }
        if (free || ItemSource.covers(available, unit.price())) {
            return printer.place(unit, sound);
        }
        if (PrintService.substitutes(settings)) {
            PrintPlan.Unit swapped = Payment.substitute(unit, available, needs);
            if (swapped != null) {
                return printer.place(swapped, sound);
            }
        }
        return SiteScan.isDone(level, unit, origin)
                ? BlockPrinter.Outcome.ALREADY_DONE
                : BlockPrinter.Outcome.MISSING_ITEMS;
    }

    private boolean wouldFall(ServerLevel level, PrintPlan.Unit unit) {
        Cell cell = unit.cells().getFirst();
        BlockPos below = origin.offset(cell.pos()).below();
        return cell.state().getBlock() instanceof Fallable
                && pendingPositions.contains(below)
                && FallingBlock.isFree(level.getBlockState(below));
    }

    private void finish(PrintPlan.Unit unit) {
        unit.price().forEach(stack -> needs.add(stack, -stack.getCount()));
        unit.cells().forEach(cell -> pendingPositions.remove(origin.offset(cell.pos())));
    }

    private JobStatus settle(ServerLevel level) {
        int end = Math.min(settled + SETTLE_PER_TICK, changed.size());
        BlockPrinter.settle(level, changed.subList(settled, end));
        settled = end;
        return settled == changed.size() ? JobStatus.DONE : JobStatus.FINISHING;
    }

    void settleNow(ServerLevel level) {
        BlockPrinter.settle(level, changed);
    }

    private JobStatus waitFor(BlockPrinter.Outcome outcome) {
        blockedBy = statusOf(outcome);
        waitTicks = RETRY_TICKS;
        return blockedBy;
    }

    private static JobStatus statusOf(BlockPrinter.Outcome outcome) {
        return switch (outcome) {
            case IN_THE_WAY -> JobStatus.IN_THE_WAY;
            case ENTITY_IN_THE_WAY -> JobStatus.ENTITY_IN_THE_WAY;
            case NOT_LOADED -> JobStatus.NOT_LOADED;
            default -> JobStatus.MISSING_ITEMS;
        };
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("owner", owner);
        tag.putString("owner_name", ownerName);
        tag.put("blueprint", blueprint.save());
        PrintSettings.CODEC.encodeStart(NbtOps.INSTANCE, settings).ifSuccess(value -> tag.put("settings", value));
        tag.putLong("origin", origin.asLong());
        tag.putLongArray(
                "confirmed", confirmed.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putBoolean("cleared", cleared);
        tag.putInt("denied", denied);
        return tag;
    }

    static PrintJob load(CompoundTag tag, HolderLookup.Provider registries) {
        Set<BlockPos> confirmed = new HashSet<>();
        for (long pos : tag.getLongArray("confirmed")) {
            confirmed.add(BlockPos.of(pos));
        }
        PrintJob job = new PrintJob(
                tag.getUUID("owner"),
                tag.getString("owner_name"),
                Blueprint.load(tag.getCompound("blueprint"), registries.lookupOrThrow(Registries.BLOCK)),
                PrintSettings.CODEC
                        .parse(NbtOps.INSTANCE, tag.get("settings"))
                        .result()
                        .orElse(PrintSettings.DEFAULT),
                BlockPos.of(tag.getLong("origin")),
                confirmed);
        job.cleared = tag.getBoolean("cleared");
        job.denied = tag.getInt("denied");
        return job;
    }
}
