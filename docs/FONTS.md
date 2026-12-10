# The type in I+

The type is a system, not one font. Two pickers in Settings → التطبيق → الخطوط, a three-step size,
and one preview line per pairing that puts English and numbers inside an Arabic sentence.

## What ships

| picker | face | why it is here |
|---|---|---|
| Arabic | IBM Plex Sans Arabic | the neutral reading face, the app's default |
| Arabic | Tajawal | geometric and tight, more words on a line |
| Arabic | Amiri | naskh with calligraphic contrast, reads like print |
| Arabic | Aref Ruqaa | hand-written ruqaa, for a title |
| Latin | Lato | humanist, the partner of Plex |
| Latin | Barlow | grotesque, the partner of Tajawal |
| Latin | PT Serif | serif, the partner of the two naskh faces |
| Latin | Space Mono | monospace, for anything that should read as code |

All eight are files in `res/font`, never fetched at runtime: a font downloaded on first launch is a
screen of boxes on a plane. Licences and sources are in `THIRD-PARTY.md`.

## Two things to know before picking

- **Aref Ruqaa is hard to read below about 18sp.** It is a display face: a title, a header, the name
  of a room. Set a paragraph in it and it stops being text and becomes decoration.
- **The size step is global and it is the only size control.** Small / Normal / Large ride on the
  density's font scale, so they reach the few hundred `Text` calls that carry their own `fontSize`
  as well as the typography scale. A face that reads well at one size is not the same face at
  another, which is why the two controls sit together.

## How the Latin face gets inside an Arabic line

Compose has no per-glyph fallback between two of the app's own families: a `TextStyle` carries one
family and everything else falls to the system font. So the split is done on the string
(`latinise` in `Type.kt`): every run below U+0250 is a Latin zone and gets the chosen Latin family,
while the Arabic block, its marks and the bidi controls are left alone. It is wired into the reply
bubble, the composer (as a `VisualTransformation` with the identity mapping, so the cursor stays
where the finger says) and every text field, because a field's style is not merged with the
theme's and a field that names only a size draws in the system face.

## Not done yet

`com.mikepenz:multiplatform-markdown-renderer-m3` 0.34.0 is on the classpath and its call is behind
`MARKDOWN_RENDERER = false` in `ChatScreen.kt`. On the device it throws
`NoSuchMethodError: BasicText-CL7eQgs(...)` from `androidx.compose.foundation.text.BasicTextKt`:
0.34.0 calls `BasicText` with a `TextAutoSize` parameter, which arrived in Compose foundation 1.8,
and this app builds against foundation 1.7.5 through `compose-bom:2024.10.01`. It goes back in on
its own run, with its own frame, after the Compose and Kotlin versions move.
