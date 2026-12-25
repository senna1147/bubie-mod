#!/usr/bin/env python3
"""Parses every Molang expression in the resource pack and checks names, so a typo fails here and not in the game.

Checks: the grammar (operators, parentheses, ternaries), that math./query. names are real, that every variable read
is assigned somewhere in the entity's scripts, that entity properties exist in the behavior pack, and that
Texture./Geometry./Material./Array. references resolve.
"""
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RP = os.path.join(ROOT, "packs", "Bubie_RP")
BP = os.path.join(ROOT, "packs", "Bubie_BP")

MATH = {"abs", "sin", "cos", "mod", "floor", "ceil", "round", "trunc", "clamp", "min", "max", "pow", "lerp", "sqrt",
        "random", "exp", "ln", "atan2"}
MATH_ARGS = {"abs": 1, "sin": 1, "cos": 1, "mod": 2, "floor": 1, "ceil": 1, "round": 1, "trunc": 1, "clamp": 3, "min": 2,
             "max": 2, "pow": 2, "lerp": 3, "sqrt": 1}
QUERY = {"property": 1, "life_time": 0, "delta_time": 0, "ground_speed": 0, "modified_distance_moved": 0,
         "body_y_rotation": 0, "target_x_rotation": 0, "target_y_rotation": 0, "is_on_ground": 0, "vertical_speed": 0,
         "distance_from_camera": 0}

TOKEN = re.compile(r"\s*(?:(\d+\.\d+|\d+)|('[^']*')|([A-Za-z_][A-Za-z0-9_.]*)|(==|!=|<=|>=|&&|\|\||[-+*/<>?:;=!(),\[\]]))")


class MolangError(Exception):
    pass


class Parser:
    def __init__(self, text, ctx):
        self.text = text
        self.ctx = ctx
        self.toks = []
        pos = 0
        text = text.rstrip()
        while pos < len(text):
            m = TOKEN.match(text, pos)
            if not m:
                raise MolangError(f"bad character at {pos}: {text[pos:pos + 12]!r}")
            num, string, name, op = m.groups()
            self.toks.append(("num", num) if num else ("str", string) if string else ("name", name) if name else ("op", op))
            pos = m.end()
        self.i = 0

    def peek(self):
        return self.toks[self.i] if self.i < len(self.toks) else ("eof", None)

    def take(self, kind=None, value=None):
        t = self.peek()
        if (kind and t[0] != kind) or (value and t[1] != value):
            raise MolangError(f"expected {value or kind}, got {t[1]!r}")
        self.i += 1
        return t

    def is_op(self, *values):
        t = self.peek()
        return t[0] == "op" and t[1] in values

    def program(self):
        self.statement()
        while self.is_op(";"):
            self.take()
            if self.peek()[0] == "eof":
                break
            self.statement()
        if self.peek()[0] != "eof":
            raise MolangError(f"unexpected {self.peek()[1]!r}")

    def statement(self):
        start = self.i
        t = self.peek()
        if t[0] == "name" and self.i + 1 < len(self.toks) and self.toks[self.i + 1] == ("op", "="):
            name = t[1].lower()
            if not (name.startswith("v.") or name.startswith("variable.") or name.startswith("t.") or name.startswith("temp.")):
                raise MolangError(f"cannot assign to {t[1]}")
            self.ctx["assigned"].add(name.split(".", 1)[1])
            self.i += 2
            self.ternary()
            return
        self.i = start
        self.ternary()

    def ternary(self):
        self.or_()
        if self.is_op("?"):
            self.take()
            self.ternary()
            self.take("op", ":")
            self.ternary()

    def or_(self):
        self.and_()
        while self.is_op("||"):
            self.take()
            self.and_()

    def and_(self):
        self.cmp()
        while self.is_op("&&"):
            self.take()
            self.cmp()

    def cmp(self):
        self.add()
        if self.is_op("==", "!=", "<=", ">=", "<", ">"):
            self.take()
            self.add()
            if self.is_op("==", "!=", "<=", ">=", "<", ">"):
                raise MolangError("chained comparison")

    def add(self):
        self.mul()
        while self.is_op("+", "-"):
            self.take()
            self.mul()

    def mul(self):
        self.unary()
        while self.is_op("*", "/"):
            self.take()
            self.unary()

    def unary(self):
        if self.is_op("-", "!"):
            self.take()
            self.unary()
            return
        self.primary()

    def args(self):
        n = 0
        self.take("op", "(")
        if not self.is_op(")"):
            self.ternary()
            n = 1
            while self.is_op(","):
                self.take()
                self.ternary()
                n += 1
        self.take("op", ")")
        return n

    def primary(self):
        t = self.peek()
        if t[0] == "num":
            self.take()
            return
        if t[0] == "str":
            self.take()
            self.ctx["strings"].add(t[1].strip("'"))
            return
        if t[0] == "op" and t[1] == "(":
            self.take()
            self.ternary()
            self.take("op", ")")
            return
        if t[0] != "name":
            raise MolangError(f"unexpected {t[1]!r}")
        self.take()
        name = t[1]
        low = name.lower()
        ns, _, rest = low.partition(".")
        if ns in ("v", "variable"):
            self.ctx["read"].add(rest)
        elif ns == "math":
            if rest not in MATH:
                raise MolangError(f"unknown {name}")
            n = self.args()
            if rest in MATH_ARGS and n != MATH_ARGS[rest]:
                raise MolangError(f"{name} takes {MATH_ARGS[rest]} arguments, got {n}")
        elif ns in ("q", "query"):
            if rest not in QUERY:
                raise MolangError(f"unknown query {name}")
            if self.is_op("("):
                before = self.i
                n = self.args()
                if rest == "property":
                    arg = self.toks[before + 1]
                    if arg[0] != "str":
                        raise MolangError("q.property needs a quoted name")
                    self.ctx["properties"].add(arg[1].strip("'"))
                if n != QUERY[rest]:
                    raise MolangError(f"{name} takes {QUERY[rest]} arguments")
            elif QUERY[rest]:
                raise MolangError(f"{name} needs arguments")
        elif ns in ("texture", "geometry", "material"):
            self.ctx["refs"].add((ns, rest))
        elif ns == "array":
            self.ctx["refs"].add((ns, rest))
            self.take("op", "[")
            self.ternary()
            self.take("op", "]")
        elif low in ("true", "false"):
            pass
        else:
            raise MolangError(f"unknown name {name}")


def new_ctx():
    return {"assigned": set(), "read": set(), "properties": set(), "refs": set(), "strings": set()}


def check(text, ctx, where, errors):
    if isinstance(text, bool) or isinstance(text, (int, float)):
        return
    try:
        Parser(text, ctx).program()
    except MolangError as e:
        errors.append(f"{where}: {e}\n    {text}")


def main():
    errors = []
    ctx = new_ctx()
    entity = json.load(open(os.path.join(RP, "entity", "bubie.entity.json")))["minecraft:client_entity"]["description"]
    for section in ("initialize", "pre_animation"):
        for i, s in enumerate(entity["scripts"][section]):
            check(s, ctx, f"entity scripts.{section}[{i}]", errors)
    for a in entity["scripts"]["animate"]:
        if isinstance(a, dict):
            for name, cond in a.items():
                if name not in entity["animations"]:
                    errors.append(f"animate: unknown animation {name}")
                check(cond, ctx, f"animate {name}", errors)
        elif a not in entity["animations"]:
            errors.append(f"animate: unknown animation {a}")
    rcs = json.load(open(os.path.join(RP, "render_controllers", "bubie.render_controllers.json")))["render_controllers"]
    for r in entity["render_controllers"]:
        if isinstance(r, dict):
            for name, cond in r.items():
                if name not in rcs:
                    errors.append(f"render controller {name} is not defined")
                check(cond, ctx, f"render_controllers {name}", errors)
        elif r not in rcs:
            errors.append(f"render controller {r} is not defined")
    # animations
    anims = json.load(open(os.path.join(RP, "animations", "bubie.animation.json")))["animations"]
    geo_bones = set()
    for f in os.listdir(os.path.join(RP, "models", "entity")):
        for g in json.load(open(os.path.join(RP, "models", "entity", f)))["minecraft:geometry"]:
            geo_bones |= {b["name"] for b in g["bones"]}
    for name, a in anims.items():
        if name not in entity["animations"].values():
            errors.append(f"animation {name} is not listed in the client entity")
        for bone, chans in a["bones"].items():
            if bone not in geo_bones:
                errors.append(f"{name}: no bone {bone} in any geometry")
            for chan, val in chans.items():
                vals = val if isinstance(val, list) else [val] if not isinstance(val, dict) else []
                if isinstance(val, dict):
                    times = [float(t) for t in val]
                    if times != sorted(times):
                        errors.append(f"{name}.{bone}.{chan}: keyframes out of order")
                    if "animation_length" in a and max(times) > a["animation_length"] + 1e-6:
                        errors.append(f"{name}.{bone}.{chan}: keyframe after the end")
                    for kf in val.values():
                        vals += kf["post"] if isinstance(kf, dict) else kf
                for v in vals:
                    if isinstance(v, str):
                        check(v, ctx, f"{name}.{bone}.{chan}", errors)
    for name in entity["animations"].values():
        if name not in anims:
            errors.append(f"client entity lists {name}, which is not defined")
    # render controllers
    tex, geo, mat = entity["textures"], entity["geometry"], entity["materials"]
    for rname, rc in rcs.items():
        if rname.endswith("station_core"):
            continue
        local = new_ctx()
        arrays = {}
        for kind, group in rc.get("arrays", {}).items():
            for aname, items in group.items():
                arrays[aname.lower().split(".", 1)[1]] = items
                for it in items:
                    check(it, local, f"{rname} {aname}", errors)
        check(rc["geometry"], local, f"{rname}.geometry", errors)
        for t in rc["textures"]:
            check(t, local, f"{rname}.textures", errors)
        for m in rc["materials"]:
            for bone, expr in m.items():
                check(expr, local, f"{rname}.materials", errors)
        for pv in rc.get("part_visibility", []):
            for bone, expr in pv.items():
                if bone != "*" and bone not in geo_bones:
                    errors.append(f"{rname}: part_visibility for unknown bone {bone}")
                check(expr, local, f"{rname}.part_visibility {bone}", errors)
        for ns, ref in local["refs"]:
            table = {"texture": tex, "geometry": geo, "material": mat, "array": arrays}[ns]
            if ref not in {k.lower() for k in table}:
                errors.append(f"{rname}: {ns}.{ref} does not resolve")
        for key in ("read", "properties"):
            ctx[key] |= local[key]
    # every geometry, texture file and variable exists
    all_geo = set()
    for f in os.listdir(os.path.join(RP, "models", "entity")):
        for g in json.load(open(os.path.join(RP, "models", "entity", f)))["minecraft:geometry"]:
            all_geo.add(g["description"]["identifier"])
    for k, g in geo.items():
        if g not in all_geo:
            errors.append(f"geometry {k} -> {g} is not defined")
    for k, t in tex.items():
        if not os.path.exists(os.path.join(RP, t + ".png")):
            errors.append(f"texture {k} -> {t}.png is missing")
    unassigned = ctx["read"] - ctx["assigned"]
    if unassigned:
        errors.append(f"variables read but never assigned: {sorted(unassigned)}")
    bp_entity = os.path.join(BP, "entities", "bubie.json")
    if os.path.exists(bp_entity):
        props = json.load(open(bp_entity))["minecraft:entity"]["description"]["properties"]
        for p in sorted(ctx["properties"]):
            if p not in props:
                errors.append(f"property {p} is used by the resource pack but not defined in the behavior pack")
            elif not props[p].get("client_sync"):
                errors.append(f"property {p} is read on the client but has no client_sync")
    else:
        print("  (behavior entity not written yet: properties not cross-checked)")
    if errors:
        print("\n".join(errors))
        sys.exit(1)
    print(f"molang ok: {len(ctx['assigned'])} variables, properties {sorted(ctx['properties'])}")


if __name__ == "__main__":
    main()
