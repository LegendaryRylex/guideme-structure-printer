package dev.rylex.gmstructureprinter;

import appeng.core.definitions.AEBlocks;
import dev.rylex.gmstructureprinter.block.JobStatus;
import dev.rylex.gmstructureprinter.block.PrinterBlock;
import dev.rylex.gmstructureprinter.block.PrinterBlockEntity;
import dev.rylex.gmstructureprinter.print.PrintMode;
import dev.rylex.gmstructureprinter.print.PrintReport;
import dev.rylex.gmstructureprinter.print.PrintReport.Status;
import dev.rylex.gmstructureprinter.print.PrintRequest;
import dev.rylex.gmstructureprinter.print.PrintService;
import dev.rylex.gmstructureprinter.registry.PrinterRegistry;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemUtil;

final class PrinterBlockGameTest {
    private static final BlockPos PRINTER = new BlockPos(0, 1, 0);
    private static final BlockPos CHEST = new BlockPos(0, 1, 1);

    private PrinterBlockGameTest() {}

    private static PrinterBlockEntity setUp(GameTestHelper helper, PrintFixture print) {
        helper.setBlock(PRINTER, PrinterRegistry.PRINTER_BLOCK.get());
        helper.setBlock(CHEST, Blocks.CHEST);
        BlockPos at = helper.absolutePos(PRINTER);
        print.player.snapTo(at.getX() + 0.5, at.getY() + 5, at.getZ() + 0.5);
        PrinterBlockEntity printer = helper.getBlockEntity(PRINTER, PrinterBlockEntity.class);
        printer.welcome(print.player);
        return printer;
    }

    private static PrintRequest request(GameTestHelper helper, PrintFixture print) {
        return PrintService.request(
                Optional.of(helper.absolutePos(PRINTER)),
                print.blueprint(),
                helper.absolutePos(PrintFixture.ORIGIN),
                print.settings);
    }

    private static Container chest(GameTestHelper helper) {
        return helper.getBlockEntity(CHEST, ChestBlockEntity.class);
    }

    private static void expectStatus(GameTestHelper helper, PrinterBlockEntity printer, JobStatus status) {
        helper.assertTrue(
                printer.view().status() == status,
                "expected " + status + " but the job is " + printer.view().status());
    }

    private static void expectPrinting(GameTestHelper helper, boolean printing) {
        helper.assertTrue(
                helper.getBlockState(PRINTER).getValue(PrinterBlock.PRINTING) == printing,
                "expected the block's printing state to be " + printing);
    }

    static void lightsUpOnlyWhilePrinting(GameTestHelper helper) {
        PrintFixture print = new PrintFixture(helper);
        PrinterBlockEntity printer = setUp(helper, print);
        for (int i = 0; i < 8; i++) {
            print.cell(i % 2, i / 4, i / 2 % 2, Blocks.STONE);
        }
        chest(helper).setItem(0, new ItemStack(Items.STONE, 7));
        expectPrinting(helper, false);
        print.expect(PrintService.handle(print.player, request(helper, print)), Status.STARTED);
        helper.startSequence()
                .thenWaitUntil(() -> expectPrinting(helper, true))
                .thenWaitUntil(() -> expectStatus(helper, printer, JobStatus.MISSING_ITEMS))
                .thenExecute(() -> {
                    expectPrinting(helper, false);
                    chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
                })
                .thenWaitUntil(() -> expectStatus(helper, printer, JobStatus.DONE))
                .thenExecute(() -> {
                    expectPrinting(helper, false);
                    print.close();
                })
                .thenSucceed();
    }

    static void goesDarkWithoutAJob(GameTestHelper helper) {
        helper.setBlock(
                PRINTER, PrinterRegistry.PRINTER_BLOCK.get().defaultBlockState().setValue(PrinterBlock.PRINTING, true));
        helper.succeedWhen(() -> expectPrinting(helper, false));
    }

    static void waitsForBlocksThenFinishes(GameTestHelper helper) {
        PrintFixture print = new PrintFixture(helper);
        PrinterBlockEntity printer = setUp(helper, print);
        for (int i = 0; i < 8; i++) {
            print.cell(i % 2, i / 4, i / 2 % 2, Blocks.STONE);
        }
        chest(helper).setItem(0, new ItemStack(Items.STONE, 5));
        print.give(Items.STONE, 64);
        print.expect(PrintService.handle(print.player, request(helper, print)), Status.STARTED);
        helper.startSequence()
                .thenWaitUntil(() -> expectStatus(helper, printer, JobStatus.MISSING_ITEMS))
                .thenExecute(() -> {
                    helper.assertTrue(
                            printer.view().done() == 5,
                            "placed " + printer.view().done());
                    helper.assertTrue(
                            printer.view().missing().size() == 1
                                    && printer.view().missing().getFirst().count() == 3,
                            "wrong missing list " + printer.view().missing());
                    helper.assertTrue(chest(helper).isEmpty(), "the chest still holds blocks");
                    print.expectHeld(Items.STONE, 64);
                    chest(helper).setItem(0, new ItemStack(Items.STONE, 4));
                })
                .thenWaitUntil(() -> expectStatus(helper, printer, JobStatus.DONE))
                .thenExecute(() -> {
                    for (int i = 0; i < 8; i++) {
                        print.expectBlock(i % 2, i / 4, i / 2 % 2, Blocks.STONE);
                    }
                    helper.assertTrue(chest(helper).countItem(Items.STONE) == 1, "wrong amount left over");
                    print.expectHeld(Items.STONE, 64);
                    print.close();
                })
                .thenSucceed();
    }

    static void pausesWhileItsOwnerIsOffline(GameTestHelper helper) {
        PrintFixture print = new PrintFixture(helper);
        PrinterBlockEntity printer = setUp(helper, print);
        print.cell(0, 0, 0, Blocks.STONE);
        print.expect(PrintService.handle(print.player, request(helper, print)), Status.STARTED);
        print.close();
        chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
        helper.runAfterDelay(40, () -> {
            expectStatus(helper, printer, JobStatus.OWNER_OFFLINE);
            print.expectBlock(0, 0, 0, Blocks.AIR);
            helper.assertTrue(chest(helper).countItem(Items.STONE) == 1, "an offline job took blocks");
            helper.succeed();
        });
    }

    static void jobSurvivesAReload(GameTestHelper helper) {
        PrintFixture print = new PrintFixture(helper);
        PrinterBlockEntity printer = setUp(helper, print);
        print.cell(0, 0, 0, Blocks.STONE).cell(1, 0, 0, Blocks.GLASS);
        chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
        print.expect(PrintService.handle(print.player, request(helper, print)), Status.STARTED);
        helper.startSequence()
                .thenWaitUntil(() -> expectStatus(helper, printer, JobStatus.MISSING_ITEMS))
                .thenExecute(() -> {
                    CompoundTag saved =
                            printer.saveWithFullMetadata(helper.getLevel().registryAccess());
                    printer.loadWithComponents(TagValueInput.create(
                            ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), saved));
                    helper.assertTrue(printer.hasJob(), "the job was lost");
                    chest(helper).setItem(0, new ItemStack(Items.GLASS, 1));
                })
                .thenWaitUntil(() -> expectStatus(helper, printer, JobStatus.DONE))
                .thenExecute(() -> {
                    print.expectBlock(0, 0, 0, Blocks.STONE);
                    print.expectBlock(1, 0, 0, Blocks.GLASS);
                    helper.assertTrue(chest(helper).isEmpty(), "blocks were left over");
                    print.close();
                })
                .thenSucceed();
    }

    static void replaceDropsGoToStorageAndWaitWhenFull(GameTestHelper helper) {
        PrintFixture print = new PrintFixture(helper);
        PrinterBlockEntity printer = setUp(helper, print);
        helper.setBlock(PrintFixture.ORIGIN, Blocks.STONE);
        helper.setBlock(PrintFixture.ORIGIN.east(), Blocks.STONE);
        print.cell(0, 0, 0, Blocks.GLASS).cell(1, 0, 0, Blocks.GLASS).mode(PrintMode.REPLACE);
        Container chest = chest(helper);
        chest.setItem(0, new ItemStack(Items.GLASS, 3));
        for (int slot = 1; slot < chest.getContainerSize(); slot++) {
            chest.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        print.expect(PrintService.handle(print.player, request(helper, print)), Status.NEEDS_TOOL);
        printer.toolSlot().set(0, ItemResource.of(Items.IRON_PICKAXE), 1);
        print.expect(PrintService.handle(print.player, request(helper, print)), Status.STARTED);
        helper.startSequence()
                .thenWaitUntil(() -> expectStatus(helper, printer, JobStatus.STORAGE_FULL))
                .thenExecute(() -> chest.setItem(5, ItemStack.EMPTY))
                .thenWaitUntil(() -> expectStatus(helper, printer, JobStatus.DONE))
                .thenExecuteAfter(2, () -> {
                    helper.assertTrue(chest.countItem(Items.COBBLESTONE) == 2, "drops were lost");
                    helper.assertTrue(chest.countItem(Items.GLASS) == 1, "wrong amount of glass left");
                    helper.assertTrue(printer.leftovers().isEmpty(), "drops are stuck in the printer");
                    helper.assertTrue(
                            ItemUtil.getStack(printer.toolSlot(), 0).getDamageValue() == 2, "wrong tool damage");
                    print.close();
                })
                .thenSucceed();
    }

    static void takesBlocksFromAnMeInterface(GameTestHelper helper) {
        PrintFixture print = new PrintFixture(helper);
        PrinterBlockEntity printer = setUp(helper, print);
        helper.setBlock(CHEST, AEBlocks.INTERFACE.block());
        print.cell(0, 0, 0, Blocks.STONE);
        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    ResourceHandler<ItemResource> handler = helper.getLevel()
                            .getCapability(Capabilities.Item.BLOCK, helper.absolutePos(CHEST), Direction.NORTH);
                    int inserted = ResourceHandlerUtil.insertStacking(handler, ItemResource.of(Items.STONE), 2, null);
                    helper.assertTrue(inserted == 2, "the interface took no blocks");
                    print.expect(PrintService.handle(print.player, request(helper, print)), Status.STARTED);
                })
                .thenWaitUntil(() -> expectStatus(helper, printer, JobStatus.DONE))
                .thenExecute(() -> {
                    print.expectBlock(0, 0, 0, Blocks.STONE);
                    print.close();
                })
                .thenSucceed();
    }

    static void brokenPrinterDropsItsTool(GameTestHelper helper) {
        helper.setBlock(PRINTER, PrinterRegistry.PRINTER_BLOCK.get());
        PrinterBlockEntity printer = helper.getBlockEntity(PRINTER, PrinterBlockEntity.class);
        printer.toolSlot().set(0, ItemResource.of(Items.IRON_PICKAXE), 1);
        helper.setBlock(PRINTER, helper.getBlockState(PRINTER).setValue(PrinterBlock.PRINTING, true));
        helper.assertItemEntityNotPresent(Items.IRON_PICKAXE);
        helper.destroyBlock(PRINTER);
        helper.assertItemEntityCountIs(Items.IRON_PICKAXE, PRINTER, 2, 1);
        helper.succeed();
    }

    static void strangersCannotStartAJob(GameTestHelper helper) {
        PrintFixture owner = new PrintFixture(helper);
        setUp(helper, owner);
        try (PrintFixture stranger = new PrintFixture(helper)) {
            stranger.cell(0, 0, 0, Blocks.STONE);
            PrintReport report = PrintService.handle(stranger.player, request(helper, stranger));
            stranger.expect(report, Status.NO_PERMISSION);
        }
        owner.close();
        helper.succeed();
    }
}
