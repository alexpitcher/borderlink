"""Fictional, coordinated display artwork for the console design review only."""
from functools import lru_cache
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "assets-src/console-concepts"
INK, FG, MUTED = "#0c1821", "#eef6fa", "#a4b8c6"
LINE, BAND = "#2c414e", "#162a37"
CYAN, GREEN, RED, AMBER = "#67dcea", "#65dfab", "#ff8072", "#ffbe61"
ALERT = "#41262b"


@lru_cache(None)
def font(size):
    return ImageFont.truetype(str(ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"), size * 2)


class Panel:
    def __init__(self, title, info, color=CYAN):
        self.image = Image.new("RGB", (1280, 800), INK)
        self.draw = ImageDraw.Draw(self.image)
        self.box(0, 0, 640, 58, BAND)
        self.text(22, 28, title, 32)
        self.text(618, 29, info, 20, color, "r")
        self.box(0, 58, 640, 60, LINE)

    def box(self, x, y, r, b, fill):
        self.draw.rectangle((x*2, y*2, r*2-1, b*2-1), fill)

    def text(self, x, y, value, size=19, color=FG, align="l"):
        self.draw.text((2*x, 2*y), value, fill=color, font=font(size), anchor=align+"m")

    def rule(self, y):
        self.box(22, y, 618, y+1, LINE)

    def button(self, x, y, width, label, bg=BAND, ink=FG):
        self.box(x, y, x+width, y+40, bg)
        self.text(x+width/2, y+19, label, 20, ink, "m")

    def save(self, name):
        self.image.save(OUT / (name + ".png"))
        return self.image.resize((640, 400), Image.Resampling.LANCZOS)


def register():
    p = Panel("Live register", "14:32:08   /   ARRIVALS")
    for x, label in [(22, "All events"), (142, "Approved"), (256, "Refused"), (354, "Security")]:
        p.text(x, 83, label, 19, CYAN if x == 22 else MUTED)
    p.text(618, 83, "1 of 7    Next  >", 18, MUTED, "r")
    p.rule(104)
    p.box(22, 102, 108, 105, CYAN)
    rows = [("14:32:05", "02", "Entry approved", "T. Brandt"),
            ("14:31:52", "06", "Entry approved", "K. Valenko"),
            ("14:31:36", "03", "Visa expired", "O. Hale"),
            ("14:31:07", "05", "Holder mismatch", "I. Moreau"),
            ("14:30:41", "01", "Entry approved", "M. Castellan"),
            ("14:30:12", "04", "Entry approved", "D. Roke"),
            ("14:29:48", "02", "Entry approved", "A. Pryor")]
    for i, (time, gate, event, holder) in enumerate(rows):
        y = 126 + 39*i
        color = RED if gate == "05" else AMBER if gate == "03" else GREEN
        if gate == "05":
            p.box(0, y-18, 640, y+21, ALERT)
        p.text(22, y, time, 19, MUTED)
        p.text(138, y, "Gate " + gate, 20)
        p.box(254, y-4, 262, y+4, color)
        p.text(276, y, event, 22, FG if color == GREEN else color)
        p.text(618, y, holder, 20, MUTED, "r")
        p.rule(y+20)
    return p.save("register")


def overview():
    p = Panel("Gate control", "AURELIA   /   ARRIVALS")
    p.text(22, 93, "5 available", 32, GREEN)
    p.text(618, 93, "1 incident", 32, RED, "r")
    p.rule(125)
    # The six lane symbols share one approach and exit, rather than six dashboard cards.
    for i in range(6):
        x, alarm = 70 + i*100, i == 4
        color = RED if alarm else GREEN
        if alarm:
            p.box(x-45, 133, x+45, 316, ALERT)
        p.text(x, 156, f"{i+1:02d}", 29, color if alarm else FG, "m")
        for side in (-1, 1):
            a = x + side*29
            p.box(a-5, 189, a+5, 284, LINE)
            p.box(a-5, 202, a+5, 222, color)
            p.box(a-5, 253, a+5, 273, color)
            p.box(a-3, 227, a+3, 248, MUTED)
        if alarm:
            p.box(x-24, 210, x+24, 215, RED)
            p.box(x-24, 259, x+24, 264, RED)
            p.text(x, 235, "!", 31, RED, "m")
        else:
            p.draw.line([(2*x-21, 467), (2*x, 446), (2*x+21, 467)], GREEN, width=7)
            p.box(x-2, 225, x+2, 253, GREEN)
        p.text(x, 300, "HOLD" if alarm else "OPEN", 20, color, "m")
    p.rule(324)
    p.text(22, 360, "Gate 05", 25)
    p.text(156, 360, "Admission paused", 22, RED)
    p.button(454, 341, 164, "Details   >", BAND, CYAN)
    return p.save("overview")


def incident(confirm=False):
    p = Panel("Incident 004", "1 UNACKNOWLEDGED", RED)
    p.text(22, 94, "Holder mismatch", 36, RED)
    p.text(618, 94, "Gate 05", 29, FG, "r")
    p.text(22, 137, "Entry refused    /    14:31:07", 21, MUTED)
    p.text(618, 137, "I. Moreau    /    BOR 0417733", 21, MUTED, "r")
    p.button(22, 174, 287, "Acknowledge", AMBER, INK)
    p.button(323, 174, 295, "Mute console")
    p.rule(238)
    p.text(22, 263, "Gate controls", 23)
    p.text(618, 263, "05   /   Admission paused", 19, MUTED, "r")
    if confirm:
        p.text(22, 305, "Confirm safe reset for Gate 05?", 21, AMBER)
        p.button(22, 337, 287, "Cancel")
        p.button(323, 337, 295, "Confirm safe reset", CYAN, INK)
    else:
        for i, label in enumerate(("Close / suspend", "Maintenance", "Reopen", "Safe reset")):
            p.button(22 + 301*(i % 2), 290 + 48*(i // 2), 295, label, BAND, MUTED if i == 2 else FG)
    return p.save("confirm" if confirm else "incident")


if __name__ == "__main__":
    OUT.mkdir(exist_ok=True)
    images = (register(), overview(), incident())
    incident(True)
    strip = Image.new("RGB", (1952, 416), "#050a0f")
    for i, im in enumerate(images):
        strip.paste(im, (8 + i*648, 8))
    strip.save(OUT / "displays.png")
