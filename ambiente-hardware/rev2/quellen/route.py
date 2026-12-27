import sys, re, pcbnew
pcb, dsn = sys.argv[1:3]
b = pcbnew.LoadBoard(pcb)
assert pcbnew.ExportSpecctraDSN(b, dsn)
t = open(dsn).read()
POWER = ['VIN', 'VINF', 'V12', 'SW', '+5V']
MID = ['+5VN', 'ONOFF']
# Vias 0,8/0,4 mm statt 0,6/0,3 mm
t = t.replace('Via[0-1]_600:300_um', 'Via[0-1]_800:400_um').replace('(circle F.Cu 600)', '(circle F.Cu 800)').replace('(circle B.Cu 600)', '(circle B.Cu 800)')
def q(n): return f'"{n}"' if '+' in n else n
m = re.search(r'\(class kicad_default "" (.*?)\n\s*\(circuit', t, re.S)
names = m.group(1).split()
rest = [n for n in names if n not in POWER + MID]
default = '(class kicad_default "" ' + ' '.join(rest) + '\n      (circuit'
t = t[:m.start()] + default + t[m.end():]
classes = (f'(class power {" ".join(q(n) for n in POWER)} (circuit (use_via Via[0-1]_800:400_um)) (rule (width 1000) (clearance 250)))\n    '
           f'(class mid {" ".join(q(n) for n in MID)} (circuit (use_via Via[0-1]_800:400_um)) (rule (width 500) (clearance 250)))\n    ')
t = t.replace('(class kicad_default', classes + '(class kicad_default', 1)
t = t.replace('(width 200)\n        (clearance 200.1)', '(width 300)\n        (clearance 200.1)')
# Masse nicht routen: läuft über die Masseflächen und Durchkontaktierungen
t = re.sub(r'\(net GND\s*\(pins[^)]*\)\s*\)', '', t)
open(dsn, 'w').write(t)
print('ok')
