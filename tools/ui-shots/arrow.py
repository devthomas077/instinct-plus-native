import sys, xml.etree.ElementTree as ET
# The advance control on an onboarding screen is often an icon with no label:
# take the lowest clickable node that carries no text.
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(1)
cands = []
for n in root.iter('node'):
    if n.get('clickable') != 'true':
        continue
    if (n.get('text') or '').strip() or (n.get('content-desc') or '').strip():
        continue
    try:
        l, t = n.get('bounds').split('][')[0].strip('[').split(',')
        r, b = n.get('bounds').split('][')[1].strip(']').split(',')
        l, t, r, b = int(l), int(t), int(r), int(b)
    except Exception:
        continue
    if r - l < 40 or b - t < 40:
        continue
    cands.append(((t + b) // 2, (l + r) // 2))
if not cands:
    sys.exit(1)
cands.sort()
y, x = cands[-1]
print(x, y)
