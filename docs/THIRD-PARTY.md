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
