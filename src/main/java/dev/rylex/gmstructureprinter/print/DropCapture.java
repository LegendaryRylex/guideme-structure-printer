package dev.rylex.gmstructureprinter.print;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.jetbrains.annotations.Nullable;

/** Blocks spill their contents as item entities when removed, before the place event can still be cancelled. */
@EventBusSubscriber(modid = GuideMeStructurePrinter.MOD_ID)
final class DropCapture implements AutoCloseable {
    @Nullable
    private static DropCapture active;

    private final List<ItemStack> items = new ArrayList<>();
    private final Thread thread = Thread.currentThread();

    static DropCapture begin() {
        active = new DropCapture();
        return active;
    }

    List<ItemStack> items() {
        return items;
    }

    @Override
    public void close() {
        active = null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onEntityJoin(EntityJoinLevelEvent event) {
        DropCapture capture = active;
        if (capture != null
                && capture.thread == Thread.currentThread()
                && !event.getLevel().isClientSide()
                && event.getEntity() instanceof ItemEntity item) {
            capture.items.add(item.getItem().copy());
            event.setCanceled(true);
        }
    }
}
