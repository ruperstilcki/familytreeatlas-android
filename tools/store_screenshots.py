#!/usr/bin/env python3
"""Play Store screenshots from the release build on the emulator, in English and Serbian (Latin).

Needs a running emulator (emulator-5554) and the release APK. Uses the Petrović family from
spec/fixtures/merge/independent (a.ged as the tree, b.ged as a received file for the merge screen).
Writes store/screenshots/<lang>/NN-name.png at 1080 x 2160 (Play allows at most 2:1).

Run: python3 tools/store_screenshots.py ~/Android/Sdk/platform-tools/adb app/build/outputs/apk/release/app-release.apk
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ADB = [sys.argv[1], "-s", "emulator-5554"]
APK = sys.argv[2]
PKG = "app.familytreeatlas"
OUT = ROOT / "store/screenshots"

TEXT = {
    "en": {"import": "Import as a new tree", "merge_into": "Merge into “Porodica Petrović”", "search": "Search",
           "relatives": "Relatives", "more": "More", "show": "Show in tree", "export": "Export", "back": "Back"},
    "sr-Latn": {"import": "Uvezi kao novo stablo", "merge_into": "Spoji sa „Porodica Petrović“", "search": "Pretraga",
                "relatives": "Rodbina", "more": "Još", "show": "Prikaži u stablu", "export": "Izvezi", "back": "Nazad"},
}


def adb(*args, check=True):
    r = subprocess.run(ADB + list(args), capture_output=True, text=True)
    if check and r.returncode != 0:
        raise RuntimeError(f"adb {args}: {r.stderr or r.stdout}")
    return r.stdout


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
    out = []
    for n in ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml")).iter("node"):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds", "[0,0][0,0]")))
        out.append({"text": n.get("text", ""), "desc": n.get("content-desc", ""), "cls": n.get("class", ""),
                    "x": (x1 + x2) // 2, "y": (y1 + y2) // 2})
    return out


def find(label, timeout=20, exact=True):
    end = time.time() + timeout
    while time.time() < end:
        for n in nodes():
            for v in (n["text"], n["desc"]):
                if (v == label) if exact else (label in v):
                    return n
        time.sleep(0.7)
    raise AssertionError(f"not found: {label!r}: {[n['text'] or n['desc'] for n in nodes() if n['text'] or n['desc']][:30]}")


def tap(label, **kw):
    n = find(label, **kw)
    adb("shell", "input", "tap", str(n["x"]), str(n["y"]))
    time.sleep(1.0)


def type_into(index, text):
    f = [n for n in nodes() if n["cls"] == "android.widget.EditText"][index]
    adb("shell", "input", "tap", str(f["x"]), str(f["y"]))
    time.sleep(1.2)
    adb("shell", "input", "text", text)
    time.sleep(0.8)


def hide_keyboard():
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "4")
        time.sleep(0.6)


def shot(lang, name):
    time.sleep(1.5)
    folder = OUT / lang
    folder.mkdir(parents=True, exist_ok=True)
    png = folder / f"{name}.png"
    png.write_bytes(subprocess.run(ADB + ["exec-out", "screencap", "-p"], capture_output=True).stdout)
    Image.open(png).convert("RGB").save(png, optimize=True)  # Play wants 24-bit PNG, no alpha
    print("  ", folder / f"{name}.png")


def push_media(local: Path, name: str) -> str:
    adb("push", str(local), f"/sdcard/Download/{name}")
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", f"file:///sdcard/Download/{name}")
    time.sleep(2)
    row = adb("shell", "content", "query", "--uri", "content://media/external/file", "--projection", "_id",
              "--where", f"\"_display_name='{name}'\"")
    media_id = re.findall(r"_id=(\d+)", row)[-1]
    return f"content://media/external/file/{media_id}"


def open_file(uri):
    adb("shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", uri, "-t", "application/octet-stream",
        "--grant-read-uri-permission", "-n", f"{PKG}/.MainActivity")


def demo_status_bar(on: bool):
    adb("shell", "settings", "put", "global", "sysui_demo_allowed", "1")
    send = lambda *extra: adb("shell", "am", "broadcast", "-a", "com.android.systemui.demo", *extra, check=False)
    if not on:
        send("-e", "command", "exit")
        return
    send("-e", "command", "exit")  # start clean
    send("-e", "command", "enter")
    send("-e", "command", "clock", "-e", "hhmm", "1200")
    send("-e", "command", "battery", "-e", "level", "100", "-e", "plugged", "false")
    # No "network" command: on the emulator its icons pile up after every locale or density change.
    # Network and satellite icons are hidden through the status bar's icon blocklist instead.
    send("-e", "command", "notifications", "-e", "visible", "false")


# The chart at a lower density shows more of the family on one screen; other screens keep the default.
TREE_DENSITY = 300


def start_app():
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")


HIDDEN_ICONS = "satellite,wifi,mobile,airplane,ethernet,vpn,data_saver,location"


def main():
    adb("shell", "wm", "size", "1080x2160")
    adb("shell", "settings", "put", "secure", "icon_blacklist", HIDDEN_ICONS)
    # Not demo mode: on the emulator it adds network icons of its own that pile up after every
    # locale or density change, and the blocklist does not hide those.
    demo_status_bar(False)
    try:
        adb("uninstall", PKG, check=False)
        adb("install", "-r", APK)
        tree_file = push_media(ROOT / "spec/fixtures/merge/independent/a.ged", "Porodica_Petrović.ged")
        received = push_media(ROOT / "spec/fixtures/merge/independent/b.ged", "Petrovici_od_rodjaka.ged")
        for lang, t in TEXT.items():
            print(lang)
            adb("shell", "am", "force-stop", PKG)
            adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", lang)
            time.sleep(1)
            if lang == "en":
                open_file(tree_file)
                tap(t["import"])
            else:
                start_app()
                tap("Porodica Petrović")
            # Profile, then the tree centred on Dragan, in the middle generation.
            tap(t["search"], exact=False)
            type_into(0, "dragan")
            tap("Dragan Petrović")
            find(t["relatives"])
            shot(lang, "02-profile")
            # Density first, so the chart is centred on Dragan at the density it is shot in.
            adb("shell", "wm", "density", str(TREE_DENSITY))
            time.sleep(3)
            tap(t["more"])
            tap(t["show"])
            shot(lang, "01-tree")
            adb("shell", "wm", "density", "reset")
            time.sleep(3)
            tap(t["more"])
            tap(t["export"])
            shot(lang, "05-export")
            adb("shell", "input", "keyevent", "4")
            time.sleep(1)
            # The received tree has names in Cyrillic: "jovan" also finds Јован Петровић.
            if lang == "en":
                open_file(received)
                tap(t["import"])
            else:
                start_app()
                tap("Petrovici od rodjaka")
            tap(t["search"], exact=False)
            type_into(0, "jovan")  # adb cannot type Cyrillic, which is the point: Latin finds Cyrillic
            hide_keyboard()
            shot(lang, "03-search")
            open_file(received)
            tap(t["merge_into"])
            time.sleep(3)
            shot(lang, "04-merge")
    finally:
        demo_status_bar(False)
        adb("shell", "settings", "delete", "secure", "icon_blacklist", check=False)
        adb("shell", "wm", "density", "reset")
        adb("shell", "wm", "size", "reset")
        adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "", check=False)


if __name__ == "__main__":
    main()
