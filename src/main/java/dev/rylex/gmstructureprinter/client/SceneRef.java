package dev.rylex.gmstructureprinter.client;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

public record SceneRef(Identifier guide, Identifier page, int index, String title) {
    public static final Codec<SceneRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Identifier.CODEC.fieldOf("guide").forGetter(SceneRef::guide),
                    Identifier.CODEC.fieldOf("page").forGetter(SceneRef::page),
                    Codec.INT.fieldOf("scene").forGetter(SceneRef::index),
                    Codec.STRING.fieldOf("title").forGetter(SceneRef::title))
            .apply(instance, SceneRef::new));

    public boolean isSameScene(SceneRef other) {
        return guide.equals(other.guide) && page.equals(other.page) && index == other.index;
    }
}
