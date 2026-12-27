import sys, os, pcbnew
sys.path.insert(0, os.path.dirname(__file__)); import ses as S
from pcbnew import FromMM as MM, VECTOR2I
pcb, ses, out = sys.argv[1:4]
b = pcbnew.LoadBoard(pcb)
print('tracks/vias', S.apply(b, ses))
# Massefläche auf beiden Lagen
gnd = b.FindNet('GND')
for layer in (pcbnew.F_Cu, pcbnew.B_Cu):
    z = pcbnew.ZONE(b); z.SetLayer(layer); z.SetNet(gnd)
    o = z.Outline(); o.NewOutline()
    for x, y in [(0.3, 0.3), (68.7, 0.3), (68.7, 79.7), (0.3, 79.7)]:
        o.Append(MM(x), MM(y))
    z.SetLocalClearance(MM(0.3)); z.SetMinThickness(MM(0.25))
    z.SetPadConnection(pcbnew.ZONE_CONNECTION_FULL if layer == pcbnew.F_Cu else pcbnew.ZONE_CONNECTION_THT_THERMAL)
    z.SetThermalReliefGap(MM(0.4)); z.SetThermalReliefSpokeWidth(MM(0.6))
    b.Add(z)
pcbnew.ZONE_FILLER(b).Fill(b.Zones())
# Masse-Durchkontaktierungen im Raster dort, wo Platz ist
from pcbnew import FromMM as MM
items = [(p.GetBoundingBox(), 0.6) for fp in b.GetFootprints() for p in fp.Pads()]
items += [(t.GetBoundingBox(), 0.5) for t in b.GetTracks()]
items += [(fp.GetCourtyard(pcbnew.F_CrtYd).BBox(), 0.2) for fp in b.GetFootprints() if fp.GetReference()[0] in 'UQDLCRF']
def free(x, y):
    for bb, m in items:
        if MM(x + m + 0.4) > bb.GetLeft() and MM(x - m - 0.4) < bb.GetRight() and MM(y + m + 0.4) > bb.GetTop() and MM(y - m - 0.4) < bb.GetBottom():
            return False
    return True
nv = 0
for gx in range(0, 23):
    for gy in range(0, 27):
        x, y = 2.5 + gx * 3.0 + (gy % 2) * 1.5, 2.5 + gy * 3.0
        if x > 66.0 or y > 77.0: continue
        if not free(x, y): continue
        pos = VECTOR2I(MM(x), MM(y))
        if not all(any(z.GetLayer() == L and z.HitTestFilledArea(L, pos, MM(0.5)) for z in b.Zones()) for L in (pcbnew.F_Cu, pcbnew.B_Cu)): continue
        v = pcbnew.PCB_VIA(b); v.SetPosition(VECTOR2I(MM(x), MM(y))); v.SetWidth(MM(0.8)); v.SetDrill(MM(0.4))
        v.SetLayerPair(pcbnew.F_Cu, pcbnew.B_Cu); v.SetNet(gnd); b.Add(v); nv += 1
print('gnd vias', nv)
# Inseln der oberen Massefläche ohne Durchkontaktierung gezielt anbinden
pcbnew.ZONE_FILLER(b).Fill(b.Zones())
vias = [t.GetPosition() for t in b.GetTracks() if t.GetClass() == 'PCB_VIA' and t.GetNetname() == 'GND']
items += [(pcbnew.BOX2I(v - VECTOR2I(MM(0.4), MM(0.4)), VECTOR2I(MM(0.8), MM(0.8))), 0.3) for v in vias]
zf = [z for z in b.Zones() if z.GetLayer() == pcbnew.F_Cu][0]
zb = [z for z in b.Zones() if z.GetLayer() == pcbnew.B_Cu][0]
poly = zf.GetFilledPolysList(pcbnew.F_Cu)
for i in range(poly.OutlineCount()):
    if any(poly.Contains(v, i) for v in vias): continue
    bb = poly.Outline(i).BBox(); done = False
    y = pcbnew.ToMM(bb.GetTop())
    while y < pcbnew.ToMM(bb.GetBottom()) and not done:
        x = pcbnew.ToMM(bb.GetLeft())
        while x < pcbnew.ToMM(bb.GetRight()) and not done:
            pos = VECTOR2I(MM(x), MM(y))
            if poly.Contains(pos, i) and zf.HitTestFilledArea(pcbnew.F_Cu, pos, MM(0.45)) and zb.HitTestFilledArea(pcbnew.B_Cu, pos, MM(0.45)):
                ok = (all(t.GetNetname() == 'GND' or not t.HitTest(pos, MM(0.6)) for t in b.GetTracks())
                      and all(p.GetNetname() == 'GND' and p.GetAttribute() != pcbnew.PAD_ATTRIB_NPTH or not p.HitTest(pos, MM(0.7))
                              for fp in b.GetFootprints() for p in fp.Pads())
                      and all(not (pos - w).EuclideanNorm() < MM(1.0) for w in vias))
                if ok:
                    v = pcbnew.PCB_VIA(b); v.SetPosition(pos); v.SetWidth(MM(0.6)); v.SetDrill(MM(0.3))
                    v.SetLayerPair(pcbnew.F_Cu, pcbnew.B_Cu); v.SetNet(gnd); b.Add(v); done = True
                    print('island via', round(x, 2), round(y, 2))
            x += 0.25
        y += 0.25
    if not done: print('island ohne Platz', i, pcbnew.ToMM(bb.GetLeft()), pcbnew.ToMM(bb.GetTop()))
pcbnew.ZONE_FILLER(b).Fill(b.Zones())
pcbnew.ZONE_FILLER(b).Fill(b.Zones())
pcbnew.SaveBoard(out, b)
print('ok tracks', len(b.GetTracks()))
