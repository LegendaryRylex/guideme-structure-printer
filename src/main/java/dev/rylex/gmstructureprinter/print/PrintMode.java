package dev.rylex.gmstructureprinter.print;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;

public enum PrintMode implements StringRepresentable {
    PLACE,
    REPLACE,
    OVERWRITE;

    public static final Codec<PrintMode> CODEC = StringRepresentable.fromEnum(PrintMode::values);
    public static final StreamCodec<ByteBuf, PrintMode> STREAM_CODEC = ByteBufCodecs.idMapper(
            ByIdMap.continuous(PrintMode::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), PrintMode::ordinal);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Component label() {
        return Component.translatable("gmstructureprinter.mode." + getSerializedName());
    }

    public Component description() {
        return Component.translatable("gmstructureprinter.mode." + getSerializedName() + ".tooltip");
    }
}
