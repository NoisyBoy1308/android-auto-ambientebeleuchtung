import importlib.util
spec=importlib.util.spec_from_file_location('lr','lr.py'); m=importlib.util.module_from_spec(spec); spec.loader.exec_module(m)
H=m.H; pins=m.pins
p1=m.render('top',19.2); p2=m.render('loet',19.2)
NETNAME={'+12V':'+12 V','+5V':'+5 V','GND':'GND','GND_SW':'GND_SW','ZUEND':'Zündung','D7':'D7','R2U2':'R2–U2','D6':'D6','GATE':'Gate Q1','IO22':'IO22','S1R1':'S1–R1','R1U1':'R1–U1'}
def lab(c):
    if c in pins:
        part,name,net=pins[c]; return f'{H(*c)} ({part} {name})'
    return f'{H(*c)} (Verbindungspunkt)'
rows=[]
for net,k,pts in m.wires:
    via=' → '.join(H(*p) for p in pts[1:-1])
    rows.append((NETNAME.get(net, net.replace('r','').replace('DIN','DIN ')+(' (ESP)' if net.endswith('r') else '')), 'Brücke' if k=='b' else 'Draht', lab(pts[0]), lab(pts[-1]), via))
order=['+12 V','S1–R1','R1–U1','GND','Zündung','+5 V','GND_SW','D7','R2–U2','D6','Gate Q1','IO22']
rows.sort(key=lambda r:(order.index(r[0]) if r[0] in order else 99, r[0]))
tr=''.join(f'<tr><td><b>{a}</b></td><td>{b}</td><td>{c}</td><td>{d}</td><td>{e}</td></tr>' for a,b,c,d,e in rows)
parts=[('U3','LM2596-Modul','Anschlüsse B2 (OUT−, frei), B8 (OUT+), P2 (IN−), P8 (IN+)'),
('J1','Schraubklemme 2-pol. 5,08 mm','U2 (−), W2 (+)'),
('S1','Stiftleiste 2-pol. → Kippschalter','X4, X5'),
('R1','2,2 kΩ stehend','X6, X7'),
('U1','PC817','Pin 1 X8 · 2 W8 · 3 W11 · 4 X11'),
('A1','Arduino Nano auf Buchsenleisten 15-pol.','Spalten R und X, Zeilen 16–30, USB unten'),
('A2','ESP32 D1 Mini auf Buchsenleisten 10-pol.','Spalten B und K, Zeilen 21–30, USB unten'),
('U2','PC817','Pin 1 Q16 · 2 Q15 · 3 N15 · 4 N16'),
('R2','1 kΩ liegend','Q21, Q25'),
('R3','100 Ω liegend','N24, N28'),
('Q1','IRLZ44N stehend, Schrift nach unten','G N29 · D O29 · S P29'),
('R4','10 kΩ stehend','N30, O30'),
('J2–J5','Stiftleiste 3-pol. (+5V / DIN / GND_SW)','Spalten A, D, G, J, Zeilen 11–13'),
('R5–R8','330 Ω liegend','Spalten B, E, H, K, Zeilen 12 und 16'),]
tp=''.join(f'<tr><td><b>{a}</b></td><td>{b}</td><td>{c}</td></tr>' for a,b,c in parts)
html=f'''<!DOCTYPE html><html lang="de"><head><meta charset="utf-8"><style>
@page {{ size:A4 portrait; margin:0 }} body {{ margin:0; font-family:Helvetica,Arial,sans-serif; color:#111 }}
.page {{ width:210mm; height:297mm; overflow:hidden; page-break-after:always; box-sizing:border-box; position:relative }}
.page svg {{ width:210mm; height:297mm; display:block }}
.p3 {{ padding:12mm 12mm }} h1 {{ font-size:16pt; margin:0 0 2mm }} h2 {{ font-size:11pt; color:#1f5fbf; margin:4mm 0 1.5mm }}
table {{ border-collapse:collapse; width:100%; font-size:7.6pt }} td,th {{ border:0.5pt solid #aaa; padding:0.9mm 1.4mm; text-align:left; vertical-align:top }}
th {{ background:#eef3fb }} ul {{ font-size:8.5pt; margin:1mm 0; padding-left:5mm }} li {{ margin-bottom:0.8mm }}
.foot {{ position:absolute; right:12mm; bottom:8mm; font-size:8pt; color:#666 }}
</style></head><body>
<div class="page">{p1}</div><div class="page">{p2}</div>
<div class="page p3"><h1>Testplatine – Bestückung und Drahtliste</h1>
<p style="font-size:8.5pt;margin:0">Lochbezeichnung wie auf Blatt 1 (Bestückungsseite): Buchstabe = Spalte von links (A–X), Zahl = Zeile von oben (1–30).</p>
<h2>Bestückung</h2><table><tr><th>Ref.</th><th>Bauteil</th><th>Löcher</th></tr>{tp}</table>
<h2>Hinweise</h2><ul>
<li><b>Korrigiert:</b> IN+ liegt unten rechts (P8), IN− oben rechts (P2) – auf derselben Seite wie OUT+ bzw. OUT−. Die erste Fassung hatte IN+ und IN− vertauscht.</li>
<li>LM2596: OUT− ist im Modul mit IN− verbunden und wird nicht verdrahtet. Ausgang vor dem Einbau auf 5,0 V einstellen.</li>
<li>C1 (1000 µF) entfällt auf der Testplatine: Das LM2596-Modul hat bereits einen Ausgangselko. Im Auto C1 direkt an die Streifen.</li>
<li>Kreuzungen (isoliert, nicht verlöten): T10, P24, V12, M16, I13, I19.</li>
<li>ESP32 D1 Mini: Pinbelegung vor dem Löten mit der Beschriftung auf dem Board vergleichen. Erwartet: RST-Reihe (RST, SVP, IO26, IO18, IO19, IO23, IO5, 3V3) links, TXD-Reihe (TXD, RXD, IO22, IO21, IO17, IO16, GND, VCC) rechts, USB-C unten.</li>
</ul><div class="foot">Blatt 3/4 · Stand 26.12.2026</div></div>
<div class="page p3"><h1>Drähte und Brücken</h1>
<p style="font-size:8.5pt;margin:0 0 2mm">Lochbezeichnung wie Blatt 1. „Verbindungspunkt“ = dort zwei Drähte gleichen Netzes verlöten.<br><b>Wichtig – diese Kreuzungen gleichen Netzes müssen verlötet sein (schwarzer Punkt im Plan):</b> {', '.join(H(*c) for c in m.same_net_joints())}</p>
<table><tr><th>Netz</th><th>Art</th><th>Von</th><th>Nach</th><th>über (Ecken)</th></tr>{tr}</table>
<div class="foot">Blatt 4/4 · Stand 26.12.2026</div></div></body></html>'''
open('/home/user/ambiente-hardware/lochraster.html','w').write(html)
