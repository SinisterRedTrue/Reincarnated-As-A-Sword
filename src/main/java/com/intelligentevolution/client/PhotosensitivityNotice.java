package com.intelligentevolution.client;

import com.intelligentevolution.config.IEClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

/**
 * First-launch photosensitivity notice. The first time the title screen would open, this screen opens instead:
 * what the mod flashes, that reduced flashing is already on, and a button straight into the mod's settings.
 * Shown once per game directory (client config {@code internal.photosensitivityWarningShown}); never during the
 * scripted capture runs, which have no person to read it.
 */
public final class PhotosensitivityNotice {
    private static ModContainer container;

    private PhotosensitivityNotice() {}

    static void register(IEventBus gameBus, ModContainer mod) {
        container = mod;
        gameBus.addListener(PhotosensitivityNotice::onScreenOpening);
    }

    static boolean scripted() {
        return Boolean.getBoolean("intelligent_evolution.autocapture")
                || !System.getProperty("intelligent_evolution.mpcapture", "").isEmpty();
    }

    private static void onScreenOpening(ScreenEvent.Opening event) {
        if (!(event.getNewScreen() instanceof TitleScreen title)) return;
        if (IEClientConfig.PHOTOSENSITIVITY_WARNING_SHOWN.get() || scripted()) return;
        event.setNewScreen(create(title));
    }

    /** The notice; {@code next} opens after "Continue" (or Escape), the settings screen after "Open settings". */
    public static Screen create(Screen next) {
        return new ConfirmScreen(openSettings -> {
            IEClientConfig.PHOTOSENSITIVITY_WARNING_SHOWN.set(true);
            IEClientConfig.SPEC.save();
            Minecraft.getInstance().setScreen(openSettings ? IEClient.configScreen(container, next) : next);
        },
                Component.translatable("intelligent_evolution.photosensitivity.title"),
                Component.translatable("intelligent_evolution.photosensitivity.message"),
                Component.translatable("intelligent_evolution.photosensitivity.settings"),
                Component.translatable("intelligent_evolution.photosensitivity.continue")) {
            @Override
            public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
                if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                    callback.accept(false); // Escape = Continue, never a surprise settings screen
                    return true;
                }
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        };
    }
}
