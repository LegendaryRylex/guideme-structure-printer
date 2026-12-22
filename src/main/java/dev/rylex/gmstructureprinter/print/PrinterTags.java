package dev.rylex.gmstructureprinter.print;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

public final class PrinterTags {
    public static final TagKey<Block> PROTECTED =
            TagKey.create(Registries.BLOCK, GuideMeStructurePrinter.id("protected"));
    public static final TagKey<Block> NEVER_PRINT =
            TagKey.create(Registries.BLOCK, GuideMeStructurePrinter.id("never_print"));

    private PrinterTags() {}
}
