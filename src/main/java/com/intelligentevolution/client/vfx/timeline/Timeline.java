package com.intelligentevolution.client.vfx.timeline;

import java.util.ArrayList;
import java.util.List;

/** An effect's clock: duration in ticks plus cue markers (sound, animation sync) fired once as time passes them. */
public final class Timeline {
    private record Cue(float tick, Runnable action) {}

    private final float duration;
    private final List<Cue> cues = new ArrayList<>();
    private float time;
    private int nextCue;

    public Timeline(float durationTicks) {
        this.duration = durationTicks;
    }

    public Timeline cue(float tick, Runnable action) {
        cues.add(new Cue(tick, action));
        cues.sort((a, b) -> Float.compare(a.tick, b.tick));
        return this;
    }

    /** Advances by {@code ticks} (1 per game tick; 0 while hit-stopped). */
    public void advance(float ticks) {
        time += ticks;
        while (nextCue < cues.size() && cues.get(nextCue).tick <= time) cues.get(nextCue++).action.run();
    }

    public float time() {
        return time;
    }

    public float duration() {
        return duration;
    }

    /** Normalised progress 0..1 at a sub-tick offset (for rendering between ticks). */
    public float progress(float partialTick) {
        return duration <= 0 ? 1f : Math.min(1f, (time + partialTick) / duration);
    }

    public boolean finished() {
        return time >= duration;
    }
}
