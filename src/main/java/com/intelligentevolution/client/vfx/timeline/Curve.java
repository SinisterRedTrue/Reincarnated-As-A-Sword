package com.intelligentevolution.client.vfx.timeline;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Keyframed value over a time axis (usually 0..1 of an effect's or particle's life). Each key's ease shapes the
 * segment that ends at it. Typed by an interpolator so one class serves float, Vec3 and colour tracks.
 */
public final class Curve<T> {
    public interface Lerp<T> { T lerp(T a, T b, float t); }

    public static final Lerp<Float> FLOAT = (a, b, t) -> a + (b - a) * t;
    public static final Lerp<Vec3> VEC3 = (a, b, t) -> a.lerp(b, t);
    /** Colours are RGBA in a Vector4f (linear 0..1 components, values above 1 allowed for emission). */
    public static final Lerp<Vector4f> COLOR = (a, b, t) -> new Vector4f(a).lerp(b, t);

    private record Key<T>(float time, T value, Ease ease) {}

    private final Lerp<T> lerp;
    private final List<Key<T>> keys = new ArrayList<>();

    private Curve(Lerp<T> lerp) {
        this.lerp = lerp;
    }

    public static <T> Curve<T> of(Lerp<T> lerp, T start) {
        return new Curve<>(lerp).key(0f, start, Ease.LINEAR);
    }

    public static Curve<Float> f(float start) {
        return of(FLOAT, start);
    }

    public static Curve<Vec3> v(Vec3 start) {
        return of(VEC3, start);
    }

    public static Curve<Vector4f> color(float r, float g, float b, float a) {
        return of(COLOR, new Vector4f(r, g, b, a));
    }

    public static Curve<Vector4f> color(int rgb, float a) {
        return color(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, a);
    }

    /** Adds a key; keys must be added in increasing time. */
    public Curve<T> key(float time, T value, Ease ease) {
        keys.add(new Key<>(time, value, ease));
        return this;
    }

    public Curve<T> key(float time, T value) {
        return key(time, value, Ease.LINEAR);
    }

    public T at(float time) {
        Key<T> first = keys.get(0);
        if (keys.size() == 1 || time <= first.time) return first.value;
        for (int i = 1; i < keys.size(); i++) {
            Key<T> b = keys.get(i);
            if (time <= b.time) {
                Key<T> a = keys.get(i - 1);
                float span = b.time - a.time;
                float u = span <= 0f ? 1f : (time - a.time) / span;
                return lerp.lerp(a.value, b.value, b.ease.apply(u));
            }
        }
        return keys.get(keys.size() - 1).value;
    }
}
