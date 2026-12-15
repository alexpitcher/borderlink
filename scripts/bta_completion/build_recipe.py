#!/usr/bin/env python3
"""Generate BorderLink's British Transport Addon completion recipe: every block BTA ships a blockstate for but never registers.

    python3 scripts/bta_completion/build_recipe.py           # write the recipe and English names
    python3 scripts/bta_completion/build_recipe.py --check   # regenerate and compare (needs the two jars; downloads them once)

BTA 1.0.0-beta.3 (the pinned mod) contains about 1,590 blockstate files but registers about 200 blocks. Its art for the other
1,450 is split across releases and is often referenced under a wrong path:

* BTA 1.0.0-alpha.7-h3 (the last release that registered them) still carries most of the models and textures that beta.3 dropped;
* many models name a texture that the jar holds in a subfolder, or with '-' where the file has '_', or in a different case;
* colour variants (black_, rusty_, steel_, gray_ ...) lack a model that a sibling colour has;
* angled variants (_22_5, _45, _67_5) lack a model that is the base model turned;
* item models are missing where the block model exists.

This script writes no BTA art. It writes a recipe (paths, and how to derive each missing file from files in the player's own copies
of those two official BTA jars), which BorderLink's client pack executes at run time. The few files that exist in no release at all
are BorderLink's original art in src/main/resources/assets/borderlink/bta_completion/.
"""
import argparse, hashlib, json, re, subprocess, sys, tempfile, urllib.request, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/data/borderlink/bta_completion.json"
LANG = ROOT / "src/main/resources/assets/jta/lang/en_us.json"
OWN = ROOT / "src/main/resources/assets/borderlink/bta_completion"
CACHE = ROOT / "build/bta"
INIT = "org/eu/awesomekalin/jta/mod/init/"
COLOURS = ("black", "rusty", "steel", "gray", "grey", "white", "wall", "blue", "red", "green", "yellow", "orange", "purple", "royal_red",
           "light_blue", "light_gray", "dark_gray", "pink", "cyan", "lime", "magenta", "brown")
ANGLE = re.compile(r"^(.*?)(?:_|/angles/)(22_5|45|67_5)$")


def pin(prefix):
    for e in json.load(open(ROOT / "modpack/third-party.json")):
        if e["path"].startswith(prefix):
            return e
    sys.exit(f"no {prefix}* file in modpack/third-party.json")


def fetch(e):
    CACHE.mkdir(parents=True, exist_ok=True)
    p = CACHE / Path(e["path"]).name
    sha1 = e["hashes"]["sha1"]
    if not p.exists() or hashlib.sha1(p.read_bytes()).hexdigest() != sha1:
        p.write_bytes(urllib.request.urlopen(e["downloads"][0]).read())
    if hashlib.sha1(p.read_bytes()).hexdigest() != sha1:
        sys.exit(f"{p.name}: hash mismatch")
    return p


def registered(z):
    """Registry names BTA's init classes pass to the registry. The runtime also skips anything already registered."""
    names = set()
    with tempfile.TemporaryDirectory() as tmp:
        for n in z.namelist():
            if n.startswith(INIT) and n.endswith(".class"):
                z.extract(n, tmp)
        for c in sorted({Path(n).stem for n in z.namelist() if n.startswith(INIT) and n.endswith(".class") and "$" not in n}):
            out = subprocess.run(["javap", "-c", "-p", "-cp", tmp, (INIT + c).replace("/", ".")], capture_output=True, text=True).stdout
            names |= set(re.findall(r"String ([a-z0-9_/]+)$", out, re.M))
    return names


def title(name):
    return " ".join(w if w.isdigit() else w.capitalize() for w in name.rsplit("/", 1)[-1].split("_") if w)


class Recipe:
    def __init__(self, bta, legacy):
        self.z = {"bta": bta, "legacy": legacy}
        self.names = {k: set(v.namelist()) for k, v in self.z.items()}
        self.lower = {}
        self.tex_by_base = {}
        for src in ("bta", "legacy"):
            for n in sorted(self.names[src]):
                self.lower.setdefault(n.lower(), (src, n))
                if n.startswith("assets/jta/textures/") and n.endswith(".png"):
                    self.tex_by_base.setdefault(self.norm(n.rsplit("/", 1)[1][:-4]), (src, n))
        self.assets = {}     # path -> recipe
        self.unresolved = set()
        self.visiting = set()
        self.failed = set()
        self.cache = {}
        self.fixes = {}      # path -> patch applied on top of whatever the game would otherwise load
        self.first_model = {}   # block name -> first model its blockstate uses (item model fallback)

    @staticmethod
    def norm(s):
        return s.replace("-", "_").lower()

    def where(self, path):
        for src in ("bta", "legacy"):
            if path in self.names[src]:
                return src

    def json(self, path):
        """The model JSON a path will have in game (its recipe or the BTA file, then any fix), for dependency scanning and baking."""
        if path not in self.cache:
            j = self._json(path)
            f = self.fixes.get(path)
            self.cache[path] = patch(j, f) if j is not None and f else j
        j = self.cache[path]
        return json.loads(json.dumps(j)) if j is not None else None

    def _json(self, path):
        if path in self.assets:
            return self._recipe_json(path)
        src = "bta" if path in self.names["bta"] else ("legacy" if path in self.names["legacy"] else None)
        return json.loads(self.z[src].read(path)) if src else None

    def _recipe_json(self, path):
        src = None
        r = self.assets.get(path)
        if not r:
            return None
        if "copy" in r:
            return json.loads(self.z[r["from"]].read(r["copy"]))
        if "clone" in r:
            j = self.json(r["clone"])
            j = dict(j); j["textures"] = {k: r["textures"].get(v, v) for k, v in (j.get("textures") or {}).items()}
            return j
        if "rotate" in r:
            base = r["rotate"][len("assets/jta/models/"):-len(".json")]
            delta = {22.5: -22.5, 45.0: -45, 67.5: 22.5}[r["angle"]]
            return {"parent": f"jta:{base}", "transform": {"rotation": {"y": delta}, "origin": "center"}}
        if "lower" in r:
            return json.loads(re.sub(r'"jta:[^"]*"', lambda m: m.group(0).lower(), self.z[r["from"]].read(r["lower"]).decode()))
        return r.get("json")

    # ---------------------------------------------------------------- resolution

    def model(self, ref, depth=0):
        ns, p = ref.split(":") if ":" in ref else ("minecraft", ref)
        if ns != "jta" or depth > 8:
            return ns != "jta"
        if not re.fullmatch(r"[a-z0-9/._-]+", p):
            self.unresolved.add(f"invalid resource path jta:{p}")
            return False
        path = f"assets/jta/models/{p}.json"
        if self.where(path) == "legacy" and path not in self.assets:
            self.assets[path] = {"from": "legacy", "copy": path}
        if not self.where(path) and path not in self.assets and not self._model(path, p):
            self.unresolved.add(path)
            return False
        j = self.json(path)
        ok = True
        for t in (j.get("textures") or {}).values():
            if not t.startswith("#"):
                ok &= self.texture(t)
        if j.get("parent"):
            ok &= self.model(j["parent"], depth + 1)
        return ok

    def _model(self, path, p):
        self.cache.pop(path, None)
        if path in self.visiting:
            return False
        self.visiting.add(path)
        try:
            ok = self._derive(path, p)
        finally:
            self.visiting.discard(path)
        return ok

    def _derive(self, path, p):
        own = OWN / "models" / f"{p}.json"
        if own.exists():
            self.assets[path] = {"json": json.loads(own.read_text())}
            return True
        hit = self.lower.get(path.lower())
        if hit:
            self.assets[path] = {"from": hit[0], "copy": hit[1]}
            return True
        if p.startswith("item/"):
            name = p[5:]
            for parent in (f"jta:block/{name}", self.first_model.get(name)):
                if parent and self.model(parent):
                    self.assets[path] = {"json": {"parent": parent}}
                    return True
        m = ANGLE.match(p)
        if m and self.model("jta:" + m.group(1)):
            self.assets[path] = {"rotate": f"assets/jta/models/{m.group(1)}.json", "angle": float(m.group(2).replace("_", "."))}
            return True
        d, base = p.rsplit("/", 1)
        stem, colour = base, None
        for c in COLOURS:
            if base.startswith(c + "_"):
                stem, colour = base[len(c) + 1:], c
                break
        for c in (None,) + COLOURS:
            sib = f"{d}/{c}_{stem}" if c else f"{d}/{stem}"
            sp = f"assets/jta/models/{sib}.json"
            # a sibling may itself be derived, but only one level deep (22 colours deep would explode)
            if sib == p or not (self.where(sp) or sp in self.assets or (len(self.visiting) < 2 and self._model(sp, sib))):
                continue
            swap = {}
            for t in (self.json(sp).get("textures") or {}).values():
                if c and colour and (f"/{c}_" in t or t.endswith(f"/{c}")):
                    alt = t.replace(f"/{c}_", f"/{colour}_") if f"/{c}_" in t else t[: -len(c)] + colour
                    if self.texture(alt, record=False):
                        swap[t] = alt
            self.assets[path] = {"clone": sp, "textures": swap}
            return True
        # BTA's model names drop words its blockstate names carry (uk_british_rail_sign_simple -> british_rail_simple)
        for alt in {re.sub(r"^uk_", "", base).replace("_sign_", "_").replace("sign_", ""), base.replace("_sign_", "_")} - {base}:
            sp = f"assets/jta/models/{d}/{alt}.json"
            if self.where(sp) or sp in self.assets:
                self.assets[path] = {"clone": sp, "textures": {}}
                return True
        # a numbered or suffix-less variant of a model that exists with a suffix (advert1 -> advert, shelter -> shelter_red)
        for alt in [re.sub(r"\d+$", "", base)] + [f"{base}_{c}" for c in ("red", "yellow", "white", "black")]:
            sp = f"assets/jta/models/{d}/{alt}.json"
            if alt != base and (self.where(sp) or sp in self.assets or (alt == re.sub(r"\d+$", "", base) and self._model(sp, f"{d}/{alt}"))):
                self.assets[path] = {"clone": sp, "textures": {}}
                return True
        # a one-letter typo in BTA's model name (greeen_bricks -> green_bricks)
        for i in range(len(base)):
            sp = f"assets/jta/models/{d}/{base[:i] + base[i + 1:]}.json"
            if base[i] == base[i - 1] and self.where(sp):
                self.assets[path] = {"from": self.where(sp), "copy": sp}
                return True
        # a material wall: the material's own texture on BTA's wall parent
        m = re.fullmatch(r"(.+?)_(window_wall|wall)", base)
        if m and d == "block":
            parent = "jta:block/parent/" + ("wall_cube_window" if m.group(2) == "window_wall" else "wall_cube")
            tex = f"jta:block/{m.group(1)}"
            if not self.texture(tex, record=False):
                mj = self.json(f"assets/jta/models/block/{m.group(1)}.json") or {}
                tex = (mj.get("textures") or {}).get("all")
            if tex and self.texture(tex):
                self.assets[path] = {"json": {"parent": parent, "textures": {"all": tex}}}
                return True
        return False

    def texture(self, ref, record=True):
        ns, p = ref.split(":") if ":" in ref else ("minecraft", ref)
        if ns != "jta":
            return True
        path = f"assets/jta/textures/{p}.png"
        if self.where(path) == "legacy" and path not in self.assets and record:
            self.assets[path] = {"from": "legacy", "copy": path}
        if self.where(path) or path in self.assets:
            return True
        r = None
        hit = self.lower.get(path.lower()) or self.tex_by_base.get(self.norm(p.rsplit("/", 1)[-1]))
        if not hit:
            m = ANGLE.match(p.rsplit("/", 1)[-1])
            hit = m and self.tex_by_base.get(self.norm(m.group(1)))
        if hit:
            r = {"from": hit[0], "copy": hit[1]}
        elif (OWN / "textures" / f"{p}.png").exists():
            r = {"own": f"assets/borderlink/bta_completion/textures/{p}.png"}
        if r is None:
            if record:
                self.unresolved.add(path)
            return False
        if record:
            self.assets[path] = r
        return True


def patch(j, f):
    """A fix on top of a model: set texture variables, replace texture values, re-point faces (mirrors BtaRecipe.patch)."""
    j = json.loads(json.dumps(j))
    t = j.setdefault("textures", {})
    for k, v in f.get("retex", {}).items():
        for key in list(t):
            if t[key] == k:
                t[key] = v
    t.update(f.get("textures", {}))
    faces = f.get("faces", {})
    for e in j.get("elements", []):
        rot = e.get("rotation")
        if f.get("rotation") and rot is not None:
            rot.setdefault("axis", "y")
            rot.setdefault("origin", [8, 8, 8])
        for fc in e.get("faces", {}).values():
            if fc.get("texture") in faces:
                fc["texture"] = faces[fc["texture"]]
    return j


def bake(r, ref, issues, depth=0):
    """What the game's model baker would do with a model reference: walk the parent chain, merge texture variables and resolve every
    face's texture. Records (kind, model path, detail) for each face that would draw as the missing texture."""
    chain = []
    cur = ref
    while cur and depth < 10:
        ns, p = cur.split(":") if ":" in cur else ("minecraft", cur)
        if ns != "jta":
            break
        path = f"assets/jta/models/{p}.json"
        j = r.json(path)
        if j is None:
            issues.append(("model", path, cur))
            return
        chain.append((path, j))
        cur = j.get("parent")
        depth += 1
    tex = {}
    for path, j in reversed(chain):
        tex.update(j.get("textures") or {})
    owner = next(((path, j) for path, j in chain if j.get("elements")), None)
    if owner is None:
        if chain and not ref.split(":")[-1].startswith("item/") and "particle" not in tex and not any(j.get("parent", "").startswith("minecraft:") or (j.get("parent") and ":" not in j["parent"]) for _, j in chain):
            issues.append(("particle", chain[0][0], ref))   # an empty model (a block-entity renderer draws the block) still breaks into particles
        return
    top = chain[0][0]

    def resolve(v):
        for _ in range(10):
            if v is None or not v.startswith("#"):
                return v
            v = tex.get(v[1:])
        return None

    for e in owner[1]["elements"]:
        rot = e.get("rotation")
        if rot is not None and ("origin" not in rot or "axis" not in rot or float(rot.get("angle", 0)) not in (-45, -22.5, 0, 22.5, 45)):
            issues.append(("rotation", owner[0], json.dumps(rot)))
        for fc in e.get("faces", {}).values():
            v = fc.get("texture", "")
            got = resolve(v)
            if got is None:
                issues.append(("var", owner[0] if v == "#missing" else top, v))
                continue
            ns, tp = got.split(":") if ":" in got else ("minecraft", got)
            if ns != "jta":
                continue
            if not tp.startswith(("block/", "item/")):
                definer = next((path for path, j in chain if got in (j.get("textures") or {}).values()), top)
                issues.append(("atlas", definer, got))
            elif not r.texture(got, record=False):
                issues.append(("file", top, got))


def geometry_owner(r, path, depth=0):
    """The model file whose elements a model draws (itself or the nearest parent with elements)."""
    j = r.json(path)
    if j is None or depth > 10:
        return None
    if j.get("elements"):
        return path
    par = j.get("parent", "")
    return geometry_owner(r, f"assets/jta/models/{par[4:]}.json", depth + 1) if par.startswith("jta:") else None


def main_texture(r, path):
    """The texture variable most faces of a model use, for faces BTA left on '#missing'."""
    j = r.json(path) or {}
    count = {}
    for e in j.get("elements", []):
        for fc in e.get("faces", {}).values():
            v = fc.get("texture", "")
            if v.startswith("#") and v not in ("#missing",):
                count[v] = count.get(v, 0) + 1
    return max(sorted(count), key=count.get) if count else None


REG_STATES = ROOT / "scripts/bta_completion/bta_registered_states.json"
SUFFIX = {(True, False): "_22_5", (False, True): "_45", (True, True): "_67_5"}


def game_props(name, d, registered):
    """The block's state properties as the game has them: BTA's own (dumped from a client), else BorderLink's registration rules."""
    if name in registered:
        return registered[name]
    out = {}
    for k, v in props_of(d).items():
        if k == "type" and set(v) == {"bottom", "double", "top"}:
            out[k] = v
            out["waterlogged"] = ["false", "true"]
        elif set(v) <= {"false", "true"}:
            out[k] = ["false", "true"]
        elif len(v) > 1:
            out[k] = v
    return out


def holds(cond, state):
    if "OR" in cond:
        return any(holds(c, state) for c in cond["OR"])
    if "AND" in cond:
        return all(holds(c, state) for c in cond["AND"])
    return all(state.get(k) in str(v).split("|") for k, v in cond.items())


def complete_blockstate(r, d, props):
    """BTA's blockstate made to fit the block: conditions on properties the block lacks are dropped (when they ask for the property's
    default) and every state without a model gets the nearest covered state's model (the turned model when only the angle differs)."""
    import itertools
    if not props:
        return None
    names = sorted(props)
    combos = [dict(zip(names, vals)) for vals in itertools.product(*(props[n] for n in names))]
    if "variants" in d:
        parts = []
        for key, apply in d["variants"].items():
            when = dict(kv.split("=") for kv in key.split(",") if "=" in kv)
            parts.append({"when": when, "apply": apply})
    else:
        parts = [dict(p) for p in d.get("multipart", [])]
    unknown = False
    cleaned = []
    for part in parts:
        when = part.get("when")
        if when and "OR" not in when and "AND" not in when:
            keep = {}
            ok = True
            for k, v in when.items():
                if k in props:
                    keep[k] = v
                else:
                    unknown = True
                    if "false" not in str(v).split("|") and str(v) != "none":
                        ok = False
            if not ok:
                continue
            part = {**part, "when": keep} if keep else {"apply": part["apply"]}
        cleaned.append(part)
    covered = {i: [p for p in cleaned if "when" not in p or holds(p["when"], c)] for i, c in enumerate(combos)}
    missing = [i for i, ps in covered.items() if not ps]
    if not unknown and not missing:
        return None
    for i in missing:
        c = combos[i]
        donors = [j for j in covered if covered[j]]
        if not donors:
            return None
        def distance(j):
            o = combos[j]
            return (o.get("facing") != c.get("facing"), sum(o[k] != c[k] for k in names if k not in ("is_22_5", "is_45")),
                    sum(o[k] != c[k] for k in names))
        j = min(donors, key=distance)
        apply = []
        for part in covered[j]:
            for a in (part["apply"] if isinstance(part["apply"], list) else [part["apply"]]):
                a = dict(a)
                want = (c.get("is_22_5") == "true", c.get("is_45") == "true")
                have = (combos[j].get("is_22_5") == "true", combos[j].get("is_45") == "true")
                if want != have and have == (False, False) and want in SUFFIX:
                    turned = a["model"] + SUFFIX[want]
                    if r.model(turned):
                        a["model"] = turned
                        if want == (True, True):   # BTA's 67.5 degree models carry the remaining quarter turn in the blockstate
                            a["y"] = (a.get("y", 0) + 90) % 360
                            a["uvlock"] = True
                apply.append(a)
        cleaned.append({"when": {k: c[k] for k in names}, "apply": apply if len(apply) > 1 else apply[0]})
        covered[i] = [cleaned[-1]]
    return {"multipart": cleaned}


def props_of(d):
    vals = {}
    for k in (d.get("variants") or {}):
        for part in k.split(","):
            if "=" in part:
                a, v = part.split("=")
                vals.setdefault(a, [])
                if v not in vals[a]:
                    vals[a].append(v)
    for part in d.get("multipart", []):
        w = part.get("when", {})
        for cond in (w.get("OR") or w.get("AND") or [w]):
            for a, v in cond.items():
                for x in str(v).split("|"):
                    vals.setdefault(a, [])
                    if x not in vals[a]:
                        vals[a].append(x)
    return {k: sorted(v) for k, v in sorted(vals.items())}


def models_of(d):
    ms = []
    for v in (d.get("variants") or {}).values():
        ms += [a["model"] for a in (v if isinstance(v, list) else [v])]
    for part in d.get("multipart", []):
        a = part["apply"]
        ms += [x["model"] for x in (a if isinstance(a, list) else [a])]
    return list(dict.fromkeys(ms))


def box(r, ref, depth=0):
    ns, p = ref.split(":") if ":" in ref else ("minecraft", ref)
    if ns != "jta" or depth > 8:
        return None
    j = r.json(f"assets/jta/models/{p}.json") or {}
    els = j.get("elements")
    if not els:
        return box(r, j["parent"], depth + 1) if j.get("parent") else None
    lo = [min(min(e["from"][i], e["to"][i]) for e in els) for i in range(3)]
    hi = [max(max(e["from"][i], e["to"][i]) for e in els) for i in range(3)]
    b = [max(0, min(16, round(x, 2))) for x in lo + hi]
    if b[3] - b[0] < 1 or b[4] - b[1] < 1 or b[5] - b[2] < 1:
        b = [min(b[0], 7), min(b[1], 0), min(b[2], 7), max(b[3], 9), max(b[4], 1), max(b[5], 9)]
    return b


def build():
    bta_pin, legacy_pin = pin("mods/BTA-"), pin("borderlink/bta-legacy/")
    bta, legacy = zipfile.ZipFile(fetch(bta_pin)), zipfile.ZipFile(fetch(legacy_pin))
    reg = registered(bta)
    r = Recipe(bta, legacy)
    blocks, lang, uses, state_models = {}, {}, {}, {}
    bta_lang = json.loads(bta.read("assets/jta/lang/en_us.json"))
    registered_states = json.loads(REG_STATES.read_text())["blocks"]
    states = [n for n in sorted(r.names["bta"]) if re.fullmatch(r"assets/jta/blockstates/[a-z0-9_/]+\.json", n)]
    for name in sorted(set(registered_states) - {n[len("assets/jta/blockstates/"):-len(".json")] for n in states}):
        # a block BTA registers with no blockstate in its jar: alpha.7's, or BorderLink's own
        n = f"assets/jta/blockstates/{name}.json"
        own = OWN / "blockstates" / f"{name}.json"
        if own.exists():
            r.assets[n] = {"json": json.loads(own.read_text())}
        elif n in r.names["legacy"]:
            r.assets[n] = {"from": "legacy", "copy": n}
        else:
            continue
        states.append(n)
    for n in states:
        name = n[len("assets/jta/blockstates/"):-len(".json")]
        d = r.json(n) if n in r.assets else json.loads(bta.read(n))
        if name in registered_states or name not in reg:
            fixed = complete_blockstate(r, d, game_props(name, d, registered_states))
            if fixed is not None:
                r.assets[n] = {"json": fixed}
                d = fixed
        ms = models_of(d)
        if any(m != m.lower() for m in ms):
            # a model named with a capital (british_raiL_tri) is not a valid resource location: serve the blockstate lower-cased
            # Minecraft parses this blockstate from every pack and gives up on the block if any copy is invalid, so an override
            # cannot win: BorderLink binds the block's states to turned models itself (BtaClientPack, ModelEvent.ModifyBakingResult)
            state_models[name] = {}
            for key, v in (d.get("variants") or {}).items():
                v = v[0] if isinstance(v, list) else v
                target = f"block/borderlink_states/{name.replace('/', '_')}/{key.replace('=', '_').replace(',', '__') or 'all'}"
                body = {"parent": v["model"].lower()}
                if v.get("y"):
                    body["transform"] = {"rotation": {"y": -int(v["y"])}, "origin": "center"}
                r.assets[f"assets/jta/models/{target}.json"] = {"json": body}
                state_models[name][key] = f"jta:{target}"
            if "json" in r.assets.get(n, {}):
                r.assets[n] = {"json": json.loads(re.sub(r'"jta:[^"]*"', lambda m: m.group(0).lower(), json.dumps(r.assets[n]["json"])))}
            else:
                r.assets[n] = {"from": "bta", "lower": n}
            ms = [m.lower() for m in ms]
        uses[name] = ms + [f"jta:item/{name}"]
        if ms:
            r.first_model[name] = ms[0]
    for name, ms in uses.items():
        for m in ms:
            r.model(m)
    # angled models that only re-point at the unturned base geometry (BTA's roadwork barriers, ...): turn them for real
    for ms in uses.values():
        for m in ms:
            ns, p = m.split(":") if ":" in m else ("minecraft", m)
            a = ANGLE.match(p)
            path = f"assets/jta/models/{p}.json"
            if ns != "jta" or not a or "rotate" in r.assets.get(path, {}):
                continue
            if geometry_owner(r, path) is not None and geometry_owner(r, path) == geometry_owner(r, f"assets/jta/models/{a.group(1)}.json"):
                r.assets[path] = {"rotate": f"assets/jta/models/{a.group(1)}.json", "angle": float(a.group(2).replace("_", "."))}
                r.cache.pop(path, None)
    # what the baker would still draw as missing: fix it (BTA's own registered blocks too), then check again
    for _ in range(4):
        issues = []
        for ms in uses.values():
            for m in ms:
                bake(r, m, issues)
        if not issues:
            break
        for kind, path, detail in issues:
            f = r.fixes.setdefault(path, {})
            if kind == "var" and detail == "#missing":
                key = main_texture(r, path)
                if key:
                    f.setdefault("faces", {})["#missing"] = key
            elif kind == "var":
                j = r.json(path) or {}
                owner_key = main_texture(r, path) or "#particle"
                val = None
                cur, tex = j, {}
                # the variable's fallback: whatever the model's main texture resolves to
                chain = []
                while cur is not None and len(chain) < 10:
                    chain.append(cur)
                    par = cur.get("parent", "")
                    cur = r.json(f"assets/jta/models/{par[4:]}.json") if par.startswith("jta:") else None
                for c in reversed(chain):
                    tex.update(c.get("textures") or {})
                val = owner_key
                for _ in range(10):
                    if val and val.startswith("#"):
                        val = tex.get(val[1:])
                if val:
                    f.setdefault("textures", {})[detail[1:]] = val
            elif kind == "atlas":
                new = "jta:block/" + detail.split(":")[1].rsplit("/", 1)[-1]
                if r.texture(new):
                    f.setdefault("retex", {})[detail] = new
            elif kind == "rotation" and not {"origin", "axis"} <= set(json.loads(detail)):
                f["rotation"] = True   # BTA's angled models often give only an angle, and Minecraft refuses the whole model
            elif kind == "particle":
                f.setdefault("textures", {})["particle"] = "minecraft:block/gray_concrete"
            elif kind == "file":
                r.texture(detail)
            elif kind == "model":
                r.model(detail)
        r.fixes = {k: v for k, v in r.fixes.items() if v}
        r.cache.clear()
    for path in sorted({n for n in r.names["bta"] if n.startswith("assets/jta/models/") and n.endswith(".json")} | {p for p in r.assets if p.startswith("assets/jta/models/")}):
        try:
            j = r.json(path)
        except ValueError:
            continue
        if isinstance(j, dict) and any(isinstance(e.get("rotation"), dict) and not {"origin", "axis"} <= set(e["rotation"]) for e in j.get("elements", [])):
            r.fixes.setdefault(path, {})["rotation"] = True
            r.cache.pop(path, None)
    final = []
    r.unresolved = set()   # only what the baker would still miss counts (a fallback that worked is not a problem)
    for ms in uses.values():
        for m in ms:
            bake(r, m, final)
    for kind, path, detail in final:
        r.unresolved.add(f"{kind} {path} {detail}")
    broken = sorted({n for n, ms in uses.items() for m in ms if any(i for i in [None])})
    for name in uses:
        if name in reg or name in registered_states:
            continue
        d = json.loads(bta.read(f"assets/jta/blockstates/{name}.json"))
        ms = [m.lower() for m in models_of(d)]
        blocks[name] = {"props": props_of(d), "box": box(r, ms[0]) if ms else None}
        key = "block.jta." + name.replace("/", ".")   # Util.makeDescriptionId turns '/' into '.'
        if key not in bta_lang:
            lang[key] = title(name)
    out = {
        "bta": {"file": Path(bta_pin["path"]).name, "sha1": bta_pin["hashes"]["sha1"]},
        "legacy": {"file": legacy_pin["path"], "sha1": legacy_pin["hashes"]["sha1"]},
        "blocks": blocks,
        "assets": dict(sorted(r.assets.items())),
        "fixes": dict(sorted(r.fixes.items())),
        "state_models": state_models,
        "unresolved": sorted(r.unresolved),
    }
    return out, lang, broken


def dump(o):
    return json.dumps(o, indent=None, separators=(",", ":"), ensure_ascii=False, sort_keys=False).replace('},"', '},\n"') + "\n"


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    a = ap.parse_args()
    out, lang, broken = build()
    if a.check:
        if OUT.read_text() != dump(out) or LANG.read_text() != json.dumps(lang, indent=1) + "\n":
            sys.exit("BTA completion recipe is stale: rerun scripts/bta_completion/build_recipe.py")
        print("BTA completion recipe matches the pinned jars")
    else:
        OUT.parent.mkdir(parents=True, exist_ok=True); LANG.parent.mkdir(parents=True, exist_ok=True)
        OUT.write_text(dump(out)); LANG.write_text(json.dumps(lang, indent=1) + "\n")
        kinds = {}
        for v in out["assets"].values():
            k = next(k for k in ("copy", "clone", "rotate", "json", "own", "lower") if k in v)
            kinds[k] = kinds.get(k, 0) + 1
        print(f"blocks {len(out['blocks'])}, assets {kinds}, fixes {len(out['fixes'])}, unresolved {len(out['unresolved'])}")
        for u in out["unresolved"]:
            print("  unresolved", u)
