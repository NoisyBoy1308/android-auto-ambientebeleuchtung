"""Ambiente Rev2 – Platine erzeugen (KiCad 7, pcbnew-Python).
Ausgabe: rev2.kicad_pcb (unverdrahtet). Routing danach mit Freerouting.
Koordinaten in mm, Ursprung oben links, x nach rechts, y nach unten."""
import sys, pcbnew
from pcbnew import FromMM as MM, VECTOR2I

OUT = sys.argv[1]
LIB = '/usr/share/kicad/footprints/'
W, H = 69.0, 80.0

b = pcbnew.BOARD()
ds = b.GetDesignSettings()
ds.SetCopperLayerCount(2)
nets = {}

def net(name):
    if name not in nets:
        n = pcbnew.NETINFO_ITEM(b, name); b.Add(n); nets[name] = n
    return nets[name]

def place(lib, name, ref, value, x, y, rot=0, pins=None, lcsc=None, side_text=None):
    fp = pcbnew.FootprintLoad(LIB + lib + '.pretty', name)
    fp.SetReference(ref); fp.SetValue(value)
    fp.SetPosition(VECTOR2I(MM(x), MM(y)))
    if rot: fp.SetOrientationDegrees(rot)
    b.Add(fp)
    for p in fp.Pads():
        n = (pins or {}).get(p.GetNumber())
        if n: p.SetNet(net(n))
    if lcsc: fp.SetProperty('LCSC', lcsc)
    fp.Value().SetVisible(False)
    t = fp.Reference(); t.SetTextSize(VECTOR2I(MM(0.8), MM(0.8))); t.SetTextThickness(MM(0.13))
    return fp

def text(s, x, y, size=1.0, layer=pcbnew.F_SilkS, rot=0):
    t = pcbnew.PCB_TEXT(b); t.SetText(s); t.SetLayer(layer)
    t.SetPosition(VECTOR2I(MM(x), MM(y))); t.SetTextSize(VECTOR2I(MM(size), MM(size)))
    t.SetTextThickness(MM(size * 0.15))
    if rot: t.SetTextAngleDegrees(rot)
    b.Add(t)

def line(x1, y1, x2, y2, layer=pcbnew.Edge_Cuts, w=0.1):
    s = pcbnew.PCB_SHAPE(b); s.SetShape(pcbnew.SHAPE_T_SEGMENT); s.SetLayer(layer)
    s.SetStart(VECTOR2I(MM(x1), MM(y1))); s.SetEnd(VECTOR2I(MM(x2), MM(y2))); s.SetWidth(MM(w)); b.Add(s)

def pigtail(ref, x, y, names, vertical, label, lcsc_note=None):
    """3 Lötpads für ein JST-SM-Kabel und zwei Löcher für einen Kabelbinder (Zugentlastung).
    vertical=True: Pads untereinander, Löcher rechts (Kabel geht nach rechts weg)
    vertical=False: Pads nebeneinander, Löcher oben (Kabel geht nach oben weg)"""
    fp = pcbnew.FOOTPRINT(b); fp.SetReference(ref); fp.SetValue(label)
    fp.SetPosition(VECTOR2I(MM(x), MM(y))); b.Add(fp)
    for i, n in enumerate(names):
        p = pcbnew.PAD(fp); p.SetNumber(str(i + 1)); p.SetAttribute(pcbnew.PAD_ATTRIB_PTH)
        p.SetShape(pcbnew.PAD_SHAPE_RECT if i == 0 else pcbnew.PAD_SHAPE_CIRCLE)
        p.SetSize(VECTOR2I(MM(2.1), MM(2.1))); p.SetDrillSize(VECTOR2I(MM(1.2), MM(1.2)))
        p.SetLayerSet(pcbnew.PAD.PTHMask())
        off = (i - 1) * 2.54
        fp.Add(p)
        p.SetPos0(VECTOR2I(0, MM(off)) if vertical else VECTOR2I(MM(off), 0))
        p.SetPosition(VECTOR2I(MM(x), MM(y + off)) if vertical else VECTOR2I(MM(x + off), MM(y)))
        p.SetNet(net(n))
    for s in (-1, 1):
        h = pcbnew.PAD(fp); h.SetNumber(''); h.SetAttribute(pcbnew.PAD_ATTRIB_NPTH)
        h.SetShape(pcbnew.PAD_SHAPE_CIRCLE); h.SetSize(VECTOR2I(MM(2.3), MM(2.3))); h.SetDrillSize(VECTOR2I(MM(2.3), MM(2.3)))
        h.SetLayerSet(pcbnew.PAD.UnplatedHoleMask())
        fp.Add(h)
        h.SetPos0(VECTOR2I(MM(4.3), MM(s * 3.4)) if vertical else VECTOR2I(MM(s * 3.4), MM(-4.3)))
        h.SetPosition(VECTOR2I(MM(x + 4.3), MM(y + s * 3.4)) if vertical else VECTOR2I(MM(x + s * 3.4), MM(y - 4.3)))
    fp.Reference().SetVisible(False); fp.Value().SetVisible(False)
    return fp

def hole(x, y, ref):
    fp = pcbnew.FootprintLoad(LIB + 'MountingHole.pretty', 'MountingHole_3.2mm_M3')
    fp.SetPosition(VECTOR2I(MM(x), MM(y))); fp.SetReference(ref); fp.Reference().SetVisible(False); fp.Value().SetVisible(False); b.Add(fp)

R0603 = ('Resistor_SMD', 'R_0603_1608Metric')
C0603 = ('Capacitor_SMD', 'C_0603_1608Metric')
C0805 = ('Capacitor_SMD', 'C_0805_2012Metric')

# ------------------------------------------------------------------ Umriss, Befestigung
for a, c in [((0, 0), (W, 0)), ((W, 0), (W, H)), ((W, H), (0, H)), ((0, H), (0, 0))]:
    line(*a, *c)
for i, (x, y) in enumerate([(3.5, 3.5), (W - 3.5, 3.5), (3.5, H - 3.5), (W - 3.5, 25.0)]):
    hole(x, y, f'H{i + 1}')

# ------------------------------------------------------------------ Eingang 12 V
pigtail('J1', 16.0, 7.0, ['VIN', 'GND', 'IGN'], False, '12V GND ZUEND')
text('12V', 13.3, 9.4, 0.8); text('GND', 16.0, 9.4, 0.8); text('ZÜ', 18.7, 9.4, 0.8)
text('J1 Eingang', 16.0, 0.9, 0.8)
place('Fuse', 'Fuse_1812_4532Metric', 'F1', '1.5A PTC', 13.46, 12.8, 270, {'1': 'VIN', '2': 'VINF'}, 'C52748007')
place('Diode_SMD', 'D_SMA', 'D1', 'SS34', 13.46, 19.3, 90, {'1': 'V12', '2': 'VINF'}, 'C8678')        # Verpolschutz
place('Diode_SMD', 'D_SMB', 'D2', 'SMBJ20A', 8.6, 19.3, 90, {'1': 'V12', '2': 'GND'}, 'C151922')     # Überspannung

# ------------------------------------------------------------------ Schaltregler 12 V → 5 V (abschaltbar)
# U2 um 180° gedreht: Anschlüsse rechts (x 38,15), Kühlfahne links
place('Package_TO_SOT_SMD', 'TO-263-5_TabPin3', 'U2', 'LM2596S-5.0', 30.5, 17.0, 180,
      {'1': 'V12', '2': 'SW', '3': 'GND', '4': '+5V', '5': 'ONOFF'}, 'C347421')
place('Capacitor_SMD', 'CP_Elec_8x10', 'C1', '100uF 35V', 38.6, 28.0, 270, {'1': 'V12', '2': 'GND'}, 'C371251')
place(*C0805, 'C2', '1uF 50V', 32.4, 26.1, 270, {'1': 'V12', '2': 'GND'}, 'C28323')
place('Diode_SMD', 'D_SMA', 'D3', 'SS34', 45.0, 20.6, 270, {'1': 'SW', '2': 'GND'}, 'C8678')
place('Inductor_SMD', 'L_12x12mm_H6mm', 'L1', '33uH 3A', 54.0, 14.0, 0, {'1': 'SW', '2': '+5V'}, 'C9400')
place('Capacitor_SMD', 'CP_Elec_10x10', 'C3', '1000uF 10V', 53.4, 27.4, 180, {'1': '+5V', '2': 'GND'}, 'C165632')
place(*R0603, 'R2', '47k', 37.0, 8.6, 0, {'1': 'V12', '2': 'ONOFF'}, 'C25819')                       # ON/OFF: hoch = aus
place('Package_TO_SOT_SMD', 'SOT-23', 'Q1', '2N7002', 41.4, 8.4, 180, {'1': 'EN', '2': 'GND', '3': 'ONOFF'}, 'C8545')
place(*R0603, 'R3', '100k', 44.4, 9.2, 90, {'1': 'EN', '2': 'GND'}, 'C25803')

# ------------------------------------------------------------------ Dauer-5 V für den Nano
place('Package_TO_SOT_SMD', 'SOT-89-3', 'U4', '78L05', 19.0, 28.0, 180, {'1': '+5VN', '2': 'GND', '3': 'V12'}, 'C347258')
place(*C0805, 'C4', '1uF 50V', 23.6, 26.4, 0, {'1': 'V12', '2': 'GND'}, 'C28323')
place(*C0805, 'C5', '1uF 50V', 23.6, 29.8, 0, {'1': '+5VN', '2': 'GND'}, 'C28323')

# ------------------------------------------------------------------ Arduino Nano (Sockel, USB unten)
nanoL = ['TX1', 'RX0', 'RST', 'GND', 'D2', 'D3', 'D4', 'D5', 'D6', 'D7', 'D8', 'D9', 'D10', 'D11', 'D12']
nanoR = ['VIN', 'GND', 'RST', '5V', 'A7', 'A6', 'A5', 'A4', 'A3', 'A2', 'A1', 'A0', 'REF', '3V3', 'D13']
nmap = {'GND': 'GND', 'D4': 'ZUEND', 'D6': 'EN', 'D7': 'SIG', '5V': '+5VN'}
NX, NY = 9.0, 36.0
place('Connector_PinSocket_2.54mm', 'PinSocket_1x15_P2.54mm_Vertical', 'A1', 'Nano L', NX, NY, 0,
      {str(i + 1): nmap.get(n) for i, n in enumerate(nanoL)})
place('Connector_PinSocket_2.54mm', 'PinSocket_1x15_P2.54mm_Vertical', 'A2', 'Nano R', NX + 15.24, NY, 0,
      {str(i + 1): nmap.get(n) for i, n in enumerate(nanoR)})
for i, n in enumerate(nanoL): text(n, NX - 2.9, NY + i * 2.54, 0.8) if n in nmap or n == 'TX1' else None
text('Arduino Nano', NX + 7.62, NY + 38.5, 1.0); text('USB', NX + 7.62, NY + 40.2, 0.8)

# Zündeingang: PC817 → Nano D4 (LOW = Zündung an)
place(*R0603, 'R1', '2.2k', 16.6, 35.6, 0, {'1': 'IGN', '2': 'OPTA'}, 'C4190')
place('Diode_SMD', 'D_SOD-123', 'D4', '1N4148W', 16.6, 38.4, 0, {'1': 'OPTA', '2': 'GND'}, 'C81598')
place('Package_DIP', 'SMDIP-4_W9.53mm', 'U1', 'PC817C', 16.62, 47.0, 90, {'1': 'OPTA', '2': 'GND', '3': 'GND', '4': 'ZUEND'}, 'C3025164')
# Zündsignal Nano D7 → ESP32 GPIO22 (zieht auf Masse = Zündung an, wie bisher der Optokoppler)
place('Package_TO_SOT_SMD', 'SOT-23', 'Q2', '2N7002', 16.0, 61.0, 0, {'1': 'SIG', '2': 'GND', '3': 'IO22'}, 'C8545')
place(*R0603, 'R4', '100k', 19.5, 61.0, 90, {'1': 'SIG', '2': 'GND'}, 'C25803')

# ------------------------------------------------------------------ ESP32 D1 Mini (Sockel nur innere Reihen, USB unten)
espL = ['RST', 'SVP', 'IO26', 'IO18', 'IO19', 'IO23', 'IO5', '3V3', 'TCK', 'SD3']
espR = ['TXD', 'RXD', 'IO22', 'IO21', 'IO17', 'IO16', 'GND', 'VCC', 'TDO', 'SD0']
emap = {'IO26': 'D26', 'IO18': 'D18', 'IO19': 'D19', 'IO23': 'D23', '3V3': '3V3', 'IO22': 'IO22', 'GND': 'GND', 'VCC': '+5V'}
EX, EY = 31.5, 43.0
place('Connector_PinSocket_2.54mm', 'PinSocket_1x10_P2.54mm_Vertical', 'A3', 'ESP L', EX, EY, 0,
      {str(i + 1): emap.get(n) for i, n in enumerate(espL)})
place('Connector_PinSocket_2.54mm', 'PinSocket_1x10_P2.54mm_Vertical', 'A4', 'ESP R', EX + 22.86, EY, 0,
      {str(i + 1): emap.get(n) for i, n in enumerate(espR)})
text('ESP32 D1 Mini', EX + 11.43, EY + 26.5, 1.0); text('USB', EX + 11.43, EY + 28.2, 0.8)
place(*R0603, 'R5', '10k', 36.0, 63.0, 0, {'1': 'IO22', '2': '3V3'}, 'C25804')

# Pegelwandler 3,3 V → 5 V für die LED-Daten
place('Package_SO', 'SOIC-14_3.9x8.7mm_P1.27mm', 'U3', 'SN74AHCT125', 42.0, 52.0, 0,
      {'1': 'GND', '2': 'D26', '3': 'Y1', '4': 'GND', '5': 'D18', '6': 'Y2', '7': 'GND',
       '8': 'Y3', '9': 'D19', '10': 'GND', '11': 'Y4', '12': 'D23', '13': 'GND', '14': '+5V'}, 'C155176')
place(*C0603, 'C6', '100nF', 42.0, 46.0, 0, {'1': '+5V', '2': 'GND'}, 'C14663')
for i, (y, yn, dn) in enumerate([(47.0, 'Y1', 'DIN1'), (49.5, 'Y2', 'DIN2'), (52.0, 'Y3', 'DIN3'), (54.5, 'Y4', 'DIN4')]):
    place(*R0603, f'R{6 + i}', '330', 49.0, y, 0, {'1': yn, '2': dn}, 'C23138')

# ------------------------------------------------------------------ LED-Ausgänge (rechter Rand)
names = ['K1 Fußraum', 'K2 Türen', 'K3 Dashboard', 'K4 Mittelkonsole']
for i, yc in enumerate([36.0, 48.0, 60.0, 72.0]):
    pigtail(f'J{2 + i}', 62.3, yc, ['+5V', f'DIN{i + 1}', 'GND'], True, names[i])
    text('+5V', 59.3, yc - 2.54, 0.8); text('DIN', 59.3, yc, 0.8); text('GND', 59.3, yc + 2.54, 0.8)
    text(names[i].split(' ')[0], 67.9, yc, 0.8, rot=90)
place(*C0603, 'C7', '100nF', 57.6, 41.0, 90, {'1': '+5V', '2': 'GND'}, 'C14663')
place(*C0603, 'C8', '100nF', 57.6, 65.0, 90, {'1': '+5V', '2': 'GND'}, 'C14663')

text('Ambiente Rev2', 34.0, 77.5, 1.2)
text('12/2026', 34.0, 79.0 - 0.1, 0.8)

PADS = {f'{fp.GetReference()}.{p.GetNumber()}': p for fp in b.GetFootprints() for p in fp.Pads() if p.GetNumber()}
def P(k):
    q = PADS[k].GetPosition(); return (pcbnew.ToMM(q.x), pcbnew.ToMM(q.y))
def track(netname, pts, w, layer=pcbnew.F_Cu):
    pts = [P(p) if isinstance(p, str) else p for p in pts]
    for (x1, y1), (x2, y2) in zip(pts, pts[1:]):
        t = pcbnew.PCB_TRACK(b); t.SetStart(VECTOR2I(MM(x1), MM(y1))); t.SetEnd(VECTOR2I(MM(x2), MM(y2)))
        t.SetWidth(MM(w)); t.SetLayer(layer); t.SetNet(net(netname)); t.SetLocked(True); b.Add(t)
def via(netname, x, y):
    v = pcbnew.PCB_VIA(b); v.SetPosition(VECTOR2I(MM(x), MM(y))); v.SetWidth(MM(0.8)); v.SetDrill(MM(0.4))
    v.SetLayerPair(pcbnew.F_Cu, pcbnew.B_Cu); v.SetNet(net(netname)); v.SetLocked(True); b.Add(v)

# 12-V-Eingang → Sicherung → Verpolschutz → V12
track('VIN', ['J1.1', 'F1.1'], 1.2)
track('VINF', ['F1.2', 'D1.2'], 1.2)
track('V12', ['D1.1', 'D2.1'], 1.2)
track('V12', ['D1.1', (13.46, 24.3), (32.4, 24.3), 'C2.1'], 1.2)
track('V12', [(32.4, 24.3), (37.6, 24.3)], 1.2)
track('V12', ['U2.1', (38.6, 20.4), 'C1.1'], 1.2)
track('V12', [(20.95, 24.3), 'U4.3'], 0.8)
track('V12', ['U4.3', 'C4.1'], 0.6)
track('+5VN', ['U4.1', 'C5.1'], 0.6)
# Schaltknoten kurz und breit: U2 → D3 → L1
track('SW', ['U2.2', 'D3.1'], 1.2)
track('SW', ['D3.1', 'L1.1'], 1.5)
# Ausgang: L1 → C3
track('+5V', ['L1.2', (58.95, 22.0), (57.4, 23.5), 'C3.1'], 1.5)
# Ein/Aus-Steuerung
track('ONOFF', ['U2.5', (39.6, 13.6), (40.46, 12.7), 'Q1.3'], 0.4)
track('ONOFF', ['R2.2', 'Q1.3'], 0.4)

import json
pads = {f'{fp.GetReference()}.{p.GetNumber()}': (round(pcbnew.ToMM(p.GetPosition().x), 3), round(pcbnew.ToMM(p.GetPosition().y), 3))
        for fp in b.GetFootprints() for p in fp.Pads() if p.GetNumber()}
json.dump(pads, open(OUT + '.pads.json', 'w'), indent=0)
pcbnew.SaveBoard(OUT, b)
print('ok', len(list(b.GetFootprints())), 'Footprints,', len(nets), 'Netze')
