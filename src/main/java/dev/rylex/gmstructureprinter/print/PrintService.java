package dev.rylex.gmstructureprinter.print;

import dev.rylex.gmstructureprinter.block.PrinterBlockEntity;
import dev.rylex.gmstructureprinter.config.PrinterConfig;
import dev.rylex.gmstructureprinter.print.PrintReport.Status;
import dev.rylex.gmstructureprinter.registry.PrinterRegistry;
import dev.rylex.gmstructureprinter.strict.StructureLibrary;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

public final class PrintService {
    private static final int COOLDOWN_TICKS = 10;

    private PrintService() {}

    public static PrintReport handle(ServerPlayer player, PrintRequest request) {
        if (player.isSpectator() || !player.isAlive()) {
            return PrintReport.of(Status.NO_PERMISSION);
        }
        if (request.printer().isPresent()) {
            return startJob(player, request, request.printer().get());
        }
        if (!isHoldingPrinter(player)) {
            return PrintReport.of(Status.NO_PRINTER);
        }
        if (player.getCooldowns().isOnCooldown(PrinterRegistry.PRINTER_ITEM.get())) {
            return PrintReport.of(Status.BUSY);
        }
        player.getCooldowns().addCooldown(PrinterRegistry.PRINTER_ITEM.get(), COOLDOWN_TICKS);
        return printNow(player, request);
    }

    private static boolean isHoldingPrinter(ServerPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (player.getItemInHand(hand).is(PrinterRegistry.PRINTER_ITEM.get())) {
                return true;
            }
        }
        return false;
    }

    public static PrintReport printNow(ServerPlayer player, PrintRequest request) {
        if (!PrinterConfig.ITEM_ENABLED.get()) {
            return PrintReport.of(Status.DISABLED);
        }
        ServerLevel level = player.serverLevel();
        boolean free = player.hasInfiniteMaterials();
        ToolSource tools = free ? null : ToolSource.of(player.getInventory());
        Checked checked = check(
                player,
                request,
                player.blockPosition(),
                PrinterConfig.ITEM_RANGE.get(),
                PrinterConfig.ITEM_MAX_BLOCKS.get(),
                PrinterConfig.ITEM_MAX_SIDE.get(),
                null,
                tools);
        if (checked.refusal() != null) {
            return checked.refusal();
        }
        SiteScan scan = checked.scan();
        BlockPos origin = request.origin();
        List<BlockPos> occupied = new ArrayList<>();
        for (PrintPlan.Unit unit : scan.pending()) {
            for (Cell cell : unit.cells()) {
                BlockPos pos = origin.offset(cell.pos());
                if (!level.isUnobstructed(cell.state(), pos, CollisionContext.empty())) {
                    occupied.add(pos);
                }
            }
        }
        if (!occupied.isEmpty()) {
            return PrintReport.at(Status.ENTITY_IN_THE_WAY, occupied);
        }
        ItemSource items = new ItemSource.PlayerItems(player.getInventory());
        List<PrintPlan.Unit> units = scan.pending();
        if (!free) {
            Payment.Allocation allocation = Payment.allocate(units, items.contents(), substitutes(request.settings()));
            if (!allocation.missing().isEmpty()) {
                return new PrintReport(
                        Status.MISSING_ITEMS, 0, 0, allocation.missing().lines(), List.of(), List.of());
            }
            units = allocation.units();
        }
        List<ItemStack> drops = new ArrayList<>();
        BlockPrinter printer = new BlockPrinter(
                level,
                player,
                request.settings(),
                origin,
                new HashSet<>(request.confirmedBlockEntities()),
                items,
                ToolSource.of(player.getInventory()),
                drops::add,
                null);
        List<BlockPos> changed = new ArrayList<>();
        int placed = 0;
        int denied = 0;
        for (BlockPos pos : scan.clears()) {
            BlockPrinter.Outcome outcome = printer.clear(pos);
            if (outcome == BlockPrinter.Outcome.PLACED) {
                changed.add(pos);
            } else if (outcome != BlockPrinter.Outcome.ALREADY_DONE) {
                denied++;
            }
        }
        for (PrintPlan.Unit unit : units) {
            BlockPrinter.Outcome outcome = printer.place(unit, placed == 0);
            if (outcome == BlockPrinter.Outcome.PLACED) {
                placed += unit.cells().size();
                unit.cells().forEach(cell -> changed.add(origin.offset(cell.pos())));
            } else if (outcome != BlockPrinter.Outcome.ALREADY_DONE) {
                denied += unit.cells().size();
            }
        }
        BlockPrinter.settle(level, changed);
        drops.forEach(stack -> ItemHandlerHelper.giveItemToPlayer(player, stack));
        return new PrintReport(Status.PRINTED, placed, denied, List.of(), List.of(), List.of());
    }

    private static PrintReport startJob(ServerPlayer player, PrintRequest request, BlockPos printerPos) {
        if (!PrinterConfig.BLOCK_ENABLED.get()) {
            return PrintReport.of(Status.DISABLED);
        }
        ServerLevel level = player.serverLevel();
        int range = PrinterConfig.BLOCK_RANGE.get();
        if (!level.isLoaded(printerPos)
                || !(level.getBlockEntity(printerPos) instanceof PrinterBlockEntity printer)
                || !player.blockPosition().closerThan(printerPos, range + 16)) {
            return PrintReport.of(Status.NO_PRINTER);
        }
        if (!printer.knows(player) || !level.mayInteract(player, printerPos)) {
            return PrintReport.of(Status.NO_PERMISSION);
        }
        if (printer.hasJob()) {
            return PrintReport.of(Status.BUSY);
        }
        boolean free = player.hasInfiniteMaterials();
        Checked checked = check(
                player,
                request,
                printerPos,
                range,
                PrinterConfig.BLOCK_MAX_BLOCKS.get(),
                PrinterConfig.BLOCK_MAX_SIDE.get(),
                printerPos,
                free ? null : printer.tools());
        if (checked.refusal() != null) {
            return checked.refusal();
        }
        printer.start(player, request, checked.scan());
        return PrintReport.of(Status.STARTED);
    }

    public static boolean substitutes(PrintSettings settings) {
        return settings.substitutes() && PrinterConfig.SUBSTITUTES_ENABLED.get();
    }

    private record Checked(
            @Nullable PrintReport refusal, @Nullable SiteScan scan) {
        static Checked refuse(PrintReport report) {
            return new Checked(report, null);
        }

        static Checked refuse(Status status) {
            return refuse(PrintReport.of(status));
        }
    }

    private static Checked check(
            ServerPlayer player,
            PrintRequest request,
            BlockPos centre,
            int range,
            int maxBlocks,
            int maxSide,
            @Nullable BlockPos printer,
            @Nullable ToolSource tools) {
        Blueprint blueprint = request.blueprint();
        PrintSettings settings = request.settings();
        if (!PrinterConfig.allows(settings.mode())) {
            return Checked.refuse(Status.DISABLED);
        }
        if (blueprint.cells().size() > maxBlocks || blueprint.longestSide() > maxSide) {
            return Checked.refuse(Status.TOO_BIG);
        }
        if (PrinterConfig.STRICT.get() && !StructureLibrary.get(player.server).permits(blueprint)) {
            return Checked.refuse(Status.UNKNOWN_STRUCTURE);
        }
        PrintPlan plan = PrintPlan.of(blueprint, settings.rotation(), settings.mirror());
        if (plan.units().isEmpty()) {
            return Checked.refuse(Status.NOTHING_TO_PRINT);
        }
        BlockPos origin = request.origin();
        Vec3i size = plan.size();
        BlockPos end = origin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        if (!isInRange(centre, origin, end, range)) {
            return Checked.refuse(Status.OUT_OF_RANGE);
        }
        ServerLevel level = player.serverLevel();
        if (!level.isInWorldBounds(origin) || !level.isInWorldBounds(end) || !level.hasChunksAt(origin, end)) {
            return Checked.refuse(Status.OUT_OF_RANGE);
        }
        SiteScan scan = SiteScan.of(level, plan, origin, settings, printer, tools);
        if (!scan.protectedBlocks().isEmpty()) {
            return Checked.refuse(PrintReport.at(Status.PROTECTED, scan.protectedBlocks()));
        }
        if (!mayTouchAll(level, player, scan, origin)) {
            return Checked.refuse(Status.NO_PERMISSION);
        }
        if (!scan.inTheWay().isEmpty()) {
            return Checked.refuse(PrintReport.at(Status.IN_THE_WAY, scan.inTheWay()));
        }
        if (!scan.needTool().isEmpty()) {
            return Checked.refuse(PrintReport.at(Status.NEEDS_TOOL, scan.needTool()));
        }
        boolean asksAboutSkips = !plan.skipped().isEmpty() && !request.skipsConfirmed();
        if (asksAboutSkips || !new HashSet<>(request.confirmedBlockEntities()).containsAll(scan.blockEntities())) {
            return Checked.refuse(new PrintReport(
                    Status.CONFIRM,
                    0,
                    0,
                    List.of(),
                    PrintReport.capped(scan.blockEntities()),
                    PrintReport.skipped(plan.skipped())));
        }
        return new Checked(null, scan);
    }

    private static boolean mayTouchAll(ServerLevel level, ServerPlayer player, SiteScan scan, BlockPos origin) {
        for (BlockPos pos : scan.clears()) {
            if (!BlockPrinter.mayTouch(level, player, pos)) {
                return false;
            }
        }
        for (PrintPlan.Unit unit : scan.pending()) {
            for (Cell cell : unit.cells()) {
                if (!BlockPrinter.mayTouch(level, player, origin.offset(cell.pos()))) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean isInRange(BlockPos centre, BlockPos from, BlockPos to, int range) {
        return BoundingBox.fromCorners(from, to).inflatedBy(range).isInside(centre) && Level.isInSpawnableBounds(from);
    }

    public static PrintRequest request(
            Optional<BlockPos> printer, Blueprint blueprint, BlockPos origin, PrintSettings settings) {
        return new PrintRequest(printer, blueprint, origin, settings, false, List.of());
    }
}
