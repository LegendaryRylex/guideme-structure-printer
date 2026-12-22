package dev.rylex.gmstructureprinter.block;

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

    public Component label() {
        return Component.translatable("gmstructureprinter.job." + name().toLowerCase(Locale.ROOT));
    }
}
