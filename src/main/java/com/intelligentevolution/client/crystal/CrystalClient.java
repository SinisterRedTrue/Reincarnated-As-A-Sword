package com.intelligentevolution.client.crystal;

import com.intelligentevolution.client.vfx.CrystalVfx;
import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxManager;
import com.intelligentevolution.crystal.CrystalService;
import com.intelligentevolution.crystal.MagicCrystalEntity;
import com.intelligentevolution.network.CrystalAbsorbPayload;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Client half of magic crystals: keeps one effect per crystal in view, and in sword form turns holding the use key
 * near an absorbable crystal into an absorption (the server decides and drives it; releasing the key or flying off
 * stops it). Draws the "hold to absorb" prompt and the progress bar on the HUD.
 */
public final class CrystalClient {
    /** Slightly shorter than the server's start range, so a prompt never promises what the server refuses. */
    public static final double PROMPT_RANGE = CrystalService.START_RANGE - 0.3;

    private static final Map<Integer, VfxEffect> EFFECTS = new HashMap<>();
    private static @Nullable MagicCrystalEntity target;
    private static int absorbingId = -1;
    /** Counters for capture checks. */
    public static int effectsStarted, absorbRequests;

    public static void registerGameEvents(IEventBus bus) {
        bus.addListener(CrystalClient::onTickPre);
        bus.addListener(CrystalClient::onTickPost);
    }

    /** True while the use key belongs to absorbing (a crystal in reach, or one being absorbed). */
    public static boolean capturesUse() {
        return target != null || absorbingId >= 0;
    }

    private static Vec3 swordCentre(Player p) {
        return p.position().add(0, SwordFormRules.HEIGHT * 0.5, 0);
    }

    private static void onTickPre(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || !SwordFormService.isSword(p) || !p.isAlive() || mc.screen != null) {
            stop(mc);
            target = null;
            return;
        }
        target = findTarget(p);
        boolean hold = mc.options.keyUse.isDown();
        if (absorbingId >= 0) {
            Entity e = mc.level.getEntity(absorbingId);
            boolean alive = e instanceof MagicCrystalEntity c && !c.isRemoved();
            if (!hold || !alive) {
                if (alive) PacketDistributor.sendToServer(new CrystalAbsorbPayload(absorbingId, false));
                absorbingId = -1;
            }
        }
        if (absorbingId < 0 && hold && target != null) {
            absorbingId = target.getId();
            absorbRequests++;
            PacketDistributor.sendToServer(new CrystalAbsorbPayload(absorbingId, true));
        }
    }

    private static void stop(Minecraft mc) {
        if (absorbingId >= 0 && mc.getConnection() != null) {
            PacketDistributor.sendToServer(new CrystalAbsorbPayload(absorbingId, false));
        }
        absorbingId = -1;
    }

    private static @Nullable MagicCrystalEntity findTarget(LocalPlayer p) {
        Vec3 centre = swordCentre(p);
        MagicCrystalEntity best = null;
        double bestD = PROMPT_RANGE;
        for (MagicCrystalEntity c : p.level().getEntitiesOfClass(MagicCrystalEntity.class, p.getBoundingBox().inflate(PROMPT_RANGE + 1))) {
            if (c.isRemoved() || !c.mayAbsorb(p.getUUID()) || (c.absorber() >= 0 && c.absorber() != p.getId())) continue;
            double d = centre.distanceTo(c.centre());
            if (d <= bestD) {
                bestD = d;
                best = c;
            }
        }
        return best;
    }

    private static void onTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            EFFECTS.clear();
            target = null;
            absorbingId = -1;
            return;
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof MagicCrystalEntity crystal)) continue;
            VfxEffect fx = EFFECTS.get(crystal.getId());
            if (fx == null || !VfxManager.live().contains(fx)) {
                VfxEffect created = CrystalVfx.crystal(view(crystal), crystal.getUUID().hashCode());
                VfxManager.play(created);
                EFFECTS.put(crystal.getId(), created);
                effectsStarted++;
            }
        }
        EFFECTS.entrySet().removeIf(en -> {
            Entity e = mc.level.getEntity(en.getKey());
            return !(e instanceof MagicCrystalEntity) || e.isRemoved();
        });
    }

    private static CrystalVfx.View view(MagicCrystalEntity crystal) {
        return new CrystalVfx.View() {
            public Vec3 centre(float partial) {
                return crystal.getPosition(partial).add(0, MagicCrystalEntity.CENTRE_HEIGHT, 0);
            }

            public int color() {
                return crystal.color();
            }

            public int rarity() {
                return crystal.rarity().ordinal();
            }

            public float absorb(float partial) {
                return crystal.absorbProgress(partial);
            }

            public @Nullable Vec3 core(float partial) {
                Entity e = crystal.absorber() >= 0 ? crystal.level().getEntity(crystal.absorber()) : null;
                return e instanceof Player p ? CrystalVfx.swordCore(p, partial) : null;
            }

            public boolean present() {
                return !crystal.isRemoved() && crystal.level().getEntity(crystal.getId()) == crystal;
            }
        };
    }

    /** HUD: the prompt, or "Absorbing" with a progress bar, centred above the telekinesis bar. */
    public static void renderHud(GuiGraphics g, int y) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        int cx = g.guiWidth() / 2;
        Entity e = absorbingId >= 0 ? mc.level.getEntity(absorbingId) : null;
        if (e instanceof MagicCrystalEntity c && c.absorber() == (mc.player == null ? -2 : mc.player.getId())) {
            float progress = c.absorbProgress(mc.getTimer().getGameTimeDeltaPartialTick(false));
            Component text = Component.translatable("hud.intelligent_evolution.absorbing");
            g.drawString(mc.font, text, cx - mc.font.width(text) / 2, y - 12, 0xFFFFFFFF, true);
            int w = 80, x = cx - w / 2;
            g.fill(x - 1, y - 1, x + w + 1, y + 4, 0xC0101018);
            g.fill(x, y, x + Math.round(w * progress), y + 3, 0xFF000000 | c.color());
        } else if (target != null) {
            Component text = Component.translatable("hud.intelligent_evolution.absorb_prompt", mc.options.keyUse.getTranslatedKeyMessage());
            g.drawString(mc.font, text, cx - mc.font.width(text) / 2, y - 6, 0xFFE8E0FF, true);
        }
    }

    public static boolean absorbing() {
        return absorbingId >= 0;
    }

    public static int effects() {
        return EFFECTS.size();
    }

    private CrystalClient() {}
}
