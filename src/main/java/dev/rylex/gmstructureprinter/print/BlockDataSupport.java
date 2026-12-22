package dev.rylex.gmstructureprinter.print;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

public interface BlockDataSupport {
    boolean handles(Block block);

    List<PartEntry> read(BlockEntity blockEntity);

    /** Empty when the list describes something that could not exist, since it may come from a client. */
    Optional<List<ItemStack>> price(List<PartEntry> parts);

    List<PartEntry> transform(List<PartEntry> parts, Mirror mirror, Rotation rotation);

    boolean apply(BlockEntity blockEntity, List<PartEntry> parts, @Nullable Player owner);

    /** Runs on a client-side preview level, where nothing works out how the block joins its neighbours. */
    default void joinPreview(BlockEntity blockEntity) {}

    final class Registry {
        private static final List<BlockDataSupport> SUPPORTS = new ArrayList<>();

        private Registry() {}

        public static void register(BlockDataSupport support) {
            SUPPORTS.add(support);
        }

        @Nullable
        public static BlockDataSupport find(Block block) {
            for (BlockDataSupport support : SUPPORTS) {
                if (support.handles(block)) {
                    return support;
                }
            }
            return null;
        }

        public static List<PartEntry> readParts(Block block, @Nullable BlockEntity blockEntity) {
            BlockDataSupport support = blockEntity == null ? null : find(block);
            return support == null ? List.of() : support.read(blockEntity);
        }
    }
}
