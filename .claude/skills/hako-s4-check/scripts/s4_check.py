"""Hako Pocket: compare the APK on the Xteink S4, the Ubuntu server, a local build and GitHub.

Read-only except `screenshot` (writes a local PNG) and `install` (adb install -r, keeps data).
Usage:
  python s4_check.py status [--apk PATH] [--serial S] [--host USER@HOST] [--key PATH]
  python s4_check.py screenshot --out PATH [--serial S]
  python s4_check.py install --apk PATH [--serial S]
"""
import argparse
import hashlib
import json
import re
import subprocess
import sys
import zipfile
from pathlib import Path

PACKAGE = "vn.nanase.hako"
SERIAL = "SA4B03CN2608082929X"
HOST = "nana@192.168.1.10"
KEY = str(Path.home() / ".ssh" / "hako-reader-deploy")
RELEASES = "/mnt/media/hako-reader/releases"
REPO = "https://github.com/nanasekoto/HakoReaderII.git"


def run(cmd, timeout=60, binary=False):
    try:
        r = subprocess.run(cmd, capture_output=True, timeout=timeout)
    except (OSError, subprocess.TimeoutExpired) as e:
        return None, str(e)
    out = r.stdout if binary else r.stdout.decode("utf-8", "replace").replace("\r\n", "\n")
    if r.returncode != 0:
        return None, r.stderr.decode("utf-8", "replace").strip() or f"exit {r.returncode}"
    return out, None


def adb(serial, *args, **kw):
    return run(["adb", "-s", serial, *args], **kw)


def device(serial):
    out, err = run(["adb", "devices"])
    if err:
        return {"error": "adb: " + err}
    if not re.search(rf"^{re.escape(serial)}\s+device$", out, re.M):
        return {"error": f"S4 {serial} không có trong 'adb devices' (chưa cắm, chưa bật USB debugging, hoặc chưa cho phép máy tính)"}
    info = {}
    dump, err = adb(serial, "shell", "dumpsys", "package", PACKAGE)
    if err or "versionCode=" not in (dump or ""):
        return {"error": f"Chưa cài {PACKAGE} trên S4"}
    for key in ("versionCode", "versionName", "lastUpdateTime"):
        m = re.search(rf"{key}=(\S+(?: \S+)?)", dump)
        if m:
            info[key] = m.group(1).split()[0] if key != "lastUpdateTime" else m.group(1)
    paths, _ = adb(serial, "shell", "pm", "path", PACKAGE)
    base = [p.split(":", 1)[1].strip() for p in (paths or "").splitlines() if p.endswith("base.apk")]
    if base:
        h, err = adb(serial, "shell", "sha256sum", base[0])
        info["sha256"] = h.split()[0] if h else "UNVERIFIED: " + str(err)
    return info


def server(host, key):
    script = (f"cd {RELEASES} && cat pocket-version.txt && sha256sum pocket.apk && "
              "ls -1t pocket-*.apk | head -3")
    out, err = run(["ssh", "-o", "BatchMode=yes", "-o", "ConnectTimeout=8", "-i", key, host, script], timeout=90)
    if err:
        return {"error": "ssh: " + err}
    lines = out.split()
    return {"version": lines[0], "sha256": lines[1], "recent": lines[3:]}


def github():
    out, err = run(["git", "ls-remote", "--tags", REPO])
    if err:
        return {"error": "git ls-remote: " + err}
    tags = re.findall(r"refs/tags/v(\d+(?:\.\d+)*)$", out, re.M)
    if not tags:
        return {"error": "Không thấy tag vX.Y.Z"}
    return {"latest_tag": max(tags, key=lambda t: tuple(map(int, t.split("."))))}


def local_apk(path):
    p = Path(path)
    if not p.is_file():
        return {"error": f"Không có file {p}"}
    info = {"path": str(p), "sha256": hashlib.sha256(p.read_bytes()).hexdigest()}
    out, err = run(["aapt", "dump", "badging", str(p)])
    if out:
        m = re.search(r"versionCode='(\d+)' versionName='([^']+)'", out)
        if m:
            info["versionCode"], info["versionName"] = m.groups()
    else:
        info["note"] = "Không có aapt: chỉ so hash, chưa đọc versionCode"
    with zipfile.ZipFile(p) as z:
        if "AndroidManifest.xml" not in z.namelist():
            info["error"] = "Không phải APK"
    return info


def status(a):
    result = {"s4": device(a.serial), "server": server(a.host, a.key), "github": github()}
    if a.apk:
        result["local_apk"] = local_apk(a.apk)
    hashes = {k: v.get("sha256") for k, v in result.items() if isinstance(v, dict) and re.fullmatch(r"[0-9a-f]{64}", str(v.get("sha256")))}
    versions = {"s4": result["s4"].get("versionName"), "server": result["server"].get("version"),
                "github": result["github"].get("latest_tag")}
    if a.apk:
        versions["local_apk"] = result["local_apk"].get("versionName")
    result["verdict"] = {
        "same_hash": sorted(hashes) if len(set(hashes.values())) == 1 and len(hashes) > 1 else None,
        "hash_mismatch": len(set(hashes.values())) > 1,
        "versions": versions,
        "versions_agree": len({v for v in versions.values() if v}) == 1,
        "missing": sorted(k for k, v in result.items() if isinstance(v, dict) and "error" in v),
    }
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0 if not result["verdict"]["missing"] and result["verdict"]["versions_agree"] and not result["verdict"]["hash_mismatch"] else 1


def screenshot(a):
    power, _ = adb(a.serial, "shell", "dumpsys", "power")
    if power and "mWakefulness=Awake" not in power:
        print("S4 đang ngủ (màn tắt): ảnh sẽ đen. Bấm nút nguồn trên S4 rồi chụp lại.")
        return 2
    png, err = adb(a.serial, "exec-out", "screencap", "-p", binary=True)
    if err or not png or not png.startswith(b"\x89PNG"):
        print("Chụp màn hình thất bại:", err)
        return 1
    out = Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(png)
    print(out)
    return 0


def install(a):
    info = local_apk(a.apk)
    current = device(a.serial)
    if "error" in info:
        print(info["error"]); return 1
    if "versionCode" in info and "versionCode" in current and int(info["versionCode"]) < int(current["versionCode"]):
        print(f"Từ chối: versionCode {info['versionCode']} thấp hơn bản đang cài {current['versionCode']}")
        return 1
    out, err = adb(a.serial, "install", "-r", a.apk, timeout=600)
    print(out or err)
    if err:
        return 1
    after = device(a.serial)
    print(json.dumps({"before": current, "after": after, "apk_sha256": info["sha256"],
                      "installed_matches_apk": after.get("sha256") == info["sha256"]}, ensure_ascii=False, indent=2))
    return 0 if after.get("sha256") == info["sha256"] else 1


def main():
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    for name in ("status", "screenshot", "install"):
        p = sub.add_parser(name)
        p.add_argument("--serial", default=SERIAL)
        if name == "status":
            p.add_argument("--apk")
            p.add_argument("--host", default=HOST)
            p.add_argument("--key", default=KEY)
        if name == "screenshot":
            p.add_argument("--out", required=True)
        if name == "install":
            p.add_argument("--apk", required=True)
    a = ap.parse_args()
    sys.stdout.reconfigure(encoding="utf-8")
    return {"status": status, "screenshot": screenshot, "install": install}[a.cmd](a)


if __name__ == "__main__":
    sys.exit(main())
