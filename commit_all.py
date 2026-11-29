#!/usr/bin/env python3
"""Commit every file in this tree to Oscarvelz/Lemma main in one commit."""
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.abspath(__file__))
GH = os.path.expanduser("~/workspace/custom-connectors/custom.github/bin/gh.py")
MESSAGE = sys.argv[1] if len(sys.argv) > 1 else "Lemma 1.0.0"

pairs = []
for dirpath, dirnames, filenames in os.walk(ROOT):
    dirnames[:] = [d for d in dirnames if d not in (".git",)]
    for fn in filenames:
        full = os.path.join(dirpath, fn)
        rel = os.path.relpath(full, ROOT)
        pairs.append(f"{rel}={full}")
pairs.sort()
print(f"{len(pairs)} files")
cmd = ["python3", GH, "commit", "Oscarvelz/Lemma", "main", MESSAGE] + pairs
r = subprocess.run(cmd, capture_output=True, text=True)
print(r.stdout)
print(r.stderr, file=sys.stderr)
sys.exit(r.returncode)
