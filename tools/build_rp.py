#!/usr/bin/env python3
"""Writes the client entity, render controllers and animations of the Bubie resource pack.

The Java model poses itself in code (client/BubieModel.setupAnim); here the same pose logic is Molang, computed once
per frame in pre_animation, plus keyframed gestures and tool swings converted from client/BubieAnimations.java.
"""
import json
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RP = os.path.join(ROOT, "packs", "Bubie_RP")
GEN = json.load(open(os.path.join(ROOT, "tools", "generated.json")))


def write_json(obj, *rel):
    path = os.path.join(RP, *rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write("\n")


P = "q.property('bubie:%s')"

# ----------------------------------------------------------------------------- per-frame pose (pre_animation)
INITIALIZE = [f"v.{n} = 0.0;" for n in (
    "lag_x lag_z lag_vx lag_vz prev_spd prev_yaw squash prev_ground prev_vy off_f sit_f gx gy shift eye mouth eq "
    "pulse sf batt blink show_eyes show_mouth crt scr f m work h_x h_y h_z h_py t_x t_z t_py ra_x ra_z la_x la_z a_py "
    "rl_x ll_x leg_y l_py kick sw wp t dt gs sq off_s rub beat still gl land turn tgt_x tgt_z k damp bc bd seed pose "
    "amb track mouth_x mouth_y").split()]

PRE_ANIMATION = [
    # ---- synced state
    "v.seed = %s;" % (P % "seed"),
    "v.t = q.life_time * 20.0 + v.seed * 17.0;",
    "v.f = %s;" % (P % "face"),
    "v.crt = %s ? 1 : %s;" % (P % "off", P % "crt"),
    "v.scr = %s;" % (P % "screen"),
    "v.pose = %s;" % (P % "pose"),
    "v.amb = %s;" % (P % "ambient"),
    "v.work = %s;" % (P % "swing"),
    "v.batt = %s;" % (P % "batt"),
    "v.dt = math.clamp(q.delta_time * 20.0, 0.05, 3.0);",
    "v.gs = q.ground_speed;",
    "v.sw = math.min(1.0, v.gs * 0.28);",
    "v.wp = q.modified_distance_moved * 206.3;",
    "v.still = v.sw < 0.1 && v.work == 0;",
    # ---- the heavy CRT head lags behind: a damped spring on braking, starting and turning
    "v.tgt_x = math.clamp(-(v.gs - v.prev_spd) / v.dt * 4.01, -12.6, 12.6);",
    "v.turn = q.body_y_rotation - v.prev_yaw;",
    "v.turn = v.turn > 180.0 ? v.turn - 360.0 : (v.turn < -180.0 ? v.turn + 360.0 : v.turn);",
    "v.tgt_z = math.clamp(-v.turn / v.dt * 0.45, -12.6, 12.6);",
    "v.k = math.min(0.34 * v.dt, 1.0);",
    "v.damp = math.pow(0.64, v.dt);",
    "v.lag_vx = (v.lag_vx + (v.tgt_x - v.lag_x) * v.k) * v.damp;",
    "v.lag_vz = (v.lag_vz + (v.tgt_z - v.lag_z) * v.k) * v.damp;",
    "v.lag_x = math.clamp(v.lag_x + v.lag_vx * v.dt, -13.75, 13.75);",
    "v.lag_z = math.clamp(v.lag_z + v.lag_vz * v.dt, -13.75, 13.75);",
    "v.prev_spd = v.gs;",
    "v.prev_yaw = q.body_y_rotation;",
    # ---- elastic squash on landing
    "v.land = q.is_on_ground && v.prev_ground < 0.5 && v.prev_vy < -1.6;",
    "v.squash = v.land ? math.clamp(-v.prev_vy * 0.105, 0.25, 1.0) : (v.squash * math.pow(0.68, v.dt));",
    "v.squash = v.squash < 0.01 ? 0.0 : v.squash;",
    "v.prev_ground = q.is_on_ground;",
    "v.prev_vy = q.vertical_speed;",
    # ---- powered off (droop) and sitting, both eased in
    "v.off_f = v.off_f + ((%s ? 1.0 : 0.0) - v.off_f) * math.min(v.dt * 0.12, 1.0);" % (P % "off"),
    "v.off_s = v.off_f * v.off_f * (3.0 - 2.0 * v.off_f);",
    "v.sit_f = v.sit_f + ((v.pose == 1 ? 1.0 : 0.0) - v.sit_f) * math.min(v.dt * 0.22, 1.0);",
    # ---- which idle pose: 1 dozing, 2 alert, 3 shielding from rain, 4 warming hands, 5 waving, 6 dancing
    "v.m = (v.f == 4 || (v.scr == 3 && v.crt == 0)) ? 1 : (v.f == 10 ? 2 : (v.amb == 1 ? 3 : (v.amb == 2 ? 4 : (v.f == 1 ? 5 : (v.f == 6 ? 6 : 0)))));",
    "v.m = (v.work > 0 && v.m >= 2 && v.m <= 4) ? 0 : v.m;",
    "v.m = v.off_f > 0.01 ? 0 : v.m;",
    "v.rub = math.sin(v.t * 12.6) * 8.02;",
    "v.beat = v.t * 36.0;",
    # ---- sitting awake: now and then it dangles its feet
    "v.bc = math.mod(v.t + v.seed * 19.0, 150.0);",
    "v.kick = (v.sit_f > 0.9 && v.bc < 36.0 && v.m == 0 && v.work == 0) ? math.sin(v.bc * 20.05) * math.sin(v.bc * 5.0) * 13.75 : 0.0;",
    # ---- legs and arms: the walk, the seat
    "v.rl_x = math.cos(v.wp) * 68.75 * v.sw * (1.0 - v.sit_f) - 90.0 * v.sit_f + v.kick;",
    "v.ll_x = -math.cos(v.wp) * 68.75 * v.sw * (1.0 - v.sit_f) - 90.0 * v.sit_f - v.kick;",
    "v.leg_y = 8.59 * v.sit_f;",
    "v.l_py = -3.0 * v.sit_f;",
    "v.ra_x = -math.cos(v.wp) * 51.57 * v.sw * (1.0 - v.sit_f) - 20.05 * v.sit_f;",
    "v.la_x = math.cos(v.wp) * 51.57 * v.sw * (1.0 - v.sit_f) - 20.05 * v.sit_f;",
    "v.ra_z = v.work > 0 ? 0.0 : 4.58;",
    "v.la_z = v.work > 0 ? 0.0 : -4.58;",
    "v.a_py = -3.0 * v.sit_f;",
    # ---- head and torso: look, lag, the idle bob (down only: a rising head opens a gap)
    "v.h_x = q.target_x_rotation * 0.5 + v.lag_x;",
    "v.h_y = q.target_y_rotation;",
    "v.h_z = v.lag_z;",
    "v.h_py = -(math.sin(v.t * 4.584) + 1.0) * 0.15 - 3.0 * v.sit_f;",
    "v.t_x = 0.0;",
    "v.t_z = v.lag_z * 0.25;",
    "v.t_py = -3.0 * v.sit_f;",
    # ---- the idle poses
    "v.h_x = v.h_x + (v.m == 1 ? 14.9 + math.sin(v.t * 2.578) * 2.29 : (v.m == 2 ? -4.58 : (v.m == 3 ? 9.17 : 0.0)));",
    "v.h_py = v.h_py - ((v.m == 1 || v.m == 3) ? 0.45 : (v.m == 6 ? math.abs(math.sin(v.beat)) * 0.6 : 0.0));",
    "v.h_z = v.h_z + (v.m == 6 ? math.sin(v.beat * 0.5) * 6.88 : 0.0);",
    "v.t_z = v.t_z + (v.m == 6 ? math.sin(v.beat * 0.5) * 2.86 : 0.0);",
    "v.t_x = v.m == 4 ? 5.73 : 0.0;",
    "v.ra_x = v.m == 2 ? -83.08 : (v.m == 3 ? -134.65 : (v.m == 4 ? -65.9 + v.rub : ((v.m == 6 && v.still) ? -22.9 : v.ra_x)));",
    "v.la_x = v.m == 3 ? -134.65 : (v.m == 4 ? -65.9 - v.rub : (v.m == 5 ? 0.0 : ((v.m == 6 && v.still) ? -22.9 : v.la_x)));",
    "v.ra_z = v.m == 2 ? 5.73 : (v.m == 3 ? 31.5 : (v.m == 4 ? -10.3 : ((v.m == 6 && v.still) ? 28.65 + math.sin(v.beat) * 20.05 : v.ra_z)));",
    "v.la_z = v.m == 2 ? -24.06 : (v.m == 3 ? -31.5 : (v.m == 4 ? 10.3 : (v.m == 5 ? -143.2 + math.sin(v.t * 34.38) * 20.05 : ((v.m == 6 && v.still) ? -28.65 - math.sin(v.beat) * 20.05 : v.la_z))));",
    # ---- holding its tool out a little while standing
    "v.ra_x = (v.m == 0 && v.still && v.sit_f < 0.5 && %s) ? -20.05 : v.ra_x;" % (P % "tool"),
    # ---- landing squash: the upper body sinks into the legs, the arms flare
    "v.sq = v.squash * (1.0 - v.sit_f);",
    "v.h_py = v.h_py - 1.15 * v.sq;",
    "v.t_py = v.t_py - 1.15 * v.sq;",
    "v.a_py = v.a_py - 1.15 * v.sq;",
    "v.ra_z = v.ra_z + 12.6 * v.sq;",
    "v.la_z = v.la_z - 12.6 * v.sq;",
    # ---- powered off: the head droops and the arms fall, like a robot with its plug pulled
    "v.h_x = v.h_x + 12.6 * v.off_s;",
    "v.h_py = v.h_py - 1.8 * v.off_s;",
    "v.t_py = v.t_py - 0.6 * v.off_s;",
    "v.a_py = v.a_py - 0.6 * v.off_s;",
    "v.ra_x = math.lerp(v.ra_x, 14.32, v.off_s);",
    "v.la_x = math.lerp(v.la_x, 14.32, v.off_s);",
    "v.ra_z = v.ra_z * (1.0 - v.off_s);",
    "v.la_z = v.la_z * (1.0 - v.off_s);",
    # ---- the screen: blink, gaze, which picture
    "v.bc = math.mod(v.t, 110.0);",
    "v.bd = math.mod(math.floor(v.t / 110.0), 3) == 0;",
    "v.blink = v.f == 0 && (v.bc < 3.0 || (v.bd && v.bc >= 6.0 && v.bc < 9.0));",
    "v.gl = math.mod(math.floor(v.t), 4);",
    "v.track = v.crt == 0 && v.scr == 0 && (v.f == 0 || v.f == 2) && !v.blink;",
    "v.gx = v.track ? math.round(math.clamp(-q.target_y_rotation / 18.0, -2.0, 2.0)) : 0.0;",
    "v.gy = v.track ? math.round(math.clamp(q.target_x_rotation / 22.0, -1.0, 1.0)) : 0.0;",
    "v.shift = (v.crt == 0 && v.scr == 4) ? (math.mod(v.gl, 2) == 0 ? 2.0 : -2.0) : 0.0;",
    "v.mouth_x = (math.trunc(v.gx / 2.0) - v.shift / 2.0) / 3.0;",
    "v.mouth_y = v.gy > 0 ? -0.3333 : 0.0;",
    "v.eye = v.crt == 0 ? (v.scr == 1 ? 1 : (v.scr == 4 ? 13 : (v.blink ? 5 : %s))) : %s;" % (P % "fe", P % "fe"),
    "v.mouth = (v.crt == 0 && v.scr == 4) ? 5 : %s;" % (P % "fm"),
    "v.show_eyes = (v.crt == 0 && (v.scr == 0 || v.scr == 1 || v.scr == 4)) || v.crt == 6 || v.crt == 8;",
    "v.show_mouth = (v.crt == 0 && (v.scr == 0 || v.scr == 4)) || v.crt == 6 || v.crt == 8;",
    "v.eq = math.mod(math.floor(v.t / 3.0), 8);",
    "v.pulse = math.mod(math.floor(v.t / 8.0), 2) == 0;",
    "v.sf = v.t / 3.0;",
]


# ----------------------------------------------------------------------------- animations
def k(t, x, y, z):
    return (t, [x, y, z], "catmullrom")


def lin(t, x, y, z):
    return (t, [x, y, z], "linear")


def channel(keys):
    out = {}
    for t, v, mode in keys:
        key = ("%.4f" % t).rstrip("0").rstrip(".") if t else "0.0"
        if "." not in key:
            key += ".0"
        out[key] = v if mode == "linear" else {"post": v, "lerp_mode": "catmullrom"}
    return out


BODY = ["head", "torso", "right_arm", "left_arm", "right_leg", "left_leg"]


def gesture(length, rot=None, pos=None):
    bones = {}
    for name, keys in (rot or {}).items():
        bones.setdefault(name, {})["rotation"] = channel(keys)
    for name, keys in (pos or {}).items():
        bones.setdefault(name, {})["position"] = channel(keys)
    return {"animation_length": length, "bones": bones}


def hop(keys_upper, keys_leg):
    """Position keys for the whole body: the upper body crouches and squashes, the legs only leave the ground."""
    pos = {}
    for b in BODY:
        pos[b] = keys_leg if b.endswith("_leg") else keys_upper
    return pos


def gestures():
    g = {}
    # BOOT: slumped and dark, then powers on
    g["boot"] = gesture(1.7, rot={
        "head": [k(0, 14, 0, 0), k(0.5, 14, 0, 0), k(0.65, -10, 0, 0), k(0.8, 5, 0, 0), k(0.95, 0, 0, 0),
                 k(1.2, 0, 0, -6), k(1.45, 0, 0, 6), k(1.7, 0, 0, 0)],
        "right_arm": [k(0, 18, 0, -6), k(0.5, 18, 0, -6), k(0.68, -35, 0, 30), k(0.85, 6, 0, 0), k(1.0, 0, 0, 0), k(1.7, 0, 0, 0)],
        "left_arm": [k(0, 18, 0, 6), k(0.5, 18, 0, 6), k(0.68, -35, 0, -30), k(0.85, 6, 0, 0), k(1.0, 0, 0, 0), k(1.7, 0, 0, 0)],
    }, pos={
        "head": [lin(0, 0, -1.6, 0), lin(0.5, 0, -1.6, 0), lin(0.62, 0, 0, 0), lin(0.78, 0, 0, 0), lin(1.7, 0, 0, 0)],
        "torso": [lin(0, 0, -0.6, 0), lin(0.5, 0, -0.6, 0), lin(0.62, 0, 0, 0), lin(0.78, 0, 0, 0), lin(1.7, 0, 0, 0)],
    })

    # CELEBRATE: two hops, arms up
    def cel(crouch, squash):
        return [lin(0, 0, 0, 0), lin(0.1, 0, crouch, 0), lin(0.24, 0, 3.4, 0), lin(0.4, 0, 0, 0), lin(0.46, 0, squash, 0),
                lin(0.6, 0, 2.6, 0), lin(0.76, 0, 0, 0), lin(0.84, 0, squash, 0), lin(0.96, 0, 0, 0), lin(1.3, 0, 0, 0)]
    g["celebrate"] = gesture(1.3, rot={
        "right_arm": [k(0, 0, 0, 0), k(0.1, 10, 0, 20), k(0.2, -20, 0, 120), k(0.3, -20, 0, 100), k(0.45, -20, 0, 125),
                      k(0.6, -20, 0, 100), k(0.8, -20, 0, 125), k(1.0, -20, 0, 115), k(1.3, 0, 0, 0)],
        "left_arm": [k(0, 0, 0, 0), k(0.1, 10, 0, -20), k(0.2, -20, 0, -120), k(0.3, -20, 0, -100), k(0.45, -20, 0, -125),
                     k(0.6, -20, 0, -100), k(0.8, -20, 0, -125), k(1.0, -20, 0, -115), k(1.3, 0, 0, 0)],
        "head": [k(0, 0, 0, 0), k(0.15, -14, 0, 0), k(0.55, -10, 0, 8), k(0.9, -8, 0, -8), k(1.3, 0, 0, 0)],
        "right_leg": [k(0, 0, 0, 0), k(0.1, 0, 0, 0), k(0.24, -28, 0, 0), k(0.4, 0, 0, 0), k(0.6, -22, 0, 0), k(0.76, 0, 0, 0), k(1.3, 0, 0, 0)],
        "left_leg": [k(0, 0, 0, 0), k(0.1, 0, 0, 0), k(0.24, -28, 0, 0), k(0.4, 0, 0, 0), k(0.6, -22, 0, 0), k(0.76, 0, 0, 0), k(1.3, 0, 0, 0)],
    }, pos=hop(cel(-1.3, -0.9), cel(0, 0)))
    # SHRUG: shoulders up, head tilted
    g["shrug"] = gesture(1.1, rot={
        "right_arm": [k(0, 0, 0, 0), k(0.22, -20, 0, 40), k(0.75, -20, 0, 40), k(1.1, 0, 0, 0)],
        "left_arm": [k(0, 0, 0, 0), k(0.22, -20, 0, -40), k(0.75, -20, 0, -40), k(1.1, 0, 0, 0)],
        "head": [k(0, 0, 0, 0), k(0.25, 4, 0, 16), k(0.75, 4, 0, 16), k(1.1, 0, 0, 0)],
    }, pos={
        "right_arm": [k(0, 0, 0, 0), k(0.22, 0, 1.0, 0), k(0.75, 0, 1.0, 0), k(1.1, 0, 0, 0)],
        "left_arm": [k(0, 0, 0, 0), k(0.22, 0, 1.0, 0), k(0.75, 0, 1.0, 0), k(1.1, 0, 0, 0)],
        "head": [k(0, 0, 0, 0), k(0.22, 0, -0.8, 0), k(0.75, 0, -0.8, 0), k(1.1, 0, 0, 0)],
    })
    # STRETCH: arms over the head, leaning back
    g["stretch"] = gesture(1.7, rot={
        "right_arm": [k(0, 0, 0, 0), k(0.4, -25, 0, 140), k(1.15, -25, 0, 148), k(1.7, 0, 0, 0)],
        "left_arm": [k(0, 0, 0, 0), k(0.4, -25, 0, -140), k(1.15, -25, 0, -148), k(1.7, 0, 0, 0)],
        "torso": [k(0, 0, 0, 0), k(0.4, -9, 0, 0), k(1.15, -9, 0, 0), k(1.7, 0, 0, 0)],
        "head": [k(0, 0, 0, 0), k(0.4, -20, 0, 0), k(0.8, -20, 0, 5), k(1.15, -20, 0, -5), k(1.7, 0, 0, 0)],
    })
    # LOOK_AROUND: left, right, back
    g["look_around"] = gesture(2.1, rot={
        "head": [k(0, 0, 0, 0), k(0.4, 0, 48, 5), k(0.95, 0, 48, 5), k(1.4, 0, -48, -5), k(1.8, 0, -48, -5), k(2.1, 0, 0, 0)],
        "torso": [k(0, 0, 0, 0), k(0.45, 0, 10, 0), k(0.95, 0, 10, 0), k(1.45, 0, -10, 0), k(1.8, 0, -10, 0), k(2.1, 0, 0, 0)],
    })

    # WAVE_BACK: happy hop + enthusiastic wave
    def wav(crouch, squash):
        return [lin(0, 0, 0, 0), lin(0.1, 0, crouch, 0), lin(0.26, 0, 2.8, 0), lin(0.42, 0, 0, 0), lin(0.5, 0, squash, 0),
                lin(0.62, 0, 0, 0), lin(1.3, 0, 0, 0)]
    g["wave_back"] = gesture(1.3, rot={
        "left_arm": [k(0, 0, 0, 0), k(0.18, -15, 0, -140), k(0.38, -15, 0, -110), k(0.58, -15, 0, -145), k(0.78, -15, 0, -110),
                     k(0.98, -15, 0, -140), k(1.3, 0, 0, 0)],
        "right_arm": [k(0, 0, 0, 0), k(0.2, 8, 0, 28), k(0.85, 8, 0, 22), k(1.3, 0, 0, 0)],
        "head": [k(0, 0, 0, 0), k(0.22, -10, 0, -10), k(0.65, -8, 0, 10), k(1.0, -5, 0, -6), k(1.3, 0, 0, 0)],
    }, pos=hop(wav(-1.1, -0.7), wav(0, 0)))

    # SNACK: energized little power-up hop
    def snk(crouch, squash):
        return [lin(0, 0, 0, 0), lin(0.12, 0, crouch, 0), lin(0.28, 0, 3.0, 0), lin(0.46, 0, 0, 0), lin(0.54, 0, squash, 0),
                lin(0.68, 0, 0, 0), lin(1.1, 0, 0, 0)]
    g["snack"] = gesture(1.1, rot={
        "head": [k(0, 0, 0, 0), k(0.12, 12, 0, 0), k(0.32, -16, 0, 0), k(0.6, 4, 0, 8), k(0.85, 0, 0, -6), k(1.1, 0, 0, 0)],
        "right_arm": [k(0, 0, 0, 0), k(0.12, -25, 0, 15), k(0.32, -35, 0, 105), k(0.7, -15, 0, 45), k(1.1, 0, 0, 0)],
        "left_arm": [k(0, 0, 0, 0), k(0.12, -25, 0, -15), k(0.32, -35, 0, -105), k(0.7, -15, 0, -45), k(1.1, 0, 0, 0)],
    }, pos=hop(snk(-1.2, -0.8), snk(0, 0)))
    # PETTED: cozy head tilt and delighted wiggle
    g["petted"] = gesture(1.4, rot={
        "head": [k(0, 0, 0, 0), k(0.25, -8, 0, 14), k(0.6, -6, 0, -12), k(0.95, -8, 0, 12), k(1.4, 0, 0, 0)],
        "torso": [k(0, 0, 0, 0), k(0.3, 0, 0, 6), k(0.65, 0, 0, -6), k(1.0, 0, 0, 5), k(1.4, 0, 0, 0)],
        "right_arm": [k(0, 0, 0, 0), k(0.25, -28, 0, 32), k(0.6, -18, 0, 46), k(0.95, -28, 0, 32), k(1.4, 0, 0, 0)],
        "left_arm": [k(0, 0, 0, 0), k(0.25, -28, 0, -32), k(0.6, -18, 0, -46), k(0.95, -28, 0, -32), k(1.4, 0, 0, 0)],
    }, pos={"head": [k(0, 0, 0, 0), k(0.25, 0, -0.8, 0), k(1.0, 0, -0.8, 0), k(1.4, 0, 0, 0)]})

    # STARTLE: surprised vertical hop on thunder
    def stl(squash):
        return [lin(0, 0, 0, 0), lin(0.14, 0, 3.2, 0), lin(0.34, 0, 0, 0), lin(0.44, 0, squash, 0), lin(0.62, 0, 0, 0), lin(0.9, 0, 0, 0)]
    g["startle"] = gesture(0.9, rot={
        "head": [k(0, 0, 0, 0), k(0.14, -14, 12, -8), k(0.3, -6, -12, 8), k(0.5, 6, 8, -4), k(0.9, 0, 0, 0)],
        "right_arm": [k(0, 0, 0, 0), k(0.14, -25, 0, 110), k(0.45, -15, 0, 65), k(0.9, 0, 0, 0)],
        "left_arm": [k(0, 0, 0, 0), k(0.14, -25, 0, -110), k(0.45, -15, 0, -65), k(0.9, 0, 0, 0)],
    }, pos=hop(stl(-1.0), stl(0)))
    # CHAT_NOD: expressive conversational bob and a little hand gesture
    g["chat_nod"] = gesture(1.1, rot={
        "head": [k(0, 0, 0, 0), k(0.18, 14, 0, 8), k(0.38, -8, 0, -6), k(0.62, 12, 0, 6), k(0.85, -4, 0, -4), k(1.1, 0, 0, 0)],
        "right_arm": [k(0, 0, 0, 0), k(0.2, -42, 0, 22), k(0.55, -26, 0, 36), k(0.8, -36, 0, 18), k(1.1, 0, 0, 0)],
        "left_arm": [k(0, 0, 0, 0), k(0.35, -18, 0, -16), k(0.75, -14, 0, -24), k(1.1, 0, 0, 0)],
    })
    return g


R2D = 57.29577951308232


def swing(length, curves):
    """curves: bone -> axis -> [(a, radians)...] with a in 0..1; every curve starts and ends at rest so it loops."""
    bones = {}
    for bone, axes in curves.items():
        times = sorted({a for pts in axes.values() for a, _ in pts} | {0.0, 1.0})

        def val(pts, a):
            pts = sorted(pts)
            if a <= pts[0][0]:
                return pts[0][1]
            for i in range(1, len(pts)):
                if a <= pts[i][0]:
                    f = (a - pts[i - 1][0]) / max(1e-4, pts[i][0] - pts[i - 1][0])
                    f = f * f * (3 - 2 * f)
                    return pts[i - 1][1] + (pts[i][1] - pts[i - 1][1]) * f
            return pts[-1][1]
        keys = []
        for a in times:
            vec = [round(val(axes.get(ax, [(0, 0)]), a) * R2D, 2) for ax in "xyz"]
            keys.append(k(a * length, *vec))
        bones[bone] = {"rotation": channel(keys)}
    return {"loop": True, "animation_length": length, "bones": bones}


def swings():
    s = {}
    # two hands on the axe: wound up over the right shoulder, then a hard chop across the body
    arms = [(0, 0), (0.35, -2.6), (0.55, -0.5), (0.8, -0.2), (1, 0)]
    side = [(0, 0), (0.35, 0.75), (0.55, -0.3), (0.8, 0), (1, 0)]
    twist = [(0, 0), (0.35, -0.35), (0.55, 0.25), (0.8, 0), (1, 0)]
    s["swing_lumber"] = swing(0.7, {
        "right_arm": {"x": arms, "z": side},
        "left_arm": {"x": arms, "z": [(a, v * 0.6 + (0.2 if 0 < a < 1 else 0)) for a, v in side]},
        "torso": {"y": twist, "x": [(0, 0), (0.35, -0.12), (0.55, 0.28), (0.8, 0), (1, 0)]},
        "head": {"y": [(a, v * 0.5) for a, v in twist], "x": [(0, 0), (0.35, -0.15), (0.55, 0.25), (0.8, 0), (1, 0)]},
    })
    # a quick, short peck with the pickaxe
    s["swing_pick"] = swing(0.45, {
        "right_arm": {"x": [(0, -0.35), (0.3, -2.0), (0.5, -0.8), (1, -0.35)], "z": [(0, 0.08), (0.3, 1.0), (0.5, 0.15), (1, 0.08)],
                      "y": [(0, -0.15), (1, -0.15)]},
        "torso": {"y": [(0, 0), (0.3, -0.25), (0.5, 0.15), (1, 0)], "x": [(0, 0), (0.5, 0.15), (1, 0)]},
        "head": {"y": [(0, 0), (0.3, -0.12), (0.5, 0.08), (1, 0)]},
    })
    # scoop low, then toss it up over the right shoulder
    arm = [(0, 0), (0.4, -0.5), (0.7, -1.8), (1, 0)]
    tw = [(0, 0), (0.4, 0.2), (0.7, -0.3), (1, 0)]
    s["swing_dig"] = swing(0.6, {
        "right_arm": {"x": arm, "z": [(0, 0.08), (0.4, 0), (0.7, 0.6), (1, 0.08)]},
        "left_arm": {"x": [(a, v * 0.8) for a, v in arm]},
        "torso": {"y": tw, "x": [(0, 0), (0.4, 0.4), (0.7, -0.15), (1, 0)]},
        "head": {"y": [(a, v * 0.5) for a, v in tw], "x": [(0, 0), (0.4, 0.3), (0.7, -0.2), (1, 0)]},
    })
    # crouch down and pick the crop with both hands (the body drop is a position channel, added below)
    down = [(0, 0), (0.35, 1.0), (0.7, 1.0), (1, 0)]
    farm = swing(0.8, {
        "torso": {"x": [(a, v * 0.45) for a, v in down]},
        "head": {"x": [(a, v * 0.35) for a, v in down]},
        "right_arm": {"x": [(0, 0), (0.35, -1.0), (0.5, -1.0), (0.6, -1.5), (0.7, -1.0), (1, 0)]},
        "left_arm": {"x": [(a, v * -1.0) for a, v in down]},
    })
    drop = channel([lin(0, 0, 0, 0), k(0.28, 0, -1.6, 0), k(0.56, 0, -1.6, 0), lin(0.8, 0, 0, 0)])
    for b in ("head", "torso", "right_arm", "left_arm"):
        farm["bones"].setdefault(b, {})["position"] = drop
    s["swing_farm"] = farm
    # lean in and snip
    lean = [(0, 0), (0.25, 1.0), (0.8, 1.0), (1, 0)]
    s["swing_shear"] = swing(0.8, {
        "torso": {"x": [(a, v * 0.3) for a, v in lean]},
        "head": {"x": [(a, v * 0.2) for a, v in lean]},
        "right_arm": {"x": [(a, v * -1.25) for a, v in lean],
                      "y": [(0, 0), (0.25, 0), (0.36, 0.5), (0.5, -0.5), (0.63, 0.5), (0.75, -0.5), (0.8, 0), (1, 0)]},
        "left_arm": {"x": [(a, v * -0.8) for a, v in lean]},
    })
    # the all-purpose swing (Guard, Courier at a chest)
    s["swing_any"] = swing(0.5, {
        "right_arm": {"x": [(0, 0), (0.15, -1.9), (0.45, -0.7), (1, 0)], "y": [(0, 0), (0.15, -0.2), (0.6, -0.2), (1, 0)]},
        "torso": {"y": [(0, 0), (0.5, 0.15), (1, 0)]},
    })
    return s


SWAY = "(math.sin(v.t * 6.875) * 4.01 + math.cos(v.t * 22.9) * 2.86 * v.sw)"


def procedural():
    body = {"loop": True, "bones": {
        "head": {"rotation": ["v.h_x", "v.h_y", "v.h_z"], "position": [0, "v.h_py", 0]},
        "torso": {"rotation": ["v.t_x", 0, "v.t_z"], "position": [0, "v.t_py", 0]},
        "right_arm": {"rotation": ["v.ra_x", 0, "v.ra_z"], "position": [0, "v.a_py", 0]},
        "left_arm": {"rotation": ["v.la_x", 0, "v.la_z"], "position": [0, "v.a_py", 0]},
        "right_leg": {"rotation": ["v.rl_x", "v.leg_y", 0], "position": [0, "v.l_py", 0]},
        "left_leg": {"rotation": ["v.ll_x", "-v.leg_y", 0], "position": [0, "v.l_py", 0]},
        "rightItem": {"scale": 0.62},
    }}
    screen = {"loop": True, "bones": {
        "eyes": {"position": ["(v.gx + v.shift) / 3.0", "-v.gy / 3.0", 0]},
        "mouth": {"position": ["v.mouth_x", "v.mouth_y", 0]},
        "saver_a": {"position": ["(25.0 - math.abs(math.mod(v.sf, 48.0) - 24.0)) / 3.0",
                                 "-(9.0 - math.abs(math.mod(v.sf + 3.0, 16.0) - 8.0)) / 3.0", 0]},
        "saver_b": {"position": ["(25.0 - math.abs(math.mod(v.sf + 47.0, 48.0) - 24.0)) / 3.0",
                                 "-(9.0 - math.abs(math.mod(v.sf + 2.0, 16.0) - 8.0)) / 3.0", 0]},
        "saver_c": {"position": ["(25.0 - math.abs(math.mod(v.sf + 46.0, 48.0) - 24.0)) / 3.0",
                                 "-(9.0 - math.abs(math.mod(v.sf + 1.0, 16.0) - 8.0)) / 3.0", 0]},
    }}
    gear = {"loop": True, "bones": {
        "santa_pompom": {"rotation": [f"{SWAY} * 0.8", 0, f"{SWAY} * 1.4"]},
        "elf_bell": {"rotation": [f"{SWAY} * 0.6", 0, f"-{SWAY}"]},
        "maid_ribbon_left": {"rotation": [0, 0, f"4.58 + {SWAY} * 1.2"]},
        "maid_ribbon_right": {"rotation": [0, 0, f"-4.58 - {SWAY} * 1.2"]},
        "maid_bow_tails": {"rotation": [f"6.88 + math.abs({SWAY}) * 1.6", 0, 0]},
        "wizard_cone_tip": {"rotation": [0, 0, f"{SWAY} * 1.1"]},
        "astro_antenna": {"rotation": [f"{SWAY} * 0.9", 0, f"{SWAY} * 1.5"]},
        "cat_tail": {"rotation": [0, "math.sin(v.t * (9.17 + v.sw * 14.32)) * (16.04 + v.sw * 12.6)", 0]},
        "cat_ear_right": {"rotation": [0, 0, "math.mod(v.t + v.seed * 5.0, 120.0) < 8.0 ? math.sin(math.mod(v.t + v.seed * 5.0, 120.0) * 45.84) * 12.6 : 0.0"]},
        "beanie_pom": {"rotation": [f"{SWAY} * 0.6", 0, f"{SWAY} * 0.9"]},
        "helm_plume": {"rotation": [f"{SWAY} * 0.5", 0, 0]},
    }}
    return {"body": body, "screen": screen, "gear": gear}


def build_animations():
    anims = {}
    for name, a in procedural().items():
        anims[f"animation.bubie.{name}"] = a
    for name, a in gestures().items():
        anims[f"animation.bubie.gesture.{name}"] = a
    for name, a in swings().items():
        anims[f"animation.bubie.{name}"] = a
    write_json({"format_version": "1.8.0", "animations": anims}, "animations", "bubie.animation.json")
    return anims


# ----------------------------------------------------------------------------- render controllers
def face_visibility():
    vis = [{"*": True}]

    def add(bone, expr):
        vis.append({bone: expr})

    for i in range(GEN["eyes"]):
        add(f"eyes_{i}", f"v.show_eyes && v.eye == {i}")
        add(f"eyes_w_{i}", f"v.crt == 7 && {P % 'fe'} == {i}")
    for i in range(GEN["mouths"]):
        add(f"mouth_{i}", f"v.show_mouth && v.mouth == {i}")
        add(f"mouth_w_{i}", f"v.crt == 7 && {P % 'fm'} == {i}")
    for i in range(8):
        add(f"eq_{i}", f"v.crt == 0 && v.scr == 1 && v.eq == {i}")
    for i in range(4):
        add(f"glitch_{i}", f"v.crt == 0 && v.scr == 4 && v.gl == {i}")
    for bone, crt in (("crt_dot", 2), ("crt_line", 3), ("crt_full", 4), ("crt_band", 5), ("crt_mask", 6),
                      ("crt_flash", 7), ("scan_crt", 8)):
        add(bone, f"v.crt == {crt}")
    add("scan_saver", "v.crt == 0 && v.scr == 3")
    for b in ("saver_a", "saver_b", "saver_c"):
        add(b, "v.crt == 0 && v.scr == 3")
    add("batt_frame", "v.crt == 0 && v.scr == 2")
    for i in range(6):
        add(f"batt_bars_{i}", f"v.crt == 0 && v.scr == 2 && v.batt == {i}")
    for i in range(5):
        add(f"batt_pulse_{i}", f"v.crt == 0 && v.scr == 2 && v.batt == {i} && v.pulse")
    named = {list(d)[0] for d in vis}
    leaves = [b for b in GEN["face_bones"] if b not in ("root", "head", "screen", "eyes", "mouth")]
    missing = [b for b in leaves if b not in named]
    assert not missing, missing
    return vis


def build_render_controllers():
    bodies = [f"Texture.{n}" for n in GEN["bodies"]]
    faces = [f"Texture.face_{i}" for i in range(GEN["glows"])]
    rc = {
        "controller.render.bubie.body": {
            "arrays": {"textures": {"Array.body": bodies}},
            "geometry": "Geometry.default",
            "materials": [{"*": "Material.default"}],
            "textures": [f"Array.body[{P % 'shell'} * 18 + ({P % 'outfit'} == 0 ? {P % 'cloth'} : (11 + {P % 'outfit'}))]"],
            "part_visibility": [{"*": True}, {"hood": f"{P % 'outfit'} == 0"}],
        },
        "controller.render.bubie.face": {
            "arrays": {"textures": {"Array.face": faces}},
            "geometry": "Geometry.face",
            "materials": [{"*": "Material.glow"}],
            "textures": [f"Array.face[{P % 'glow'}]"],
            "part_visibility": face_visibility(),
        },
        "controller.render.bubie.outfit_head": {
            "arrays": {"geometries": {"Array.outfit_head": ["Geometry.gear_none"] + [f"Geometry.gear_head_{k}" for k in range(1, 7)]}},
            "geometry": f"Array.outfit_head[{P % 'outfit'}]",
            "materials": [{"*": "Material.glow"}],
            "textures": ["Texture.gear"],
        },
        "controller.render.bubie.outfit_body": {
            "arrays": {"geometries": {"Array.outfit_body": ["Geometry.gear_none"] + [f"Geometry.gear_body_{k}" for k in range(1, 7)]}},
            "geometry": f"Array.outfit_body[{P % 'outfit'}]",
            "materials": [{"*": "Material.glow"}],
            "textures": ["Texture.gear"],
        },
        "controller.render.bubie.hat": {
            "arrays": {"geometries": {"Array.hat": ["Geometry.gear_none"] + [f"Geometry.gear_hat_{k}" for k in range(1, 9)]}},
            "geometry": f"Array.hat[{P % 'hat'}]",
            "materials": [{"*": "Material.glow"}],
            "textures": ["Texture.gear"],
        },
        "controller.render.bubie.dj": {
            "geometry": "Geometry.gear_dj",
            "materials": [{"*": "Material.glow"}],
            "textures": ["Texture.gear"],
        },
        "controller.render.bubie.station_core": {
            "geometry": "Geometry.default",
            "materials": [{"*": "Material.default"}],
            "textures": ["Texture.default"],
        },
    }
    write_json({"format_version": "1.8.0", "render_controllers": rc}, "render_controllers", "bubie.render_controllers.json")
    return rc


# ----------------------------------------------------------------------------- client entities
def build_client_entities(anims):
    textures = {n: f"textures/bubie/body/{n}" for n in GEN["bodies"]}
    for i in range(GEN["glows"]):
        textures[f"face_{i}"] = f"textures/bubie/face_{i}"
    textures["gear"] = "textures/bubie/gear"
    geometry = {"default": "geometry.bubie", "face": "geometry.bubie.face", "gear_none": "geometry.bubie.gear.none",
                "gear_dj": "geometry.bubie.gear.dj"}
    for i in range(1, 7):
        geometry[f"gear_head_{i}"] = f"geometry.bubie.gear.head_{i}"
        geometry[f"gear_body_{i}"] = f"geometry.bubie.gear.body_{i}"
    for i in range(1, 9):
        geometry[f"gear_hat_{i}"] = f"geometry.bubie.gear.hat_{i}"
    animations = {name.replace("animation.bubie.", "").replace(".", "_"): name for name in anims}
    swing_order = ["swing_lumber", "swing_pick", "swing_dig", "swing_farm", "swing_shear", "swing_any"]
    animate = ["body", "screen", "gear"] + [{s: f"v.work == {i}"} for i, s in enumerate(swing_order, 1)]
    entity = {
        "format_version": "1.10.0",
        "minecraft:client_entity": {"description": {
            "identifier": "bubie:bubie",
            "materials": {"default": "entity_alphatest", "glow": "entity_emissive_alpha"},
            "textures": textures,
            "geometry": geometry,
            "animations": animations,
            "scripts": {"initialize": INITIALIZE, "pre_animation": PRE_ANIMATION, "animate": animate},
            "render_controllers": [
                "controller.render.bubie.body",
                {"controller.render.bubie.face": "q.distance_from_camera < 64.0"},
                {"controller.render.bubie.outfit_head": f"{P % 'outfit'} > 0 && {P % 'hat'} == 0"},
                {"controller.render.bubie.outfit_body": f"{P % 'outfit'} > 1"},
                {"controller.render.bubie.hat": f"{P % 'hat'} > 0"},
                {"controller.render.bubie.dj": P % "dj"},
            ],
            "enable_attachables": True,
        }},
    }
    write_json(entity, "entity", "bubie.entity.json")
    core = {
        "format_version": "1.10.0",
        "minecraft:client_entity": {"description": {
            "identifier": "bubie:station_core",
            "materials": {"default": "entity_alphatest"},
            "textures": {"default": "textures/bubie/empty"},
            "geometry": {"default": "geometry.bubie.empty"},
            "render_controllers": ["controller.render.bubie.station_core"],
        }},
    }
    write_json(core, "entity", "station_core.entity.json")
    return entity


def main():
    anims = build_animations()
    build_render_controllers()
    build_client_entities(anims)
    print(f"animations: {len(anims)}  pre_animation statements: {len(PRE_ANIMATION)}")


if __name__ == "__main__":
    main()
