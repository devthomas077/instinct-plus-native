# Instinct+ native (Android)

A Kotlin/Compose client for the relay worker. One person's assistant, sideloaded, no Play Store.

The relay link is typed on the phone (Settings → Relay link) and checked with one real call before
it is saved. No page token is stored in this repository or in any build produced from it.

## Skins and their licences

The chat can be drawn in more than one look, picked in Settings → Look. Some of those looks are
ported from open-source apps, and they carry their licences:

| Look | Ported from | Licence |
| --- | --- | --- |
| Classic | this repository | same as this repository |
| Muse | Muse (`io.zer0.muse`) | GPL-3.0 |
| LastChat | LastChat | AGPL-3.0 |
| miniichat | miniichat | MIT |

**Distributing a build that contains the Muse or LastChat look means distributing GPL-3.0 and
AGPL-3.0 code, and that brings their obligations with it** — including making the corresponding
source available under the same licence. Nothing here has been published so far, and the person
this app is for does not distribute it. If that ever changes, read those licences first, or build
without the copyleft skins.

miniichat is MIT, so it adds no such condition.
