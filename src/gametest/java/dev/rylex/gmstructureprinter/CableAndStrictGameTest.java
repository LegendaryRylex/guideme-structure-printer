package dev.rylex.gmstructureprinter;

import appeng.api.orientation.IOrientationStrategy;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import dev.rylex.gmstructureprinter.config.PrinterConfig;
import dev.rylex.gmstructureprinter.print.BlockDataSupport;
import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.Cell;
import dev.rylex.gmstructureprinter.print.PartEntry;
import dev.rylex.gmstructureprinter.print.PrintReport.Status;
import dev.rylex.gmstructureprinter.strict.StructureLibrary;
import dev.rylex.gmstructureprinter.strict.StructureReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GuideMeStructurePrinter.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CableAndStrictGameTest {
    private static final String EMPTY = "empty_5x5x5";

    private CableAndStrictGameTest() {}

    @GameTest(template = EMPTY)
    public static void cableBusCostsEveryPart(GameTestHelper helper) {
        Item cable = AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT);
        Item terminal = AEParts.TERMINAL.asItem();
        ItemStack facade = AEItems.FACADE.asItem().createFacadeForItem(new ItemStack(Items.STONE), false);
        List<PartEntry> parts = List.of(
                new PartEntry(Direction.NORTH.ordinal(), terminal),
                new PartEntry(6, cable),
                new PartEntry(7 + Direction.UP.ordinal(), Items.STONE));
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(new Cell(BlockPos.ZERO, AEBlocks.CABLE_BUS.block().defaultBlockState(), parts))
                    .give(cable, 1)
                    .give(terminal, 1);
            print.expect(print.print(), Status.MISSING_ITEMS);
            print.expectHeld(cable, 1);
            print.give(facade.copy());
            print.settings = print.settings.withTurn(Rotation.CLOCKWISE_90, Mirror.NONE);
            print.expect(print.print(), Status.PRINTED);
            print.expectInventoryEmpty();
        }
        BlockPos at = helper.absolutePos(PrintFixture.ORIGIN);
        helper.assertTrue(PartHelper.getPart(helper.getLevel(), at, null) != null, "no cable");
        helper.assertTrue(PartHelper.getPart(helper.getLevel(), at, Direction.EAST) != null, "terminal not turned");
        BlockEntity bus = helper.getLevel().getBlockEntity(at);
        helper.assertTrue(
                BlockDataSupport.Registry.readParts(AEBlocks.CABLE_BUS.block(), bus)
                                .size()
                        == 3,
                "missing a part");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void ae2OrientationIsKept(GameTestHelper helper) {
        var inscriber = AEBlocks.INSCRIBER.block().defaultBlockState().setValue(IOrientationStrategy.SPIN, 1);
        var provider = AEBlocks.PATTERN_PROVIDER
                .block()
                .defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.UP);
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, inscriber)
                    .cell(1, 0, 0, provider)
                    .give(AEBlocks.INSCRIBER, 1)
                    .give(AEBlocks.PATTERN_PROVIDER, 1);
            print.expect(print.print(), Status.PRINTED);
        }
        helper.assertBlockProperty(PrintFixture.ORIGIN, IOrientationStrategy.SPIN, 1);
        helper.assertBlockProperty(PrintFixture.ORIGIN.east(), PatternProviderBlock.PUSH_DIRECTION, PushDirection.UP);
        helper.succeed();
    }

    private static Blueprint guideStructure(GameTestHelper helper, String name) {
        try {
            var path = ModList.get()
                    .getModFileById("ae2")
                    .getFile()
                    .findResource("assets", "ae2", "ae2guide", "assets", "assemblies", name + ".snbt");
            return StructureReader.read(
                    StructureReader.parse(name + ".snbt", Files.readAllBytes(path)),
                    helper.getLevel().registryAccess());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @GameTest(template = EMPTY, batch = "strict", timeoutTicks = 1200)
    public static void strictModeOnlyPrintsKnownStructures(GameTestHelper helper) {
        Blueprint known = guideStructure(helper, "treelike_network_structure");
        helper.assertTrue(known.cells().stream().anyMatch(cell -> !cell.parts().isEmpty()), "no cables were read");
        List<Cell> cells = new ArrayList<>(known.cells());
        cells.add(new Cell(new BlockPos(-1, 0, 0), Blocks.OBSIDIAN.defaultBlockState()));
        StructureLibrary library = StructureLibrary.get(helper.getLevel().getServer());
        helper.assertTrue(library.permits(known), "a guide structure is unknown");
        helper.assertFalse(library.permits(Blueprint.of(cells)), "an altered structure is allowed");
        PrinterConfig.STRICT.set(true);
        PrinterConfig.DENIED.set(List.of("ae2:ae2guide/assets/assemblies/treelike*"));
        try (PrintFixture print = new PrintFixture(helper)) {
            print.cell(0, 0, 0, Blocks.STONE).give(Items.STONE, 1);
            print.expect(print.print(), Status.UNKNOWN_STRUCTURE);
            print.expectHeld(Items.STONE, 1);
            helper.assertFalse(library.permits(known), "a denied structure is allowed");
        } finally {
            PrinterConfig.STRICT.set(false);
            PrinterConfig.DENIED.set(List.of());
        }
        helper.succeed();
    }
}
