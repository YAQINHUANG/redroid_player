# -*- coding: utf-8 -*-
from pathlib import Path
import re
import xml.etree.ElementTree as ET

p = Path(r"E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/res/values/strings.xml")
text = p.read_text(encoding="utf-8-sig")
fixed = text.replace("?/string>", "</string>")
# Fix ellipsis that may have become replacement char before </string>
fixed = fixed.replace("\ufffd</string>", "…</string>")
for i, line in enumerate(fixed.splitlines(), 1):
    if "<string" in line and "</string>" not in line and "/>" not in line:
        print("still", i, repr(line))
p.write_text(fixed, encoding="utf-8")
ET.fromstring(fixed)
print("XML OK")
for key in [
    "pref_gesture_tap_left_default",
    "pref_gesture_tap_center_default",
    "pref_gesture_tap_right_default",
    "ui_time_pair",
]:
    m = re.search(rf'name="{key}"[^>]*>([^<]*)', fixed)
    print(key, "=>", m.group(1) if m else "MISSING")
