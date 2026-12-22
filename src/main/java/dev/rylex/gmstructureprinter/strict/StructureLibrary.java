package dev.rylex.gmstructureprinter.strict;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import dev.rylex.gmstructureprinter.config.PrinterConfig;
import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.Cell;
import dev.rylex.gmstructureprinter.print.PartEntry;
import dev.rylex.gmstructureprinter.print.StateRules;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** Matches by content, because a finished guide scene no longer knows which file it was built from. */
@EventBusSubscriber(modid = GuideMeStructurePrinter.MOD_ID)
public final class StructureLibrary {
    public static final String DATA_FOLDER = "gmstructureprinter/structures";

    private static StructureLibrary current;

    private final Map<String, List<ResourceLocation>> idsByFingerprint = new HashMap<>();

    public static StructureLibrary get(MinecraftServer server) {
        if (current == null) {
            current = load(server);
        }
        return current;
    }

    @SubscribeEvent
    static void onServerStarted(ServerStartedEvent event) {
        current = null;
        if (PrinterConfig.STRICT.get()) {
            get(event.getServer());
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        current = null;
    }

    @SubscribeEvent
    static void onDatapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) {
            current = null;
            if (PrinterConfig.STRICT.get()) {
                get(event.getPlayerList().getServer());
            }
        }
    }

    @SubscribeEvent
    static void onConfigReload(ModConfigEvent.Reloading event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (event.getConfig().getSpec() == PrinterConfig.SPEC && server != null) {
            server.execute(() -> {
                if (PrinterConfig.STRICT.get()) {
                    get(server);
                }
            });
        }
    }

    public boolean permits(Blueprint blueprint) {
        List<ResourceLocation> ids = idsByFingerprint.get(fingerprint(blueprint));
        if (ids == null) {
            return false;
        }
        List<? extends String> allowed = PrinterConfig.ALLOWED.get();
        return ids.stream().noneMatch(id -> matchesAny(id, PrinterConfig.DENIED.get()))
                && (allowed.isEmpty() || ids.stream().anyMatch(id -> matchesAny(id, allowed)));
    }

    static boolean matchesAny(ResourceLocation id, List<? extends String> patterns) {
        String text = id.toString();
        for (String pattern : patterns) {
            if (pattern.endsWith("*")
                    ? text.startsWith(pattern.substring(0, pattern.length() - 1))
                    : text.equals(pattern)) {
                return true;
            }
        }
        return false;
    }

    public void add(ResourceLocation id, Blueprint blueprint) {
        idsByFingerprint
                .computeIfAbsent(fingerprint(blueprint), key -> new ArrayList<>())
                .add(id);
    }

    private static StructureLibrary load(MinecraftServer server) {
        StructureLibrary library = new StructureLibrary();
        HolderLookup.Provider registries = server.registryAccess();
        ModList.get().getModFiles().forEach(modFile -> {
            Path assets = modFile.getFile().findResource("assets");
            if (!Files.isDirectory(assets)) {
                return;
            }
            try (Stream<Path> files = Files.walk(assets)) {
                files.filter(path -> isStructure(path.toString())).forEach(path -> {
                    String relative = assets.relativize(path).toString().replace('\\', '/');
                    int slash = relative.indexOf('/');
                    if (slash > 0) {
                        ResourceLocation id = ResourceLocation.tryBuild(
                                relative.substring(0, slash), stripExtension(relative.substring(slash + 1)));
                        library.read(id, relative, () -> Files.newInputStream(path), registries);
                    }
                });
            } catch (IOException e) {
                GuideMeStructurePrinter.LOGGER.warn(
                        "Could not list guide structures in {}",
                        modFile.getFile().getFileName(),
                        e);
            }
        });
        Map<ResourceLocation, Resource> data =
                server.getResourceManager().listResources(DATA_FOLDER, id -> isStructure(id.getPath()));
        data.forEach((file, resource) -> {
            String path = stripExtension(file.getPath().substring(DATA_FOLDER.length() + 1));
            library.read(file.withPath(path), file.getPath(), resource::open, registries);
        });
        GuideMeStructurePrinter.LOGGER.info(
                "Strict mode knows {} different guide structures", library.idsByFingerprint.size());
        return library;
    }

    private interface Opener {
        InputStream open() throws IOException;
    }

    private void read(ResourceLocation id, String file, Opener opener, HolderLookup.Provider registries) {
        if (id == null) {
            return;
        }
        try (InputStream in = opener.open()) {
            add(id, StructureReader.read(StructureReader.parse(file, in.readAllBytes()), registries));
        } catch (Exception e) {
            GuideMeStructurePrinter.LOGGER.debug("Skipping {}, it is not a structure file", file, e);
        }
    }

    private static boolean isStructure(String path) {
        return path.endsWith(".nbt") || path.endsWith(".snbt");
    }

    private static String stripExtension(String path) {
        return path.substring(0, path.lastIndexOf('.'));
    }

    static String fingerprint(Blueprint blueprint) {
        List<Cell> printable = new ArrayList<>();
        for (Cell cell : blueprint.cells()) {
            StateRules.price(cell.state(), cell.parts())
                    .ifPresent(priced ->
                            printable.add(new Cell(cell.pos(), StateRules.fingerprint(priced.state()), cell.parts())));
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Cell cell : Blueprint.of(printable).cells()) {
                StringBuilder line = new StringBuilder(cell.pos().toShortString()).append(cell.state());
                for (PartEntry part : cell.parts()) {
                    line.append(part.slot()).append(BuiltInRegistries.ITEM.getKey(part.item()));
                }
                digest.update(line.append('\n').toString().getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
