"""A tiny box-model DSL that writes Blockbench ``.bbmodel`` files (the editable source of truth).

``scripts/export_assets.py`` converts those into Minecraft block-model JSON; this module is only the *authoring*
side (used to create/regenerate the initial models in code). Units are 1/16 block, authored for FACING=NORTH.
"""
import base64
import io
import json
import uuid


FACES = ("north", "east", "south", "west", "up", "down")
NS = uuid.UUID("0b0a4b1d-70b1-4d3e-9a55-0000b0bde211")  # fixed namespace -> reproducible element ids


def face_size(frm, to, face):
    dx, dy, dz = (to[0] - frm[0]), (to[1] - frm[1]), (to[2] - frm[2])
    return {"north": (dx, dy), "south": (dx, dy), "east": (dz, dy), "west": (dz, dy), "up": (dx, dz), "down": (dx, dz)}[face]


class Model:
    def __init__(self, name, sheet):
        self.name = name
        self.sheet = sheet
        self.resolution = sheet.size
        self.elements = []
        self.groups = {}
        self.options = {}

    def box(self, name, frm, to, region="steel", faces=None, fit=(), rot=None, group=None, tint=None):
        """Add a cuboid.

        ``region`` is the default material region for all faces; ``faces`` maps a face name to another region.
        Faces named in ``fit`` stretch their region over the whole face; the rest crop it (keeps texel density).
        ``tint`` = a Minecraft tint index applied to every emitted face (the item's colour handler supplies the colour).
        ``rot`` = (axis, angle, origin) with angle in multiples of 22.5 up to 45, as Minecraft requires.
        """
        faces = faces or {}
        spec = {}
        for f in FACES:
            r = faces.get(f, region)
            if r is None:
                continue  # no face emitted (hidden)
            spec[f] = (r, f in fit or r not in MATERIALS)
        if rot is not None and rot[1] not in (-45, -22.5, 0, 22.5, 45):
            raise ValueError("Minecraft element rotation must be -45..45 in 22.5 steps")
        self.elements.append({"name": name, "from": list(frm), "to": list(to), "faces": spec, "rot": rot, "group": group, "tint": tint})
        return self

    # ---- uv ---------------------------------------------------------------------------------------------
    def uv(self, el, face):
        region, fit = el["faces"][face]
        u, v, w, h = self.sheet.regions[region]
        fw, fh = face_size(el["from"], el["to"], face)
        if fit:
            return [u, v, u + w, v + h]
        return [u, v, u + min(fw, w), v + min(fh, h)]

    # ---- output -----------------------------------------------------------------------------------------
    def to_bbmodel(self, texture_name):
        buf = io.BytesIO()
        self.sheet.img.save(buf, format="PNG", optimize=False)
        data = base64.b64encode(buf.getvalue()).decode("ascii")
        elements, outliner = [], []
        for el in self.elements:
            uid = str(uuid.uuid5(NS, self.name + "/" + el["name"]))
            faces = {}
            for f in FACES:
                if f in el["faces"]:
                    u = [round(c * self.sheet.tpu, 3) for c in self.uv(el, f)]
                    faces[f] = {"uv": u, "texture": 0}
                    if el.get("tint") is not None:
                        faces[f]["tint"] = el["tint"]
                else:
                    faces[f] = {"uv": [0, 0, 0, 0], "texture": None}
            e = {
                "name": el["name"], "box_uv": False, "rescale": False, "locked": False, "light_emission": 0,
                "render_order": "default", "allow_mirror_modeling": True,
                "from": el["from"], "to": el["to"], "autouv": 0, "color": 0,
                "origin": list(el["rot"][2]) if el["rot"] else [0, 0, 0],
                "faces": faces, "type": "cube", "uuid": uid,
            }
            if el["rot"]:
                axis, angle, _ = el["rot"]
                e["rotation"] = [angle if axis == "x" else 0, angle if axis == "y" else 0, angle if axis == "z" else 0]
            elements.append(e)
            outliner.append(uid)
        doc = {
            "meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False},
            "name": self.name, "parent": "", "ambientocclusion": True, "front_gui_light": False,
            "visible_box": [1, 1, 0], "variable_placeholders": "", "variable_placeholder_buttons": [],
            "timeline_setups": [], "unhandled_marked_faces": [],
            "resolution": {"width": self.resolution, "height": self.resolution},
            "borderlink": dict(self.options, texture=texture_name, units="1/16 block, authored FACING=NORTH"),
            "elements": elements, "outliner": outliner,
            "textures": [{
                "path": "", "name": texture_name + ".png", "folder": "block", "namespace": "borderlink", "id": "0",
                "particle": True, "render_mode": "default", "render_sides": "auto", "frame_time": 1,
                "frame_order_type": "loop", "frame_interpolate": False, "visible": True, "internal": True,
                "saved": True, "uuid": str(uuid.uuid5(NS, self.name + "/texture")),
                "source": "data:image/png;base64," + data,
            }],
        }
        return doc

    def write_bbmodel(self, path, texture_name):
        with open(path, "w", encoding="utf-8") as f:
            json.dump(self.to_bbmodel(texture_name), f, indent=1, sort_keys=False)
            f.write("\n")


# Material regions are cropped to the face (keeps texel density); every other region is a detail and is stretched.
MATERIALS = {"steel", "graphite", "rubber", "steel_dark", "graphite_light", "cap_top"}
