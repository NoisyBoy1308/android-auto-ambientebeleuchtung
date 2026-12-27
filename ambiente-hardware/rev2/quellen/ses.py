"""SES-Datei (Freerouting) in eine KiCad-Platine übernehmen: Leiterbahnen und Vias."""
import re, pcbnew
from pcbnew import VECTOR2I

def tokens(s):
    return re.findall(r'\(|\)|"[^"]*"|[^\s()]+', s)

def parse(tok, i=0):
    out = []
    while i < len(tok):
        t = tok[i]
        if t == '(':
            sub, i = parse(tok, i + 1); out.append(sub)
        elif t == ')':
            return out, i + 1
        else:
            out.append(t.strip('"')); i += 1
    return out, i

def find(node, name):
    for c in node:
        if isinstance(c, list) and c and c[0] == name: yield c

def apply(board, ses_path):
    tree, _ = parse(tokens(open(ses_path).read()))
    sess = tree[0]
    routes = next(find(sess, 'routes'))
    res = next(find(routes, 'resolution'))
    unit_nm = 1000.0 / float(res[2]) if res[1] == 'um' else None   # nm pro Einheit
    layers = {'F.Cu': pcbnew.F_Cu, 'B.Cu': pcbnew.B_Cu}
    def P(x, y): return VECTOR2I(int(float(x) * unit_nm), int(-float(y) * unit_nm))
    n_t = n_v = 0
    for netnode in find(next(find(routes, 'network_out')), 'net'):
        net = board.FindNet(netnode[1])
        for w in find(netnode, 'wire'):
            path = next(find(w, 'path'))
            layer, width, pts = layers[path[1]], int(float(path[2]) * unit_nm), path[3:]
            pts = [P(pts[k], pts[k + 1]) for k in range(0, len(pts) - 1, 2)]
            for a, c in zip(pts, pts[1:]):
                t = pcbnew.PCB_TRACK(board); t.SetStart(a); t.SetEnd(c); t.SetWidth(width)
                t.SetLayer(layer); t.SetNet(net); board.Add(t); n_t += 1
        for v in find(netnode, 'via'):
            m = re.search(r'(\d+):(\d+)_um', v[1])
            via = pcbnew.PCB_VIA(board); via.SetPosition(P(v[2], v[3]))
            via.SetWidth(int(m.group(1)) * 1000); via.SetDrill(int(m.group(2)) * 1000)
            via.SetLayerPair(pcbnew.F_Cu, pcbnew.B_Cu); via.SetNet(net); board.Add(via); n_v += 1
    return n_t, n_v
