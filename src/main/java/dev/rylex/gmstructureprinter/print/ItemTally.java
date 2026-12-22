package dev.rylex.gmstructureprinter.print;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenCustomHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ObjIntConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;

public final class ItemTally {
    public record Line(ItemStack item, int count) {
        public static final Codec<Line> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        ItemStack.CODEC.fieldOf("item").forGetter(Line::item),
                        Codec.INT.fieldOf("count").forGetter(Line::count))
                .apply(instance, Line::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, Line> STREAM_CODEC = StreamCodec.composite(
                ItemStack.STREAM_CODEC, Line::item, ByteBufCodecs.VAR_INT, Line::count, Line::new);
    }

    private final Object2IntLinkedOpenCustomHashMap<ItemStack> counts =
            new Object2IntLinkedOpenCustomHashMap<>(ItemStackLinkedSet.TYPE_AND_TAG);

    public void add(ItemStack item, int count) {
        if (counts.containsKey(item)) {
            counts.addTo(item, count);
        } else {
            counts.put(item.copyWithCount(1), count);
        }
    }

    public int get(ItemStack item) {
        return counts.getInt(item);
    }

    public boolean isEmpty() {
        return counts.isEmpty();
    }

    public void forEach(ObjIntConsumer<ItemStack> action) {
        counts.object2IntEntrySet().forEach(entry -> action.accept(entry.getKey(), entry.getIntValue()));
    }

    public List<Line> lines() {
        List<Line> lines = new ArrayList<>(counts.size());
        forEach((item, count) -> {
            if (count > 0) {
                lines.add(new Line(item, count));
            }
        });
        return lines;
    }

    public ItemTally copy() {
        ItemTally copy = new ItemTally();
        forEach(copy::add);
        return copy;
    }
}
