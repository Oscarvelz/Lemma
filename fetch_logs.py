#!/usr/bin/env python3
"""Download the logs zip for a Lemma Actions run and print the tail of the
build job log. Usage: fetch_logs.py <run_id>"""
import importlib.util
import io
import sys
import urllib.request
import urllib.error
import zipfile

run_id = sys.argv[1]

spec = importlib.util.spec_from_file_location("gh", "/home/hatch/workspace/custom-connectors/custom.github/bin/gh.py")
gh = importlib.util.module_from_spec(spec)
sys.argv = ["gh.py"]
spec.loader.exec_module(gh)

sys.path.insert(0, "/opt/muse/skills/custom-connector-setup/bin")
from dynamic_credentials import add_surrogate_to_request

req = urllib.request.Request(
    f"https://api.github.com/repos/Oscarvelz/Lemma/actions/runs/{run_id}/logs", method="GET")
req.add_header("Accept", "application/vnd.github+json")
req.add_header("X-GitHub-Api-Version", "2022-11-28")
add_surrogate_to_request(req, "custom.github", allowed_hosts=["api.github.com"])

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None

try:
    urllib.request.build_opener(NoRedirect()).open(req, timeout=60)
    sys.exit("expected a redirect")
except urllib.error.HTTPError as e:
    location = e.headers.get("Location")
    if not location:
        raise

with urllib.request.urlopen(location, timeout=300) as resp:
    data = resp.read()

z = zipfile.ZipFile(io.BytesIO(data))
for name in z.namelist():
    print("=====", name)
    text = z.read(name).decode("utf-8", "replace")
    lines = text.splitlines()
    for line in lines:
        if "error:" in line.lower() or "FAILED" in line or "e: " in line or "Exception" in line:
            print(line)
    print("----- tail -----")
    for line in lines[-25:]:
        print(line)
