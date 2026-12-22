package dev.rylex.gmstructureprinter.block;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.network.chat.Component;

public enum JobStatus {
    IDLE,
    PRINTING,
    FINISHING,
    DONE,
    CANCELLED,
    PAUSED,
    OWNER_OFFLINE,
    MISSING_ITEMS,
    IN_THE_WAY,
    ENTITY_IN_THE_WAY,
    NOT_LOADED,
    STORAGE_FULL,
    DISABLED;

    static final Codec<JobStatus> CODEC =
            Codec.intRange(0, values().length - 1).xmap(i -> values()[i], JobStatus::ordinal);

    public Component label() {
        return Component.translatable("gmstructureprinter.job." + name().toLowerCase(Locale.ROOT));
    }
}
