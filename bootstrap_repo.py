#!/usr/bin/env python3
"""Create the first commit on the empty Oscarvelz/Lemma repo via the Contents API,
so the branch exists and gh.py commit can build on it afterwards."""
import base64
import importlib.util
import sys

spec = importlib.util.spec_from_file_location("gh", "/home/hatch/workspace/custom-connectors/custom.github/bin/gh.py")
gh = importlib.util.module_from_spec(spec)
sys.argv = ["gh.py"]  # gh.py only runs commands under __main__, safe to load
spec.loader.exec_module(gh)

with open("/home/hatch/workspace/lemma-work/README.md", "rb") as f:
    content = base64.b64encode(f.read()).decode()

result = gh.call("PUT", "/repos/Oscarvelz/Lemma/contents/README.md",
                 {"message": "Lemma: initial commit", "content": content, "branch": "main"})
print(result["commit"]["sha"])
