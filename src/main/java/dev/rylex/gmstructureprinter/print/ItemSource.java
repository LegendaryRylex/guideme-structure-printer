package dev.rylex.gmstructureprinter.print;

import java.util.List;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Matching is exact on components, so a filled shulker box or a renamed block is never spent. */
public interface ItemSource {
    ItemTally contents();

    boolean take(List<ItemStack> price);

    void giveBack(List<ItemStack> price);

    record PlayerItems(Inventory inventory) implements ItemSource {
        @Override
        public ItemTally contents() {
            ItemTally tally = new ItemTally();
            inventory.getNonEquipmentItems().forEach(stack -> count(tally, stack));
            count(tally, inventory.getItem(Inventory.SLOT_OFFHAND));
            return tally;
        }

        private static void count(ItemTally tally, ItemStack stack) {
            if (!stack.isEmpty()) {
                tally.add(stack, stack.getCount());
            }
        }

        @Override
        public boolean take(List<ItemStack> price) {
            if (!covers(contents(), price)) {
                return false;
            }
            for (ItemStack wanted : price) {
                int left = takeFrom(inventory.getNonEquipmentItems(), wanted, wanted.getCount());
                takeFrom(List.of(inventory.getItem(Inventory.SLOT_OFFHAND)), wanted, left);
            }
            inventory.setChanged();
            return true;
        }

        private static int takeFrom(List<ItemStack> stacks, ItemStack wanted, int left) {
            for (ItemStack stack : stacks) {
                if (left == 0) {
                    break;
                }
                if (ItemStack.isSameItemSameComponents(stack, wanted)) {
                    int taken = Math.min(left, stack.getCount());
                    stack.shrink(taken);
                    left -= taken;
                }
            }
            return left;
        }

        @Override
        public void giveBack(List<ItemStack> price) {
            price.forEach(stack -> inventory.placeItemBackInInventory(stack.copy()));
        }
    }

    final class Storage implements ItemSource {
        private final List<ResourceHandler<ItemResource>> handlers;
        private final ItemDrops leftovers;

        public Storage(List<ResourceHandler<ItemResource>> handlers, ItemDrops leftovers) {
            this.handlers = handlers;
            this.leftovers = leftovers;
        }

        @Override
        public ItemTally contents() {
            ItemTally tally = new ItemTally();
            for (ResourceHandler<ItemResource> handler : handlers) {
                for (int slot = 0; slot < handler.size(); slot++) {
                    ItemResource item = handler.getResource(slot);
                    int amount = handler.getAmountAsInt(slot);
                    if (!item.isEmpty() && amount > 0) {
                        tally.add(item.toStack(), amount);
                    }
                }
            }
            return tally;
        }

        @Override
        public boolean take(List<ItemStack> price) {
            try (Transaction transaction = Transaction.openRoot()) {
                for (ItemStack wanted : price) {
                    ItemResource item = ItemResource.of(wanted);
                    int left = wanted.getCount();
                    for (ResourceHandler<ItemResource> handler : handlers) {
                        left -= handler.extract(item, left, transaction);
                    }
                    if (left > 0) {
                        return false;
                    }
                }
                transaction.commit();
                return true;
            }
        }

        @Override
        public void giveBack(List<ItemStack> price) {
            price.forEach(stack -> leftovers.accept(stack.copy()));
        }
    }

    static boolean covers(ItemTally available, List<ItemStack> price) {
        ItemTally needed = new ItemTally();
        price.forEach(stack -> needed.add(stack, stack.getCount()));
        for (ItemTally.Line line : needed.lines()) {
            if (available.get(line.item()) < line.count()) {
                return false;
            }
        }
        return true;
    }
}
