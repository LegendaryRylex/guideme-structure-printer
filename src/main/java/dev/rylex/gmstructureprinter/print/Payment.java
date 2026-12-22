package dev.rylex.gmstructureprinter.print;

import dev.rylex.gmstructureprinter.config.PrinterConfig;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

public final class Payment {
    public record Allocation(List<PrintPlan.Unit> units, ItemTally missing) {}

    private Payment() {}

    public static Allocation allocate(List<PrintPlan.Unit> units, ItemTally available, boolean substitutes) {
        ItemTally left = available.copy();
        ItemTally missing = new ItemTally();
        List<PrintPlan.Unit> chosen = new ArrayList<>(units);
        List<Integer> unpaid = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            if (!spend(left, units.get(i).price())) {
                unpaid.add(i);
            }
        }
        for (int i : unpaid) {
            PrintPlan.Unit unit = units.get(i);
            PrintPlan.Unit swapped = substitutes ? substitute(unit, left, null) : null;
            if (swapped != null) {
                spend(left, swapped.price());
                chosen.set(i, swapped);
                continue;
            }
            for (ItemStack stack : unit.price()) {
                int have = Math.min(left.get(stack), stack.getCount());
                left.add(stack, -have);
                if (have < stack.getCount()) {
                    missing.add(stack, stack.getCount() - have);
                }
            }
        }
        return new Allocation(chosen, missing);
    }

    private static boolean spend(ItemTally left, List<ItemStack> price) {
        if (!ItemSource.covers(left, price)) {
            return false;
        }
        price.forEach(stack -> left.add(stack, -stack.getCount()));
        return true;
    }

    /** The reserved items are still needed as themselves, so only what is left over them can stand in. */
    @Nullable
    public static PrintPlan.Unit substitute(PrintPlan.Unit unit, ItemTally available, @Nullable ItemTally reserved) {
        if (unit.price().size() != 1 || !unit.cells().getFirst().parts().isEmpty()) {
            return null;
        }
        ItemStack price = unit.price().getFirst();
        for (Item candidate : alternatives(price.getItem())) {
            ItemStack stack = new ItemStack(candidate);
            int spare = available.get(stack) - (reserved == null ? 0 : reserved.get(stack));
            if (spare >= price.getCount() && candidate instanceof BlockItem item) {
                PrintPlan.Unit swapped = swap(unit, item);
                if (swapped != null) {
                    return swapped;
                }
            }
        }
        return null;
    }

    private static Set<Item> alternatives(Item item) {
        Set<Item> found = new LinkedHashSet<>();
        for (String id : PrinterConfig.SUBSTITUTE_TAGS.get()) {
            ResourceLocation tagId = ResourceLocation.tryParse(id);
            if (tagId == null) {
                continue;
            }
            TagKey<Item> tag = TagKey.create(Registries.ITEM, tagId);
            if (new ItemStack(item).is(tag)) {
                for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
                    found.add(holder.value());
                }
            }
        }
        found.remove(item);
        return found;
    }

    @Nullable
    private static PrintPlan.Unit swap(PrintPlan.Unit unit, BlockItem item) {
        ItemStack price = unit.price().getFirst();
        List<Cell> cells = new ArrayList<>();
        for (Cell cell : unit.cells()) {
            if (cell.state().getBlock().asItem() != price.getItem()) {
                return null;
            }
            Block block = item.getBlock();
            BlockState state = block.defaultBlockState();
            for (Property<?> property : cell.state().getProperties()) {
                if (!state.hasProperty(property)) {
                    return null;
                }
                state = copy(cell.state(), state, property);
            }
            var priced = StateRules.price(state, List.of());
            if (priced.isEmpty()
                    || priced.get().price().size() != 1
                    || !ItemStack.matches(priced.get().price().getFirst(), new ItemStack(item, price.getCount()))) {
                return null;
            }
            cells.add(new Cell(cell.pos(), priced.get().state()));
        }
        return new PrintPlan.Unit(List.copyOf(cells), List.of(new ItemStack(item, price.getCount())));
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> property) {
        return to.setValue(property, from.getValue(property));
    }
}
