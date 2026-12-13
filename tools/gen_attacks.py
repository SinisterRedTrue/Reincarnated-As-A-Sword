"""Writes the prototype attack definitions (data/intelligent_evolution/intelligent_evolution/attack/*.json).

Poses are in the attack frame (see combat/Keyframe.java): angle/radius/height place the sword's centre around its
resting point. Edge cuts rotate that polar motion into the cut plane and use yaw/pitch/roll as blade adjustments.
HOVER matches the renderer's idle lean. Phase boundaries and intermediate keys control acceleration and contact.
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
           tk=0.0, dash=None, impact_tier=1, cut_plane=None):
    d = {"phases": phases, "damage": damage, "poise_damage": poise, "knockback": knockback, "lift": lift,
         "cancel_after": cancel_after, "combo_window": combo_window, "impact_tier": impact_tier,
         "keyframes": keyframes}
    if next_:
        d["next"] = next_
    if tk:
        d["telekinesis_cost"] = tk
    if dash:
        d["dash"] = dash
    if cut_plane is not None:
        d["cut_plane"] = cut_plane
    return d


def slash_right():
    p = dict(anticipation=2, windup=3, acceleration=2, active=3, impact=1, follow_through=3, recovery=5)
    b = boundaries(p)
    frames = [
        kf(b[0], pitch=-70),
        kf(b[1], "out", angle=18, radius=0.35, pitch=-24, roll=-34),
        kf(b[2], "in_out", angle=96, radius=1.04, pitch=9, roll=-31),
        kf(b[3], "in", angle=63, radius=1.32),
        kf(b[4], angle=-46, radius=1.68),
        kf(b[5], "out", angle=-75, radius=1.53),
        kf(b[6], "out", angle=-108, radius=0.88, pitch=-16, roll=23),
        kf(b[7], "in_out", pitch=-70),
    ]
    return p, frames


def main():
    os.makedirs(OUT, exist_ok=True)
    p, right = slash_right()
    attacks = {
        "slash_right": attack(p, 5, 6, right, cancel_after=12, combo_window=8, cut_plane=0,
                              next_="intelligent_evolution:slash_left"),
        "slash_left": attack(p, 5, 6, mirror(right), cancel_after=12, combo_window=8, cut_plane=0,
                             next_="intelligent_evolution:slash_overhead"),
    }

    p = dict(anticipation=3, windup=4, acceleration=2, active=3, impact=1, follow_through=3, recovery=6)
    b = boundaries(p)
    attacks["slash_overhead"] = attack(p, 7, 9, [
        kf(b[0], pitch=-70),
        kf(b[1], "out", angle=31, radius=0.44, pitch=10, roll=-52),
        kf(b[2], "in_out", angle=93, radius=1.1, pitch=16, roll=-30),
        kf(b[3], "in", angle=58, radius=1.4),
        kf(b[4], angle=-45, radius=1.67),
        kf(b[5], "out", angle=-69, radius=1.58),
        kf(b[6], "out", angle=-110, radius=0.87, pitch=-14, roll=24),
        kf(b[7], "in_out", pitch=-70),
    ], cancel_after=17, knockback=0.7, lift=0.15, impact_tier=2, cut_plane=90)

    p = dict(anticipation=2, windup=3, acceleration=2, active=3, impact=1, follow_through=3, recovery=6)
    attacks["slash_rising"] = attack(p, 6, 9, [
        kf(0, pitch=-70),
        kf(2, "out", angle=-27, radius=0.36, pitch=-43, roll=30),
        kf(5, "in_out", angle=-97, radius=0.93, pitch=-7, roll=25),
        kf(7, "in", angle=-53, radius=1.37),
        kf(10, angle=41, radius=1.58),
        kf(11, "out", angle=74, radius=1.44),
        kf(14, "out", angle=103, radius=0.95, pitch=25, roll=-22),
        kf(20, "in_out", pitch=-70),
    ], cancel_after=15, knockback=0.46, lift=0.31, impact_tier=2, cut_plane=49)

    p = dict(anticipation=2, windup=3, acceleration=2, active=6, impact=1, follow_through=3, recovery=6)
    attacks["telekinetic_spin"] = attack(p, 7, 10, [
        kf(0, pitch=-70),
        kf(2, "out", angle=-34, radius=0.25, pitch=-44, roll=39),
        kf(5, "in_out", angle=-114, radius=0.91, pitch=-12, roll=22),
        kf(7, "in", angle=-67, radius=1.36),
        kf(9, angle=53, radius=1.63),
        kf(11, angle=174, radius=1.55),
        kf(13, angle=294, radius=1.43),
        kf(14, "out", angle=329, radius=1.2),
        kf(17, "out", angle=387, radius=0.74, pitch=-25, roll=-24),
        kf(23, "in_out", angle=360, pitch=-70),
    ], cancel_after=17, knockback=0.78, lift=0.13, tk=20, impact_tier=2, cut_plane=13)

    p = dict(anticipation=2, windup=5, acceleration=1, active=3, impact=2, follow_through=2, recovery=6)
    b = boundaries(p)
    attacks["thrust"] = attack(p, 9, 14, [
        kf(b[0], **HOVER),
        kf(b[1], "out", radius=-0.08, height=-0.03, pitch=-38, roll=-18),
        kf(b[2], "in_out", radius=-0.52, height=0.07, pitch=-5, roll=-10),
        kf(b[3], "in", radius=0.4, roll=-7),
        kf(9, radius=1.17, roll=-7),
        kf(b[4], "out", radius=2.21, roll=-7),
        kf(b[5], "out", radius=2.42, roll=-7),
        kf(b[6], "in_out", radius=1.56, pitch=-13, roll=-10),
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
