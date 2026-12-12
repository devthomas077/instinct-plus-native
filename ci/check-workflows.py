#!/usr/bin/env python3
"""The three things that cost tonight three runs, checked before a push instead of after.

Each of these made a whole run fail with no test executed:

  1. A duplicate YAML key. `screens` ended up with two `if:` lines and GitHub refused the file:
     the run failed instantly with zero jobs (run 49005929680).
  2. A multi-line `script:` in an emulator step. The emulator action runs the script one line at a
     time, so `if [ -n "" ]; then` arrived at sh alone and died with "expecting fi" (run
     49006805820, all three jobs).
  3. A shell block that does not parse. `run:` bodies and ci/*.sh are handed to `bash -n`.

Exit code is 1 when anything is found, so a pre-push hook can refuse the push.
"""
import glob
import subprocess
import sys

try:
    import yaml
except ImportError:
    print("check-workflows: PyYAML is not installed, so nothing was checked")
    sys.exit(0)


class Strict(yaml.SafeLoader):
    pass


def _no_duplicates(loader, node, deep=False):
    mapping = {}
    for key_node, value_node in node.value:
        key = loader.construct_object(key_node, deep=deep)
        if key in mapping:
            raise yaml.YAMLError(
                "duplicate key %r at line %d" % (key, key_node.start_mark.line + 1)
            )
        mapping[key] = loader.construct_object(value_node, deep=deep)
    return mapping


Strict.add_constructor(yaml.resolver.BaseResolver.DEFAULT_MAPPING_TAG, _no_duplicates)

problems = []


def walk(node, path, file):
    if isinstance(node, dict):
        for k, v in node.items():
            walk(v, path + [str(k)], file)
    elif isinstance(node, list):
        for i, v in enumerate(node):
            walk(v, path + [str(i)], file)
    elif isinstance(node, str):
        # (2) an emulator step's script may be a list of commands, but not control flow: a
        # multi-line `if ... fi` arrived at sh as its first line and died with "expecting fi"
        # (run 49006805820). Plain sequences of commands have always worked, so only control flow
        # is refused here.
        if path and path[-1] == "script" and "\n" in node.strip():
            # comments talk about the code; only the lines sh would run are inspected
            code = "\n".join(l for l in node.splitlines() if not l.strip().startswith("#"))
            words = code.split()
            if any(w in words for w in ("if", "then", "fi", "for", "while", "do", "done")):
                problems.append("%s: %s is a multi-line script with control flow; the emulator "
                                "action does not keep it in one piece (put it in ci/*.sh and call "
                                "that instead)" % (file, ".".join(path)))
        # (3) shell bodies have to parse
        if path and path[-1] in ("run", "script") and not node.strip().startswith("bash "):
            if path[-1] == "run":
                r = subprocess.run(["bash", "-n"], input=node, text=True, capture_output=True)
                if r.returncode != 0:
                    problems.append("%s: %s does not parse: %s" % (
                        file, ".".join(path), r.stderr.strip().splitlines()[0] if r.stderr else ""))


for f in sorted(glob.glob(".github/workflows/*.yml")) + sorted(glob.glob(".github/workflows/*.yaml")):
    try:
        doc = yaml.load(open(f, encoding="utf-8"), Loader=Strict)
    except yaml.YAMLError as e:
        problems.append("%s: %s" % (f, str(e).replace("\n", " ")))
        continue
    walk(doc, [], f)

for f in sorted(glob.glob("ci/*.sh")):
    r = subprocess.run(["bash", "-n", f], capture_output=True, text=True)
    if r.returncode != 0:
        problems.append("%s: %s" % (f, r.stderr.strip().splitlines()[0] if r.stderr else ""))

if problems:
    print("check-workflows: %d problem(s)" % len(problems))
    for p in problems:
        print("  " + p)
    sys.exit(1)

print("check-workflows: clean (%d workflows, %d shell files)" % (
    len(glob.glob(".github/workflows/*.yml")), len(glob.glob("ci/*.sh"))))
