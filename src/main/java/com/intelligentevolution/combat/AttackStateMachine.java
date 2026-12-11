package com.intelligentevolution.combat;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * One sword's attack state: the running attack, a 4-tick input buffer and the light combo chain.
 * Runs on the server (authoritative) and on the local client (prediction, so attacks start without waiting a
 * round trip). Both sides feed it the same inputs and tick it once per player tick, so they agree.
 */
public final class AttackStateMachine {
    public static final int BUFFER_TICKS = 4;

    public interface Rules {
        @Nullable AttackDefinition get(ResourceLocation id);

        /** Extra start condition (e.g. telekinesis for the lunge). */
        boolean canStart(ResourceLocation id, AttackDefinition def);
    }

    /** An attack that started this tick. */
    public record Started(ResourceLocation id, AttackDefinition def, float yaw, float pitch) {}

    private @Nullable ResourceLocation currentId;
    private @Nullable AttackDefinition current;
    private int tick;
    private float yaw, pitch;

    private @Nullable AttackKind bufferedKind;
    private float bufferedYaw, bufferedPitch;
    private int bufferLife;

    /** Last light attack in the chain and ticks since it ended (or -1 while it runs). */
    private @Nullable ResourceLocation lastLightId;
    private int ticksSinceEnd = Integer.MAX_VALUE;

    public void queue(AttackKind kind, float yaw, float pitch) {
        bufferedKind = kind;
        bufferedYaw = yaw;
        bufferedPitch = pitch;
        bufferLife = BUFFER_TICKS;
    }

    /** Advances one tick. Returns the attack that started this tick, if any. */
    @Nullable
    public Started tick(Rules rules) {
        if (current != null) {
            tick++;
            if (tick >= current.totalTicks()) {
                current = null;
                currentId = null;
                ticksSinceEnd = 0;
            }
        } else if (ticksSinceEnd != Integer.MAX_VALUE) {
            ticksSinceEnd++;
        }

        Started started = null;
        if (bufferedKind != null && (current == null || tick >= current.cancelAfter())) {
            ResourceLocation id = choose(bufferedKind, rules);
            AttackDefinition def = id == null ? null : rules.get(id);
            if (def != null && rules.canStart(id, def)) {
                start(id, def, bufferedYaw, bufferedPitch, bufferedKind == AttackKind.LIGHT);
                started = new Started(id, def, yaw, pitch);
            }
            bufferedKind = null;
        }
        if (bufferedKind != null && --bufferLife <= 0) bufferedKind = null;
        return started;
    }

    private @Nullable ResourceLocation choose(AttackKind kind, Rules rules) {
        if (kind != AttackKind.LIGHT) return IEAttacks.first(kind);
        // Continue the chain if the previous light attack is still running (cancelled in its recovery) or ended
        // within its combo window.
        if (lastLightId != null) {
            AttackDefinition last = rules.get(lastLightId);
            boolean running = current != null && lastLightId.equals(currentId);
            boolean inWindow = current == null && last != null && ticksSinceEnd <= last.comboWindow();
            if (last != null && (running || inWindow) && last.next().isPresent()) return last.next().get();
        }
        return IEAttacks.first(AttackKind.LIGHT);
    }

    private void start(ResourceLocation id, AttackDefinition def, float yaw, float pitch, boolean light) {
        currentId = id;
        current = def;
        tick = 0;
        this.yaw = yaw;
        this.pitch = pitch;
        lastLightId = light ? id : null;
        ticksSinceEnd = Integer.MAX_VALUE;
    }

    /** Starts an attack now, dropping any buffered input (abilities: the server decides, the client adopts it). */
    public void startNow(ResourceLocation id, AttackDefinition def, float yaw, float pitch) {
        start(id, def, yaw, pitch, false);
        bufferedKind = null;
    }

    /** Starts a specific attack immediately (client adopting the server's state). */
    public void force(ResourceLocation id, AttackDefinition def, float yaw, float pitch, int atTick) {
        start(id, def, yaw, pitch, def.next().isPresent() || id.equals(IEAttacks.SLASH_OVERHEAD));
        tick = Math.max(0, Math.min(atTick, def.totalTicks() - 1));
    }

    public void cancel() {
        current = null;
        currentId = null;
        bufferedKind = null;
        lastLightId = null;
        ticksSinceEnd = Integer.MAX_VALUE;
    }

    public boolean active() {
        return current != null;
    }

    public @Nullable ResourceLocation currentId() {
        return currentId;
    }

    public @Nullable AttackDefinition current() {
        return current;
    }

    public int tickInAttack() {
        return tick;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    /** Dash speed this tick, or 0. */
    public float dashSpeed() {
        if (current == null || current.dash().isEmpty()) return 0f;
        AttackDefinition.Dash dash = current.dash().get();
        return dash.activeAt(tick) ? dash.speedPerTick() : 0f;
    }
}
