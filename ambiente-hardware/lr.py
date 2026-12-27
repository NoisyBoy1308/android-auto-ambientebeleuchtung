# Lochraster-Plan: Daten + Prüfung + SVG (Bestückungsseite / Lötseite)
import sys
COLS, ROWS = 24, 30
COLN = 'ABCDEFGHIJKLMNOPQRSTUVWX'
def H(c, r): return f'{COLN[c]}{r+1}'

# ---------- Bauteil-Pins: (c,r) -> (bauteil, pinname, netz)
pins = {}
def P(c, r, part, name, net):
    assert (c, r) not in pins, ((c, r), part, name, pins.get((c, r)))
    assert 0 <= c < COLS and 0 <= r < ROWS, (c, r, part)
    pins[(c, r)] = (part, name, net)

# U3 LM2596 – Anschlusspunkte
P(1, 1, 'U3', 'OUT−', '–'); P(1, 7, 'U3', 'OUT+', '+5V'); P(15, 1, 'U3', 'IN−', 'GND'); P(15, 7, 'U3', 'IN+', '+12V')
P(20, 1, 'J1', '−', 'GND'); P(22, 1, 'J1', '+', '+12V')
P(23, 3, 'S1', 'a', '+12V'); P(23, 4, 'S1', 'b', 'S1R1')
P(23, 5, 'R1', '1', 'S1R1'); P(23, 6, 'R1', '2', 'R1U1')
P(23, 7, 'U1', '1', 'R1U1'); P(22, 7, 'U1', '2', 'GND'); P(22, 10, 'U1', '3', 'GND'); P(23, 10, 'U1', '4', 'ZUEND')
nanoL = ['TX1','RX0','RST','GND','D2','D3','D4','D5','D6','D7','D8','D9','D10','D11','D12']
nanoR = ['VIN','GND','RST','5V','A7','A6','A5','A4','A3','A2','A1','A0','REF','3V3','D13']
netN = {'GND': 'GND', 'D4': 'ZUEND', 'D6': 'D6', 'D7': 'D7', '5V': '+5V'}
for i in range(15):
    P(17, 15+i, 'A1', nanoL[i], netN.get(nanoL[i], '–'))
    P(23, 15+i, 'A1', nanoR[i], netN.get(nanoR[i], '–') if nanoR[i] != 'GND' else '–')
espL = ['RST','SVP','IO26','IO18','IO19','IO23','IO5','3V3','TCK','SD3']
espR = ['TXD','RXD','IO22','IO21','IO17','IO16','GND','VCC','TDO','SD0']
netE = {'IO26':'DIN1r','IO18':'DIN2r','IO19':'DIN3r','IO23':'DIN4r','IO22':'IO22','GND':'GND_SW','VCC':'+5V'}
for i in range(10):
    P(1, 20+i, 'A2', espL[i], netE.get(espL[i], '–')); P(10, 20+i, 'A2', espR[i], netE.get(espR[i], '–'))
P(16, 15, 'U2', '1', 'R2U2'); P(16, 14, 'U2', '2', 'GND'); P(13, 14, 'U2', '3', 'GND_SW'); P(13, 15, 'U2', '4', 'IO22')
P(16, 20, 'R2', '1', 'R2U2'); P(16, 24, 'R2', '2', 'D7')
P(13, 23, 'R3', '1', 'D6'); P(13, 27, 'R3', '2', 'GATE')
P(13, 28, 'Q1', 'G', 'GATE'); P(14, 28, 'Q1', 'D', 'GND_SW'); P(15, 28, 'Q1', 'S', 'GND')
P(13, 29, 'R4', '1', 'GATE'); P(14, 29, 'R4', '2', 'GND')
for k, c in enumerate([0, 3, 6, 9]):
    P(c, 10, f'J{k+2}', '+5V', '+5V'); P(c, 11, f'J{k+2}', 'DIN', f'DIN{k+1}'); P(c, 12, f'J{k+2}', 'GND', 'GND_SW')
    P(c+1, 11, f'R{k+5}', '1', f'DIN{k+1}'); P(c+1, 15, f'R{k+5}', '2', f'DIN{k+1}r')

# kind: 'w' isolierter Draht (darf andere kreuzen), 'b' Lötbrücke zwischen Nachbarlöchern
wires = [
 ('+12V','w',[(22,1),(22,0),(15,0),(14,0),(14,7),(15,7)]),
 ('+12V','w',[(22,1),(23,1),(23,3)]),
 ('S1R1','b',[(23,4),(23,5)]),
 ('R1U1','b',[(23,6),(23,7)]),
 ('GND','w',[(20,1),(20,2),(19,2),(19,18),(17,18)]),
 ('GND','w',[(16,7),(22,7)]),
 ('GND','w',[(16,7),(16,1),(15,1)]),
 ('GND','w',[(22,7),(22,10)]),
 ('GND','w',[(15,28),(15,13),(19,13)]),
 ('GND','b',[(16,14),(16,13)]),
 ('GND','w',[(14,29),(15,29),(15,28)]),
 ('ZUEND','w',[(23,10),(23,11),(20,11),(20,21),(17,21)]),
 ('D7','b',[(16,24),(17,24)]),
 ('R2U2','w',[(16,20),(16,15)]),
 ('D6','w',[(17,23),(13,23)]),
 ('GATE','b',[(13,27),(13,28)]),
 ('GATE','b',[(13,28),(13,29)]),
 ('IO22','w',[(13,15),(11,15),(11,22),(10,22)]),
 ('+5V','w',[(1,7),(1,10)]),
 ('+5V','w',[(0,10),(3,10)]), ('+5V','w',[(3,10),(6,10)]), ('+5V','w',[(6,10),(9,10)]),
 ('+5V','w',[(8,10),(8,27),(10,27)]),
 ('+5V','w',[(9,10),(9,9),(21,9),(21,17),(22,17),(22,18),(23,18)]),
 ('GND_SW','w',[(0,12),(3,12)]), ('GND_SW','w',[(3,12),(6,12)]), ('GND_SW','w',[(6,12),(9,12)]),
 ('GND_SW','w',[(9,12),(12,12),(12,26),(10,26)]),
 ('GND_SW','b',[(12,14),(13,14)]),
 ('GND_SW','w',[(14,28),(14,26),(12,26)]),
 ('DIN1r','w',[(1,15),(2,15),(2,22),(1,22)]),
 ('DIN2r','w',[(4,15),(4,16),(3,16),(3,23),(1,23)]),
 ('DIN3r','w',[(7,15),(7,17),(4,17),(4,24),(1,24)]),
 ('DIN4r','w',[(10,15),(10,18),(5,18),(5,25),(1,25)]),
]
for k, c in enumerate([0, 3, 6, 9]):
    wires.append((f'DIN{k+1}', 'b', [(c, 11), (c+1, 11)]))

def same_net_joints():
    import collections
    seen=collections.defaultdict(set)
    for i,(net,k,pts) in enumerate(wires):
        for c in cells(pts): seen[(c,net)].add(i)
    return sorted({c for (c,net),ws in seen.items() if len(ws)>1 and c not in pins})

def cells(pts):
    out = []
    for (c1, r1), (c2, r2) in zip(pts, pts[1:]):
        assert c1 == c2 or r1 == r2, pts
        n = max(abs(c2-c1), abs(r2-r1))
        for i in range(n+1):
            t = (c1 + (c2-c1)*i//n if n else c1, r1 + (r2-r1)*i//n if n else r1)
            if not out or out[-1] != t: out.append(t)
    return out

def check():
    probs=[]; occ={}  # cell -> list of (wireidx, net, endpoint?)
    for i,(net,k,pts) in enumerate(wires):
        cs=cells(pts)
        for j,c in enumerate(cs):
            end = j in (0,len(cs)-1)
            corner = c in pts
            if c in pins and not end:
                if pins[c][2]!=net: probs.append(f'Draht {net} läuft über Pin {pins[c][:2]} bei {H(*c)}')
            if end and c in pins and pins[c][2]!=net: probs.append(f'Draht {net} endet an fremdem Pin {pins[c]} {H(*c)}')
            occ.setdefault(c,[]).append((i,net,end))
    cross=[]
    for c,lst in occ.items():
        nets={n for _,n,_ in lst}
        if len(nets)>1:
            # verschiedene Netze im selben Loch: nur erlaubt, wenn keiner dort endet (Kreuzung)
            if any(e for _,_,e in lst) : probs.append(f'Netze {nets} treffen sich in {H(*c)}')
            else: cross.append(c)
    # Endpunkte ohne Pin müssen auf anderem Draht gleichen Netzes liegen
    for i,(net,k,pts) in enumerate(wires):
        for c in (pts[0],pts[-1]):
            if c not in pins:
                if not any(n==net and ii!=i for ii,n,_ in occ[c]): probs.append(f'Loses Ende {net} {H(*c)}')
    # Konnektivität je Netz
    import collections
    par={}
    def f(x):
        par.setdefault(x,x)
        while par[x]!=x: par[x]=par[par[x]]; x=par[x]
        return x
    def u(a,b): par[f(a)]=f(b)
    for i,(net,k,pts) in enumerate(wires):
        cs=cells(pts)
        for c in cs: u(('w',i),(net,c)) if True else None
    # Zellen gleichen Netzes verbinden nur an Endpunkten/Pins; vereinfachend: Zelle+Netz
    groups=collections.defaultdict(set)
    for c,(part,name,net) in pins.items():
        if net in ('–',): continue
        groups[net].add(f((net,c)))
    for net,g in groups.items():
        if len(g)>1: probs.append(f'Netz {net} nicht verbunden ({len(g)} Gruppen)')
    return probs, cross
if __name__=='__main__':
    p,c=check(); print('\n'.join(p) or 'keine Fehler'); print('Kreuzungen:', [H(*x) for x in c])

# ===================== Zeichnen =====================
COL = {'+12V':'#e07a00','+5V':'#d62828','GND':'#222222','GND_SW':'#1f5fbf','ZUEND':'#c99700','D7':'#2a9d3a','R2U2':'#2a9d3a',
       'D6':'#8e44ad','GATE':'#8e44ad','IO22':'#0f9b9b','S1R1':'#e07a00','R1U1':'#c99700',
       'DIN1':'#8d5524','DIN2':'#8d5524','DIN3':'#8d5524','DIN4':'#8d5524','DIN1r':'#b5651d','DIN2r':'#b5651d','DIN3r':'#b5651d','DIN4r':'#b5651d'}
def render(view, scale_px):
    loet = view == 'loet'
    Pp = scale_px
    bw, bh = 70/2.54*Pp, 90/2.54*Pp
    mx, my = (70-23*2.54)/2/2.54*Pp, (90-29*2.54)/2/2.54*Pp
    BX, BY = 70, 120
    def X(c): return BX + mx + ((COLS-1-c) if loet else c)*Pp
    def Y(r): return BY + my + r*Pp
    S=[]; a=S.append
    def T(x,y,t,size=9,anchor='middle',w='400',c='#111'):
        a(f'<text x="{x:.1f}" y="{y:.1f}" font-size="{size}" text-anchor="{anchor}" font-weight="{w}" fill="{c}">{t}</text>')
    def rect(c1,r1,c2,r2,fill='none',stroke='#333',sw=1.4,rx=3,dash=None,op=1):
        x1,x2=sorted((X(c1),X(c2))); y1,y2=Y(r1),Y(r2)
        d=f' stroke-dasharray="{dash}"' if dash else ''
        a(f'<rect x="{x1:.1f}" y="{y1:.1f}" width="{x2-x1:.1f}" height="{y2-y1:.1f}" rx="{rx}" fill="{fill}" stroke="{stroke}" stroke-width="{sw}" opacity="{op}"{d}/>')
    W,Hh=794,1123
    a(f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{Hh}" viewBox="0 0 {W} {Hh}" font-family="Helvetica, Arial, sans-serif">')
    title = 'Lötseite (Unterseite, gespiegelt) – Drähte' if loet else 'Bestückungsseite (Oberseite) – Bauteile'
    T(40,50,'Testplatine Ambiente – Lochraster 70 × 90 mm',18,'start','700')
    T(40,72,title + ' · Maßstab 2:1 · Raster 2,54 mm (24 × 30 Löcher)',11,'start',c='#555')
    # Platine
    a(f'<rect x="{BX}" y="{BY}" width="{bw:.1f}" height="{bh:.1f}" rx="6" fill="#f3ecd8" stroke="#8a7a50" stroke-width="1.5"/>')
    # Koordinaten
    for c in range(COLS): T(X(c), BY-6, COLN[c], 8.5, c='#666')
    for r in range(ROWS): T(BX-8, Y(r)+3, str(r+1), 8.5, 'end', c='#666')
    # Löcher
    for c in range(COLS):
        for r in range(ROWS):
            a(f'<circle cx="{X(c):.1f}" cy="{Y(r):.1f}" r="{Pp*0.2:.1f}" fill="#fff" stroke="#c8b98a" stroke-width="1"/>')
    op_parts = 0.35 if loet else 1
    # Bauteil-Umrisse
    def label(c,r,t,size=10,w='700',col='#111'): T(X(c),Y(r),t,size,'middle',w,col)
    if True:
        rect(-0.45,-0.45,16.45,8.45,'#5b8bd0' if not loet else 'none','#2c4f86',1.6,4,op=0.25 if not loet else 0.6)
        label(8,3.4,'U3 LM2596',12); label(8,4.6,'Modul mit 4 Stiften/Drähten',9,'400')
        label(8,5.6,'IN rechts, OUT links',9,'400')
        rect(19.3,-0.35,22.7,2.0,'#2e8b57' if not loet else 'none','#1d5e3a',1.4,2,op=0.35 if not loet else 0.6)
        label(21,2.75,'J1 12 V',9)
        rect(22.6,2.6,23.4,4.4,'none','#333',1.2,2,op=op_parts); label(21.9 if not loet else 21.9,3.8,'S1',9)
        rect(21.6,6.6,23.4,10.4,'#333' if not loet else 'none','#111',1.2,2,op=0.85 if not loet else 0.5)
        label(22.5,8.9,'U1',9,'700','#fff' if not loet else '#111')
        # Nano
        rect(16.45,13.5,23.55,30.5,'#2b6cb0' if not loet else 'none','#1a4a80',1.6,4,op=0.22 if not loet else 0.55)
        label(20,22,'A1',13); label(20,23.2,'Arduino Nano',10,'400'); label(20,30.1,'USB',9,'700','#1a4a80')
        # ESP
        rect(-0.7,16.8,11.7,32.2,'#16324f' if not loet else 'none','#0e2236',1.6,4,op=0.2 if not loet else 0.55)
        label(5.5,18.3,'A2 ESP32 D1 Mini',11); label(5.5,19.2,'(Antenne oben)',8.5,'400'); label(5.5,31.9,'USB-C',9,'700','#0e2236')
        T(X(0),Y(31.1),'äußere Reihe frei',8,'middle',c='#555')
        # U2
        rect(12.6,13.6,16.4,15.4,'#333' if not loet else 'none','#111',1.2,2,op=0.85 if not loet else 0.5)
        label(14.5,14.8,'U2',9,'700','#fff' if not loet else '#111')
        # Pin-1-Marken
        for (c,r) in ((23,7),(16,15)):
            a(f'<circle cx="{X(c):.1f}" cy="{Y(r):.1f}" r="{Pp*0.42:.1f}" fill="none" stroke="#e00" stroke-width="1.6"/>')
        # Widerstände liegend
        for nm,(c,r1,r2) in {'R2':(16,20,24),'R3':(13,23,27),'R5':(1,11,15),'R6':(4,11,15),'R7':(7,11,15),'R8':(10,11,15)}.items():
            rect(c-0.28,r1+0.75,c+0.28,r2-0.75,'#d9c39a' if not loet else 'none','#7a6a40',1.2,3,op=1 if not loet else 0.5)
            lft = nm in ('R2','R3')
            sgn = (-1 if lft else 1) * (1 if not loet else -1)
            T(X(c)+sgn*Pp*0.45,Y((r1+r2)/2)+3,nm,8.5,'start' if sgn>0 else 'end','700')
        # Widerstände stehend
        for nm,(c1,r1,c2,r2) in {'R1':(23,5,23,6),'R4':(13,29,14,29)}.items():
            rect(min(c1,c2)-0.35,min(r1,r2)-0.35,max(c1,c2)+0.35,max(r1,r2)+0.35,'#d9c39a' if not loet else 'none','#7a6a40',1.2,5,op=1 if not loet else 0.5)
        T(X(22.2) if not loet else X(22.2),Y(5.6)+3,'R1',8.5,'end' if not loet else 'start','700')
        T(X(13.5),Y(30.0)+4,'R4',8.5,'middle','700')
        # Q1
        rect(12.4,27.55,15.6,28.45,'#444' if not loet else 'none','#111',1.2,1,op=0.85 if not loet else 0.5)
        T(X(15.9) if not loet else X(15.9),Y(28)+3,'Q1',9,'start' if not loet else 'end','700')
        # LED-Stecker
        for k,c in enumerate([0,3,6,9]):
            rect(c-0.4,9.6,c+0.4,12.4,'#222' if not loet else 'none','#111',1.2,1,op=0.8 if not loet else 0.5)
            T(X(c),Y(9.25),f'J{k+2}',8.5,'middle','700')
    # Drähte
    halo = '#f3ecd8'
    order = sorted(range(len(wires)), key=lambda i: wires[i][1]=='b')
    for i in order:
        net,k,pts = wires[i]
        col = COL.get(net,'#555')
        d=' '.join(f'{X(c):.1f},{Y(r):.1f}' for c,r in pts)
        if loet:
            a(f'<polyline points="{d}" fill="none" stroke="{halo}" stroke-width="7" stroke-linejoin="round" stroke-linecap="round"/>')
            if k=='b':
                a(f'<polyline points="{d}" fill="none" stroke="#999" stroke-width="6" stroke-linecap="round"/>')
                a(f'<polyline points="{d}" fill="none" stroke="{col}" stroke-width="3" stroke-linecap="round"/>')
            else:
                a(f'<polyline points="{d}" fill="none" stroke="{col}" stroke-width="3" stroke-linejoin="round" stroke-linecap="round"/>')
        else:
            a(f'<polyline points="{d}" fill="none" stroke="{col}" stroke-width="1.6" stroke-dasharray="4 3" opacity="0.55"/>')
    # Lötpunkte (Pins + Verbindungspunkte)
    import collections
    ends=collections.Counter()
    for net,k,pts in wires:
        for c in (pts[0],pts[-1]): ends[(c,net)]+=1
        for c in cells(pts)[1:-1]: ends[(c,net)]+=0
    junc=set()
    for net,k,pts in wires:
        for c in (pts[0],pts[-1]):
            if c not in pins: junc.add(c)
    junc |= set(same_net_joints())
    for (c,r),(part,name,net) in pins.items():
        col = '#b87333'
        a(f'<circle cx="{X(c):.1f}" cy="{Y(r):.1f}" r="{Pp*0.27:.1f}" fill="{col}" stroke="#7a4a1f" stroke-width="1"/>')
    for (c,r) in junc:
        a(f'<circle cx="{X(c):.1f}" cy="{Y(r):.1f}" r="{Pp*0.22:.1f}" fill="#111"/>')
    # Pin-Beschriftung (Module) auf Lötseite
    if loet:
        for (c,r),(part,name,net) in pins.items():
            if part in ('A1','A2') and net!='–':
                dx = Pp*0.45
                side = 'start'
                if part=='A1' and c==17: side='end' if not loet else 'start'
                x = X(c) + (dx if side=='start' else -dx)
                T(x, Y(r)+3, name, 7.5, side, '700', '#000')
        for (c,r),(part,name,net) in pins.items():
            if part in ('U3','J1'):
                T(X(c), Y(r)-Pp*0.45, name, 7.5, 'middle','700')
    else:
        for (c,r),(part,name,net) in pins.items():
            if part in ('U3',) :
                T(X(c)+(Pp*0.5 if c<8 else -Pp*0.5), Y(r)+3, name, 8, 'start' if c<8 else 'end','700','#13294b')
            if part=='U1' or part=='U2':
                pass
    # Legende
    ly = BY + bh + 30
    items=[('+12V','+12 V'),('+5V','+5 V'),('GND','GND'),('GND_SW','GND_SW (geschaltet)'),('ZUEND','Zündung → D4'),('D7','D7 → U2'),('D6','D6 → Q1'),('IO22','U2 → IO22'),('DIN1r','LED-Daten')]
    for n,(net,t) in enumerate(items):
        x = 40 + (n%5)*150; y = ly + (n//5)*20
        a(f'<line x1="{x}" y1="{y}" x2="{x+26}" y2="{y}" stroke="{COL[net]}" stroke-width="3.5"/>'); T(x+32,y+4,t,9.5,'start')
    y = ly + 50
    if loet:
        notes=['Ansicht von unten (gespiegelt): Buchstaben laufen von rechts nach links.',
               'Isolierte Drähte; wo sich Drähte kreuzen, nicht verlöten. Schwarzer Punkt = Lötverbindung zweier Drähte.',
               'Grau umrandet = Lötbrücke zwischen Nachbarlöchern. Kupferpunkte = Bauteil-Pins.']
    else:
        notes=['Rote Kreise: Pin 1 der Optokoppler (Punkt/Kerbe). Q1: Beschriftung zeigt nach unten (G links, D Mitte, S rechts).',
               'Nano und ESP32 auf Buchsenleisten stecken (zum Flashen abnehmbar). ESP32: nur die inneren Reihen bestücken.',
               'Vor dem Löten Pinbeschriftung des ESP32 mit Blatt 2 vergleichen (RST-Reihe links, TXD-Reihe rechts, USB unten).']
    for i,t in enumerate(notes): T(40,y+i*15,'• '+t,9.5,'start')
    T(W-40,Hh-24,f'Blatt {2 if loet else 1}/4 · Stand 26.12.2026',8.5,'end',c='#666')
    a('</svg>')
    return '\n'.join(S)
