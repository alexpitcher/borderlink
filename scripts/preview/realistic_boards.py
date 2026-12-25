#!/usr/bin/env python3
"""Design previews of the second-generation station boards (nothing is built): each board is drawn whole, as the one picture the block would show.

    python3 scripts/preview/realistic_boards.py     # writes build/preview/realistic/*.png (git-ignored)

All artwork is original and drawn here with the repository's own fonts; the services are invented sample data. `distance.png` compares how the
same picture looks far away when it is sampled without mipmaps (how the script-drawn projector boards are drawn) and with them (the block).
"""
import json
import os
import subprocess
import sys

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "build", "preview", "realistic")
FONT = os.path.join(ROOT, "assets-src", "fonts", "Barlow-SemiBold.ttf")
SS = 2                      # supersampling
PX = 200                    # picture pixels per block

# time, destination, via / calling points, platform, status, operator, number
UK = [
    ("14:33", "Glasgow Central", ["Warrington Bank Quay", "Wigan North Western", "Preston", "Lancaster", "Carlisle", "Glasgow Central"], "5", "board", "Avanti West Coast"),
    ("14:36", "Northampton", ["Watford Junction", "Leighton Buzzard", "Bletchley", "Milton Keynes Central", "Wolverton", "Northampton"], "9", "board", "London Northwestern"),
    ("14:40", "Manchester Piccadilly", ["Milton Keynes Central", "Stoke-on-Trent", "Stockport", "Manchester Piccadilly"], "13", "ready", "Avanti West Coast"),
    ("14:43", "Birmingham New Street", ["Coventry", "Birmingham Intl", "Birmingham New Street"], "", "late:14:51", "Avanti West Coast"),
    ("14:46", "Tring", ["Harrow & Wealdstone", "Watford Junction", "Hemel Hempstead", "Berkhamsted", "Tring"], "", "cancelled", "London Northwestern"),
]
UK_MORE = [("14:49", "Crewe", "", "On time"), ("14:53", "Milton Keynes Central", "", "On time"), ("15:00", "Edinburgh", "", "On time"), ("15:03", "Liverpool Lime Street", "", "Exp 15:09"),
           ("15:07", "Holyhead", "", "On time"), ("15:10", "Watford Junction", "", "On time"), ("15:13", "Birmingham New Street", "", "On time")]


class Pic:
    def __init__(self, w, h, bg):
        self.w, self.h = w, h
        self.im = Image.new("RGB", (w * SS, h * SS), bg)
        self.d = ImageDraw.Draw(self.im)

    def rect(self, x, y, w, h, c, r=0):
        box = [x * SS, y * SS, (x + w) * SS - 1, (y + h) * SS - 1]
        self.d.rounded_rectangle(box, r * SS, fill=c) if r else self.d.rectangle(box, fill=c)

    def outline(self, x, y, w, h, c, t, r=0):
        self.d.rounded_rectangle([x * SS, y * SS, (x + w) * SS - 1, (y + h) * SS - 1], r * SS, outline=c, width=t * SS)

    def text(self, s, x, y, size, c, align="l", maxw=None):
        f = ImageFont.truetype(FONT, size * SS)
        while maxw and f.getlength(s) > maxw * SS and size > 8:
            size -= 1
            f = ImageFont.truetype(FONT, size * SS)
        w = f.getlength(s)
        self.d.text((x * SS - (w if align == "r" else w / 2 if align == "c" else 0), y * SS), s, font=f, fill=c, anchor="ls")
        return w / SS

    def done(self):
        return self.im.resize((self.w, self.h), Image.LANCZOS)


def uk_concourse():
    """One tall panel per train (time, destination, platform lamp, calling points, operator), then further departures and the clock."""
    W, H = 8 * PX, 3 * PX
    p = Pic(W, H, "#07090c")
    pw, gap = 212, 8
    for i, (t, dest, calls, plat, st, op) in enumerate(UK):
        x = gap + i * (pw + gap)
        colour, line1, line2, ink = {"board": ("#0a8a3c", "Platform", plat, "white"), "ready": ("#1257c4", "Platform", plat, "white"),
                                     "late": ("#f2a900", "Delayed", "Exp " + st[5:], "#111111"), "cancelled": ("#c8102e", "Cancelled", "", "white")}[st.split(":")[0]]
        p.rect(x, 10, pw, H - 20, "#11151b")
        p.rect(x, 10, pw, 112, colour)                                     # the lamp: colour AND words, never colour alone
        if st == "cancelled":
            p.text(line1, x + pw / 2, 78, 36, ink, "c")
        elif st.startswith("late"):
            p.text(line1, x + 12, 50, 26, ink)
            p.text(line2, x + 12, 104, 42, ink)
        else:
            p.text(line1, x + 12, 46, 22, ink)
            p.text(line2, x + 12, 110, 66, ink)
            p.text("Board now" if st == "board" else "Get ready", x + pw - 12, 106, 21, ink, "r")
        p.text(t, x + 12, 176, 50, "white")
        words, lines = dest.split(), [""]
        for w in words:
            if len(lines[-1]) + len(w) > 13 and lines[-1]:
                lines.append("")
            lines[-1] = (lines[-1] + " " + w).strip()
        for k, l in enumerate(lines[:2]):
            p.text(l, x + 12, 212 + k * 31, 29, "white", maxw=pw - 24)
        p.rect(x + 12, 258, pw - 24, 2, "#4a5563")
        if st == "cancelled":
            p.text("This train will", x + 12, 292, 20, "#d5dbe3")
            p.text("not run today", x + 12, 318, 20, "#d5dbe3")
        else:
            p.text("Calling at", x + 12, 284, 17, "#9fb0c3")
            for k, c in enumerate(calls[:8]):
                p.text(c, x + 12, 312 + k * 27, 20, "white", maxw=pw - 24)
        p.text(op, x + 12, H - 24, 17, "#9fb0c3", maxw=pw - 24)
    x = gap + 5 * (pw + gap)
    w = W - x - gap
    p.rect(x, 10, w, H - 20, "#11151b")
    p.rect(x, 10, w, 112, "#1b222b")
    p.text("14:30", x + w / 2, 92, 78, "white", "c")
    p.text("Further departures", x + 16, 164, 31, "white")
    p.text("Expected", x + w - 16, 164, 17, "#9fb0c3", "r")
    for k, (t, d, _, s) in enumerate(UK_MORE):
        y = 182 + k * 57
        p.rect(x, y, w, 55, "#1b222b" if k % 2 == 0 else "#11151b")
        p.text(t, x + 16, y + 38, 27, "white")
        p.text(d, x + 100, y + 38, 26, "white", maxw=w - 230)
        p.text(s, x + w - 16, y + 38, 22, "#f2a900" if s.startswith("Exp") else "#d5dbe3", "r")
    return p.done()


# Classic 5x7 matrix, five columns per character, bit 0 at the top (ASCII 32..122)
M57 = bytes.fromhex(
    "0000000000" "00005f0000" "0007000700" "147f147f14" "242a7f2a12" "2313086462" "3649552250" "0005030000" "001c224100" "0041221c00" "14083e0814" "08083e0808"
    "0050300000" "0808080808" "0060600000" "2010080402" "3e5149453e" "00427f4000" "4261514946" "2141454b31" "1814127f10" "2745454539" "3c4a494930" "0171090503"
    "3649494936" "064949291e" "0036360000" "0056360000" "0814224100" "1414141414" "0041221408" "0201510906" "324979413e" "7e1111117e" "7f49494936" "3e41414122"
    "7f4141221c" "7f49494941" "7f09090901" "3e4149497a" "7f0808087f" "00417f4100" "2040413f01" "7f08142241" "7f40404040" "7f020c027f" "7f0408107f" "3e4141413e"
    "7f09090906" "3e4151215e" "7f09192946" "4649494931" "01017f0101" "3f4040403f" "1f2040201f" "3f4038403f" "6314081463" "0708700807" "6151494543" "007f414100"
    "0204081020" "0041417f00" "0402010204" "4040404040" "0001020400" "2054545478" "7f48444438" "3844444420" "384444487f" "3854545418" "087e090102" "0c5252523e"
    "7f08040478" "00447d4000" "2040443d00" "7f10284400" "00417f4000" "7c04180478" "7c08040478" "3844444438" "7c14141408" "081414187c" "7c08040408" "4854545420"
    "043f444020" "3c4040207c" "1c2040201c" "3c4030403c" "4428102844" "0c5050503c" "4464544c44")


def uk_led():
    """The amber matrix board: every lit dot is a real dot on a black louvred panel."""
    dw, dh, s = 240, 120, 5
    grid = set()

    def put(t, x, y, align="l"):
        if align == "r":
            x -= len(t) * 6 - 1
        for ch in t:
            i = (ord(ch) - 32) * 5
            for cx in range(5):
                for b in range(7):
                    if M57[i + cx] >> b & 1:
                        grid.add((x + cx, y + b))
            x += 6
    put("Time  Destination", 3, 3), put("Plat", 184, 3, "r"), put("Expected", 237, 3, "r")
    rows = [("14:33", "Glasgow Central", "5", "On time"), ("14:36", "Northampton", "9", "On time"), ("14:40", "Manchester Piccadilly", "13", "On time"),
            ("14:43", "Birmingham New St", "", "14:51"), ("14:46", "Tring", "", "Cancelled"), ("14:49", "Crewe", "7", "On time"), ("14:53", "Milton Keynes Central", "10", "On time")]
    for k, (t, d, pl, e) in enumerate(rows):
        y = 17 + k * 12
        put(t, 3, y), put(d, 39, y), put(pl, 184, y, "r"), put(e, 237, y, "r")
    put("Page 1 of 2", 3, 109), put("14:30:25", 237, 109, "r")
    im = Image.new("RGB", (dw * s * SS, dh * s * SS), "#0a0a09")
    d = ImageDraw.Draw(im)
    k = s * SS
    for y in range(dh):
        for x in range(dw):
            on = (x, y) in grid
            q = 0.6 if on else 2.6
            d.ellipse([x * k + q, y * k + q, x * k + k - q, y * k + k - q], fill="#ffb000" if on else "#1c1a14")
    return im.resize((dw * s, dh * s), Image.LANCZOS)


def fra():
    W, H = 4 * PX * 3 // 2, 2 * PX * 3 // 2
    p = Pic(W, H, "#0b2a6b")
    p.rect(0, 0, W, 78, "#071d4e")
    p.text("Départs", 24, 56, 46, "white")
    p.text("Departures", 214, 56, 26, "#a9c3f5")
    p.outline(W - 158, 14, 136, 50, "white", 3, 6)
    p.text("14:30", W - 90, 54, 40, "white", "c")
    rows = [("TGV INOUI", "6231", "14:36", "Lyon Part-Dieu", "Le Creusot · Mâcon", "D", ""), ("TER", "17755", "14:41", "Dijon", "Melun · Sens · Montbard", "7", ""),
            ("TGV LYRIA", "9773", "14:47", "Genève", "Bourg-en-Bresse · Bellegarde", "", "Retard 10 min"), ("OUIGO", "7807", "14:52", "Marseille", "Avignon TGV · Aix TGV", "", ""),
            ("TGV INOUI", "6177", "15:00", "Nice", "Toulon · Cannes · Antibes", "", ""), ("INTERCITÉS", "5971", "15:04", "Nevers", "Montargis · Cosne", "M", "Supprimé")]
    rh = (H - 78) / len(rows)
    for k, (kind, num, t, dest, via, voie, st) in enumerate(rows):
        y = 78 + k * rh
        p.rect(0, y, W, rh, "#123a8c" if k % 2 == 0 else "#0b2a6b")
        p.text(kind, 24, y + 38, 22, "white")
        p.text(num, 24, y + 66, 22, "#a9c3f5")
        p.text(t, 196, y + 58, 46, "#ffd400")
        p.text(dest, 336, y + 44, 38, "white", maxw=520)
        p.text(via, 336, y + 73, 21, "#a9c3f5")
        if st:
            c = "#e4002b" if st == "Supprimé" else "#ff8a00"
            p.rect(836, y + 24, 214, 40, c, 5)
            p.text(st, 943, y + 53, 26, "white" if st == "Supprimé" else "#111111", "c")
        if voie and st != "Supprimé":
            p.outline(W - 112, y + 11, 88, rh - 22, "white", 4, 8)
            p.text(voie, W - 68, y + 62, 46, "white", "c")
    return p.done()


def deu():
    W, H = 4 * PX * 3 // 2, 2 * PX * 3 // 2
    p = Pic(W, H, "#0a2a8c")
    p.text("Abfahrt", 24, 54, 46, "white")
    p.text("Departure", 206, 54, 26, "#c9d4f7")
    p.text("14:30", W - 24, 54, 46, "white", "r")
    for x, s in ((24, "Zeit"), (150, "Zug"), (290, "Über"), (670, "Ziel")):
        p.text(s, x, 92, 21, "#c9d4f7")
    p.text("Gleis", W - 24, 92, 21, "#c9d4f7", "r")
    p.rect(0, 102, W, 3, "white")
    rows = [("14:34", "ICE 693", "Fulda – Kassel-Wilhelmshöhe", "Berlin Hbf", "7", ""), ("14:38", "RE 5", "Darmstadt – Bensheim", "Heidelberg Hbf", "12", "etwa 5 Minuten später"),
            ("14:42", "ICE 121", "Limburg Süd – Siegburg", "Köln Hbf", "18", ""), ("14:50", "IC 2023", "Mainz – Koblenz – Bonn", "Hamburg-Altona", "9", "Heute Gleis 11"),
            ("14:53", "S 8", "Flughafen – Rüsselsheim", "Wiesbaden Hbf", "103", ""), ("15:02", "RB 58", "Hanau – Gelnhausen", "Laufach", "4", "Fahrt fällt aus")]
    rh = (H - 105) / len(rows)
    for k, (t, zug, via, ziel, gl, note) in enumerate(rows):
        y = 105 + k * rh
        if k:
            p.rect(0, y, W, 2, "#5672c9")
        out = note == "Fahrt fällt aus"
        base = y + (38 if note else 53)
        p.text(t, 24, y + 53, 36, "white")
        p.text(zug, 150, y + 53, 27, "white", maxw=130)
        p.text(via, 290, base, 24, "white", maxw=365)
        p.text(ziel, 670, y + 53, 37, "white", maxw=400)
        p.text(gl, W - 24, y + 53, 40, "white", "r")
        if out:
            p.rect(24, y + 40, 82, 3, "white"), p.rect(670, y + 40, 122, 3, "white")
        if note:                                                            # notices are inverted: white panel, blue text
            p.rect(286, y + 47, 290, 29, "white")
            p.text(note, 294, y + 69, 21, "#0a2a8c")
    return p.done()


def on_wall(name, png, w, h):
    """The board in its approved housing: 3-unit casing, one-unit rim, flat screen; the picture fills the footprint less the bezel."""
    b = 1.5
    sides = ("up", "down", "east", "west", "north", "south")
    asp = Image.open(png).width / Image.open(png).height
    sh = min(16 * h - 2 * b, (16 * w - 2 * b) / asp)
    sw = sh * asp
    x, y, X, Y = (16 * w - sw) / 2, (16 * h - sh) / 2, (16 * w + sw) / 2, (16 * h + sh) / 2
    box = lambda f, t, c, **k: dict({"from": f, "to": t, "faces": {s: {"color": c} for s in sides}}, **k)
    rim, wall = [106, 114, 125], [176, 172, 164]
    ex = [box([-10, -14, 3], [16 * w + 10, 16 * h + 8, 5], wall, context=True), box([0, 0, 0], [16 * w, 16 * h, 3], [42, 46, 52]),
          box([x - 1, Y, -1], [X + 1, Y + 1, 0], rim), box([x - 1, y - 1, -1], [X + 1, y, 0], rim), box([x - 1, y, -1], [x, Y, 0], rim), box([X, y, -1], [X + 1, Y, 0], rim),
          {"from": [x, y, -0.1], "to": [X, Y, 0], "emissive": True, "faces": {"north": {"image": png}}}]
    rec = os.path.join(OUT, name + ".json")
    json.dump({"name": name, "parts": [], "extras": ex, "states": {"day": {}}, "views": ["front", "iso_nw"]}, open(rec, "w"))
    out = os.path.join(OUT, name + "_block.png")
    subprocess.run([sys.executable, os.path.join(ROOT, "scripts", "preview", "preview.py"), rec, "--out", out, "--size", "900"], check=True, stdout=subprocess.DEVNULL)


def distance(im):
    """The same picture as it lands on screen far away, then magnified: nearest sample (no mipmaps) against an averaged mip level."""
    rows = [(20, 5), (40, 10)]      # shrink factor: at 1080p and FOV 70 a block is about 771 / distance pixels tall, the picture has 200 per block
    tw = 780
    th = tw * im.height // im.width
    sheet = Image.new("RGB", (tw * 2 + 60, (th + 50) * len(rows) + 60), "#2a2c30")
    d = ImageDraw.Draw(sheet)
    f = ImageFont.truetype(FONT, 24)
    d.text((20, 14), "Without mipmaps (projector today)", font=f, fill="white")
    d.text((tw + 40, 14), "With mipmaps (the block)", font=f, fill="white")
    for k, (blocks, n) in enumerate(rows):
        y = 60 + k * (th + 50)
        small = (im.width // n, im.height // n)
        for j, mode in enumerate((Image.NEAREST, Image.BOX)):
            sheet.paste(im.resize(small, mode).resize((tw, th), Image.NEAREST), (20 + j * (tw + 20), y))
        d.text((20, y + th + 6), f"about {blocks} blocks away, magnified", font=f, fill="#c0c4cc")
    return sheet


def main():
    os.makedirs(OUT, exist_ok=True)
    for name, make, w, h in (("uk_concourse", uk_concourse, 8, 3), ("uk_led", uk_led, 4, 2), ("fra", fra, 4, 2), ("deu", deu, 4, 2)):
        im = make()
        path = os.path.join(OUT, name + ".png")
        im.save(path)
        on_wall(name, path, w, h)
        if name == "uk_concourse":
            distance(im).save(os.path.join(OUT, "distance.png"))
        print(name, im.size)


if __name__ == "__main__":
    main()
