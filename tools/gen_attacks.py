"""Writes the prototype attack definitions (data/intelligent_evolution/intelligent_evolution/attack/*.json).

Poses are in the attack frame (see combat/Keyframe.java): angle/radius/height place the sword's centre around its
resting point, yaw/pitch/roll aim the blade. HOVER matches the renderer's idle lean so attacks start and end on it.
Keyframe ticks are cumulative phase boundaries, so the curve and the hit window always line up.
"""
import json, os

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "data", "intelligent_evolution",
                   "intelligent_evolution", "attack")
HOVER = dict(angle=0, radius=0, height=0, yaw=0, pitch=-70, roll=0)
PHASES = ["anticipation", "windup", "acceleration", "active", "impact", "follow_through", "recovery"]


def kf(tick, ease="linear", **pose):
    return {"tick": tick, **{k: round(v, 3) for k, v in pose.items()}, "ease": ease}


def boundaries(phases):
    t, out = 0, [0]
    for name in PHASES:
        t += phases[name]
        out.append(t)
    return out  # out[i] = end of phase i-1


def mirror(frames):
    m = []
    for f in frames:
        g = dict(f)
        for k in ("angle", "yaw", "roll"):
            if k in g:
                g[k] = -g[k]
        m.append(g)
    return m


def attack(phases, damage, poise, keyframes, cancel_after, combo_window=0, next_=None, knockback=0.4, lift=0.1,
           tk=0.0, dash=None, impact_tier=1):
    d = {"phases": phases, "damage": damage, "poise_damage": poise, "knockback": knockback, "lift": lift,
         "cancel_after": cancel_after, "combo_window": combo_window, "impact_tier": impact_tier,
         "keyframes": keyframes}
    if next_:
        d["next"] = next_
    if tk:
        d["telekinesis_cost"] = tk
    if dash:
        d["dash"] = dash
    return d


def slash_right():
    p = dict(anticipation=2, windup=3, acceleration=2, active=3, impact=1, follow_through=3, recovery=5)
    b = boundaries(p)
    frames = [
        kf(b[0], **HOVER),
        kf(b[1], "out", angle=-20, radius=0.3, height=0.1, yaw=-40, pitch=-20, roll=-60),
        kf(b[2], "in_out", angle=-75, radius=1.0, height=0.25, yaw=-100, pitch=5, roll=-90),
        kf(b[3], "in", angle=-50, radius=1.6, height=0.2, yaw=-50, pitch=0, roll=-90),
        kf(b[4], "linear", angle=55, radius=1.7, height=0.05, yaw=60, pitch=-5, roll=-90),
        kf(b[5], "out", angle=75, radius=1.5, height=0.0, yaw=85, pitch=-8, roll=-90),
        kf(b[6], "out", angle=95, radius=1.0, height=-0.1, yaw=120, pitch=-20, roll=-80),
        kf(b[7], "in_out", **HOVER),
    ]
    return p, frames


def main():
    os.makedirs(OUT, exist_ok=True)
    p, right = slash_right()
    attacks = {
        "slash_right": attack(p, 5, 6, right, cancel_after=12, combo_window=8, next_="intelligent_evolution:slash_left"),
        "slash_left": attack(p, 5, 6, mirror(right), cancel_after=12, combo_window=8, next_="intelligent_evolution:slash_overhead"),
    }

    p = dict(anticipation=3, windup=4, acceleration=2, active=3, impact=1, follow_through=3, recovery=6)
    b = boundaries(p)
    attacks["slash_overhead"] = attack(p, 7, 9, [
        kf(b[0], **HOVER),
        kf(b[1], "out", radius=0.3, height=0.4, pitch=40),
        kf(b[2], "in_out", radius=0.6, height=1.2, pitch=110),
        kf(b[3], "in", radius=1.2, height=1.3, pitch=60),
        kf(b[4], "linear", radius=1.8, height=0.0, pitch=-40),
        kf(b[5], "out", radius=1.6, height=-0.4, pitch=-60),
        kf(b[6], "out", radius=1.1, height=-0.5, pitch=-75),
        kf(b[7], "in_out", **HOVER),
    ], cancel_after=17, knockback=0.7, lift=0.15, impact_tier=2)

    p = dict(anticipation=2, windup=5, acceleration=1, active=3, impact=2, follow_through=2, recovery=6)
    b = boundaries(p)
    attacks["thrust"] = attack(p, 9, 14, [
        kf(b[0], **HOVER),
        kf(b[1], "out", radius=0.1, height=0.1, pitch=-10),
        kf(b[2], "in_out", radius=-0.45, height=0.1, pitch=0, roll=45),
        kf(b[3], "in", radius=0.6, height=0.05, pitch=0, roll=90),
        kf(b[4], "back_out", radius=2.3, height=0.0, pitch=0, roll=120),
        kf(b[5], "linear", radius=2.4, height=0.0, pitch=0, roll=130),
        kf(b[6], "out", radius=1.6, height=0.0, pitch=-10, roll=120),
        kf(b[7], "in_out", **HOVER),
    ], cancel_after=17, knockback=1.0, lift=0.12, impact_tier=2)

    p = dict(anticipation=1, windup=2, acceleration=1, active=6, impact=1, follow_through=2, recovery=5)
    b = boundaries(p)
    attacks["telekinetic_lunge"] = attack(p, 7, 10, [
        kf(b[0], **HOVER),
        kf(b[1], "out", radius=0.0, height=0.05, pitch=-5),
        kf(b[2], "in_out", radius=-0.2, height=0.0, pitch=0, roll=20),
        kf(b[3], "in", radius=0.9, height=0.0, pitch=0, roll=0),
        kf(b[4], "linear", radius=1.0, height=0.0, pitch=0, roll=0),
        kf(b[5], "out", radius=1.3, height=0.0, pitch=0, roll=30),
        kf(b[6], "out", radius=0.8, height=0.0, pitch=-20, roll=20),
        kf(b[7], "in_out", **HOVER),
    ], cancel_after=14, knockback=0.9, lift=0.15, tk=25, dash={"start": b[3], "end": b[4], "distance": 7.0}, impact_tier=2)

    for name, data in attacks.items():
        with open(os.path.join(OUT, name + ".json"), "w") as f:
            json.dump(data, f, indent=2)
        print("wrote", name, "total", sum(data["phases"].values()), "ticks")


if __name__ == "__main__":
    main()
