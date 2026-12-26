#!/usr/bin/env python3
"""Writes the station boards' generated resources: casing model, blockstates, item icons and models, loot tables, pickaxe tag and names.

    ./gradlew test --tests '*StationBoardTest'      # paints build/station-boards/*.png, which the icons are made from
    python3 scripts/author/station_boards.py
"""
import json
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RES = os.path.join(ROOT, "src", "main", "resources")
A, D = os.path.join(RES, "assets", "borderlink"), os.path.join(RES, "data")
BOARDS = {   # id: English, French, German
    "uk_concourse": ("UK Concourse Board", "Tableau de hall britannique", "Britische Bahnhofstafel"),
    "uk_led": ("UK LED Departure Board", "Afficheur LED britannique", "Britische LED-Abfahrtstafel"),
    "idf_rer": ("Paris RER Platform Screen", "Écran de quai RER", "Pariser RER-Bahnsteiganzeige"),
    "idf_transilien": ("Paris Suburban Departure Board", "Tableau des trains Île-de-France", "Pariser Vorortzug-Abfahrtstafel"),
    "paris_metro": ("Paris Metro LED Sign", "Afficheur LED du métro parisien", "Pariser Metro-LED-Anzeige"),
    "sncf_departures": ("French Departure Board", "Tableau des départs", "Französische Abfahrtstafel"),
    "sncf_arrivals": ("French Arrival Board", "Tableau des arrivées", "Französische Ankunftstafel"),
    "sncf_platform": ("French Platform Screen", "Écran de voie", "Französische Gleisanzeige"),
    "sncf_totem": ("French Departure Totem", "Totem des départs", "Französische Abfahrtsstele"),
    "db_departures": ("German Departure Board", "Tableau des départs allemand", "Abfahrtstafel"),
    "db_arrivals": ("German Arrival Board", "Tableau des arrivées allemand", "Ankunftstafel"),
    "db_platform": ("German Platform Display", "Afficheur de quai allemand", "Zugzielanzeiger"),
    "berlin_sbahn": ("Berlin S-Bahn Platform Display", "Afficheur de quai S-Bahn de Berlin", "S-Bahn-Zugzielanzeiger Berlin"),
    "berlin_ubahn": ("Berlin U-Bahn LED Sign", "Afficheur LED U-Bahn de Berlin", "U-Bahn-LED-Anzeige Berlin"),
}
TEXT = {
    "borderlink.board.no_room": ("This board needs %s × %s free blocks", "Ce tableau a besoin de %s × %s blocs libres", "Diese Tafel braucht %s × %s freie Blöcke"),
    "borderlink.board.settings": ("Station board", "Tableau de gare", "Bahnhofstafel"),
    "borderlink.board.platform": ("Platform", "Voie", "Gleis"),
    "borderlink.board.nearest": ("Nearest", "La plus proche", "Nächstgelegenes"),
    "borderlink.board.announcements": ("Announcements", "Annonces", "Durchsagen"),
    "borderlink.board.say.next_train": ("Next train", "Prochain train", "Nächster Zug"),
    "borderlink.board.say.at_platform": ("Train at the platform", "Train à quai", "Zug am Gleis"),
    "borderlink.board.say.delayed": ("Delays", "Retards", "Verspätungen"),
    "borderlink.board.say.cancelled": ("Cancellations", "Suppressions", "Zugausfälle"),
    "borderlink.board.say.no_trains": ("No departures from this platform", "Aucun départ sur cette voie", "Keine Abfahrten von diesem Gleis"),
    "borderlink.board.volume": ("Volume: %s%%", "Volume : %s %%", "Lautstärke: %s %%"),
    "borderlink.board.quiet": ("Repeat: %s min", "Répétition : %s min", "Wiederholung: %s min"),
}


def dump(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(json.dumps(obj, indent=2, ensure_ascii=False) + "\n")


Image.new("RGBA", (16, 16), (42, 46, 52, 255)).save(os.path.join(A, "textures", "block", "board_casing.png"))
dump(os.path.join(A, "models", "block", "station_board.json"), {
    "ambientocclusion": False, "textures": {"case": "borderlink:block/board_casing", "particle": "borderlink:block/board_casing"},
    "elements": [{"name": "casing", "from": [0, 0, 13], "to": [16, 16, 16],
                  "faces": {f: {"uv": [0, 0, 16, 16], "texture": "#case", **({"cullface": "south"} if f == "south" else {})} for f in ("north", "south", "east", "west", "up", "down")}}]})
for i, (b, names) in enumerate(BOARDS.items()):
    n = "board_" + b
    dump(os.path.join(A, "blockstates", n + ".json"), {"variants": {f"facing={f}": {"model": "borderlink:block/station_board", **({"y": y} if y else {})}
                                                                  for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
    dump(os.path.join(A, "models", "item", n + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "borderlink:item/" + n}})
    dump(os.path.join(D, "borderlink", "loot_tables", "blocks", n + ".json"), {"type": "minecraft:block", "pools": [
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "borderlink:" + n}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    im = Image.open(os.path.join(ROOT, "build", "station-boards", b + ".png")).convert("RGBA")
    k = 60 / max(im.size)
    im = im.resize((round(im.width * k), round(im.height * k)), Image.LANCZOS)
    icon = Image.new("RGBA", (64, 64))
    x, y = (64 - im.width) // 2, (64 - im.height) // 2
    icon.paste((106, 114, 125, 255), (x - 2, y - 2, x + im.width + 2, y + im.height + 2))
    icon.paste(im, (x, y))
    icon.save(os.path.join(A, "textures", "item", n + ".png"))
tag = os.path.join(D, "minecraft", "tags", "blocks", "mineable", "pickaxe.json")
t = json.load(open(tag))
t["values"] += [v for v in ("borderlink:board_" + b for b in BOARDS) if v not in t["values"]]
dump(tag, t)
for i, loc in enumerate(("en_us", "fr_fr", "de_de")):
    p = os.path.join(A, "lang", loc + ".json")
    d = json.load(open(p, encoding="utf-8"))
    d.update({"block.borderlink.board_" + b: v[i] for b, v in BOARDS.items()})
    d.update({k: v[i] for k, v in TEXT.items()})
    dump(p, d)
