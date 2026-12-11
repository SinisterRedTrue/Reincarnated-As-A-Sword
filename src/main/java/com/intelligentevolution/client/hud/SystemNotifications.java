package com.intelligentevolution.client.hud;

import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Small top-right notices ("Skill acquired", "Mana low"...). They fade in and out, queue when several arrive,
 * and a message identical to one already showing just refreshes it instead of stacking. Never uses chat.
 */
public final class SystemNotifications {
    private static final long FADE_IN_MS = 250, HOLD_MS = 3200, FADE_OUT_MS = 550;
    private static final long LIFETIME_MS = FADE_IN_MS + HOLD_MS + FADE_OUT_MS;
    private static final int MAX_VISIBLE = 4;
    private static final int ACCENT = 0x7FE3FF;

    private static final class Entry {
        final Component text;
        long startMs;
        Entry(Component text, long startMs) { this.text = text; this.startMs = startMs; }
    }

    private static final List<Entry> visible = new ArrayList<>();
    private static final Deque<Component> queued = new ArrayDeque<>();

    public static void push(Component text) {
        String key = text.getString();
        long now = Util.getMillis();
        for (Entry e : visible) {
            if (e.text.getString().equals(key)) {
                e.startMs = now - FADE_IN_MS; // refresh: fully visible, hold time restarts
                return;
            }
        }
        for (Component q : queued) if (q.getString().equals(key)) return;
        queued.add(text);
    }

    public static void clear() {
        visible.clear();
        queued.clear();
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        long now = Util.getMillis();
        visible.removeIf(e -> now - e.startMs > LIFETIME_MS);
        while (visible.size() < MAX_VISIBLE && !queued.isEmpty()) visible.add(new Entry(queued.poll(), now));
        if (visible.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        // Vanilla toasts (advancements, tutorial hints) also live top-right in 32px slots: start below the lowest one.
        int toastBottom = mc.getToasts().occupiedSlots.length() * 32;
        boolean effects = mc.player != null && !mc.player.getActiveEffects().isEmpty();
        int y = Math.max(toastBottom + 4, effects ? 54 : 6);
        for (Entry e : visible) {
            long age = now - e.startMs;
            float alpha = age < FADE_IN_MS ? age / (float) FADE_IN_MS
                    : age > FADE_IN_MS + HOLD_MS ? 1f - (age - FADE_IN_MS - HOLD_MS) / (float) FADE_OUT_MS : 1f;
            alpha = Mth.clamp(alpha, 0f, 1f);
            if (alpha <= 0.02f) continue;
            float slide = (1f - Math.min(1f, age / (float) FADE_IN_MS)) * 12f;

            int w = font.width(e.text) + 14;
            int x = g.guiWidth() - w - 6 + (int) slide;
            int a = (int) (alpha * 255);
            g.fill(x, y, x + w, y + 15, (int) (alpha * 0xC0) << 24 | 0x0E1018);
            g.fill(x, y, x + 2, y + 15, a << 24 | ACCENT);
            g.drawString(font, e.text, x + 8, y + 4, Math.max(a, 5) << 24 | 0xFFFFFF, true);
            y += 18;
        }
    }

    private SystemNotifications() {}
}
