"""The HS2 nose livery as vector regions traced over Hitachi Rail's render (reference only: the render is not in the repository).
Coordinates are in a 1400x1300 grid over a crop of the 1280x960 version of the render; render() rasterises them at 1920x1440."""
from PIL import Image, ImageDraw

DARK, WHITE, NAVY, BLUE, LAMP, CHIN = (20, 26, 38), (232, 235, 240), (22, 30, 56), (24, 62, 164), (250, 252, 255), (12, 14, 22)
SWOOSH = [(1290, 100), (1290, 130), (1270, 220), (1230, 330), (1150, 440), (1050, 540), (930, 620), (800, 690), (680, 760), (560, 810), (440, 845), (330, 862), (230, 860), (190, 845)]
LEFT = [(190, 845), (230, 780), (300, 640), (400, 480), (520, 300), (640, 180), (780, 100), (900, 65), (1000, 55), (1150, 70), (1290, 100)]
BELLY = [(160, 1090), (300, 1105), (450, 1095), (600, 1060), (750, 1000), (900, 940), (1050, 880), (1200, 810), (1400, 700)]
FRONT = [(190, 845), (165, 900), (150, 1000), (160, 1090)]
LAMPS = [(640, 720), (760, 610), (900, 540), (1040, 475), (1010, 500), (900, 590), (760, 690), (710, 705)]
SIL_RIGHT = [(1400, 700), (1400, 1300), (200, 1300), (160, 1200), (160, 1090)]


def render(scale=1920 / 1280):
    k = scale
    P = lambda pts: [((300 + x / 2) * k, (150 + y / 2) * k) for x, y in pts]
    im = Image.new("RGB", (1920, 1440), (0, 0, 0))
    d = ImageDraw.Draw(im)
    d.polygon(P(SWOOSH + [(1400, 100), (1400, 700)] + BELLY[::-1] + FRONT[::-1]), fill=WHITE)             # white shell below the swoosh
    d.polygon(P(BELLY + [(1400, 1300), (200, 1300), (160, 1200), (160, 1090)]), fill=NAVY)                 # navy belly
    d.polygon(P([(160, 1090), (160, 1200), (200, 1300), (700, 1300), (740, 1180), (600, 1060), (450, 1095), (300, 1105)]), fill=CHIN)
    d.polygon(P(LEFT + SWOOSH[::-1]), fill=DARK)                                                           # canopy
    d.line(P(SWOOSH), fill=BLUE, width=int(9 * k))
    d.polygon(P(LAMPS), fill=LAMP)
    return im
