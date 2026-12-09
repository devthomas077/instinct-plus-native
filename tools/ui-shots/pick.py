import sys, xml.etree.ElementTree as ET
xml = sys.argv[1]; kws = [k.lower() for k in sys.argv[2:]]
try:
    root = ET.parse(xml).getroot()
except Exception:
    sys.exit(1)
best = None
for n in root.iter('node'):
    t = (n.get('text') or '') + ' ' + (n.get('content-desc') or '')
    t = t.strip().lower()
    if not t:
        continue
    if not any(k in t for k in kws):
        continue
    # Compose merges the label onto a child node and keeps the click on the parent,
    # so a labelled node is tapped wherever the label is.

    b = n.get('bounds') or ''
    try:
        l, t2 = b.split('][')[0].strip('[').split(',')
        r, b2 = b.split('][')[1].strip(']').split(',')
        x = (int(l) + int(r)) // 2; y = (int(t2) + int(b2)) // 2
    except Exception:
        continue
    best = (x, y); break
if best:
    print(best[0], best[1]); sys.exit(0)
sys.exit(1)
