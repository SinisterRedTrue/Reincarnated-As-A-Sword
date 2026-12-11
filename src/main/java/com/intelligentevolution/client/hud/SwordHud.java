package com.intelligentevolution.client.hud;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.flight.FlightController;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.resources.ResourceRules;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Sword-form HUD, bottom centre. Replaces vanilla hearts, hunger, armour, air, XP and hotbar while a sword
 * (the inventory is locked anyway) and disappears on revert.
 * <pre>
 *  Stage I  Lv 1                        TELEKINESIS
 *  18 / 20         [ ═══════════ telekinesis ═══════════ ]        84 / 100
 *  [ integrity bar ]   [ 1 ] [ 2 ] [ 3 ]   [ mana bar ]
 * </pre>
 * Integrity is vanilla health (so every damage source and mod keeps working). Bars ease toward their value and a
 * pale "ghost" segment trails losses. Skill slots show a radial cooldown sweep with seconds left. Mana pulses when
 * low, telekinesis turns amber when too low to start a boost. Mana-cost tinting arrives with ability costs (P9).
 */
public final class SwordHud {
    public static final ResourceLocation LAYER = IntelligentEvolution.id("sword_hud");
    public static final ResourceLocation NOTIFICATIONS = IntelligentEvolution.id("notifications");

    private static final Set<ResourceLocation> HIDDEN_WHILE_SWORD = Set.of(
            VanillaGuiLayers.HOTBAR, VanillaGuiLayers.PLAYER_HEALTH, VanillaGuiLayers.ARMOR_LEVEL,
            VanillaGuiLayers.FOOD_LEVEL, VanillaGuiLayers.AIR_LEVEL, VanillaGuiLayers.EXPERIENCE_BAR,
            VanillaGuiLayers.EXPERIENCE_LEVEL, VanillaGuiLayers.SELECTED_ITEM_NAME, VanillaGuiLayers.JUMP_METER);

    private static final int INTEGRITY = 0xFFD8443C, MANA = 0xFF3E7BFA, TELEKINESIS = 0xFF7FE3FF, TK_LOW = 0xFFE0A030;
    private static final int GOLD = 0xFFC9A04A, FRAME = 0xFF2A2C36, BACK = 0xB0101218, TEXT_DIM = 0xFFB8BCC8;
    private static final int SIDE_BAR_W = 82, BAR_H = 5, SLOT = 20, SLOT_GAP = 4, TK_W = SLOT * 3 + SLOT_GAP * 2 + 16;

    private static final Bar integrityBar = new Bar(), manaBar = new Bar(), tkBar = new Bar();
    private static float lastManaFraction = 1f, lastTk = Float.NaN;
    private static final Map<ResourceLocation, Long> cooldownTotals = new HashMap<>();

    public static void registerModEvents(IEventBus modBus) {
        modBus.addListener(SwordHud::onRegisterLayers);
    }

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(SwordHud::onRenderLayerPre);
        gameBus.addListener(SwordHud::onClientTick);
    }

    private static void onRegisterLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, LAYER, SwordHud::render);
        event.registerAboveAll(NOTIFICATIONS, SystemNotifications::render);
    }

    @Nullable
    private static LocalPlayer swordPlayer() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p != null && SwordFormService.isSword(p) && !p.isSpectator() ? p : null;
    }

    private static void onRenderLayerPre(RenderGuiLayerEvent.Pre event) {
        if (HIDDEN_WHILE_SWORD.contains(event.getName()) && swordPlayer() != null) event.setCanceled(true);
    }

    /** Client-side "Mana low" / "Telekinesis exhausted" notices, raised on the crossing only. */
    private static void onClientTick(ClientTickEvent.Post event) {
        LocalPlayer p = swordPlayer();
        if (p == null) {
            lastTk = Float.NaN;
            return;
        }
        SwordData d = SwordFormService.data(p);
        float manaFraction = d.mana() / Math.max(1f, d.stats().maxMana());
        if (lastManaFraction >= 0.2f && manaFraction < 0.2f) {
            SystemNotifications.push(Component.translatable("notify.intelligent_evolution.mana_low"));
        }
        lastManaFraction = manaFraction;
        if (!Float.isNaN(lastTk) && lastTk > 0f && d.telekinesis() <= 0f) {
            SystemNotifications.push(Component.translatable("notify.intelligent_evolution.telekinesis_exhausted"));
        }
        lastTk = d.telekinesis();
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        LocalPlayer p = swordPlayer();
        Minecraft mc = Minecraft.getInstance();
        if (p == null || mc.options.hideGui) return;
        SwordData d = SwordFormService.data(p);
        Font font = mc.font;
        long now = Util.getMillis();

        int cx = g.guiWidth() / 2;
        int bottom = g.guiHeight();
        int slotsW = SLOT * 3 + SLOT_GAP * 2;
        int barY = bottom - 14;
        int leftX = cx - slotsW / 2 - 8 - SIDE_BAR_W;
        int rightX = cx + slotsW / 2 + 8;

        // integrity (vanilla health)
        float hp = p.getHealth(), maxHp = Math.max(1f, p.getMaxHealth());
        integrityBar.update(hp / maxHp, now);
        drawBar(g, leftX, barY, SIDE_BAR_W, integrityBar, INTEGRITY, 1f, true);
        g.drawString(font, fmt(hp) + " / " + fmt(maxHp), leftX, barY - 10, TEXT_DIM, true);
        Component stage = Component.translatable("hud.intelligent_evolution.stage_level",
                roman(SwordFormService.form(p).stage()), d.level());
        g.drawString(font, stage, leftX, barY - 21, GOLD, true);
        // above it: unspent growth points, or a steady cue (gentle breathing, no flashing) once the sword can evolve
        if (com.intelligentevolution.evolution.IEEvolution.canEvolve(p.registryAccess(), d)) {
            float breathe = 0.7f + 0.3f * Mth.sin(now / 500f);
            int alpha = Math.round(255 * breathe) << 24;
            Component ready = Component.translatable("hud.intelligent_evolution.evolve_ready",
                    com.intelligentevolution.client.screen.SwordScreen.KEY.getTranslatedKeyMessage());
            g.drawString(font, ready, leftX, barY - 32, alpha | (GOLD & 0xFFFFFF), true);
        } else if (d.growthPoints() > 0) {
            Component pts = Component.translatable("hud.intelligent_evolution.growth_points", d.growthPoints());
            g.drawString(font, pts, leftX, barY - 32, 0xFF7EE08A, true);
        }

        // mana
        float maxMana = Math.max(1f, d.stats().maxMana());
        float manaFraction = d.mana() / maxMana;
        manaBar.update(manaFraction, now);
        float pulse = manaFraction < 0.2f ? 0.65f + 0.35f * (0.5f + 0.5f * Mth.sin(now / 160f)) : 1f;
        drawBar(g, rightX, barY, SIDE_BAR_W, manaBar, MANA, pulse, false);
        String manaText = fmt(d.mana()) + " / " + fmt(maxMana);
        g.drawString(font, manaText, rightX + SIDE_BAR_W - font.width(manaText), barY - 10, TEXT_DIM, true);

        // telekinesis, above the slots
        float maxTk = Math.max(1f, d.stats().maxTelekinesis());
        tkBar.update(d.telekinesis() / maxTk, now);
        boolean low = !FlightController.isBoosting() && d.telekinesis() < ResourceRules.BOOST_MIN_TO_START;
        int tkY = bottom - SLOT - 12;
        float tkGlow = FlightController.isBoosting() ? 0.8f + 0.2f * Mth.sin(now / 60f) : 1f;
        drawBar(g, cx - TK_W / 2, tkY, TK_W, tkBar, low ? TK_LOW : TELEKINESIS, tkGlow, false, 3);
        com.intelligentevolution.client.crystal.CrystalClient.renderHud(g, tkY - 26);

        // skill slots
        long gameTime = p.level().getGameTime();
        float partial = delta.getGameTimeDeltaPartialTick(true);
        int slotY = bottom - SLOT - 4;
        for (int i = 0; i < 3; i++) {
            int x = cx - slotsW / 2 + i * (SLOT + SLOT_GAP);
            drawSlot(g, font, x, slotY, i, d.equipped(i), d, gameTime, partial);
        }
    }

    private static void drawSlot(GuiGraphics g, Font font, int x, int y, int index, @Nullable ResourceLocation skill,
                                 SwordData d, long gameTime, float partial) {
        g.fill(x, y, x + SLOT, y + SLOT, BACK);
        frame(g, x, y, SLOT, SLOT, skill != null ? GOLD : FRAME);
        if (skill != null) {
            long remaining = d.cooldownRemaining(skill, gameTime);
            boolean icon = SkillIcons.has(skill);
            if (icon) SkillIcons.draw(g, skill, x + (SLOT - SkillIcons.SIZE) / 2, y + (SLOT - SkillIcons.SIZE) / 2);
            if (remaining <= 0) {
                cooldownTotals.remove(skill);
                if (!icon) {
                    String abbr = abbreviation(Component.translatable("skill." + skill.getNamespace() + "." + skill.getPath()).getString());
                    g.drawString(font, abbr, x + (SLOT - font.width(abbr)) / 2, y + 6, 0xFFFFFFFF, true);
                }
            } else {
                // SwordData stores only the end time; the first remaining value seen is the sweep's full circle.
                float total = cooldownTotals.merge(skill, remaining, Math::max);
                float fraction = Mth.clamp((remaining - partial) / total, 0f, 1f);
                radialSweep(g, x + 1, y + 1, SLOT - 2, fraction, 0xC0000000);
                String secs = remaining >= 20 ? String.valueOf((remaining + 19) / 20) : String.format("%.1f", remaining / 20f);
                g.drawString(font, secs, x + (SLOT - font.width(secs)) / 2, y + 6, 0xFFFFFFFF, true);
            }
        }
        String key = String.valueOf(index + 1);
        g.pose().pushPose();
        g.pose().translate(x + SLOT - 5, y + SLOT - 6, 0);
        g.pose().scale(0.5f, 0.5f, 1f);
        g.drawString(font, key, 0, 0, TEXT_DIM, false);
        g.pose().popPose();
    }

    /** Darkens the part of a square still on cooldown, sweeping clockwise from 12 o'clock. */
    private static void radialSweep(GuiGraphics g, int x, int y, int size, float fraction, int color) {
        if (fraction >= 0.999f) {
            g.fill(x, y, x + size, y + size, color);
            return;
        }
        float limit = fraction * Mth.TWO_PI;
        float c = size / 2f;
        for (int py = 0; py < size; py++) {
            int runStart = -1;
            for (int px = 0; px <= size; px++) {
                boolean in = false;
                if (px < size) {
                    float a = (float) Math.atan2(px + 0.5f - c, -(py + 0.5f - c)); // 0 at top, clockwise
                    if (a < 0) a += Mth.TWO_PI;
                    in = a >= Mth.TWO_PI - limit; // the remaining part shrinks toward 12 o'clock
                }
                if (in && runStart < 0) runStart = px;
                if (!in && runStart >= 0) {
                    g.fill(x + runStart, y + py, x + px, y + py + 1, color);
                    runStart = -1;
                }
            }
        }
    }

    private static void drawBar(GuiGraphics g, int x, int y, int w, Bar bar, int color, float brightness, boolean fromRight) {
        drawBar(g, x, y, w, bar, color, brightness, fromRight, BAR_H);
    }

    /** A framed bar; {@code fromRight} fills from the right edge (the integrity bar mirrors the mana bar). */
    private static void drawBar(GuiGraphics g, int x, int y, int w, Bar bar, int color, float brightness, boolean fromRight, int h) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
        g.fill(x, y, x + w, y + h, BACK);
        int ghost = Math.round(w * bar.ghost);
        int fill = Math.round(w * bar.shown);
        int c = scale(color, brightness);
        if (fromRight) {
            g.fill(x + w - ghost, y, x + w, y + h, 0xC0F0E8E0);
            g.fill(x + w - fill, y, x + w, y + h, c);
            g.fill(x + w - fill, y, x + w, y + 1, scale(c, 1.35f));
        } else {
            g.fill(x, y, x + ghost, y + h, 0xC0F0E8E0);
            g.fill(x, y, x + fill, y + h, c);
            g.fill(x, y, x + fill, y + 1, scale(c, 1.35f));
        }
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static int scale(int argb, float f) {
        int r = Math.min(255, (int) (((argb >> 16) & 0xFF) * f));
        int gr = Math.min(255, (int) (((argb >> 8) & 0xFF) * f));
        int b = Math.min(255, (int) ((argb & 0xFF) * f));
        return (argb & 0xFF000000) | r << 16 | gr << 8 | b;
    }

    private static String abbreviation(String name) {
        StringBuilder sb = new StringBuilder();
        for (String word : name.split("\\s+")) if (!word.isEmpty() && sb.length() < 2) sb.append(Character.toUpperCase(word.charAt(0)));
        return sb.length() > 0 ? sb.toString() : "?";
    }

    private static String fmt(float v) {
        return String.valueOf(Math.round(v));
    }

    private static String roman(int n) {
        return switch (n) { case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V"; default -> String.valueOf(n); };
    }

    /** Eased bar value with a trailing ghost for losses. Frame-rate independent. */
    private static final class Bar {
        float shown = Float.NaN, ghost;
        long lastMs;

        void update(float target, long now) {
            target = Mth.clamp(target, 0f, 1f);
            if (Float.isNaN(shown)) {
                shown = ghost = target;
                lastMs = now;
                return;
            }
            float dt = Math.min((now - lastMs) / 1000f, 0.1f);
            lastMs = now;
            shown += (target - shown) * (1f - (float) Math.exp(-14f * dt));
            if (ghost < shown) ghost = shown;
            else ghost += (shown - ghost) * (1f - (float) Math.exp(-2.5f * dt));
        }
    }

    private SwordHud() {}
}
