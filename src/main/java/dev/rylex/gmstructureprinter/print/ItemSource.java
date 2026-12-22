package dev.rylex.gmstructureprinter.print;

import java.util.List;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/** Matching is exact on components, so a filled shulker box or a renamed block is never spent. */
public interface ItemSource {
    ItemTally contents();

    boolean take(List<ItemStack> price);

    void giveBack(List<ItemStack> price);

    record PlayerItems(Inventory inventory) implements ItemSource {
        @Override
        public ItemTally contents() {
            ItemTally tally = new ItemTally();
            inventory.items.forEach(stack -> count(tally, stack));
            inventory.offhand.forEach(stack -> count(tally, stack));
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
                int left = takeFrom(inventory.items, wanted, wanted.getCount());
                takeFrom(inventory.offhand, wanted, left);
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
        private final List<IItemHandler> handlers;
        private final ItemDrops leftovers;

        public Storage(List<IItemHandler> handlers, ItemDrops leftovers) {
            this.handlers = handlers;
            this.leftovers = leftovers;
        }

        @Override
        public ItemTally contents() {
            ItemTally tally = new ItemTally();
            for (IItemHandler handler : handlers) {
                for (int slot = 0; slot < handler.getSlots(); slot++) {
                    ItemStack stack = handler.getStackInSlot(slot);
                    if (!stack.isEmpty()) {
                        tally.add(stack, stack.getCount());
                    }
                }
            }
            return tally;
        }

        @Override
        public boolean take(List<ItemStack> price) {
            ItemTally taken = new ItemTally();
            boolean complete = true;
            for (ItemStack wanted : price) {
                int got = extract(wanted);
                if (got > 0) {
                    taken.add(wanted, got);
                }
                complete &= got == wanted.getCount();
            }
            if (!complete) {
                taken.forEach((item, count) -> leftovers.accept(item.copyWithCount(count)));
            }
            return complete;
        }

        private int extract(ItemStack wanted) {
            int left = wanted.getCount();
            for (IItemHandler handler : handlers) {
                for (int slot = 0; slot < handler.getSlots() && left > 0; slot++) {
                    if (ItemStack.isSameItemSameComponents(handler.getStackInSlot(slot), wanted)) {
                        ItemStack out = handler.extractItem(slot, left, false);
                        if (ItemStack.isSameItemSameComponents(out, wanted)) {
                            left -= out.getCount();
                        } else if (!out.isEmpty()) {
                            leftovers.accept(out);
                        }
                    }
                }
            }
            return wanted.getCount() - left;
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
