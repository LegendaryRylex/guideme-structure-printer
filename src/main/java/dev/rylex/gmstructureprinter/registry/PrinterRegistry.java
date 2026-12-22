package dev.rylex.gmstructureprinter.registry;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import dev.rylex.gmstructureprinter.block.PrinterBlock;
import dev.rylex.gmstructureprinter.block.PrinterBlockEntity;
import dev.rylex.gmstructureprinter.block.PrinterMenu;
import dev.rylex.gmstructureprinter.item.HandheldPrinterItem;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PrinterRegistry {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(GuideMeStructurePrinter.MOD_ID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(GuideMeStructurePrinter.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, GuideMeStructurePrinter.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, GuideMeStructurePrinter.MOD_ID);

    public static final DeferredItem<HandheldPrinterItem> PRINTER_ITEM = ITEMS.registerItem(
            "handheld_structure_printer", HandheldPrinterItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredBlock<PrinterBlock> PRINTER_BLOCK = BLOCKS.registerBlock(
            "structure_printer",
            PrinterBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(3.5F)
                    .requiresCorrectToolForDrops()
                    .lightLevel(state -> state.getValue(PrinterBlock.PRINTING) ? 7 : 0)
                    .sound(SoundType.METAL));
    public static final DeferredItem<BlockItem> PRINTER_BLOCK_ITEM = ITEMS.registerSimpleBlockItem(PRINTER_BLOCK);
    public static final Supplier<BlockEntityType<PrinterBlockEntity>> PRINTER_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "structure_printer", () -> BlockEntityType.Builder.of(PrinterBlockEntity::new, PRINTER_BLOCK.get())
                    .build(null));
    public static final Supplier<MenuType<PrinterMenu>> PRINTER_MENU =
            MENUS.register("structure_printer", () -> IMenuTypeExtension.create(PrinterMenu::new));

    private PrinterRegistry() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        modBus.addListener(PrinterRegistry::fillTabs);
    }

    private static void fillTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(PRINTER_ITEM);
        } else if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(PRINTER_BLOCK_ITEM);
        }
    }
}
