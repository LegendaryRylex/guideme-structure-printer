package dev.rylex.gmstructureprinter;

import dev.rylex.gmstructureprinter.config.PrinterConfig;
import dev.rylex.gmstructureprinter.print.PrintMode;
import dev.rylex.gmstructureprinter.print.PrintReport;
import dev.rylex.gmstructureprinter.print.PrintReport.Status;
import dev.rylex.gmstructureprinter.print.StateRules;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GuideMeStructurePrinter.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PrintGameTest {
    private static final String EMPTY = "empty_5x5x5";

    private PrintGameTest() {}

    @GameTest(template = EMPTY)
    public static void exactCostIsConsumedAndEveryBlockPlaced(GameTestHelper helper) {
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.STONE)
                    .cell(1, 0, 0, Blocks.STONE)
                    .cell(0, 1, 0, Blocks.TORCH)
                    .cell(2, 0, 0, Blocks.OAK_PLANKS)
                    .give(Items.STONE, 2)
                    .give(Items.TORCH, 1)
                    .give(Items.OAK_PLANKS, 1);
            PrintReport report = print.print();
            print.expect(report, Status.PRINTED);
            helper.assertTrue(report.placed() == 4 && report.denied() == 0, "placed " + report.placed());
            print.expectBlock(0, 0, 0, Blocks.STONE);
            print.expectBlock(1, 0, 0, Blocks.STONE);
            print.expectBlock(0, 1, 0, Blocks.TORCH);
            print.expectBlock(2, 0, 0, Blocks.OAK_PLANKS);
            print.expectInventoryEmpty();
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void missingBlockRefusesThePrint(GameTestHelper helper) {
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.STONE)
                    .cell(1, 0, 0, Blocks.STONE)
                    .cell(2, 0, 0, Blocks.GLASS)
                    .give(Items.STONE, 1)
                    .give(Items.GLASS, 1);
            PrintReport report = print.print();
            print.expect(report, Status.MISSING_ITEMS);
            helper.assertTrue(
                    report.items().size() == 1
                            && report.items().getFirst().item().is(Items.STONE)
                            && report.items().getFirst().count() == 1,
                    "wrong missing list " + report.items());
            print.expectBlock(0, 0, 0, Blocks.AIR);
            print.expectBlock(2, 0, 0, Blocks.AIR);
            print.expectHeld(Items.STONE, 1);
            print.expectHeld(Items.GLASS, 1);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void doubleSlabCostsTwo(GameTestHelper helper) {
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE))
                    .give(Items.OAK_SLAB, 1);
            print.expect(print.print(), Status.MISSING_ITEMS);
            print.give(Items.OAK_SLAB, 1);
            print.expect(print.print(), Status.PRINTED);
            print.expectInventoryEmpty();
            helper.assertBlockProperty(PrintFixture.ORIGIN, SlabBlock.TYPE, SlabType.DOUBLE);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void doorCostsOneAndPrintsBothHalves(GameTestHelper helper) {
        BlockState door = Blocks.OAK_DOOR.defaultBlockState();
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.STONE)
                    .cell(0, 1, 0, door)
                    .cell(0, 2, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER))
                    .give(Items.STONE, 1)
                    .give(Items.OAK_DOOR, 1);
            print.expect(print.print(), Status.PRINTED);
            print.expectBlock(0, 1, 0, Blocks.OAK_DOOR);
            print.expectBlock(0, 2, 0, Blocks.OAK_DOOR);
            print.expectInventoryEmpty();
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void grownAndFilledStatesAreReset(GameTestHelper helper) {
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.FARMLAND)
                    .cell(0, 1, 0, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7))
                    .cell(2, 0, 0, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3))
                    .cell(
                            2,
                            0,
                            2,
                            Blocks.RESPAWN_ANCHOR
                                    .defaultBlockState()
                                    .setValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES, 4))
                    .give(Items.DIRT, 1)
                    .give(Items.WHEAT_SEEDS, 1)
                    .give(Items.CAULDRON, 1)
                    .give(Items.RESPAWN_ANCHOR, 1);
            print.expect(print.print(), Status.PRINTED);
            helper.assertBlockProperty(PrintFixture.ORIGIN.above(), CropBlock.AGE, 0);
            print.expectBlock(2, 0, 0, Blocks.CAULDRON);
            helper.assertBlockProperty(
                    PrintFixture.ORIGIN.offset(2, 0, 2), BlockStateProperties.RESPAWN_ANCHOR_CHARGES, 0);
            print.expectInventoryEmpty();
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void noPrintedBlockDropsMoreThanItCost(GameTestHelper helper) {
        List<ItemStack> tools = List.of(
                ItemStack.EMPTY,
                new ItemStack(Items.SHEARS),
                new ItemStack(Items.NETHERITE_PICKAXE),
                new ItemStack(Items.NETHERITE_AXE),
                new ItemStack(Items.NETHERITE_SHOVEL),
                new ItemStack(Items.NETHERITE_HOE),
                new ItemStack(Items.NETHERITE_SWORD));
        Set<String> problems = new HashSet<>();
        Set<BlockState> seen = new HashSet<>();
        BlockPos pos = helper.absolutePos(PrintFixture.ORIGIN);
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block instanceof StemBlock) {
                continue;
            }
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                Optional<StateRules.Priced> priced = StateRules.price(state, List.of());
                if (priced.isEmpty()
                        || !seen.add(StateRules.fingerprint(priced.get().state()))) {
                    continue;
                }
                for (ItemStack tool : tools) {
                    for (int roll = 0; roll < 6; roll++) {
                        List<ItemStack> drops =
                                Block.getDrops(priced.get().state(), helper.getLevel(), pos, null, null, tool);
                        for (ItemStack paid : priced.get().price()) {
                            int back = drops.stream()
                                    .filter(drop -> drop.is(paid.getItem()))
                                    .mapToInt(ItemStack::getCount)
                                    .sum();
                            if (back > paid.getCount()) {
                                problems.add(BuiltInRegistries.BLOCK.getKey(block) + " returns " + back + " for "
                                        + paid.getCount());
                            }
                        }
                    }
                }
            }
        }
        helper.assertTrue(problems.isEmpty(), problems.size() + " dupes: " + problems);
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void containersPrintEmptyAndFilledItemsAreNotSpent(GameTestHelper helper) {
        ItemStack named = new ItemStack(Items.CHEST);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("mine"));
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.CHEST).give(named);
            print.expect(print.print(), Status.MISSING_ITEMS);
            print.expectHeld(Items.CHEST, 1);
            print.give(Items.CHEST, 1);
            print.expect(print.print(), Status.PRINTED);
            Container chest = helper.getBlockEntity(PrintFixture.ORIGIN);
            helper.assertTrue(chest.isEmpty(), "the printed chest holds items");
            print.expectHeld(Items.CHEST, 1);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void oversizedListIsRefused(GameTestHelper helper) {
        try (PrintFixture print = new PrintFixture(helper)) {
            for (int i = 0; i <= PrinterConfig.ITEM_MAX_BLOCKS.get(); i++) {
                print.cell(i % 9, i / 81, i / 9 % 9, Blocks.STONE);
            }
            for (int i = 0; i < 9; i++) {
                print.give(Items.STONE, 64);
            }
            print.expect(print.print(), Status.TOO_BIG);
            print.expectHeld(Items.STONE, 576);
            print.expectBlock(0, 0, 0, Blocks.AIR);
        }
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.STONE)
                    .cell(PrinterConfig.ITEM_MAX_SIDE.get(), 0, 0, Blocks.STONE)
                    .give(Items.STONE, 2);
            print.expect(print.print(), Status.TOO_BIG);
            print.expectHeld(Items.STONE, 2);
        }
        helper.succeed();
    }

    private static <T extends Event> void cancelling(Class<T> type, Consumer<T> listener, Runnable action) {
        NeoForge.EVENT_BUS.addListener(type, listener);
        try {
            action.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    @GameTest(template = EMPTY)
    public static void cancelledPlacementIsUntouchedAndFree(GameTestHelper helper) {
        BlockPos denied = helper.absolutePos(PrintFixture.ORIGIN.east());
        helper.setBlock(PrintFixture.ORIGIN.east().below(), Blocks.DIRT);
        helper.setBlock(PrintFixture.ORIGIN.east(), Blocks.SHORT_GRASS);
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.STONE).cell(1, 0, 0, Blocks.STONE).give(Items.STONE, 2);
            cancelling(
                    BlockEvent.EntityPlaceEvent.class,
                    event -> {
                        if (event.getPos().equals(denied)) {
                            event.setCanceled(true);
                        }
                    },
                    () -> {
                        PrintReport report = print.print();
                        print.expect(report, Status.PRINTED);
                        helper.assertTrue(report.placed() == 1 && report.denied() == 1, "wrong counts " + report);
                    });
            print.expectBlock(0, 0, 0, Blocks.STONE);
            print.expectBlock(1, 0, 0, Blocks.SHORT_GRASS);
            print.expectHeld(Items.STONE, 1);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void cancelledPlacementRestoresAReplacedChest(GameTestHelper helper) {
        BlockPos at = PrintFixture.ORIGIN;
        for (PrintMode mode : List.of(PrintMode.REPLACE, PrintMode.OVERWRITE)) {
            fillChest(helper, at);
            try (PrintFixture print = new PrintFixture(helper)) {
                print.cell(0, 0, 0, Blocks.STONE).give(Items.STONE, 1).mode(mode);
                cancelling(BlockEvent.EntityPlaceEvent.class, event -> event.setCanceled(true), () -> {
                    print.expect(print.printConfirmed(BlockPos.ZERO), Status.PRINTED);
                });
                expectFullChest(helper, at);
                cancelling(BlockEvent.BreakEvent.class, event -> event.setCanceled(true), () -> {
                    print.expect(print.printConfirmed(BlockPos.ZERO), Status.PRINTED);
                });
                expectFullChest(helper, at);
                print.expectHeld(Items.STONE, 1);
                print.expectHeld(Items.DIAMOND, 0);
                print.expectHeld(Items.CHEST, 0);
                helper.assertItemEntityNotPresent(Items.DIAMOND);
            }
        }
        helper.succeed();
    }

    private static void fillChest(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, Blocks.CHEST);
        Container chest = helper.getBlockEntity(at);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 5));
    }

    private static void expectFullChest(GameTestHelper helper, BlockPos at) {
        helper.assertBlockPresent(Blocks.CHEST, at);
        Container chest = helper.getBlockEntity(at);
        helper.assertTrue(chest.countItem(Items.DIAMOND) == 5, "the chest lost its contents");
    }

    @GameTest(template = EMPTY)
    public static void chestInTheWayNeedsConfirmation(GameTestHelper helper) {
        BlockPos at = PrintFixture.ORIGIN;
        for (PrintMode mode : List.of(PrintMode.REPLACE, PrintMode.OVERWRITE)) {
            fillChest(helper, at);
            try (PrintFixture print = new PrintFixture(helper)) {
                print.cell(0, 0, 0, Blocks.STONE).give(Items.STONE, 1).mode(mode);
                PrintReport report = print.print();
                print.expect(report, Status.CONFIRM);
                helper.assertTrue(
                        report.positions().equals(List.of(helper.absolutePos(at))), "wrong list " + report.positions());
                expectFullChest(helper, at);
                print.expect(print.printConfirmed(BlockPos.ZERO), Status.PRINTED);
                print.expectBlock(0, 0, 0, Blocks.STONE);
                boolean keeps = mode == PrintMode.REPLACE;
                print.expectHeld(Items.DIAMOND, keeps ? 5 : 0);
                print.expectHeld(Items.CHEST, keeps ? 1 : 0);
                helper.assertItemEntityNotPresent(Items.DIAMOND);
                helper.setBlock(at, Blocks.AIR);
            }
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void protectedBlockRefusesEveryMode(GameTestHelper helper) {
        helper.setBlock(PrintFixture.ORIGIN.east(), Blocks.BEDROCK);
        for (PrintMode mode : PrintMode.values()) {
            try (PrintFixture print = new PrintFixture(helper)) {
                print.cell(0, 0, 0, Blocks.STONE)
                        .cell(2, 0, 0, Blocks.STONE)
                        .give(Items.STONE, 2)
                        .mode(mode);
                print.expect(print.print(), Status.PROTECTED);
                print.expectHeld(Items.STONE, 2);
                print.expectBlock(0, 0, 0, Blocks.AIR);
            }
        }
        helper.setBlock(PrintFixture.ORIGIN.east(), Blocks.AIR);
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void placeRefusesWhileSomethingIsInTheWay(GameTestHelper helper) {
        helper.setBlock(PrintFixture.ORIGIN, Blocks.DIRT);
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.STONE).cell(1, 0, 0, Blocks.STONE).give(Items.STONE, 2);
            print.expect(print.print(), Status.IN_THE_WAY);
            print.expectBlock(1, 0, 0, Blocks.AIR);
            print.expectHeld(Items.STONE, 2);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void replaceUsesTheToolAndKeepsDrops(GameTestHelper helper) {
        helper.setBlock(PrintFixture.ORIGIN, Blocks.STONE);
        helper.setBlock(PrintFixture.ORIGIN.east(), Blocks.STONE);
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.GLASS)
                    .cell(2, 0, 0, Blocks.GLASS)
                    .give(Items.GLASS, 2)
                    .mode(PrintMode.REPLACE);
            print.expect(print.print(), Status.NEEDS_TOOL);
            ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE);
            print.player.getInventory().setItem(20, pickaxe);
            print.expect(print.print(), Status.PRINTED);
            print.expectHeld(Items.COBBLESTONE, 1);
            print.expectBlock(1, 0, 0, Blocks.STONE);
            helper.assertTrue(
                    print.player.getInventory().getItem(20).getDamageValue() == 1, "the pickaxe lost no durability");
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void wholeBoxClearsEmptySpots(GameTestHelper helper) {
        for (PrintMode mode : List.of(PrintMode.REPLACE, PrintMode.OVERWRITE)) {
            helper.setBlock(PrintFixture.ORIGIN, Blocks.AIR);
            helper.setBlock(PrintFixture.ORIGIN.east(2), Blocks.AIR);
            helper.setBlock(PrintFixture.ORIGIN.east(), Blocks.DIRT);
            try (PrintFixture print = new PrintFixture(helper)) {
                print.cell(0, 0, 0, Blocks.GLASS)
                        .cell(2, 0, 0, Blocks.GLASS)
                        .give(Items.GLASS, 2)
                        .mode(mode);
                print.settings = print.settings.withWholeBox(true);
                print.expect(print.print(), Status.PRINTED);
                print.expectBlock(1, 0, 0, Blocks.AIR);
                print.expectHeld(Items.DIRT, mode == PrintMode.REPLACE ? 1 : 0);
            }
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void substitutesNeedTheSettingAndArePlaced(GameTestHelper helper) {
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.OAK_PLANKS)
                    .cell(1, 0, 0, Blocks.OAK_PLANKS)
                    .give(Items.OAK_PLANKS, 1)
                    .give(Items.BIRCH_PLANKS, 1);
            print.expect(print.print(), Status.MISSING_ITEMS);
            print.settings = print.settings.withSubstitutes(true);
            print.expect(print.print(), Status.PRINTED);
            print.expectBlock(0, 0, 0, Blocks.OAK_PLANKS);
            print.expectBlock(1, 0, 0, Blocks.BIRCH_PLANKS);
            print.expectInventoryEmpty();
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void blocksWithoutItemsAreListedFirst(GameTestHelper helper) {
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.STONE)
                    .cell(1, 0, 0, Blocks.WATER)
                    .cell(2, 0, 0, Blocks.COMMAND_BLOCK)
                    .give(Items.STONE, 1)
                    .give(Items.COMMAND_BLOCK, 1);
            PrintReport report = print.print();
            print.expect(report, Status.CONFIRM);
            helper.assertTrue(report.skipped().size() == 2, "wrong list " + report.skipped());
            print.expectBlock(0, 0, 0, Blocks.AIR);
            print.expect(print.printConfirmed(), Status.PRINTED);
            print.expectBlock(0, 0, 0, Blocks.STONE);
            print.expectBlock(1, 0, 0, Blocks.AIR);
            print.expectBlock(2, 0, 0, Blocks.AIR);
            print.expectHeld(Items.COMMAND_BLOCK, 1);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void matchingBlockIsFree(GameTestHelper helper) {
        helper.setBlock(PrintFixture.ORIGIN, Blocks.STONE);
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.STONE).cell(1, 0, 0, Blocks.STONE).give(Items.STONE, 1);
            print.expect(print.print(), Status.PRINTED);
            print.expectInventoryEmpty();
            print.expectBlock(1, 0, 0, Blocks.STONE);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void distantPrintIsRefused(GameTestHelper helper) {
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.STONE).give(Items.STONE, 1);
            print.player.moveTo(print.player.getX() + 200, print.player.getY(), print.player.getZ());
            print.expect(print.print(), Status.OUT_OF_RANGE);
            print.expectHeld(Items.STONE, 1);
        }
        helper.succeed();
    }
}
