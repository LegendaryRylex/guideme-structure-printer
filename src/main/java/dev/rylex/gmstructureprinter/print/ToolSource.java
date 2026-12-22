package dev.rylex.gmstructureprinter.print;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public interface ToolSource {
    /** Null when the block needs a better tool, and an empty stack when bare hands are enough. */
    @Nullable
    ItemStack bestFor(BlockState state);

    static ToolSource of(Inventory inventory) {
        return of(() -> {
            List<ItemStack> tools = new ArrayList<>(inventory.getNonEquipmentItems());
            tools.add(inventory.getItem(Inventory.SLOT_OFFHAND));
            return tools;
        });
    }

    static ToolSource of(Supplier<List<ItemStack>> tools) {
        return state -> {
            ItemStack best = state.requiresCorrectToolForDrops() ? null : ItemStack.EMPTY;
            float bestSpeed = 1;
            for (ItemStack tool : tools.get()) {
                if (tool.isEmpty() || state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state)) {
                    continue;
                }
                float speed = tool.getDestroySpeed(state);
                if (best == null || speed > bestSpeed) {
                    best = tool;
                    bestSpeed = speed;
                }
            }
            return best;
        };
    }
}
