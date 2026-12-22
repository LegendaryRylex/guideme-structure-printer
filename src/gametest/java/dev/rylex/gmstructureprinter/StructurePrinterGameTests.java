package dev.rylex.gmstructureprinter;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = GuideMeStructurePrinter.MOD_ID)
final class StructurePrinterGameTests {
    private static final Identifier STRUCTURE = GuideMeStructurePrinter.id("empty_5x5x5");
    private static final Map<Identifier, Consumer<GameTestHelper>> BODIES = new HashMap<>();

    private StructurePrinterGameTests() {}

    @SubscribeEvent
    static void registerInstanceType(RegisterEvent event) {
        event.register(
                Registries.TEST_INSTANCE_TYPE,
                registry -> registry.register(GuideMeStructurePrinter.id("named"), NamedTestInstance.CODEC));
    }

    @SubscribeEvent
    static void registerTests(RegisterGameTestsEvent event) {
        BODIES.clear();
        Holder<TestEnvironmentDefinition<?>> normal = event.registerEnvironment(GuideMeStructurePrinter.id("normal"));
        Holder<TestEnvironmentDefinition<?>> strict = event.registerEnvironment(GuideMeStructurePrinter.id("strict"));
        add(event, normal, "cable_bus_costs_every_part", 100, CableAndStrictGameTest::cableBusCostsEveryPart);
        add(event, normal, "ae2_orientation_is_kept", 100, CableAndStrictGameTest::ae2OrientationIsKept);
        add(
                event,
                strict,
                "strict_mode_only_prints_known_structures",
                1200,
                CableAndStrictGameTest::strictModeOnlyPrintsKnownStructures);
        add(
                event,
                normal,
                "exact_cost_is_consumed_and_every_block_placed",
                100,
                PrintGameTest::exactCostIsConsumedAndEveryBlockPlaced);
        add(event, normal, "missing_block_refuses_the_print", 100, PrintGameTest::missingBlockRefusesThePrint);
        add(event, normal, "double_slab_costs_two", 100, PrintGameTest::doubleSlabCostsTwo);
        add(
                event,
                normal,
                "door_costs_one_and_prints_both_halves",
                100,
                PrintGameTest::doorCostsOneAndPrintsBothHalves);
        add(event, normal, "grown_and_filled_states_are_reset", 100, PrintGameTest::grownAndFilledStatesAreReset);
        add(
                event,
                normal,
                "no_printed_block_drops_more_than_it_cost",
                1200,
                PrintGameTest::noPrintedBlockDropsMoreThanItCost);
        add(
                event,
                normal,
                "containers_print_empty_and_filled_items_are_not_spent",
                100,
                PrintGameTest::containersPrintEmptyAndFilledItemsAreNotSpent);
        add(event, normal, "oversized_list_is_refused", 100, PrintGameTest::oversizedListIsRefused);
        add(
                event,
                normal,
                "cancelled_placement_is_untouched_and_free",
                100,
                PrintGameTest::cancelledPlacementIsUntouchedAndFree);
        add(
                event,
                normal,
                "cancelled_placement_restores_a_replaced_chest",
                100,
                PrintGameTest::cancelledPlacementRestoresAReplacedChest);
        add(event, normal, "chest_in_the_way_needs_confirmation", 100, PrintGameTest::chestInTheWayNeedsConfirmation);
        add(event, normal, "protected_block_refuses_every_mode", 100, PrintGameTest::protectedBlockRefusesEveryMode);
        add(
                event,
                normal,
                "place_refuses_while_something_is_in_the_way",
                100,
                PrintGameTest::placeRefusesWhileSomethingIsInTheWay);
        add(
                event,
                normal,
                "replace_uses_the_tool_and_keeps_drops",
                100,
                PrintGameTest::replaceUsesTheToolAndKeepsDrops);
        add(event, normal, "whole_box_clears_empty_spots", 100, PrintGameTest::wholeBoxClearsEmptySpots);
        add(
                event,
                normal,
                "substitutes_need_the_setting_and_are_placed",
                100,
                PrintGameTest::substitutesNeedTheSettingAndArePlaced);
        add(
                event,
                normal,
                "blocks_without_items_are_listed_first",
                100,
                PrintGameTest::blocksWithoutItemsAreListedFirst);
        add(event, normal, "matching_block_is_free", 100, PrintGameTest::matchingBlockIsFree);
        add(event, normal, "distant_print_is_refused", 100, PrintGameTest::distantPrintIsRefused);
        add(event, normal, "lights_up_only_while_printing", 200, PrinterBlockGameTest::lightsUpOnlyWhilePrinting);
        add(event, normal, "goes_dark_without_a_job", 100, PrinterBlockGameTest::goesDarkWithoutAJob);
        add(event, normal, "waits_for_blocks_then_finishes", 200, PrinterBlockGameTest::waitsForBlocksThenFinishes);
        add(
                event,
                normal,
                "pauses_while_its_owner_is_offline",
                200,
                PrinterBlockGameTest::pausesWhileItsOwnerIsOffline);
        add(event, normal, "job_survives_a_reload", 200, PrinterBlockGameTest::jobSurvivesAReload);
        add(
                event,
                normal,
                "replace_drops_go_to_storage_and_wait_when_full",
                200,
                PrinterBlockGameTest::replaceDropsGoToStorageAndWaitWhenFull);
        add(
                event,
                normal,
                "takes_blocks_from_an_me_interface",
                200,
                PrinterBlockGameTest::takesBlocksFromAnMeInterface);
        add(event, normal, "strangers_cannot_start_a_job", 100, PrinterBlockGameTest::strangersCannotStartAJob);
        add(event, normal, "broken_printer_drops_its_tool", 100, PrinterBlockGameTest::brokenPrinterDropsItsTool);
    }

    static Consumer<GameTestHelper> body(Identifier name) {
        Consumer<GameTestHelper> body = BODIES.get(name);
        if (body == null) {
            throw new IllegalStateException("no game test body registered under " + name);
        }
        return body;
    }

    private static void add(
            RegisterGameTestsEvent event,
            Holder<TestEnvironmentDefinition<?>> environment,
            String test,
            int maxTicks,
            Consumer<GameTestHelper> body) {
        Identifier id = GuideMeStructurePrinter.id(test);
        BODIES.put(id, body);
        event.registerTest(
                id,
                new NamedTestInstance(id, new TestData<>(environment, STRUCTURE, maxTicks, 0, true, Rotation.NONE)));
    }
}
