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
