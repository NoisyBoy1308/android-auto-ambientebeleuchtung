"""Stückliste (BOM) und Bestückungsliste (CPL) im JLCPCB-Format aus der Platine erzeugen."""
import sys, csv, re, pcbnew
pcb, bom_out, cpl_out = sys.argv[1:4]
b = pcbnew.LoadBoard(pcb)
# Drehkorrektur KiCad → JLCPCB (bekannte Abweichungen der Bibliotheksgehäuse)
ROT = [(r'^SOT-23', 180), (r'^SOIC-', 270), (r'^TO-263-', 180), (r'^SOT-89-', 180)]   # geprüft in der JLCPCB-Vorschau
groups, rows = {}, []
for fp in sorted(b.GetFootprints(), key=lambda f: (f.GetReference()[0], int(re.sub(r'\D', '', f.GetReference()) or 0))):
    ref = fp.GetReference()
    lcsc = fp.GetProperty('LCSC') if fp.HasProperty('LCSC') else ''
    if not lcsc: continue                     # Sockel, Kabelanschlüsse, Bohrungen: selbst löten
    name = fp.GetFPID().GetLibItemName().wx_str()
    groups.setdefault((fp.GetValue(), name, lcsc), []).append(ref)
    rot = fp.GetOrientationDegrees()
    for pat, off in ROT:
        if re.match(pat, name): rot += off
    p = fp.GetPosition()
    rows.append([ref, f'{pcbnew.ToMM(p.x):.3f}mm', f'{-pcbnew.ToMM(p.y):.3f}mm', 'Top', f'{rot % 360:.0f}'])
with open(bom_out, 'w', newline='') as f:
    w = csv.writer(f); w.writerow(['Comment', 'Designator', 'Footprint', 'LCSC'])
    for (val, name, lcsc), refs in groups.items(): w.writerow([val, ','.join(refs), name, lcsc])
with open(cpl_out, 'w', newline='') as f:
    w = csv.writer(f); w.writerow(['Designator', 'Mid X', 'Mid Y', 'Layer', 'Rotation']); w.writerows(rows)
print(len(groups), 'Positionen,', len(rows), 'Bauteile')
