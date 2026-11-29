#!/usr/bin/env python3
"""Read GitHub Actions runs for Oscarvelz/Lemma using the connector credential."""
import importlib.util
import json
import sys

spec = importlib.util.spec_from_file_location("gh", "/home/hatch/workspace/custom-connectors/custom.github/bin/gh.py")
gh = importlib.util.module_from_spec(spec)
sys.argv = ["gh.py"]
spec.loader.exec_module(gh)

runs = gh.call("GET", "/repos/Oscarvelz/Lemma/actions/runs?per_page=5")
for r in runs.get("workflow_runs", []):
    print(json.dumps({
        "id": r["id"], "name": r["name"], "status": r["status"],
        "conclusion": r["conclusion"], "head_sha": r["head_sha"][:8],
        "created_at": r["created_at"], "html_url": r["html_url"],
    }))
