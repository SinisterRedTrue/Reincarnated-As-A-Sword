package com.intelligentevolution.client.vfx;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.config.IEClientConfig;
import com.intelligentevolution.network.VfxDebugPayload;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import java.util.Locale;

/** {@code /ie vfx stress|clear|quality|stats}: a stress test that keeps N effects alive, and a stats overlay. */
public final class VfxDebug {
    public static final String STRESS_TAG = "stress";
    public static int stressCount;
    public static boolean stats;
    private static int nextStressId;

    public static void registerModEvents(IEventBus modBus) {
        modBus.addListener((RegisterGuiLayersEvent e) -> e.registerAboveAll(IntelligentEvolution.id("vfx_stats"), VfxDebug::renderStats));
    }

    public static void handle(VfxDebugPayload payload) {
        switch (payload.action()) {
            case VfxDebugPayload.STRESS -> stressCount = payload.value();
            case VfxDebugPayload.CLEAR -> {
                stressCount = 0;
                VfxManager.clear();
            }
            case VfxDebugPayload.QUALITY -> VfxQuality.override = payload.value() < 0 ? null
                    : IEClientConfig.ParticleQuality.values()[Mth.clamp(payload.value(), 0, 2)];
            case VfxDebugPayload.STATS -> stats = payload.value() != 0;
            default -> {}
        }
    }

    /** Called every client tick by the manager: tops the stress test up to its count. */
    static void tick() {
        if (stressCount <= 0) return;
        Player player = Minecraft.getInstance().player;
        if (player == null) return;
        int alive = VfxManager.count(fx -> STRESS_TAG.equals(fx.tag));
        for (int i = alive; i < stressCount; i++) {
            int n = nextStressId++;
            ResourceLocation id = VfxIds.ALL.get(Math.floorMod(n, VfxIds.ALL.size()));
            double angle = n * 2.399963; // golden angle spreads them around the player
            double dist = 5 + (n % 5) * 2.2;
            Vec3 pos = player.position().add(Math.cos(angle) * dist, 0.6, Math.sin(angle) * dist);
            Vec3 dir = new Vec3(-Math.sin(angle), 0, Math.cos(angle));
            VfxEffect fx = VfxLibrary.play(id, new VfxLibrary.Params(pos, dir, 0.8f, -1, -1, n * 92821));
            if (fx != null) fx.tag = STRESS_TAG;
        }
    }

    private static void renderStats(GuiGraphics g, DeltaTracker delta) {
        if (!stats) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) return;
        VfxQuality q = VfxQuality.current();
        String quality = q == VfxQuality.LOW ? "low" : q == VfxQuality.MEDIUM ? "medium" : "high";
        String[] lines = {
                String.format(Locale.ROOT, "VFX  %d live (%d drawn, %d culled)  %d quads", VfxManager.count(),
                        VfxManager.lastDrawn, VfxManager.lastCulled, VfxManager.lastQuads),
                String.format(Locale.ROOT, "quality %s%s  distortion %s  trails %d  stress %d  %d fps", quality,
                        VfxQuality.override != null ? " (forced)" : "", VfxManager.lastDistortion ? "on" : "off",
                        SwordTrails.active(), stressCount, mc.getFps())
        };
        int y = 4;
        for (String line : lines) {
            g.fill(2, y - 1, 6 + mc.font.width(line), y + 9, 0x90000000);
            g.drawString(mc.font, line, 4, y, 0xFFE0F0FF, false);
            y += 11;
        }
    }

    private VfxDebug() {}
}
