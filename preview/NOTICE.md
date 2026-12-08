# What this module is

The UI in `app/src/main` is Jetchat, the chat sample from Google's `android/compose-samples`
repository, used under the Apache License 2.0 (the full licence text is in `LICENSE`). The sample's
own README is kept as `README.md`.

Everything under `com/thomas0maged/relay/preview/` is ours: it talks to the same worker, with the
same page token, as the app that already runs on the phone. The only changes to the sample are the
application id, the engine behind `ConversationViewModel`, and the send path in `Conversation.kt`.
