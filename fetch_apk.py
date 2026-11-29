#!/usr/bin/env python3
"""Download a Lemma build artifact for a given run id and extract the APK
to a target path. Usage: fetch_apk.py <run_id> <out_apk_path>"""
import importlib.util
import io
import sys
import urllib.request
import urllib.error
import zipfile

run_id, out_path = sys.argv[1], sys.argv[2]

spec = importlib.util.spec_from_file_location("gh", "/home/hatch/workspace/custom-connectors/custom.github/bin/gh.py")
gh = importlib.util.module_from_spec(spec)
sys.argv = ["gh.py"]
spec.loader.exec_module(gh)

arts = gh.call("GET", f"/repos/Oscarvelz/Lemma/actions/runs/{run_id}/artifacts")
if not arts.get("artifacts"):
    sys.exit("no artifacts")
art = arts["artifacts"][0]
print("artifact", art["id"], art["name"], art["size_in_bytes"])

sys.path.insert(0, "/opt/muse/skills/custom-connector-setup/bin")
from dynamic_credentials import add_surrogate_to_request

req = urllib.request.Request(art["archive_download_url"], method="GET")
req.add_header("Accept", "application/vnd.github+json")
req.add_header("X-GitHub-Api-Version", "2022-11-28")
add_surrogate_to_request(req, "custom.github", allowed_hosts=["api.github.com"])

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None

try:
    urllib.request.build_opener(NoRedirect()).open(req, timeout=60)
    sys.exit("expected a redirect, got success")
except urllib.error.HTTPError as e:
    location = e.headers.get("Location")
    if not location:
        raise

with urllib.request.urlopen(location, timeout=300) as resp:
    data = resp.read()

z = zipfile.ZipFile(io.BytesIO(data))
names = z.namelist()
print("zip contents", names)
apk_name = next(n for n in names if n.endswith(".apk"))
with open(out_path, "wb") as f:
    f.write(z.read(apk_name))
print("saved", out_path)
