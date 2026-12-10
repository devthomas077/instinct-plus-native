# Provenance

Every project whose code, look or assets end up in I+ gets one line here: the project, where it
came from, and its licence. This is a record, not a gate. Thomas's instruction, 10 December 2026:
«مش مهم الرخص ده شخصي» — the licence does not block what the app uses, because the app is his own
and is not distributed. The line exists so the list is useful on the day it is handed to someone
else, which for Study Buddy already happened.

Sources are not limited to GitHub: GitLab, Codeberg, SourceHut, F-Droid, Maven Central, npm,
Hugging Face and project sites that publish their own source all count.

| project | from | licence | what it is in I+ | taken |
|---|---|---|---|---|
| SceneView | github.com/SceneView/sceneview-android | Apache-2.0 | the Filament seam, now behind `MAQAR_FILAMENT` | 9-10 Dec |
| sherpa-onnx | github.com/k2-fsa/sherpa-onnx | Apache-2.0 | on-device speech | earlier |
| openai-kotlin | github.com/aallam/openai-kotlin | MIT | the model client shape | earlier |
| markdown-renderer | github.com/jeziellago/compose-markdown | Apache-2.0 | markdown in replies | earlier |
| compose-richtext | github.com/halilozercan/compose-richtext | Apache-2.0 | rich text in replies | earlier |
| highlights | github.com/SnipMeDev/Highlights | Apache-2.0 | code highlighting | earlier |
| sqldelight | github.com/sqldelight/sqldelight | Apache-2.0 | the phone's local store | earlier |
| IBM Plex Sans Arabic | github.com/google/fonts (ofl/ibmplexsansarabic) | OFL-1.1 | the reading face, bundled in res/font | 10 Dec |
| Tajawal | github.com/google/fonts (ofl/tajawal) | OFL-1.1 | the compact geometric Arabic face | 10 Dec |
| Amiri | github.com/google/fonts (ofl/amiri) | OFL-1.1 | the naskh Arabic face | 10 Dec |
| Aref Ruqaa | github.com/google/fonts (ofl/arefruqaa) | OFL-1.1 | the display Arabic face | 10 Dec |
| Lato | github.com/google/fonts (ofl/lato) | OFL-1.1 | Latin partner of Plex | 10 Dec |
| Barlow | github.com/google/fonts (ofl/barlow) | OFL-1.1 | Latin partner of Tajawal | 10 Dec |
| PT Serif | github.com/google/fonts (ofl/ptserif) | OFL-1.1 | Latin partner of the naskh faces | 10 Dec |
| Space Mono | github.com/google/fonts (ofl/spacemono) | OFL-1.1 | Latin face for code-shaped text | 10 Dec |

The eight fonts above are the one place a licence was checked line by line rather than noted: each
family's own `OFL.txt` was read from the same directory as the `.ttf` files, and all eight are SIL
Open Font License 1.1. They are files in `res/font`, not a runtime download, so no screen can open
into boxes.

Nothing off GitHub is in the build yet: the next skin is the first candidate, and its line goes
here with the source and the licence in the same commit that takes it.

# Vendored open source (third_party/)

Audit copies on disk under `third_party/<project>/upstream/`, each with a `PROVENANCE.md`
beside it naming the upstream URL, the exact commit, the licence and the reason. The trees
are not committed: they are byte-identical re-clones, and keeping ~220 MB out of git keeps
the build repository light.

Wave one (libraries, consumed as pinned Gradle dependencies; the clone is the audit copy):

| project | commit | licence |
|---|---|---|
| openai-kotlin | 5c726157ac84 | MIT |
| markdown-renderer | 1600205149a9 | Apache-2.0 |
| compose-richtext | 658a058f1e7d | Apache-2.0 |
| highlights | 600927f48737 | Apache-2.0 |
| sqldelight | 74b446bc5bd9 | Apache-2.0 |
| sherpa-onnx | 84325f304142 | Apache-2.0 |

Reproduce any of them:

    git clone --filter=blob:none --no-checkout <upstream-url> third_party/<project>/upstream
    git -C third_party/<project>/upstream checkout <commit>

A shallow `--depth 1` clone cannot check out a commit that is not the branch tip, and
GitHub refuses `git fetch --depth 1 origin <sha>`; the treeless clone above is the recipe
that works with the 12-character SHAs in the index.

Not yet vendored: Kai 9000, RikkaHub, GPT Mobile (app-shaped, deliberately out of this
build), cloudflare/agents (Worker side), and "Arabic text normalisation", which the index
names as a wave-one item but does not list as a project with a repo and commit.

## Coordinates for the build (read off each clone)

| project | nearest tag at that commit | note |
|---|---|---|
| openai-kotlin | `4.2.0` (exact tag) | `VERSION_NAME=4.2.0`, publish as-is |
| markdown-renderer | `v0.42.0-b02-144-g1600205` | `VERSION_NAME=0.47.0-rc01`; the commit is 144 past the last tag, so a published 0.47.0-rc01 artifact may not be the same code |
| compose-richtext | `1.0.0-alpha05` (exact tag) | |
| highlights | `1.2.0` (exact tag) | |
| sqldelight | `2.4.1-10-g74b446bc5` | 10 commits past 2.4.1 |
| sherpa-onnx | `v2.0.3-83-g84325f30` | index commit is on the 2.0.x line, not 1.13.x |

Where the commit is not a tag, the honest options are: build the artifact from the clone
(`./gradlew publishToMavenLocal`), or pin the nearest published version and record that the
audit copy is not byte-identical to the binary. Decide per library; do not mix silently.

## Decisions recorded (owner, 2026-12-07)

- **sherpa-onnx**: the build pins **1.13.x (v1.13.8, commit `11afbd009a7f`)**, not the index
  commit. The index commit `84325f304142` sits on 2.0.x (`v2.0.3-83`), and 2.0.3 fails on our
  Arabic voice with `phoneme_codepoints is empty` because 2.0 dropped espeak-ng. The audit copy
  on disk stays the 2.0.x commit the index names; the binary that ships is 1.13.8. The gap is
  deliberate and recorded here.
- **markdown-renderer and sqldelight**: pin the nearest published artifact and record the gap.
  No `publishToMavenLocal` from the clone in a CI build: a locally published artifact makes the
  build unreproducible elsewhere, which is worse than a documented version gap.
- Everything else pins to the exact tag found at the commit: openai-kotlin `4.2.0`,
  compose-richtext `1.0.0-alpha05`, highlights `1.2.0`.
