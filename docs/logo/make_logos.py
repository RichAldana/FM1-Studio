#!/usr/bin/env python3
# FM1 Mix logo proposals (original drawings, glyphs built from strokes: no font, no Roland mark).
# Writes logo-{a,b,c}.svg (108x108, the adaptive icon's canvas) and, for the chosen one, the Android resources.
import sys, os
DARK, AMBER, CREAM, GREY, INK = "#3A3C41", "#F29B38", "#F3E9DA", "#8E8C87", "#1E1F22"

def glyph(ch, x, y, w, h):
    if ch == "F":  return f"M{x},{y+h}L{x},{y}L{x+w},{y}M{x},{y+h*0.5}L{x+w*0.8},{y+h*0.5}"
    if ch == "M":  return f"M{x},{y+h}L{x},{y}L{x+w/2},{y+h*0.58}L{x+w},{y}L{x+w},{y+h}"
    if ch == "1":  return f"M{x+w*0.15},{y+h*0.28}L{x+w*0.62},{y}L{x+w*0.62},{y+h}"
    if ch == "I":  return f"M{x+w/2},{y}L{x+w/2},{y+h}"
    if ch == "X":  return f"M{x},{y}L{x+w},{y+h}M{x+w},{y}L{x},{y+h}"
    raise ValueError(ch)

def word(s, cx, y, w, h, gap):
    tot = len(s) * w + (len(s) - 1) * gap
    x = cx - tot / 2
    out = []
    for c in s:
        out.append(glyph(c, round(x, 2), y, w, h)); x += w + gap
    return "".join(out)

def r(x, y, w, h, c, rx=0): return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{rx}" fill="{c}"/>'
def p(d, c, sw, cap="butt"): return f'<path d="{d}" fill="none" stroke="{c}" stroke-width="{sw}" stroke-linecap="{cap}" stroke-linejoin="miter"/>'

def logo_a():   # the strip: big FM1, MIX under it, three colour bands
    bg = r(0, 0, 108, 108, DARK)
    fg = (p(word("FM1", 54, 30, 14, 26, 8), AMBER, 5.5) + p(word("MIX", 54, 63, 8, 11, 5), CREAM, 3)
          + r(27, 80, 54, 2.6, AMBER) + r(27, 84, 54, 2.6, CREAM) + r(27, 88, 54, 2.6, GREY))
    return bg, fg

def logo_b():   # the faders: four sliders at different heights, FM1 under
    bg = r(0, 0, 108, 108, DARK)
    xs = [30, 45, 60, 75]; hs = [26, 44, 34, 50]
    fg = ""
    for x, hcap in zip(xs, hs):
        fg += r(x - 1.3, 22, 2.6, 36, INK, 1.3)
        fg += r(x - 5, 22 + 36 - hcap * 0.72 - 3.5, 10, 7, CREAM if x != 60 else AMBER, 1.5)
    fg += p(word("FM1", 54, 66, 12, 18, 7), AMBER, 4.4)
    return bg, fg

def logo_c():   # amber plate, a stepped line (the sequencer's steps), FM1 and MIX in dark
    bg = r(0, 0, 108, 108, AMBER)
    steps = "M24,66L24,58L36,58L36,70L48,70L48,54L60,54L60,66L72,66L72,60L84,60"
    fg = p(word("FM1", 54, 26, 14, 24, 8), INK, 5.2) + p(steps, INK, 2.6) + p(word("MIX", 54, 78, 7, 9, 5), INK, 2.6)
    return bg, fg

def svg(bg, fg, mask=""):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="432" height="432">{bg}{fg}</svg>')

def android(fg_svg_parts):
    pass

if __name__ == "__main__":
    for k, f in (("a", logo_a), ("b", logo_b), ("c", logo_c)):
        bg, fg = f()
        open(f"logo-{k}.svg", "w").write(svg(bg, fg))
    print("ok")

# ---- the Android resources for one proposal: python3 make_logos.py android a
import re
def to_android(k, res):
    bg, fg = {"a": logo_a, "b": logo_b, "c": logo_c}[k]()
    color = re.search(r'fill="(#[0-9A-Fa-f]{6})"', bg).group(1)
    items = []
    for m in re.finditer(r'<rect x="([\d.]+)" y="([\d.]+)" width="([\d.]+)" height="([\d.]+)"(?: rx="([\d.]+)")? fill="(#\w+)"/>', fg):
        x, y, w, h, _, c = m.groups(); x, y, w, h = map(float, (x, y, w, h))
        items.append(f'<path android:fillColor="{c}" android:pathData="M{x},{y}h{w}v{h}h-{w}z"/>')
    for m in re.finditer(r'<path d="([^"]+)" fill="none" stroke="(#\w+)" stroke-width="([\d.]+)"', fg):
        d, c, sw = m.groups()
        items.append(f'<path android:pathData="{d}" android:strokeColor="{c}" android:strokeWidth="{sw}" android:strokeLineJoin="miter"/>')
    os.makedirs(f"{res}/drawable", exist_ok=True); os.makedirs(f"{res}/mipmap-anydpi-v26", exist_ok=True); os.makedirs(f"{res}/values", exist_ok=True)
    open(f"{res}/drawable/ic_launcher_foreground.xml", "w").write(
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
        '  <group android:scaleX="0.85" android:scaleY="0.85" android:pivotX="54" android:pivotY="54">\n    ' + "\n    ".join(items) + "\n  </group>\n</vector>\n")
    open(f"{res}/values/ic_launcher_background.xml", "w").write(f'<resources><color name="ic_launcher_background">{color}</color></resources>\n')
    ad = ('<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n  <background android:drawable="@color/ic_launcher_background"/>\n'
          '  <foreground android:drawable="@drawable/ic_launcher_foreground"/>\n  <monochrome android:drawable="@drawable/ic_launcher_foreground"/>\n</adaptive-icon>\n')
    open(f"{res}/mipmap-anydpi-v26/ic_launcher.xml", "w").write(ad)
    open(f"{res}/mipmap-anydpi-v26/ic_launcher_round.xml", "w").write(ad)

if len(sys.argv) > 2 and sys.argv[1] == "android":
    to_android(sys.argv[2], os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/main/res"))
