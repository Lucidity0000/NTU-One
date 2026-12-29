"""Release checks for the complete, permission-free Android package."""
import re
import subprocess
import sys
from pathlib import Path
from zipfile import ZipFile

apk, aapt = sys.argv[1:3]
def info(command):
    return subprocess.check_output([aapt, "dump", command, apk], text=True)

badging = info("badging")
for value in ("package: name='app.ntucool.companion'", "sdkVersion:'26'",
              "targetSdkVersion:'36'", "launchable-activity: name='app.ntucool.companion.StudentActivity'"):
    assert value in badging, (value, badging[:1200])
assert "application-debuggable" not in badging
assert "uses-permission" not in info("permissions"), "This build should need no permissions."
with ZipFile(apk) as archive:
    files = set(archive.namelist())
    assert len(files) == len(archive.namelist())
    assert archive.testzip() is None
    assert "assets/mobile/demo.json" in files and "assets/mobile/DM-Sans.ttf" in files
    assert len([name for name in files if name.startswith("assets/mobile/") and name.endswith(".png")]) >= 40
    assert archive.read("classes.dex").startswith(b"dex\n")
    assert not any(name.startswith("lib/") for name in files), "Unexpected ABI restriction."
    for name in files:
        assert not name.lower().endswith((".env", ".jks", ".keystore", ".p12", ".pem", ".map"))
    assets = {n.removeprefix("assets/planner/") for n in files if n.startswith("assets/planner/")}
    assert {"index.html", "icon.svg", "campus.png", "alex.svg", "notices.txt"}.issubset(assets)
    assert len([n for n in assets if n.startswith("covers/")]) == 6
    assert any(n.startswith("assets/import.worker-") and n.endswith(".js") for n in assets)
    assert any(n.startswith("assets/dm-sans-") and n.endswith(".woff2") for n in assets)
    html = archive.read("assets/planner/index.html").decode()
    for path in re.findall(r'(?:href|src)="/([^"]+)"', html):
        assert path in assets, path
    bundle = next(n for n in assets if n.startswith('assets/index-') and n.endswith('.js'))
    script = archive.read("assets/planner/" + bundle)
    assert b"NTU_COOL_EXPORT_V1" in script
    assert b"/api/status" not in script, "Unexpected startup request in Android edition"
    print(f"Verified {Path(apk).name} with {len(assets)} offline assets. Min API 26, target 36, no permissions.")
