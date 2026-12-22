package dev.rylex.gmstructureprinter.client;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

public record SceneRef(ResourceLocation guide, ResourceLocation page, int index, String title) {
    public static final Codec<SceneRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    ResourceLocation.CODEC.fieldOf("guide").forGetter(SceneRef::guide),
                    ResourceLocation.CODEC.fieldOf("page").forGetter(SceneRef::page),
                    Codec.INT.fieldOf("scene").forGetter(SceneRef::index),
                    Codec.STRING.fieldOf("title").forGetter(SceneRef::title))
            .apply(instance, SceneRef::new));

    public boolean isSameScene(SceneRef other) {
        return guide.equals(other.guide) && page.equals(other.page) && index == other.index;
    }
}
