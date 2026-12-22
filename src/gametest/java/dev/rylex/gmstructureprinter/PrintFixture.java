package dev.rylex.gmstructureprinter;

import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.Cell;
import dev.rylex.gmstructureprinter.print.PrintMode;
import dev.rylex.gmstructureprinter.print.PrintReport;
import dev.rylex.gmstructureprinter.print.PrintRequest;
import dev.rylex.gmstructureprinter.print.PrintService;
import dev.rylex.gmstructureprinter.print.PrintSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

final class PrintFixture implements AutoCloseable {
    static final BlockPos ORIGIN = new BlockPos(1, 1, 1);

    final GameTestHelper helper;
    final ServerPlayer player;
    private final List<Cell> cells = new ArrayList<>();
    PrintSettings settings = PrintSettings.DEFAULT;

    @SuppressWarnings("removal")
    PrintFixture(GameTestHelper helper) {
        this.helper = helper;
        this.player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        BlockPos above = helper.absolutePos(new BlockPos(2, 12, 2));
        player.snapTo(above.getX() + 0.5, above.getY(), above.getZ() + 0.5);
    }

    PrintFixture cell(int x, int y, int z, BlockState state) {
        cells.add(new Cell(new BlockPos(x, y, z), state));
        return this;
    }

    PrintFixture cell(int x, int y, int z, Block block) {
        return cell(x, y, z, block.defaultBlockState());
    }

    PrintFixture cell(Cell cell) {
        cells.add(cell);
        return this;
    }

    PrintFixture give(ItemLike item, int count) {
        return give(new ItemStack(item, count));
    }

    PrintFixture give(ItemStack stack) {
        player.getInventory().add(stack);
        return this;
    }

    PrintFixture mode(PrintMode mode) {
        settings = settings.withMode(mode);
        return this;
    }

    Blueprint blueprint() {
        return Blueprint.of(cells);
    }

    PrintRequest request() {
        return PrintService.request(Optional.empty(), blueprint(), helper.absolutePos(ORIGIN), settings);
    }

    PrintReport print() {
        return PrintService.printNow(player, request());
    }

    PrintReport printConfirmed(BlockPos... blockEntities) {
        List<BlockPos> positions = new ArrayList<>();
        for (BlockPos pos : blockEntities) {
            positions.add(helper.absolutePos(ORIGIN.offset(pos)));
        }
        return PrintService.printNow(player, request().confirmed(positions));
    }

    int held(Item item) {
        return player.getInventory().countItem(item);
    }

    void expect(PrintReport report, PrintReport.Status status) {
        helper.assertTrue(
                report.status() == status,
                "expected " + status + " but got " + report.status() + " " + report.items() + report.skipped());
    }

    void expectHeld(Item item, int count) {
        helper.assertTrue(held(item) == count, "expected " + count + " " + item + " but the player has " + held(item));
    }

    void expectBlock(int x, int y, int z, Block block) {
        helper.assertBlockPresent(block, ORIGIN.offset(x, y, z));
    }

    void expectInventoryEmpty() {
        helper.assertTrue(
                player.getInventory().isEmpty(),
                "leftover items: " + player.getInventory().getNonEquipmentItems());
    }

    @Override
    public void close() {
        player.level().getServer().getPlayerList().remove(player);
    }
}
