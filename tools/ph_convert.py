#!/usr/bin/env python3
"""Turn Poly Haven glTF models into one flat triangle soup per model.

The room draws with plain GLES and one vertex buffer, no engine and no texture
units, so what it needs from a model is exactly this: triangles with a normal and a
colour, already in world-scale metres, sitting on y = 0. Textures are dropped and
each model carries a single colour from the room's palette instead; the geometry is
the CC0 asset, the colour is ours.

Writes app/src/main/assets/room/<id>.bin (float32 x y z nx ny nz per vertex, 24 B)
and <id>.json (vertex count, bbox, source url, licence).
"""
import json, os, struct, sys, urllib.request

UA = ("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
      "Chrome/120.0 Safari/537.36")
API = "https://api.polyhaven.com/files/"
OUT = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/room"
CACHE = "/tmp/ph-cache"


def get(url, path=None):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=120) as r:
        data = r.read()
    if path:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "wb") as f:
            f.write(data)
    return data


def mat_mul(a, b):
    out = [0.0] * 16
    for c in range(4):
        for r in range(4):
            out[c * 4 + r] = sum(a[k * 4 + r] * b[c * 4 + k] for k in range(4))
    return out


def mat_identity():
    return [1.0, 0, 0, 0, 0, 1.0, 0, 0, 0, 0, 1.0, 0, 0, 0, 0, 1.0]


def node_matrix(node):
    if "matrix" in node:                       # glTF stores column-major
        return [float(x) for x in node["matrix"]]
    t = node.get("translation", [0, 0, 0])
    r = node.get("rotation", [0, 0, 0, 1])
    s = node.get("scale", [1, 1, 1])
    x, y, z, w = r
    rot = [
        1 - 2 * (y * y + z * z), 2 * (x * y + z * w), 2 * (x * z - y * w), 0,
        2 * (x * y - z * w), 1 - 2 * (x * x + z * z), 2 * (y * z + x * w), 0,
        2 * (x * z + y * w), 2 * (y * z - x * w), 1 - 2 * (x * x + y * y), 0,
        0, 0, 0, 1,
    ]
    for c in range(3):
        for r_ in range(3):
            rot[c * 4 + r_] *= s[c]
    rot[12], rot[13], rot[14] = float(t[0]), float(t[1]), float(t[2])
    return rot


def apply(m, p):
    x, y, z = p
    return (
        m[0] * x + m[4] * y + m[8] * z + m[12],
        m[1] * x + m[5] * y + m[9] * z + m[13],
        m[2] * x + m[6] * y + m[10] * z + m[14],
    )


def apply_dir(m, n):
    x, y, z = n
    return (
        m[0] * x + m[4] * y + m[8] * z,
        m[1] * x + m[5] * y + m[9] * z,
        m[2] * x + m[6] * y + m[10] * z,
    )


COMP = {5120: ("b", 1), 5121: ("B", 1), 5122: ("h", 2), 5123: ("H", 2), 5125: ("I", 4), 5126: ("f", 4)}
NCOMP = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}


def read_accessor(gltf, blobs, index):
    acc = gltf["accessors"][index]
    fmt, size = COMP[acc["componentType"]]
    n = NCOMP[acc["type"]]
    count = acc["count"]
    if "bufferView" not in acc:
        return [(0.0,) * n] * count
    bv = gltf["bufferViews"][acc["bufferView"]]
    buf = blobs[bv["buffer"]]
    start = bv.get("byteOffset", 0) + acc.get("byteOffset", 0)
    stride = bv.get("byteStride") or size * n
    out = []
    for i in range(count):
        off = start + i * stride
        out.append(struct.unpack_from("<" + fmt * n, buf, off))
    return out


def convert(model_id, colour, target_height=None, max_tris=60000):
    meta = json.loads(get(API + model_id))
    gltf_info = meta["gltf"].get("1k") or meta["gltf"][sorted(meta["gltf"])[0]]
    gltf_url = gltf_info["gltf"]["url"]
    work = os.path.join(CACHE, model_id)
    gltf_path = os.path.join(work, model_id + ".gltf")
    get(gltf_url, gltf_path)
    gltf = json.load(open(gltf_path))
    blobs = []
    for b in gltf["buffers"]:
        uri = b.get("uri")
        if uri and not uri.startswith("data:"):
            p = os.path.join(work, os.path.basename(uri))
            if not os.path.exists(p):
                get(os.path.join(os.path.dirname(gltf_url), os.path.basename(uri)), p)
            blobs.append(open(p, "rb").read())
        else:
            blobs.append(b"")
    # every bufferView points at buffer 0 in these files; the loop above keeps the index honest
    verts = []
    tris = 0
    def walk(ni, parent):
        nonlocal tris
        node = gltf["nodes"][ni]
        world = mat_mul(parent, node_matrix(node))
        if "mesh" in node:
            for prim in gltf["meshes"][node["mesh"]]["primitives"]:
                if prim.get("mode", 4) != 4:
                    continue
                pos = read_accessor(gltf, blobs, prim["attributes"]["POSITION"])
                nor = read_accessor(gltf, blobs, prim["attributes"]["NORMAL"]) if "NORMAL" in prim["attributes"] else None
                idx = read_accessor(gltf, blobs, prim["indices"]) if "indices" in prim else [(i,) for i in range(len(pos))]
                flat = [i[0] for i in idx]
                for t in range(0, len(flat) - 2, 3):
                    a, b_, c = flat[t], flat[t + 1], flat[t + 2]
                    pa, pb, pc = pos[a], pos[b_], pos[c]
                    if nor:
                        na, nb, nc = nor[a], nor[b_], nor[c]
                    else:
                        ux, uy, uz = pb[0] - pa[0], pb[1] - pa[1], pb[2] - pa[2]
                        vx, vy, vz = pc[0] - pa[0], pc[1] - pa[1], pc[2] - pa[2]
                        nx, ny, nz = uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx
                        ln = (nx * nx + ny * ny + nz * nz) ** 0.5 or 1.0
                        na = nb = nc = (nx / ln, ny / ln, nz / ln)
                    for p, nrm in ((pa, na), (pb, nb), (pc, nc)):
                        wp = apply(world, p)
                        wn = apply_dir(world, nrm)
                        verts.append((wp[0], wp[1], wp[2], wn[0], wn[1], wn[2]))
                    tris += 1
        for ch in node.get("children", []):
            walk(ch, world)
    for scene in [gltf.get("scene", 0)]:
        for root in gltf["scenes"][scene]["nodes"]:
            walk(root, mat_identity())

    if not verts:
        raise SystemExit(model_id + ": no triangles")
    if tris > max_tris:
        print("  %s: %d triangles, over the %d budget" % (model_id, tris, max_tris))

    xs = [v[0] for v in verts]; ys = [v[1] for v in verts]; zs = [v[2] for v in verts]
    minx, maxx = min(xs), max(xs); miny, maxy = min(ys), max(ys); minz, maxz = min(zs), max(zs)
    h = maxy - miny
    scale = 1.0
    if target_height:
        scale = target_height / h if h > 1e-6 else 1.0
    cx = (minx + maxx) / 2.0
    cz = (minz + maxz) / 2.0
    out = bytearray()
    for x, y, z, nx, ny, nz in verts:
        out += struct.pack("<6f", (x - cx) * scale, (y - miny) * scale, (z - cz) * scale, nx, ny, nz)
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, model_id + ".bin"), "wb") as f:
        f.write(out)
    meta_out = {
        "id": model_id,
        "vertices": len(verts),
        "triangles": tris,
        "size": [round((maxx - minx) * scale, 4), round(h * scale, 4), round((maxz - minz) * scale, 4)],
        "colour": colour,
        "source": gltf_url,
        "licence": "CC0 (Poly Haven)",
    }
    json.dump(meta_out, open(os.path.join(OUT, model_id + ".json"), "w"), indent=1)
    print("  %s: %d tris, %d verts, %.2f x %.2f x %.2f m" % (
        model_id, tris, len(verts), meta_out["size"][0], meta_out["size"][1], meta_out["size"][2]))
    return meta_out


# The palette is ours: no texture survives this path, so a model's colour is decided here, once,
# from what the object is.
MODELS = [
    ("metal_office_desk", "0xFFD8BE96", 0.75),      # a desk, scaled by its own height
    ("ArmChair_01", "0xFF3E4248", 0.95),          # office chair, 16,878 verts instead of 26,748
    ("plastic_monobloc_chair_01", "0xFF3E4248", 0.85),
    ("round_wooden_table_01", "0xFFC9AE87", 0.75),  # meeting table
    ("steel_frame_shelves_01", "0xFF4A4E52", 2.00),
    ("potted_plant_04", "0xFF3E7C4A", 1.20),
    ("wall_clock", "0xFF2A2E32", 0.45),
    ("standing_chalkboard_01", "0xFFE4E1DB", 1.50),
]

if __name__ == "__main__":
    for mid, colour, th in MODELS:
        print(mid)
        try:
            convert(mid, colour, th)
        except Exception as e:
            print("  FAILED:", e)
