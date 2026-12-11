package com.intelligentevolution.client.dev;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.combat.ClientCombat;
import com.intelligentevolution.client.crystal.CrystalClient;
import com.intelligentevolution.client.network.ClientPayloadHandler;
import com.intelligentevolution.client.vfx.VfxLibrary;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Dev-only two-client test (P11). Two clients started with {@code -Dintelligent_evolution.mpcapture=A|B} join the
 * dedicated server in {@code run-mp/} (see {@code tools/mp-test.sh}). Each becomes a sword; when both see each other,
 * A sets the day time to {@link #BASE}, and from then on both follow the same script by server day time, so the two
 * clients stay in step without talking to each other. Each checks what it sees of the other player and writes
 * {@code autocapture/results.txt} in its own game directory, takes screenshots and quits (B first, then A); the
 * script stops the server afterwards.
 */
public final class MultiplayerCapture {
    private static final String ROLE = System.getProperty("intelligent_evolution.mpcapture", "");
    private static final boolean A = ROLE.equals("A"), B = ROLE.equals("B");
    static final long BASE = 100_000;
    private static final List<String> results = new ArrayList<>();

    private static int localTicks;
    private static int bothSeen;
    private static long lastStep = -1;
    private static boolean sawOtherAttack, sawOtherAttackWhileFar;
    private static int markVfx, markHits, markAttackStates, markAbsorbed, markSlash, markXp;
    private static float markHealth;
    private static boolean holdUse;
    private static boolean done;

    public static void registerGameEvents(IEventBus bus) {
        if (!A && !B) return;
        IntelligentEvolution.LOGGER.warn("MultiplayerCapture enabled as {}: this client follows a test script and quits", ROLE);
        bus.addListener(MultiplayerCapture::onTick);
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null || mc.level == null || done) return;
        localTicks++;
        if (holdUse) mc.options.keyUse.setDown(true);
        Player other = other(mc);

        if (localTicks == 40) command(mc, "ie reincarnate");
        if (localTicks == 50) command(mc, A ? "tp @s 0.5 -58 0.5 0 0" : "tp @s 0.5 -58 3.0 180 0");
        if (localTicks == 60 && A) command(mc, "ie skill grant intelligent_evolution:air_slash");

        long day = mc.level.getDayTime();
        boolean scripted = day >= BASE && day < BASE + 2000;
        if (!scripted) {
            if (A && other != null && SwordFormService.isSword(other) && SwordFormService.isSword(me) && localTicks > 80) {
                if (++bothSeen == 40) command(mc, "time set " + BASE);
            }
            if (localTicks > 20 * 180) { // 3 minutes without the other player
                results.add("FAIL the other client never appeared");
                finish(mc, false);
            }
            return;
        }
        if (other != null && ClientCombat.view(other, 1f) != null) {
            sawOtherAttack = true;
            if (me.distanceTo(other) > 100) sawOtherAttackWhileFar = true;
        }
        long t = day - BASE;
        if (t == lastStep) return;
        // Day time can skip a tick on a busy client: run every step we passed, once.
        for (long s = lastStep + 1; s <= t; s++) step(mc, me, other, s);
        lastStep = t;
    }

    private static void step(Minecraft mc, LocalPlayer me, @Nullable Player other, long t) {
        String who = A ? "A" : "B";
        switch ((int) t) {
            case 20 -> {
                check("sees the other player (" + (other == null ? "none" : other.getGameProfile().getName()) + ")", other != null);
                check("the other player is drawn as a sword", other != null && SwordFormService.isSword(other));
                check("the other player's hitbox is the sword's (" + (other == null ? "-" : other.getBbHeight()) + ")",
                        other != null && Math.abs(other.getBbHeight() - 0.9f) < 0.01f);
                check("I am a sword with the sword hitbox", SwordFormService.isSword(me) && Math.abs(me.getBbHeight() - 0.9f) < 0.01f);
                shot(mc, "mp_" + who + "_1_two_swords");
            }
            case 40 -> {
                markHealth = me.getHealth();
                markHits = ClientPayloadHandler.hitEvents;
                markAttackStates = ClientPayloadHandler.attackStates;
                sawOtherAttack = false;
            }
            case 50 -> { if (A) click(mc.options.keyAttack); }
            case 70 -> {
                if (B) {
                    check("saw A's attack (attack state from the server)", sawOtherAttack);
                    check("got a hit event for A's hit on me", ClientPayloadHandler.hitEvents > markHits);
                    check("A's hit hurt me (" + markHealth + " -> " + me.getHealth() + ")", me.getHealth() < markHealth);
                } else {
                    check("my hit was confirmed by the server", ClientPayloadHandler.hitEvents > markHits);
                }
            }
            case 75 -> markSlash = VfxLibrary.plays(VfxIds.AIR_SLASH);
            case 80 -> { if (A) click(mc.options.keyHotbarSlots[0]); }
            case 84 -> shot(mc, "mp_" + who + "_2_air_slash");
            case 100 -> check("saw A's Air Slash effect", VfxLibrary.plays(VfxIds.AIR_SLASH) > markSlash);
            case 110 -> { if (B) command(mc, "ie crystal spawn minecraft:blaze"); }
            case 130 -> {
                if (A) check("B's crystal is not mine to absorb (claimed by the killer)", !CrystalClient.capturesUse());
                else check("my crystal offers absorption", CrystalClient.capturesUse());
                markAbsorbed = VfxLibrary.plays(VfxIds.CRYSTAL_ABSORBED);
                markXp = SwordFormService.data(me).evolutionXp() + 1000 * SwordFormService.data(me).level();
            }
            case 135 -> { if (B) holdUse = true; }
            case 150 -> shot(mc, "mp_" + who + "_3_absorbing");
            case 185 -> {
                if (B) {
                    holdUse = false;
                    mc.options.keyUse.setDown(false);
                    // The real Blaze source teaches Flame Blade 35% of the time; it always gives 25 evolution XP.
                    var d = SwordFormService.data(me);
                    check("absorbing paid out on my synced data (xp " + d.evolutionXp() + ", lv " + d.level()
                            + (d.knows(IESkills.FLAME_BLADE) ? ", learned Flame Blade" : "") + ")",
                            d.evolutionXp() + 1000 * d.level() > markXp);
                }
                check("saw the absorption flash at B's core", VfxLibrary.plays(VfxIds.CRYSTAL_ABSORBED) > markAbsorbed);
            }
            case 200 -> { if (B) command(mc, "tp @s 300.5 -58 0.5 180 0"); }
            case 240 -> {
                markVfx = ClientPayloadHandler.vfxEvents;
                markAttackStates = ClientPayloadHandler.attackStates;
                sawOtherAttackWhileFar = false;
            }
            case 250 -> { if (A) click(mc.options.keyAttack); }
            case 275 -> { if (A) click(mc.options.keyHotbarSlots[0]); }
            case 300 -> {
                if (B) {
                    check("300 blocks away: no effect events from A (" + (ClientPayloadHandler.vfxEvents - markVfx) + ")",
                            ClientPayloadHandler.vfxEvents == markVfx);
                    check("300 blocks away: no attack states from A", ClientPayloadHandler.attackStates == markAttackStates && !sawOtherAttackWhileFar);
                    check("300 blocks away: A is not loaded here", other == null || me.distanceTo(other) > 100);
                } else {
                    check("my own attack and slash still played while B was away", ClientPayloadHandler.attackStates > markAttackStates
                            && ClientPayloadHandler.vfxEvents > markVfx);
                }
            }
            case 310 -> { if (B) command(mc, "tp @s 0.5 -58 3.0 180 0"); }
            case 320 -> { if (A) command(mc, "ie evolution evolve force"); }
            case 340 -> {
                if (B) check("A evolved: drawn with the stage II model (stage " + (other == null ? "-" : SwordFormService.form(other).stage()) + ")",
                        other != null && SwordFormService.form(other).stage() == 2);
                else check("I evolved to stage II", SwordFormService.data(me).stage() == 2 && SwordFormService.form(me).stage() == 2);
                shot(mc, "mp_" + who + "_4_evolved");
            }
            case 350 -> { if (A) click(mc.options.keyAttack); }
            case 352 -> { if (A) command(mc, "ie revert"); }
            case 380 -> {
                if (B) {
                    check("A reverted mid-attack: drawn as a human again", other != null && !SwordFormService.isSword(other));
                    check("A's hitbox is a player's again (" + (other == null ? "-" : other.getBbHeight()) + ")",
                            other != null && Math.abs(other.getBbHeight() - 1.8f) < 0.01f);
                    check("A's attack stopped", other != null && ClientCombat.view(other, 1f) == null);
                } else {
                    check("I am human again", !SwordFormService.isSword(me) && Math.abs(me.getBbHeight() - 1.8f) < 0.01f);
                }
                shot(mc, "mp_" + who + "_4_after_revert");
            }
            case 400 -> { if (B) finish(mc, false); }
            case 440 -> {
                if (A) {
                    check("B's disconnect reached me (B gone from the world)", other == null);
                    finish(mc, true);
                }
            }
            default -> {}
        }
    }

    private static @Nullable Player other(Minecraft mc) {
        String name = A ? "DevB" : "DevA";
        for (Player p : mc.level.players()) if (p.getGameProfile().getName().equals(name)) return p;
        return null;
    }

    private static void command(Minecraft mc, String cmd) {
        mc.player.connection.sendCommand(cmd);
    }

    private static void click(KeyMapping key) {
        KeyMapping.click(key.getKey());
    }

    private static void check(String what, boolean ok) {
        results.add((ok ? "PASS " : "FAIL ") + what);
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(),
                msg -> IntelligentEvolution.LOGGER.info("MultiplayerCapture: {}", msg.getString()));
        results.add("SHOT screenshots/" + name + ".png");
    }

    private static void finish(Minecraft mc, boolean last) {
        done = true;
        // Server-measured ping as shown in the tab list (updated by the server every few seconds).
        var info = mc.getConnection() == null || mc.player == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        results.add("INFO ping " + (info == null ? "?" : info.getLatency()) + " ms");
        Path out = mc.gameDirectory.toPath().resolve("autocapture/results.txt");
        try {
            Files.createDirectories(out.getParent());
            Files.write(out, results);
        } catch (IOException e) {
            IntelligentEvolution.LOGGER.error("MultiplayerCapture could not write results", e);
        }
        mc.stop();
    }

    private MultiplayerCapture() {}
}
