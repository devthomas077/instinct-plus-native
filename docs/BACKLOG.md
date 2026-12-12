# Backlog

Things written down so they are not lost. **Nothing here is being built now.** Each item names what
it costs and what has to be true before it starts.

## Agent path: send the person's words as their own field

**Recorded 2026-12-12. Not started. Not to be executed before the current build work is finished.**

Today the agent path puts the whole transcript in one field: `text` on `api/chat_stream`
(`AgentLoop.kt`), system prompt, history and the person's question in a single string. The worker
can only recover the question by splitting on the last `"\nUser: "`, so a change to that marker
silently breaks what gets stored, and a question that itself contains `"\nUser: "` can be cut in the
wrong place.

The better shape: the app sends `user_text` as its own field on the agent path, and the server stops
splitting on a marker. Then the transcript shape is free to change and the stored message is exactly
what the person typed.

**Cost:** a field on both sides, plus an app release; the server has to keep splitting for older
builds until they are gone.

**Before starting:** the current build work is finished and the server side is ready to read the new
field. Until then the marker in `AgentLoop.kt` stays as it is, with the comment that says so.

## A control whose label gets translated is found by its tag, not by its words

**Rule for the next batch, recorded 2026-12-12. Not applied to the existing walks yet.**

The link screen's button was found by its English words (`"Save and check"`), so the moment the
screen became bilingual every walk in the app was one Arabic label away from failing — and a walk
that fails to press a button reads like a broken screen, not like a stale test. Adding a second
name to look for works once and becomes a branch per translation.

So when the four English strings left in `SettingsScreen` and the four in the three skins are
translated, the controls those walks press get a `testTag` (or a fixed `contentDescription`) in the
same change, and the walk looks for that. Visible text stays out of the finders.

**Cost:** a test tag on each control the walks press, and the walk updated to use it.
**Before starting:** the settings and link-screen batches are done, so this is one change over the
walks rather than a rewrite mixed into a string swap.
