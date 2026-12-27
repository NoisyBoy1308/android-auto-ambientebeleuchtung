import sys
out = sys.argv[1]
S = []
def a(x): S.append(x)
INK='#111'; BLUE='#1f5fbf'; GREY='#666'
def wire(*pts, c=INK):
    a('<polyline fill="none" stroke="%s" stroke-width="1.6" points="%s"/>' % (c, ' '.join('%s,%s'%p for p in pts)))
def dot(x,y): a(f'<circle cx="{x}" cy="{y}" r="3.2" fill="{INK}"/>')
def text(x,y,t,size=11,anchor='start',w='400',c=INK,italic=False):
    st=' font-style="italic"' if italic else ''
    a(f'<text x="{x}" y="{y}" font-size="{size}" text-anchor="{anchor}" font-weight="{w}" fill="{c}"{st}>{t}</text>')
def gnd(x,y,label='GND'):
    wire((x,y),(x,y+10))
    a(f'<line x1="{x-10}" y1="{y+10}" x2="{x+10}" y2="{y+10}" stroke="{INK}" stroke-width="1.8"/>')
    a(f'<line x1="{x-6}" y1="{y+14}" x2="{x+6}" y2="{y+14}" stroke="{INK}" stroke-width="1.8"/>')
    a(f'<line x1="{x-2}" y1="{y+18}" x2="{x+2}" y2="{y+18}" stroke="{INK}" stroke-width="1.8"/>')
    if label!='GND': text(x+13,y+18,label,9,c=GREY)
def gndsw(x,y):  # geschaltete Masse: Dreieck
    wire((x,y),(x,y+8))
    a(f'<polygon points="{x-9},{y+8} {x+9},{y+8} {x},{y+20}" fill="none" stroke="{BLUE}" stroke-width="1.8"/>')
    text(x+12,y+19,'GND_SW',9,c=BLUE,w='600')
def flag(x,y,t,c=INK,side='up'):
    if side=='up':
        wire((x,y),(x,y-12)); a(f'<line x1="{x-9}" y1="{y-12}" x2="{x+9}" y2="{y-12}" stroke="{c}" stroke-width="2"/>')
        text(x,y-17,t,10,'middle','700',c)
    elif side=='right':
        a(f'<polygon points="{x},{y} {x+8},{y-8} {x+52},{y-8} {x+52},{y+8} {x+8},{y+8}" fill="#fff" stroke="{c}" stroke-width="1.4"/>')
        text(x+30,y+4,t,9.5,'middle','700',c)
def res_h(x1,x2,y,name,val):
    m=(x1+x2)/2; wire((x1,y),(m-18,y)); wire((m+18,y),(x2,y))
    a(f'<rect x="{m-18}" y="{y-6}" width="36" height="12" fill="#fff" stroke="{INK}" stroke-width="1.6"/>')
    text(m,y-11,name,10,'middle','700'); text(m,y+21,val,10,'middle')
def res_v(x,y1,y2,name,val):
    m=(y1+y2)/2; wire((x,y1),(x,m-18)); wire((x,m+18),(x,y2))
    a(f'<rect x="{x-6}" y="{m-18}" width="12" height="36" fill="#fff" stroke="{INK}" stroke-width="1.6"/>')
    text(x+11,m-2,name,10,w='700'); text(x+11,m+11,val,10)
def box(x,y,w,h,title,sub=''):
    a(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="4" fill="#fafafa" stroke="{INK}" stroke-width="1.8"/>')
    text(x+w/2,y+18,title,12,'middle','700')
    if sub: text(x+w/2,y+32,sub,9.5,'middle',c=GREY)
def pin_l(x,y,t): text(x+6,y+4,t,10)
def pin_r(x,y,t): text(x-6,y+4,t,10,'end')
def opto(x,y,name):   # Box x..x+100, y..y+80; Pins: 1 (x,y+20) 2 (x,y+60) 4 (x+100,y+20) 3 (x+100,y+60)
    a(f'<rect x="{x}" y="{y}" width="100" height="80" rx="3" fill="#fff" stroke="{INK}" stroke-width="1.6" stroke-dasharray="5 3"/>')
    text(x+50,y-6,name+' PC817',11,'middle','700')
    # LED
    wire((x,y+20),(x+28,y+20),(x+28,y+32)); wire((x+28,y+48),(x+28,y+60),(x,y+60))
    a(f'<polygon points="{x+20},{y+32} {x+36},{y+32} {x+28},{y+47}" fill="{INK}"/>')
    a(f'<line x1="{x+19}" y1="{y+48}" x2="{x+37}" y2="{y+48}" stroke="{INK}" stroke-width="1.6"/>')
    # Pfeile
    for dy in (34,44):
        a(f'<line x1="{x+42}" y1="{y+dy}" x2="{x+56}" y2="{y+dy}" stroke="{INK}" stroke-width="1.2"/><polygon points="{x+56},{y+dy-3} {x+61},{y+dy} {x+56},{y+dy+3}" fill="{INK}"/>')
    # Transistor
    a(f'<line x1="{x+66}" y1="{y+28}" x2="{x+66}" y2="{y+52}" stroke="{INK}" stroke-width="2"/>')
    wire((x+66,y+34),(x+80,y+24),(x+80,y+20),(x+100,y+20)); wire((x+66,y+46),(x+80,y+56),(x+80,y+60),(x+100,y+60))
    a(f'<polygon points="{x+80},{y+56} {x+72},{y+54} {x+77},{y+49}" fill="{INK}"/>')
    for (px,py,t) in ((x+4,y+16,'1'),(x+4,y+74,'2'),(x+96,y+16,'4'),(x+96,y+74,'3')):
        text(px,py,t,8.5,'middle' if False else ('start' if px<x+50 else 'end'),c=GREY)

W,H=1123,794
a(f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" font-family="Helvetica, Arial, sans-serif">')
a(f'<rect x="12" y="12" width="{W-24}" height="{H-24}" fill="none" stroke="{INK}" stroke-width="1.2"/>')
text(30,42,'Ambientebeleuchtung – Testplatine',18,w='700')
text(30,60,'Arduino Nano (Zündung, Stromschaltung) · ESP32 D1 Mini (LEDs) · 12 V vom Labornetzteil, 5 V über Buck-Konverter',11,c=GREY)

# ---------- Stromversorgung
text(30,95,'1  Stromversorgung',12,w='700',c=BLUE)
box(40,105,110,100,'J1','Labornetzteil 12 V')
pin_r(150,155,'+'); pin_r(150,185,'−')
box(250,105,150,100,'U3 Buck','12 V → 5,0 V, ≥ 3 A')
pin_l(250,155,'IN+'); pin_l(250,185,'IN−'); pin_r(400,155,'OUT+'); pin_r(400,185,'OUT−')
wire((150,155),(250,155)); dot(200,155); flag(200,155,'+12V')
wire((150,185),(250,185)); dot(200,185); gnd(200,185)
wire((400,155),(450,155)); flag(450,155,'+5V')
wire((400,185),(450,185)); gnd(450,185)

# ---------- Zündung
text(30,250,'2  Zündung (Schalter simuliert Fahrbereitschaft)',12,w='700',c=BLUE)
flag(50,330,'+12V'); wire((50,330),(70,330))
# Schalter S1
dot(70,330); a(f'<line x1="70" y1="330" x2="104" y2="316" stroke="{INK}" stroke-width="1.8"/>'); dot(108,330)
text(89,352,'S1',10,'middle','700'); text(89,365,'Zündung',9.5,'middle',c=GREY)
res_h(108,200,330,'R1','2,2 kΩ')
opto(230,310,'U1')
wire((200,330),(230,330))
wire((230,370),(215,370),(215,385)); gnd(215,385)
# Schutzdiode antiparallel
# U1 Ausgang
wire((330,370),(345,370),(345,385)); gnd(345,385)
wire((330,330),(440,330))

# ---------- Nano
box(440,255,140,215,'A1 Arduino Nano','Klon, immer an (5 V)')
pin_l(440,300,'5V'); pin_l(440,330,'D4'); pin_l(440,450,'GND')
pin_r(580,330,'D7'); pin_r(580,420,'D6')
wire((440,300),(415,300)); flag(415,300,'+5V')
wire((440,450),(415,450),(415,465)); gnd(415,465)

# ---------- Signal zum ESP: U2
res_h(580,672,330,'R2','1 kΩ')
opto(672,310,'U2')
wire((672,370),(660,370),(660,385)); gnd(660,385)
wire((772,330),(860,330))
wire((772,370),(795,370),(795,382)); gndsw(795,382)

# ---------- MOSFET
text(440,525,'3  Stromschalter Q1',12,w='700',c=BLUE)
wire((580,420),(610,420),(610,620))
res_h(610,700,620,'R3','100 Ω')
dot(680,620); res_v(680,620,700,'R4','10 kΩ'); gnd(680,700)
# Q1 Symbol: Gate bei x=740
wire((700,620),(740,620))
a(f'<line x1="740" y1="598" x2="740" y2="642" stroke="{INK}" stroke-width="2"/>')
a(f'<line x1="750" y1="594" x2="750" y2="646" stroke="{INK}" stroke-width="2.4"/>')
wire((750,600),(770,600),(770,575)); wire((750,640),(770,640),(770,665))
wire((750,620),(770,620),(770,640))
a(f'<polygon points="752,620 762,615 762,625" fill="{INK}"/>')
text(788,612,'Q1 IRLZ44N',11,w='700'); text(788,626,'Logic-Level-MOSFET',9.5,c=GREY)
text(778,590,'D',9.5,c=GREY); text(778,660,'S',9.5,c=GREY); text(725,612,'G',9.5,c=GREY)
gndsw(770,555) if False else None
# Drain nach oben zu GND_SW
a(f'<polygon points="761,563 779,563 770,551" fill="none" stroke="{BLUE}" stroke-width="1.8"/>'); wire((770,575),(770,563))
text(757,560,'GND_SW',9,'end',c=BLUE,w='600')
gnd(770,665)

# ---------- ESP32
box(860,255,140,305,'A2 ESP32 D1 Mini','WROOM-32, USB-C')
pin_l(860,300,'VCC (5V)'); pin_l(860,330,'IO22'); pin_l(860,540,'GND')
wire((860,300),(835,300)); flag(835,300,'+5V')
wire((860,540),(835,540),(835,548)); gndsw(835,548)
ys=(350,390,430,470); pins=('IO26','IO18','IO19','IO23')
for i,(y,p) in enumerate(zip(ys,pins)):
    pin_r(1000,y,p); res_h(1000,1050,y,'',''); text(1025,y-10,f'R{5+i} 330 Ω',9,'middle',w='700'); flag(1050,y,f'DIN{i+1}',side='right')

# ---------- LED-Anschlüsse
text(880,615,'4  LED-Streifen WS2812B',12,w='700',c=BLUE)
xs=(880,935,990,1045); leds=(5,47,90,53)
for i,x in enumerate(xs):
    a(f'<rect x="{x}" y="640" width="48" height="78" rx="3" fill="#fafafa" stroke="{INK}" stroke-width="1.6"/>')
    text(x+24,655,f'J{i+2}',11,'middle','700'); text(x+24,668,f'Kanal {i+1}',9,'middle',c=GREY)
    text(x+24,690,'+5V',8.5,'middle'); text(x+24,702,f'DIN{i+1}',8.5,'middle',w='700'); text(x+24,714,'GND_SW',8.5,'middle',c=BLUE)
text(880,736,'Kurze Stücke genügen (Auto: 5/47/90/53 LEDs).',9,c=GREY)
text(880,750,'C1 1000 µF an den J.: empfohlen, hier nicht bestückt',9,c=GREY)

# ---------- Hinweise
a(f'<rect x="30" y="565" width="370" height="200" rx="4" fill="#fff8e6" stroke="#c98a00" stroke-width="1.2"/>')
text(42,585,'Wichtig',12,w='700',c='#8a5d00')
notes=['Buck-Ausgang vor dem Anschließen auf 5,0 V einstellen.',
 'Labornetzteil: 12 V, Strombegrenzung ca. 1,5 A.',
 'GND und GND_SW nie direkt verbinden – nur Q1 verbindet sie.',
 'Nano und ESP32 sind nur über U2 verbunden (getrennte Masse).',
 'ESP32 VCC und LED +5V hängen dauerhaft an +5V;',
 '   Q1 schaltet ihre Masse (GND_SW).',
 'Beim Flashen über USB: Buck-Ausgang abklemmen oder',
 '   12 V aus, damit sich USB- und Buck-5 V nicht stören.',
 'Signal: Zündung an → D7 High → U2 zieht IO22 auf Masse.',
 'Q1 schaltet 3 s nach Zündung aus ab (Nachlauf).']
for i,t in enumerate(notes): text(42,605+i*16,('• ' if not t.startswith('   ') else '  ')+t.strip(),10)

text(W-30,H-22,'Blatt 1/2 · Stand 27.12.2026',9,'end',c=GREY)
a('</svg>')
open(out,'w').write('\n'.join(S))
