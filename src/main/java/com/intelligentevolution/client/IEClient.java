package com.intelligentevolution.client;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.dev.AutoCapture;
import com.intelligentevolution.client.flight.FlightController;
import com.intelligentevolution.client.combat.ClientCombat;
import com.intelligentevolution.client.combat.CombatDebugRenderer;
import com.intelligentevolution.client.combat.LockOn;
import com.intelligentevolution.client.hud.SwordHud;
import com.intelligentevolution.client.render.TrainingDummyRenderer;
import com.intelligentevolution.client.dev.DevSmokeTests;
import com.intelligentevolution.client.dev.TestCubeRenderer;
import com.intelligentevolution.config.IEClientConfig;
import net.neoforged.fml.config.ModConfig;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import com.intelligentevolution.registry.IEEntities;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Client-only entrypoint. Never loaded on a dedicated server. */
@Mod(value = IntelligentEvolution.MODID, dist = Dist.CLIENT)
public final class IEClient {
    /**
     * P0 smoke-test keys (F6–F9) exist only in a development environment ({@code runClient}), never in a built jar.
     * The scripted capture is gated separately by its JVM property.
     */
    static final boolean DEV = !net.neoforged.fml.loading.FMLEnvironment.production;

    /** The mod's settings screen (client + server configs), without the internal bookkeeping section. */
    public static Screen configScreen(ModContainer container, Screen parent) {
        return new ConfigurationScreen(container, parent,
                (context, key, element) -> "internal".equals(key) ? null : element);
    }

    public IEClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, IEClientConfig.SPEC);
        // Mods screen > Intelligent Evolution > Config
        container.registerExtensionPoint(IConfigScreenFactory.class, IEClient::configScreen);
        PhotosensitivityNotice.register(NeoForge.EVENT_BUS, container);

        modBus.addListener(IEClient::onRegisterRenderers);
        modBus.addListener(IEClient::onRegisterKeys);
        modBus.addListener(IEClient::onClientSetup);
        if (DEV) DevSmokeTests.registerGameEvents(NeoForge.EVENT_BUS);
        SwordFormClient.registerModEvents(modBus);
        SwordFormClient.registerGameEvents(NeoForge.EVENT_BUS);
        FlightController.registerGameEvents(NeoForge.EVENT_BUS);
        SwordHud.registerModEvents(modBus);
        ClientCombat.registerGameEvents(NeoForge.EVENT_BUS);
        LockOn.registerModEvents(modBus);
        LockOn.registerGameEvents(NeoForge.EVENT_BUS);
        CombatDebugRenderer.registerGameEvents(NeoForge.EVENT_BUS);
        com.intelligentevolution.client.vfx.VfxManager.registerGameEvents(NeoForge.EVENT_BUS);
        com.intelligentevolution.client.vfx.VfxDebug.registerModEvents(modBus);
        SwordHud.registerGameEvents(NeoForge.EVENT_BUS);
        com.intelligentevolution.client.screen.SwordScreen.registerModEvents(modBus);
        com.intelligentevolution.client.screen.SwordScreen.registerGameEvents(NeoForge.EVENT_BUS);
        com.intelligentevolution.client.fx.HitFeedback.registerGameEvents(NeoForge.EVENT_BUS);
        com.intelligentevolution.client.ability.AbilityClient.registerGameEvents(NeoForge.EVENT_BUS);
        com.intelligentevolution.client.crystal.CrystalClient.registerGameEvents(NeoForge.EVENT_BUS);
        AutoCapture.registerGameEvents(NeoForge.EVENT_BUS);
        com.intelligentevolution.client.dev.MultiplayerCapture.registerGameEvents(NeoForge.EVENT_BUS);
        ResonanceClient.register(modBus, NeoForge.EVENT_BUS);
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(IEEntities.TEST_CUBE.get(), TestCubeRenderer::new);
        event.registerEntityRenderer(IEEntities.MAGIC_CRYSTAL.get(), com.intelligentevolution.client.render.MagicCrystalRenderer::new);
        event.registerEntityRenderer(IEEntities.TRAINING_DUMMY.get(), TrainingDummyRenderer::new);
    }

    private static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        if (DEV) DevSmokeTests.registerKeys(event);
        ClientCombat.registerKeys(event);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        if (DEV) event.enqueueWork(DevSmokeTests::registerPlayerAnimationLayer);
        event.enqueueWork(ResonanceClient::setup);
    }
}
