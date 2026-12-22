package dev.rylex.gmstructureprinter;

import dev.rylex.gmstructureprinter.client.PrinterClient;
import dev.rylex.gmstructureprinter.compat.ae2.Ae2CableSupport;
import dev.rylex.gmstructureprinter.config.PrinterConfig;
import dev.rylex.gmstructureprinter.registry.PrinterRegistry;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(GuideMeStructurePrinter.MOD_ID)
public final class GuideMeStructurePrinter {
    public static final String MOD_ID = "gmstructureprinter";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public GuideMeStructurePrinter(IEventBus modBus, ModContainer container, Dist dist) {
        PrinterRegistry.register(modBus);
        container.registerConfig(ModConfig.Type.SERVER, PrinterConfig.SPEC);
        if (ModList.get().isLoaded("ae2")) {
            Ae2CableSupport.register();
        }
        if (dist.isClient()) {
            PrinterClient.init(container);
        }
    }
}
