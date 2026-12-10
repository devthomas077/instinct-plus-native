# The walk: what "on screen" means

Two defects cost runs, and both are the same shape: a check that answers an easier question
than the one it claims to answer.

## 1. In the accessibility tree is not on the screen

Settings is one `Column` with `verticalScroll`, not a `LazyColumn`, so every row is composed and
in the accessibility tree from the moment the screen opens, hundreds of pixels below the fold.
`device.hasObject(By.text("التطبيق"))` returns true for a row nobody can see, and a walk built on
it taps buttons that are off the top of the screen and asserts on rows it never scrolled to.

`fullyVisible()` in `WalkTest.kt` is the condition to use: the node's rect as laid out must be the
same as the part on the display, and the whole rect must sit between `0` and `displayHeight`.

- `UiObject2` only exposes the clipped rect, so `fullyVisible()` asks for a `UiObject` through
  `UiSelector` instead: `getBounds()` is the row as laid out, `getVisibleBounds()` is what is on
  the display. `UiObject2` has no `getBounds()` at all; using it does not compile.
- Before tapping a control that lives in a scrolled header, walk the screen back to the top
  (`scrollToTop()`). Settings scrolls its own «رجوع» away with the content.

## 2. A stricter check that stops matching is worse than a loose one

`UiSelector().text(s)` matches the raw string. `By.text(s)` normalises whitespace and bidi marks,
which Compose text carries. Swapping the loose matcher for the strict one silently turned
"the row is not visible" into "the row does not exist", and that cost a run to untangle.

`fullyVisible()` tries `text(s)` first and falls back to `textContains(s)`, with a 6 px tolerance
on the clipped rect.

## 3. A reply is a bubble that arrived after the question

The emulator keeps the worker's conversation, so a job starts with the previous job's messages on
the screen. Clearing app data does not help: the history is on the server, not the phone. The
identity walk therefore asserts that the question became a bubble, then only accepts a reply whose
top is at or below the question's bottom (`textNodesBelow`).

## 4. Leave evidence when a walk fails

A red with no picture and no text is a red nobody can diagnose. `openSkills()` shoots
`fail-skills.png` and prints the visible rows before it fails. Do the same for any new check.

## 5. An artefact that survives the removal of its supposed cause was never caused by it

The black rectangle on the carpet stayed after the shadow plane under it was deleted (the box
count went 71 to 68 and the rectangle did not move). The real cause was one line of shader:
`gl_FragColor = vec4(colour * light, 1.0)` ignores the alpha in every block colour, so the
meeting-room tile at 15% painted an opaque near-black slab over the rug and the 2% glass panes
were the black rectangle on the east wall. Delete the suspected cause, look again, and if the
artefact is still there, stop fixing it and go looking for a renderer that lies about a channel.

Corollary: a renderer that ignores one channel of a colour makes every colour-with-alpha in the
scene a lie at once. When one translucent thing is wrong, check them all before believing any of
them.

## 6. A test premise the harness does not create is the harness's bug

`offlineStillShowsTheConversation` assumed a saved conversation on the phone. On a cold start with
the network cut and an empty local store there is none, so the walk failed on a row that could not
exist. Do not build local storage to satisfy a test; assert what the app actually does with nothing
saved (the empty-state line, drawn), and keep the row assertions for the case where something is.
