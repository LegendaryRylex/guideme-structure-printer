package dev.rylex.gmstructureprinter.config;

import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.PrintMode;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class PrinterConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue ITEM_ENABLED;
    public static final ModConfigSpec.IntValue ITEM_MAX_BLOCKS;
    public static final ModConfigSpec.IntValue ITEM_MAX_SIDE;
    public static final ModConfigSpec.IntValue ITEM_RANGE;
    public static final ModConfigSpec.BooleanValue BLOCK_ENABLED;
    public static final ModConfigSpec.IntValue BLOCK_MAX_BLOCKS;
    public static final ModConfigSpec.IntValue BLOCK_MAX_SIDE;
    public static final ModConfigSpec.IntValue BLOCK_RANGE;
    public static final ModConfigSpec.IntValue BLOCK_SPEED;
    public static final ModConfigSpec.BooleanValue PLACE_ENABLED;
    public static final ModConfigSpec.BooleanValue REPLACE_ENABLED;
    public static final ModConfigSpec.BooleanValue OVERWRITE_ENABLED;
    public static final ModConfigSpec.BooleanValue SUBSTITUTES_ENABLED;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> SUBSTITUTE_TAGS;
    public static final ModConfigSpec.BooleanValue STRICT;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ALLOWED;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DENIED;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.translation("gmstructureprinter.config.item").push("item");
        ITEM_ENABLED = option(builder, "item.enabled", "Turn the handheld printer on or off.")
                .define("enabled", true);
        ITEM_MAX_BLOCKS = option(builder, "item.max_blocks", "The most blocks one print can place.")
                .defineInRange("max_blocks", 512, 1, 32768);
        ITEM_MAX_SIDE = option(builder, "item.max_side", "The longest side a structure can have, in blocks.")
                .defineInRange("max_side", 16, 1, Blueprint.MAX_SIDE);
        ITEM_RANGE = option(builder, "item.range", "How far from the player a structure can be printed.")
                .defineInRange("range", 32, 1, 256);
        builder.pop();
        builder.translation("gmstructureprinter.config.block").push("block");
        BLOCK_ENABLED = option(
                        builder,
                        "block.enabled",
                        "Turn the printer block on or off. Jobs already running wait until it's back on.")
                .define("enabled", true);
        BLOCK_MAX_BLOCKS = option(builder, "block.max_blocks", "The most blocks one job can place.")
                .defineInRange("max_blocks", 32768, 1, Blueprint.MAX_CELLS);
        BLOCK_MAX_SIDE = option(builder, "block.max_side", "The longest side a structure can have, in blocks.")
                .defineInRange("max_side", 48, 1, Blueprint.MAX_SIDE);
        BLOCK_RANGE = option(builder, "block.range", "How far from the printer a structure can be printed.")
                .defineInRange("range", 64, 1, 256);
        BLOCK_SPEED = option(
                        builder, "block.blocks_per_tick", "How many blocks the printer places or clears each tick.")
                .defineInRange("blocks_per_tick", 4, 1, 256);
        builder.pop();
        builder.translation("gmstructureprinter.config.modes").push("modes");
        PLACE_ENABLED = option(builder, "modes.place", "Place refuses to print while anything is in the way.")
                .define("place", true);
        REPLACE_ENABLED = option(
                        builder,
                        "modes.replace",
                        "Replace breaks what's in the way with the player's tool and keeps the drops.")
                .define("replace", true);
        OVERWRITE_ENABLED = option(builder, "modes.overwrite", "Overwrite deletes everything in the structure's box.")
                .define("overwrite", true);
        builder.pop();
        builder.translation("gmstructureprinter.config.substitutes").push("substitutes");
        SUBSTITUTES_ENABLED = option(
                        builder,
                        "substitutes.enabled",
                        "Let players pay with a similar block, which is then the one that gets placed.")
                .define("enabled", true);
        SUBSTITUTE_TAGS = option(builder, "substitutes.tags", "Items in the same tag can stand in for each other.")
                .defineList(
                        "tags",
                        List.of(
                                "minecraft:planks",
                                "minecraft:wooden_slabs",
                                "minecraft:wooden_stairs",
                                "minecraft:wooden_fences",
                                "minecraft:fence_gates",
                                "minecraft:wooden_doors",
                                "minecraft:wooden_trapdoors",
                                "minecraft:wooden_buttons",
                                "minecraft:wooden_pressure_plates",
                                "minecraft:logs",
                                "minecraft:wool",
                                "minecraft:wool_carpets",
                                "minecraft:beds",
                                "minecraft:candles",
                                "minecraft:terracotta",
                                "c:concretes",
                                "c:glass_blocks",
                                "c:glass_panes",
                                "c:glazed_terracottas"),
                        () -> "minecraft:planks",
                        PrinterConfig::isId);
        builder.pop();
        builder.translation("gmstructureprinter.config.strict").push("strict");
        STRICT = option(
                        builder,
                        "strict.enabled",
                        "Only print structures found in mod jars, or in a data pack under data/<namespace>/gmstructureprinter/structures.")
                .define("enabled", false);
        ALLOWED = option(
                        builder,
                        "strict.allowed",
                        "Structure ids that can be printed in strict mode. Empty allows all of them. End an id with * to match everything that starts with it.")
                .defineListAllowEmpty("allowed", List.of(), () -> "ae2:*", PrinterConfig::isPattern);
        DENIED = option(
                        builder,
                        "strict.denied",
                        "Structure ids that can't be printed in strict mode. This wins over the allowed list.")
                .defineListAllowEmpty("denied", List.of(), () -> "ae2:*", PrinterConfig::isPattern);
        builder.pop();
        SPEC = builder.build();
    }

    private PrinterConfig() {}

    private static ModConfigSpec.Builder option(ModConfigSpec.Builder builder, String key, String comment) {
        return builder.comment(comment).translation("gmstructureprinter.config." + key);
    }

    private static boolean isId(Object value) {
        return value instanceof String text && ResourceLocation.tryParse(text) != null;
    }

    private static boolean isPattern(Object value) {
        return value instanceof String text && ResourceLocation.tryParse(text.replace("*", "")) != null;
    }

    public static boolean allows(PrintMode mode) {
        return switch (mode) {
            case PLACE -> PLACE_ENABLED.get();
            case REPLACE -> REPLACE_ENABLED.get();
            case OVERWRITE -> OVERWRITE_ENABLED.get();
        };
    }
}
