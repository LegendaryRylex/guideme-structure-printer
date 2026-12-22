package dev.rylex.gmstructureprinter.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

public final class PrinterKeys {
    private static final IKeyConflictContext WHILE_PLACING = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return Minecraft.getInstance().screen == null && PrinterClient.visibleGhost() != null;
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this || other == KeyConflictContext.IN_GAME;
        }
    };

    private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(GuideMeStructurePrinter.id("main"));

    public static final KeyMapping ROTATE = key("rotate", GLFW.GLFW_KEY_R);
    public static final KeyMapping MIRROR = key("mirror", GLFW.GLFW_KEY_M);
    public static final KeyMapping RELEASE = key("release", GLFW.GLFW_KEY_BACKSPACE);
    public static final KeyMapping FORWARD = key("nudge_forward", GLFW.GLFW_KEY_UP);
    public static final KeyMapping BACK = key("nudge_back", GLFW.GLFW_KEY_DOWN);
    public static final KeyMapping LEFT = key("nudge_left", GLFW.GLFW_KEY_LEFT);
    public static final KeyMapping RIGHT = key("nudge_right", GLFW.GLFW_KEY_RIGHT);
    public static final KeyMapping UP = key("nudge_up", GLFW.GLFW_KEY_PAGE_UP);
    public static final KeyMapping DOWN = key("nudge_down", GLFW.GLFW_KEY_PAGE_DOWN);

    private PrinterKeys() {}

    private static KeyMapping key(String name, int code) {
        return new KeyMapping(
                "key." + GuideMeStructurePrinter.MOD_ID + "." + name,
                WHILE_PLACING,
                InputConstants.Type.KEYSYM,
                code,
                CATEGORY);
    }

    static void register(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        for (KeyMapping key : new KeyMapping[] {ROTATE, MIRROR, RELEASE, FORWARD, BACK, LEFT, RIGHT, UP, DOWN}) {
            event.register(key);
        }
    }
}
