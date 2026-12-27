"""Ambiente Rev2 – Schaltplan als SVG (A4 quer). Netze über Beschriftungen verbunden."""
import sys
out = sys.argv[1]
S = []
def a(x): S.append(x)
INK = '#111'; BLUE = '#1f5fbf'; GREY = '#666'; RED = '#b3261e'
def wire(*pts, c=INK):
    a('<polyline fill="none" stroke="%s" stroke-width="1.5" points="%s"/>' % (c, ' '.join('%s,%s' % p for p in pts)))
def dot(x, y): a(f'<circle cx="{x}" cy="{y}" r="3" fill="{INK}"/>')
def text(x, y, t, size=10, anchor='start', w='400', c=INK):
    a(f'<text x="{x}" y="{y}" font-size="{size}" text-anchor="{anchor}" font-weight="{w}" fill="{c}">{t}</text>')
def net(x, y, t, side='r', c=BLUE):
    """Netzbeschriftung am Leitungsende (side = Richtung, in die die Fahne zeigt)."""
    w = 7 + len(t) * 6.2
    if side == 'r':
        a(f'<polygon points="{x},{y} {x+6},{y-7} {x+w},{y-7} {x+w},{y+7} {x+6},{y+7}" fill="#fff" stroke="{c}" stroke-width="1.2"/>')
        text(x + 6 + (w - 6) / 2, y + 3.5, t, 9, 'middle', '700', c)
    else:
        a(f'<polygon points="{x},{y} {x-6},{y-7} {x-w},{y-7} {x-w},{y+7} {x-6},{y+7}" fill="#fff" stroke="{c}" stroke-width="1.2"/>')
        text(x - 6 - (w - 6) / 2, y + 3.5, t, 9, 'middle', '700', c)
def gnd(x, y):
    wire((x, y), (x, y + 8))
    for dx, dy in ((9, 8), (5.5, 12), (2, 16)):
        a(f'<line x1="{x-dx}" y1="{y+dy}" x2="{x+dx}" y2="{y+dy}" stroke="{INK}" stroke-width="1.6"/>')
def lbl(x, y, ref, val, anchor='start'):
    text(x, y, ref, 9.5, anchor, '700'); text(x, y + 11, val, 9, anchor, c=GREY)
# --- Bauteilsymbole, vertikal (oben y1 → unten y2), Mitte bei x
def R(x, y1, y2, ref, val):
    m = (y1 + y2) / 2; wire((x, y1), (x, m - 14)); wire((x, m + 14), (x, y2))
    a(f'<rect x="{x-5}" y="{m-14}" width="10" height="28" fill="#fff" stroke="{INK}" stroke-width="1.5"/>'); lbl(x + 9, m - 2, ref, val)
def Rh(x1, x2, y, ref, val):
    m = (x1 + x2) / 2; wire((x1, y), (m - 14, y)); wire((m + 14, y), (x2, y))
    a(f'<rect x="{m-14}" y="{y-5}" width="28" height="10" fill="#fff" stroke="{INK}" stroke-width="1.5"/>'); lbl(m, y - 18, ref, val, 'middle')
def C(x, y1, y2, ref, val, pol=False):
    m = (y1 + y2) / 2; wire((x, y1), (x, m - 3)); wire((x, m + 3), (x, y2))
    a(f'<line x1="{x-10}" y1="{m-3}" x2="{x+10}" y2="{m-3}" stroke="{INK}" stroke-width="2"/>')
    if pol:
        a(f'<path d="M{x-10},{m+6} Q{x},{m+1} {x+10},{m+6}" fill="none" stroke="{INK}" stroke-width="2"/>'); text(x - 15, m - 6, '+', 10, 'middle')
    else:
        a(f'<line x1="{x-10}" y1="{m+3}" x2="{x+10}" y2="{m+3}" stroke="{INK}" stroke-width="2"/>')
    lbl(x + 13, m - 2, ref, val)
def D(x, y1, y2, ref, val, kind='', left=False):
    """Diode senkrecht, Kathode oben (y1), Anode unten (y2)."""
    m = (y1 + y2) / 2; wire((x, y1), (x, m - 7)); wire((x, m + 7), (x, y2))
    a(f'<polygon points="{x-7},{m+7} {x+7},{m+7} {x},{m-6}" fill="{INK}"/>')
    a(f'<line x1="{x-8}" y1="{m-7}" x2="{x+8}" y2="{m-7}" stroke="{INK}" stroke-width="1.8"/>')
    if kind == 'z':
        a(f'<polyline points="{x-11},{m-3} {x-8},{m-7}" stroke="{INK}" stroke-width="1.8" fill="none"/><polyline points="{x+8},{m-7} {x+11},{m-11}" stroke="{INK}" stroke-width="1.8" fill="none"/>')
    lbl(x - 13, m - 2, ref, val, 'end') if left else lbl(x + 13, m - 2, ref, val)
def Dh(x1, x2, y, ref, val):
    """Diode waagerecht, Anode links."""
    m = (x1 + x2) / 2; wire((x1, y), (m - 7, y)); wire((m + 7, y), (x2, y))
    a(f'<polygon points="{m-7},{y-7} {m-7},{y+7} {m+6},{y}" fill="{INK}"/>')
    a(f'<line x1="{m+7}" y1="{y-8}" x2="{m+7}" y2="{y+8}" stroke="{INK}" stroke-width="1.8"/>'); lbl(m, y - 18, ref, val, 'middle')
def Lh(x1, x2, y, ref, val):
    m = (x1 + x2) / 2; wire((x1, y), (m - 20, y)); wire((m + 20, y), (x2, y))
    a(f'<path d="M{m-20},{y} a5,5 0 0 1 10,0 a5,5 0 0 1 10,0 a5,5 0 0 1 10,0 a5,5 0 0 1 10,0" fill="none" stroke="{INK}" stroke-width="1.6"/>')
    lbl(m, y - 16, ref, val, 'middle')
def Fh(x1, x2, y, ref, val):
    m = (x1 + x2) / 2; wire((x1, y), (m - 14, y)); wire((m + 14, y), (x2, y))
    a(f'<rect x="{m-14}" y="{y-5}" width="28" height="10" fill="#fff" stroke="{INK}" stroke-width="1.5"/>')
    a(f'<line x1="{m-14}" y1="{y}" x2="{m+14}" y2="{y}" stroke="{INK}" stroke-width="1.2"/>'); lbl(m, y - 18, ref, val, 'middle')
def nmos(x, y, ref, val):
    """N-MOSFET: Gate links (x-24,y), Drain oben (x,y-26), Source unten (x,y+26)."""
    wire((x - 24, y), (x - 10, y)); a(f'<line x1="{x-10}" y1="{y-12}" x2="{x-10}" y2="{y+12}" stroke="{INK}" stroke-width="1.8"/>')
    a(f'<line x1="{x-5}" y1="{y-13}" x2="{x-5}" y2="{y+13}" stroke="{INK}" stroke-width="2.4" stroke-dasharray="7 3.5"/>')
    wire((x - 5, y - 10), (x, y - 10), (x, y - 26)); wire((x - 5, y + 10), (x, y + 10), (x, y + 26)); wire((x - 5, y), (x, y), (x, y + 10))
    a(f'<polygon points="{x-5},{y} {x-1},{y-3} {x-1},{y+3}" fill="{INK}"/>'); lbl(x + 8, y - 2, ref, val)
def box(x, y, w, h, title, sub=''):
    a(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="3" fill="#fafafa" stroke="{INK}" stroke-width="1.6"/>')
    text(x + w / 2, y + 15, title, 11, 'middle', '700')
    if sub: text(x + w / 2, y + 28, sub, 8.5, 'middle', c=GREY)
def pin_l(x, y, t, n=''):
    wire((x - 22, y), (x, y)); text(x + 5, y + 3.5, t, 9)
    if n: text(x - 4, y - 3, n, 7.5, 'end', c=GREY)
def pin_r(x, y, t, n=''):
    wire((x, y), (x + 22, y)); text(x - 5, y + 3.5, t, 9, 'end')
    if n: text(x + 4, y - 3, n, 7.5, c=GREY)
def section(x, y, t): text(x, y, t, 11.5, w='700', c=BLUE)
def frame(x, y, w, h): a(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="6" fill="none" stroke="#c9d4e6" stroke-width="1"/>')

W, H = 1123, 794
a(f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" font-family="Helvetica, Arial, sans-serif">')
a(f'<rect width="{W}" height="{H}" fill="#fff"/><rect x="12" y="12" width="{W-24}" height="{H-24}" fill="none" stroke="{INK}" stroke-width="1.2"/>')
text(28, 40, 'Ambientebeleuchtung – Platine Rev2', 18, w='700')
text(28, 57, 'Gleichnamige Netzbeschriftungen sind verbunden. Alle GND gemeinsam. Bauteilwerte und LCSC-Nummern: siehe Stückliste (bom.csv).', 10, c=GREY)

# ======================= 1 Eingang und Schutz =======================
frame(24, 72, 520, 200); section(36, 92, '1  Eingang 12 V, Schutz')
box(40, 100, 82, 110, 'J1', 'Kabel JST-SM 3p')
pin_r(122, 140, '12V', '1'); pin_r(122, 165, 'GND', '2'); pin_r(122, 190, 'ZÜND', '3')
gnd(150, 165); wire((144, 165), (150, 165)); net(144, 190, 'IGN')
Fh(144, 215, 140, 'F1', 'PTC 1,5 A')
Dh(215, 285, 140, 'D1', 'SS34 Verpolschutz')
wire((285, 140), (510, 140)); net(510, 140, 'V12')
for x in (310, 380, 450): dot(x, 140)
D(310, 140, 230, 'D2', 'SMBJ20A', 'z');
gnd(310, 230)
C(380, 140, 230, 'C1', '100 µF 35 V', True); gnd(380, 230)
C(450, 140, 230, 'C2', '1 µF 50 V'); gnd(450, 230)
text(282, 262, 'D2 begrenzt Spannungsspitzen (Load-Dump) auf ca. 32 V; F1 schützt bei Kurzschluss und Verpolung.', 8.5, 'middle', c=GREY)

# ======================= 2 Schaltregler =======================
frame(556, 72, 543, 270); section(568, 92, '2  Schaltregler 12 V → 5 V (abschaltbar, für ESP32 und LEDs)')
box(700, 110, 130, 130, 'U2 LM2596S-5.0', 'TO-263-5')
pin_l(700, 140, 'VIN', '1'); pin_l(700, 200, 'ON/OFF', '5'); pin_r(830, 140, 'OUT', '2'); pin_r(830, 170, 'FB', '4'); pin_l(700, 225, 'GND', '3')
net(678, 140, 'V12', 'l'); gnd(670, 225); wire((678, 225), (670, 225))
wire((852, 140), (880, 140)); dot(880, 140)
Lh(880, 980, 140, 'L1', '33 µH 3 A'); wire((980, 140), (1070, 140)); net(1070, 140, '+5V')
D(880, 140, 230, 'D3', 'SS34', '')
gnd(880, 230)
dot(1030, 140); C(1030, 140, 230, 'C3', '1000 µF 10 V', True); gnd(1030, 230)
net(852, 170, '+5V')
# ON/OFF-Steuerung
wire((678, 200), (640, 200)); dot(640, 200)
R(640, 125, 200, 'R2', '47 kΩ')
wire((640, 125), (640, 118)); net(640, 118, 'V12', 'l')
wire((640, 200), (640, 240)); nmos(640, 266, 'Q1', '2N7002'); gnd(640, 292)
wire((616, 266), (585, 266)); dot(585, 266); net(585, 266, 'EN', 'l')
R(585, 266, 318, 'R3', '100 kΩ'); gnd(585, 318)
text(700, 312, 'EN (Nano D6) HIGH → Q1 zieht ON/OFF auf GND → Regler an.', 8.5, c=GREY)
text(700, 324, 'EN LOW / Nano aus → R2 zieht ON/OFF hoch → Regler aus (Ruhestrom ≈ 80 µA).', 8.5, c=GREY)

# ======================= 3 Dauer-5 V =======================
frame(24, 284, 520, 120); section(36, 304, '3  Dauer-5 V für den Nano')
box(220, 316, 110, 60, 'U4 78L05', 'SOT-89')
pin_l(220, 340, 'IN', '3'); pin_r(330, 340, 'OUT', '1'); wire((275, 376), (275, 384)); gnd(275, 384); text(281, 372, 'GND 2', 7.5, c=GREY)
wire((198, 340), (130, 340)); net(130, 340, 'V12', 'l'); dot(170, 340); C(170, 340, 384, 'C4', '1 µF'); gnd(170, 384)
wire((352, 340), (460, 340)); net(460, 340, '+5VN'); dot(400, 340); C(400, 340, 384, 'C5', '1 µF'); gnd(400, 384)

# ======================= 4 Zündeingang =======================
frame(24, 416, 520, 158); section(36, 436, '4  Zündeingang (galvanisch getrennt)')
net(46, 470, 'IGN'); wire((72, 470), (100, 470))
Rh(100, 170, 470, 'R1', '2,2 kΩ'); wire((170, 470), (230, 470)); dot(200, 470)
# Optokoppler
a('<rect x="230" y="450" width="120" height="90" rx="3" fill="#fff" stroke="#111" stroke-width="1.5" stroke-dasharray="5 3"/>')
text(290, 445, 'U1 PC817C', 10, 'middle', '700')
wire((230, 470), (258, 470), (258, 485)); wire((258, 505), (258, 520), (230, 520))
a('<polygon points="250,485 266,485 258,500" fill="#111"/><line x1="249" y1="501" x2="267" y2="501" stroke="#111" stroke-width="1.6"/>')
for dy in (487, 497): a(f'<line x1="272" y1="{dy}" x2="286" y2="{dy}" stroke="#111" stroke-width="1.2"/><polygon points="286,{dy-3} 291,{dy} 286,{dy+3}" fill="#111"/>')
a('<line x1="300" y1="480" x2="300" y2="510" stroke="#111" stroke-width="2"/>')
wire((300, 487), (318, 476), (318, 470), (350, 470)); wire((300, 503), (318, 514), (318, 520), (350, 520))
a('<polygon points="318,514 309,512 314,507" fill="#111"/>')
for px, py, t in ((236, 466, '1'), (236, 534, '2'), (344, 466, '4'), (344, 534, '3')): text(px, py, t, 7.5, 'start' if px < 290 else 'end', c=GREY)
wire((230, 520), (200, 520)); dot(200, 520); gnd(200, 540); wire((200, 520), (200, 540))
D(200, 470, 520, 'D4', '1N4148W', '', left=True)  # Anode an GND (unten) – Schutz gegen Rückwärtsspannung
wire((350, 520), (380, 520)); gnd(380, 520)
wire((350, 470), (420, 470)); net(420, 470, 'ZUEND')
text(46, 566, 'Zündung an → LED leuchtet → ZUEND = LOW (interner Pull-up im Nano). D4 schützt die LED vor Verpolung.', 8.5, c=GREY)

# ======================= 5 Arduino Nano =======================
frame(24, 578, 330, 196); section(36, 598, '5  Arduino Nano (Sockel)')
box(150, 610, 120, 150, 'A1/A2 Nano', 'Buchsenleisten 2× 15')
for y, pin, n in ((648, 'D4', 'ZUEND'), (671, 'D6', 'EN'), (694, 'D7', 'SIG')):
    pin_l(150, y, pin); net(128, y, n, 'l')
pin_l(150, 717, '5V'); net(128, 717, '+5VN', 'l')
pin_l(150, 740, 'GND'); gnd(110, 740); wire((128, 740), (110, 740))
text(280, 640, 'Nano-Sketch', 8.5, c=GREY); text(280, 652, 'unverändert', 8.5, c=GREY)

# ======================= 6 Signal an ESP32 =======================
frame(366, 578, 178, 196); section(378, 598, '6  Zündsignal → ESP32')
net(380, 690, 'SIG'); wire((414, 690), (452, 690)); dot(430, 690)
R(430, 690, 750, 'R4', '100 kΩ'); gnd(430, 750)
nmos(476, 690, 'Q2', '2N7002'); gnd(476, 716)
wire((476, 664), (476, 652)); dot(476, 652); wire((476, 652), (496, 652)); net(496, 652, 'IO22')
R(476, 618, 652, 'R5', '10 kΩ')
text(476, 613, '3V3', 9, 'middle', '700', BLUE)

# ======================= 7 ESP32 =======================
frame(556, 354, 200, 420); section(568, 374, '7  ESP32 D1 Mini (Sockel)')
box(640, 390, 100, 250, 'A3/A4 ESP32', '2× 10 (innen)')
for y, pin, n in ((432, 'IO26', 'D26'), (457, 'IO18', 'D18'), (482, 'IO19', 'D19'), (507, 'IO23', 'D23'), (540, 'IO22', 'IO22'), (572, '3V3', '3V3')):
    pin_l(640, y, pin); net(618, y, n, 'l')
pin_l(640, 600, 'VCC'); net(618, 600, '+5V', 'l')
pin_l(640, 625, 'GND'); gnd(600, 625); wire((618, 625), (600, 625))
text(568, 670, 'Firmware unverändert:', 8.5, c=GREY); text(568, 682, 'LED-Daten auf IO26/18/19/23,', 8.5, c=GREY)
text(568, 694, 'Zündsignal auf IO22 (LOW = an).', 8.5, c=GREY)

# ======================= 8 Pegelwandler und LED-Ausgänge =======================
frame(768, 354, 331, 420); section(780, 374, '8  Pegelwandler 3,3 → 5 V, LED-Ausgänge')
box(830, 390, 110, 190, 'U3 74AHCT125', 'SOIC-14, VCC 14 = +5V')
rows = [(432, 'D26', '2', '3', 'DIN1', 'R6', 'J2 K1 Fußraum'), (470, 'D18', '5', '6', 'DIN2', 'R7', 'J3 K2 Türen'),
        (508, 'D19', '9', '8', 'DIN3', 'R8', 'J4 K3 Dashboard'), (546, 'D23', '12', '11', 'DIN4', 'R9', 'J5 K4 Mittelkonsole')]
for y, din, pa, py_, out_, r, j in rows:
    pin_l(830, y, 'A', pa); net(808, y, din, 'l')
    pin_r(940, y, 'Y', py_); Rh(962, 1012, y, r, '330 Ω'); net(1012, y, out_)
text(885, 595, 'OE 1, 4, 10, 13 → GND (immer aktiv)', 8.5, 'middle', c=GREY)
text(885, 607, 'GND 7', 8.5, 'middle', c=GREY)
dot(800, 640); net(790, 640, '+5V', 'l'); wire((790, 640), (900, 640))
C(810, 640, 690, 'C6', '100 nF'); gnd(810, 690)
wire((900, 640), (900, 650)); C(900, 640, 690, 'C7/C8', '100 nF'); gnd(900, 690)
box(960, 625, 120, 110, 'J2 … J5', 'je Kabel JST-SM 3p')
text(1020, 672, '1  +5V', 9, 'middle'); text(1020, 690, '2  DINx', 9, 'middle'); text(1020, 708, '3  GND', 9, 'middle')
text(1020, 750, 'WS2812B: 5 / 47 / 90 / 53 LEDs', 8, 'middle', c=GREY)

text(W - 28, H - 20, 'Ambiente Rev2 · Stand 27.12.2026', 9, 'end', c=GREY)
a('</svg>')
open(out, 'w').write('\n'.join(S))
