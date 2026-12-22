#!/usr/bin/env python3
"""Push the current Muse avatar to Muse for Android Auto, automatically.

Converts an avatar image (webp/png/jpg) to a center-cropped 512x512
JPEG, pushes it over ADB to the app-specific external files dir
(no runtime permission involved), broadcasts SET_AVATAR so the app
imports it with no picker and no UI, then verifies by reading back
the avatar_status.txt receipt and comparing SHA-256 hashes.

Usage:
    tools/push-avatar.py /path/to/current-avatar.webp
    tools/push-avatar.py --serial localhost:14153 avatar.png
    tools/push-avatar.py --clear

With no --serial, the Fold8 lane helper ~/workspace/bin/adb-ensure.sh
is used when present (it starts its own tailnet forwarder in this
invocation, which is why this tool runs it as a subprocess and uses
the serial it prints immediately). Otherwise a single attached adb
device is used.

Exit codes: 0 verified, 2 usage/input error, 3 no device,
4 push or broadcast failed, 5 receipt verification failed.

Never commit a personal avatar image. This tool takes the path at
runtime; the repo ships only the generic placeholder art.
"""
import argparse
import hashlib
import os
import subprocess
import sys
import tempfile
import time

PKG = "com.jonathancruzate.metamuseandroidauto"
REMOTE_DIR = f"/sdcard/Android/data/{PKG}/files"
REMOTE_AVATAR = f"{REMOTE_DIR}/muse_avatar.jpg"
REMOTE_STATUS = f"{REMOTE_DIR}/avatar_status.txt"
ACTION_SET = f"{PKG}.SET_AVATAR"
ACTION_CLEAR = f"{PKG}.CLEAR_AVATAR"


def fail(code, msg):
    print(f"push-avatar: ERROR: {msg}", file=sys.stderr)
    sys.exit(code)


def run(cmd, timeout=60):
    return subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)


def find_adb(explicit):
    if explicit:
        return explicit
    for cand in (os.path.expanduser("~/.local/bin/adb"), "adb"):
        r = run([cand, "version"], timeout=15) if os.path.sep in cand else None
        if r is not None and r.returncode == 0:
            return cand
    return "adb"


def find_serial(adb, explicit):
    if explicit:
        return explicit
    ensure = os.path.expanduser("~/workspace/bin/adb-ensure.sh")
    if os.path.isfile(ensure):
        print("push-avatar: resolving Fold8 ADB lane via adb-ensure.sh ...")
        r = subprocess.run([ensure], capture_output=True, text=True, timeout=300)
        serial = (r.stdout or "").strip().splitlines()
        if r.returncode == 0 and serial:
            return serial[-1].strip()
        fail(3, "adb-ensure.sh could not reach the phone. "
                f"stderr tail: {(r.stderr or '').strip()[-500:]}")
    r = run([adb, "devices"], timeout=30)
    devices = [ln.split()[0] for ln in r.stdout.splitlines()[1:]
               if ln.strip().endswith("\tdevice")]
    if len(devices) == 1:
        return devices[0]
    fail(3, f"expected exactly one adb device, found {devices or 'none'}. "
            "Pass --serial.")


def adb_shell(adb, serial, *args, timeout=60):
    return run([adb, "-s", serial, "shell", *args], timeout=timeout)


def parse_receipt(text):
    out = {}
    for line in (text or "").splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            out[k.strip()] = v.strip()
    return out


def read_receipt(adb, serial):
    r = adb_shell(adb, serial, "cat", REMOTE_STATUS, timeout=30)
    if r.returncode != 0:
        return {}
    return parse_receipt(r.stdout)


def main():
    ap = argparse.ArgumentParser(
        description="Set the Muse for Android Auto avatar automatically over ADB.")
    ap.add_argument("image", nargs="?", help="avatar image path (webp/png/jpg)")
    ap.add_argument("--serial", help="adb serial (default: adb-ensure.sh lane)")
    ap.add_argument("--adb", help="adb binary path")
    ap.add_argument("--clear", action="store_true",
                    help="clear the avatar back to generic instead of setting it")
    ap.add_argument("--no-launch-fallback", action="store_true",
                    help="do not open MainActivity if the broadcast receipt "
                         "does not appear (onResume import is the fallback)")
    ap.add_argument("--timeout", type=int, default=20,
                    help="seconds to wait for the receipt (default 20)")
    args = ap.parse_args()

    if not args.clear and not args.image:
        ap.error("an image path is required unless --clear is given")
    if args.image and not os.path.isfile(args.image):
        fail(2, f"image not found: {args.image}")

    adb = find_adb(args.adb)
    serial = find_serial(adb, args.serial)
    print(f"push-avatar: device {serial}")

    # Installed check with a clear message.
    r = adb_shell(adb, serial, "pm", "path", PKG, timeout=30)
    if r.returncode != 0 or "package:" not in r.stdout:
        fail(3, f"{PKG} is not installed on {serial}. Install the APK first.")

    if args.clear:
        r = adb_shell(adb, serial, "am", "broadcast", "-a", ACTION_CLEAR,
                      "-n", f"{PKG}/.DriveReceiver", timeout=30)
        if r.returncode != 0:
            fail(4, f"CLEAR_AVATAR broadcast failed: {r.stdout} {r.stderr}")
        time.sleep(2)
        receipt = read_receipt(adb, serial)
        print(f"push-avatar: clear broadcast sent; receipt now: {receipt or 'absent (expected)'}")
        return 0

    try:
        from PIL import Image
    except ImportError:
        fail(2, "Pillow (PIL) is required, same as build.sh uses. "
                "Install with: pip install --user Pillow")

    with tempfile.TemporaryDirectory() as td:
        local = os.path.join(td, "muse_avatar.jpg")
        try:
            src = Image.open(args.image).convert("RGB")
        except Exception as e:
            fail(2, f"could not open image {args.image}: {e}")
        side = min(src.size)
        x, y = (src.size[0] - side) // 2, (src.size[1] - side) // 2
        src.crop((x, y, x + side, y + side)).resize((512, 512), Image.LANCZOS).save(
            local, quality=90)
        pushed_sha = hashlib.sha256(open(local, "rb").read()).hexdigest()
        print(f"push-avatar: converted {args.image} ({src.size[0]}x{src.size[1]}) "
              f"to 512x512 JPEG sha256={pushed_sha}")

        r = adb_shell(adb, serial, "mkdir", "-p", REMOTE_DIR, timeout=30)
        if r.returncode != 0:
            fail(4, f"mkdir {REMOTE_DIR} failed: {r.stdout} {r.stderr}")
        r = run([adb, "-s", serial, "push", local, REMOTE_AVATAR], timeout=120)
        if r.returncode != 0:
            fail(4, f"adb push failed: {r.stdout} {r.stderr}")
        print(f"push-avatar: pushed to {REMOTE_AVATAR}")

    r = adb_shell(adb, serial, "am", "broadcast", "-a", ACTION_SET,
                  "-n", f"{PKG}/.DriveReceiver", timeout=30)
    if r.returncode != 0:
        fail(4, f"SET_AVATAR broadcast failed: {r.stdout} {r.stderr}")
    print("push-avatar: SET_AVATAR broadcast sent, verifying receipt ...")

    deadline = time.time() + args.timeout
    launched = False
    receipt = {}
    while time.time() < deadline:
        receipt = read_receipt(adb, serial)
        if receipt.get("source_sha256") == pushed_sha and \
                receipt.get("result") in ("imported", "unchanged") and \
                receipt.get("internal_sha256"):
            print(f"push-avatar: VERIFIED result={receipt['result']} "
                  f"source={receipt.get('source')} "
                  f"source_sha256={receipt['source_sha256']} "
                  f"internal_sha256={receipt['internal_sha256']}")
            return 0
        if receipt.get("result", "").startswith("error"):
            fail(5, f"app reported {receipt['result']} for this push: {receipt}")
        # Halfway with no matching receipt: the broadcast may not have
        # woken a stopped process. Opening MainActivity triggers the
        # same automatic import in onResume.
        if not launched and not args.no_launch_fallback and \
                time.time() > deadline - args.timeout / 2:
            launched = True
            print("push-avatar: no receipt yet, opening MainActivity "
                  "(onResume automatic import fallback) ...")
            adb_shell(adb, serial, "am", "start", "-n", f"{PKG}/.MainActivity",
                      timeout=30)
        time.sleep(1)

    fail(5, f"receipt did not verify within {args.timeout}s. "
            f"Last receipt: {receipt or 'absent'}. Expected "
            f"source_sha256={pushed_sha}. Check the app is v2.8.0 or newer "
            "and its crash log panel.")


if __name__ == "__main__":
    sys.exit(main())
