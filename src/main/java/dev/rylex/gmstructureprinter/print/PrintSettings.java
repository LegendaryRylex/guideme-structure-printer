package dev.rylex.gmstructureprinter.print;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public record PrintSettings(PrintMode mode, boolean wholeBox, boolean substitutes, Rotation rotation, Mirror mirror) {
    public static final PrintSettings DEFAULT =
            new PrintSettings(PrintMode.PLACE, false, false, Rotation.NONE, Mirror.NONE);

    public static final Codec<PrintSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    PrintMode.CODEC.fieldOf("mode").forGetter(PrintSettings::mode),
                    Codec.BOOL.fieldOf("whole_box").forGetter(PrintSettings::wholeBox),
                    Codec.BOOL.fieldOf("substitutes").forGetter(PrintSettings::substitutes),
                    Rotation.CODEC.fieldOf("rotation").forGetter(PrintSettings::rotation),
                    Mirror.CODEC.fieldOf("mirror").forGetter(PrintSettings::mirror))
            .apply(instance, PrintSettings::new));

    public static final StreamCodec<ByteBuf, PrintSettings> STREAM_CODEC = StreamCodec.composite(
            PrintMode.STREAM_CODEC,
            PrintSettings::mode,
            ByteBufCodecs.BOOL,
            PrintSettings::wholeBox,
            ByteBufCodecs.BOOL,
            PrintSettings::substitutes,
            ByteBufCodecs.idMapper(i -> Rotation.values()[Math.floorMod(i, 4)], Rotation::ordinal),
            PrintSettings::rotation,
            ByteBufCodecs.idMapper(i -> Mirror.values()[Math.floorMod(i, 3)], Mirror::ordinal),
            PrintSettings::mirror,
            PrintSettings::new);

    public boolean clearsWholeBox() {
        return mode == PrintMode.OVERWRITE || mode == PrintMode.REPLACE && wholeBox;
    }

    public PrintSettings withMode(PrintMode value) {
        return new PrintSettings(value, wholeBox, substitutes, rotation, mirror);
    }

    public PrintSettings withWholeBox(boolean value) {
        return new PrintSettings(mode, value, substitutes, rotation, mirror);
    }

    public PrintSettings withSubstitutes(boolean value) {
        return new PrintSettings(mode, wholeBox, value, rotation, mirror);
    }

    public PrintSettings withTurn(Rotation newRotation, Mirror newMirror) {
        return new PrintSettings(mode, wholeBox, substitutes, newRotation, newMirror);
    }
}
