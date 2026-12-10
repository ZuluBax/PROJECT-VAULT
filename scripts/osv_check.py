"""Reads Maven coordinates (group:artifact:version) on stdin and checks each against osv.dev.
Exit code 1 if any has a known vulnerability. Sends only public library names and versions."""
import json
import sys
import urllib.request

coords = [line.strip() for line in sys.stdin if line.count(":") == 2]
query = {"queries": [{"package": {"ecosystem": "Maven", "name": c.rsplit(":", 1)[0]}, "version": c.rsplit(":", 1)[1]} for c in coords]}
request = urllib.request.Request(
    "https://api.osv.dev/v1/querybatch",
    data=json.dumps(query).encode(),
    headers={"Content-Type": "application/json", "User-Agent": "dependency-check"},
)
results = json.load(urllib.request.urlopen(request, timeout=60))["results"]
hits = [(c, [v["id"] for v in r.get("vulns", [])]) for c, r in zip(coords, results) if r.get("vulns")]
print(f"Shipped libraries checked: {len(coords)}")
for coord, ids in hits:
    print(f"  VULNERABLE: {coord}: {' '.join(ids)}")
print("No known vulnerabilities." if not hits else f"{len(hits)} vulnerable libraries.")
sys.exit(1 if hits else 0)
