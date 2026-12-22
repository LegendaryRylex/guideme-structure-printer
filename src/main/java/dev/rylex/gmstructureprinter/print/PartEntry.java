package dev.rylex.gmstructureprinter.print;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public record PartEntry(int slot, Item item) {
    public static final StreamCodec<RegistryFriendlyByteBuf, PartEntry> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            PartEntry::slot,
            ByteBufCodecs.registry(Registries.ITEM),
            PartEntry::item,
            PartEntry::new);

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("slot", slot);
        tag.putString("item", BuiltInRegistries.ITEM.getKey(item).toString());
        return tag;
    }

    static PartEntry load(CompoundTag tag) {
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("item"));
        Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
        return new PartEntry(tag.getInt("slot"), item);
    }
}
