# The room's furniture

The office in the المقر screen is drawn with plain GLES (`ui/maqar/MaqarGles.kt`) from two lists:
boxes (`boxSpecs` in `ui/maqar/MaqarRenderer.kt`) and real models (`meshInstances` in
`ui/maqar/RoomMeshes.kt`). The boxes are the shell, the counter and the small props; the furniture
is modelled.

## Where the models come from

All eight are from [Poly Haven](https://polyhaven.com/models), downloaded at the 1k glTF tier and
flattened by `tools/ph_convert.py` into `app/src/main/assets/room/<id>.bin` (float32, six per
vertex: position then normal, 24 bytes, no indices, no textures) plus a small `<id>.json` with the
real-world size, the triangle count, the source URL and the licence.

Every one of them is **CC0**: public domain, no attribution required, no licence to carry into the
APK. The credit below is kept because it is honest, not because it is owed.

| model | triangles | size (m) | source |
| --- | --- | --- | --- |
| metal_office_desk | 6,898 | 1.90 × 0.75 × 0.90 | https://polyhaven.com/a/metal_office_desk |
| modern_arm_chair_01 | 8,916 | 0.76 × 0.95 × 0.92 | https://polyhaven.com/a/modern_arm_chair_01 |
| plastic_monobloc_chair_01 | 3,356 | 0.62 × 0.85 × 0.61 | https://polyhaven.com/a/plastic_monobloc_chair_01 |
| round_wooden_table_01 | 8,640 | 1.04 × 0.75 × 1.04 | https://polyhaven.com/a/round_wooden_table_01 |
| steel_frame_shelves_01 | 4,348 | 1.03 × 2.00 × 0.47 | https://polyhaven.com/a/steel_frame_shelves_01 |
| potted_plant_04 | 8,929 | 0.75 × 1.20 × 0.83 | https://polyhaven.com/a/potted_plant_04 |
| wall_clock | 3,658 | 0.45 × 0.45 × 0.07 | https://polyhaven.com/a/wall_clock |
| standing_chalkboard_01 | 2,372 | 0.91 × 1.50 × 0.75 | https://polyhaven.com/a/standing_chalkboard_01 |

Licence for all eight: CC0 1.0 Universal (Poly Haven). 47,117 triangles, 3.3 MB of assets.

`potted_plant_01` was the first plant picked and it was 176,226 triangles on its own, which is more
than the rest of the room together; it was swapped for `potted_plant_04` (8,929).

## How it is drawn

- One program for boxes and models: the vertex format is the same nine floats (position, normal,
  colour), so the models go into their own buffer and are drawn in a single `glDrawArrays` call
  between the opaque boxes and the see-through plates.
- The models arrive with no colour: the `.bin` carries geometry and normals only. Each instance
  names its colour in `meshInstances`, copied from the converter's palette and the model's json.
- Placement is in the spec's metres, right-handed, +Y up, origin at the south-west corner of the
  floor slab. Each instance is a position, a Y rotation and a scale.
- The converter scales each model by its tallest real-world dimension, so a desk is 0.75 m high in
  the room rather than the size its exporter happened to leave it at.
- A model missing from the APK is skipped and named in the `gles room:` log line
  (`missing=`), so a broken asset shows up in the walk's logcat instead of crashing the screen.

## Re-running the converter

```
python3 tools/ph_convert.py
```

It reads Poly Haven's `https://api.polyhaven.com/files/<id>` for each model in its `MODELS` list,
walks the glTF node tree, bakes world transforms, drops textures and UVs, scales by target height
and writes the `.bin` and `.json` into `app/src/main/assets/room/`. It needs network and nothing
else (standard library only). Change a model by editing `MODELS`; the palette there must match the
`DESK`/`DARK`/`WOOD`/`STEEL`/`LEAF`/`BOARD` constants in `RoomMeshes.kt`.
