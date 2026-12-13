package com.intelligentevolution.client.crystal;

import com.intelligentevolution.client.render.BladeFrames;
import com.intelligentevolution.client.vfx.CrystalVfx;
import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxManager;
import com.intelligentevolution.client.vfx.VfxQuality;
import com.intelligentevolution.crystal.MagicCrystalEntity;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Comparator;

/** Client presentation of synced crystal entities. Attack input stays with the blade controller. */
public final class CrystalClient {
    private static final double HINT_RANGE = 3.2;
    private static final Map<Integer, VfxEffect> EFFECTS = new HashMap<>();
    private static boolean strikeHint;
    private static ClientLevel trackedLevel;
    public static int effectsStarted;

    public static void registerGameEvents(IEventBus bus) {
        bus.addListener(CrystalClient::onTick);
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        strikeHint = false;
        if (trackedLevel != mc.level) {
            EFFECTS.clear();
            trackedLevel = mc.level;
        }
        if (mc.level == null) {
            return;
        }
        Player sword = mc.player == null ? null : SwordFormService.isSword(mc.player) ? mc.player
                : com.intelligentevolution.client.render.HeldSwordLayer.heldSword(mc.player);
        if (sword != null) {
            Vec3 centre = sword.isPassenger() ? BladeFrames.get(sword, 1f).centre()
                    : sword.position().add(0, SwordFormRules.HEIGHT * 0.5, 0);
            strikeHint = !mc.level.getEntitiesOfClass(MagicCrystalEntity.class, sword.getBoundingBox().inflate(HINT_RANGE + 1),
                    c -> c.absorbStart() == 0 && c.mayAbsorb(sword.getUUID())
                            && c.centre().distanceToSqr(centre) < HINT_RANGE * HINT_RANGE).isEmpty();
        }
        if (mc.level.getGameTime() % 3 != 0) return;
        EFFECTS.entrySet().removeIf(entry -> entry.getValue().disposed()
                || !(mc.level.getEntity(entry.getKey()) instanceof MagicCrystalEntity));
        if (mc.getCameraEntity() == null) return;
        Vec3 camera = mc.getCameraEntity().position();
        VfxQuality quality = VfxQuality.current();
        int budget = quality.maxInstances() / 2;
        double radius = shellRadius();
        var candidates = mc.level.getEntitiesOfClass(MagicCrystalEntity.class, AABB.ofSize(camera, radius * 2, radius * 2, radius * 2),
                crystal -> !EFFECTS.containsKey(crystal.getId()));
        candidates.sort(Comparator.comparing((MagicCrystalEntity c) -> c.absorbStart() == 0)
                .thenComparingDouble(c -> c.distanceToSqr(camera)));
        for (MagicCrystalEntity crystal : candidates) {
            if (EFFECTS.size() >= budget && crystal.absorbStart() == 0) break;
            if (EFFECTS.size() >= budget + 6) break;
            VfxEffect created = CrystalVfx.crystal(view(crystal), crystal.getUUID().hashCode());
            VfxManager.play(created);
            EFFECTS.put(crystal.getId(), created);
            effectsStarted++;
        }
    }

    private static double shellRadius() {
        return VfxQuality.current().meshSegments() * 0.65;
    }

    private static CrystalVfx.View view(MagicCrystalEntity crystal) {
        return new CrystalVfx.View() {
            public Vec3 centre(float partial) {
                return crystal.getPosition(partial).add(0, MagicCrystalEntity.CENTRE_HEIGHT, 0);
            }

            public int color() { return crystal.color(); }
            public int rarity() { return crystal.rarity().ordinal(); }
            public float absorb(float partial) { return crystal.absorbProgress(partial); }
            public boolean drawIdleCore() { return false; }

            public @Nullable Vec3 core(float partial) {
                Entity e = crystal.absorber() >= 0 ? crystal.level().getEntity(crystal.absorber()) : null;
                return e instanceof Player p ? CrystalVfx.swordCore(p, partial) : null;
            }

            public boolean present() {
                var camera = Minecraft.getInstance().getCameraEntity();
                double retainRadius = shellRadius() + 4;
                return !crystal.isRemoved() && crystal.level() == Minecraft.getInstance().level
                        && crystal.level().getEntity(crystal.getId()) == crystal
                        && camera != null && crystal.distanceToSqr(camera) < retainRadius * retainRadius;
            }
        };
    }

    public static void renderHud(GuiGraphics g, int y) {
        if (!strikeHint) return;
        Minecraft mc = Minecraft.getInstance();
        Component text = Component.translatable("hud.intelligent_evolution.crystal_strike");
        g.drawString(mc.font, text, (g.guiWidth() - mc.font.width(text)) / 2, y - 6, 0xFFE8E0FF, true);
    }

    public static boolean strikeHint() { return strikeHint; }
    public static int effects() { return EFFECTS.size(); }

    private CrystalClient() {}
}
