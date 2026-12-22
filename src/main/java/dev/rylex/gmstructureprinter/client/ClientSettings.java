package dev.rylex.gmstructureprinter.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import dev.rylex.gmstructureprinter.print.PrintSettings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.fml.loading.FMLPaths;

public final class ClientSettings {
    private record Stored(List<SceneRef> saved, PrintSettings settings) {
        static final Codec<Stored> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        SceneRef.CODEC.listOf().fieldOf("saved").forGetter(Stored::saved),
                        PrintSettings.CODEC.fieldOf("settings").forGetter(Stored::settings))
                .apply(instance, Stored::new));
    }

    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("gmstructureprinter-saved.json");

    private static final List<SceneRef> SAVED = new ArrayList<>();
    private static PrintSettings settings = PrintSettings.DEFAULT;

    private ClientSettings() {}

    public static List<SceneRef> saved() {
        return SAVED;
    }

    public static PrintSettings settings() {
        return settings;
    }

    public static void setSettings(PrintSettings value) {
        settings = value;
        store();
    }

    public static boolean isSaved(SceneRef ref) {
        return SAVED.stream().anyMatch(ref::isSameScene);
    }

    public static void save(SceneRef ref) {
        if (!isSaved(ref)) {
            SAVED.addFirst(ref);
            store();
        }
    }

    public static void remove(SceneRef ref) {
        SAVED.removeIf(ref::isSameScene);
        store();
    }

    public static void load() {
        if (!Files.exists(FILE)) {
            return;
        }
        try {
            JsonElement json = JsonParser.parseString(Files.readString(FILE));
            Stored.CODEC
                    .parse(JsonOps.INSTANCE, json)
                    .resultOrPartial(error -> GuideMeStructurePrinter.LOGGER.warn("Could not read {}: {}", FILE, error))
                    .ifPresent(stored -> {
                        SAVED.clear();
                        SAVED.addAll(stored.saved());
                        settings = stored.settings();
                    });
        } catch (IOException | RuntimeException e) {
            GuideMeStructurePrinter.LOGGER.warn("Could not read {}", FILE, e);
        }
    }

    private static void store() {
        Stored.CODEC
                .encodeStart(JsonOps.INSTANCE, new Stored(List.copyOf(SAVED), settings))
                .ifSuccess(json -> {
                    try {
                        Files.writeString(FILE, json.toString());
                    } catch (IOException e) {
                        GuideMeStructurePrinter.LOGGER.warn("Could not write {}", FILE, e);
                    }
                });
    }
}
