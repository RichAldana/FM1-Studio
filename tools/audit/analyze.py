#!/usr/bin/env python3
"""Reads what native/examples/audit_quality.rs wrote (OUT_DIR/manifest.json and the raw f32 files) and prints, for
each case: the level kept (dB), the distortion and noise (THD+N, dB under the tone), or the alias's level, or how much
of a distortion's sound is aliasing (not a harmonic). Then the 16-bit output's quantisation, with and without dither.
    python3 tools/audit/analyze.py OUT_DIR"""
import json, sys
import numpy as np

def seg(x):
    n = len(x)
    return x[int(n * 0.2):int(n * 0.85)]

def fit(x, f, fs):
    t = np.arange(len(x)) / fs
    m = np.stack([np.cos(2 * np.pi * f * t), np.sin(2 * np.pi * f * t), np.ones_like(t)], 1)
    c, *_ = np.linalg.lstsq(m, x, rcond=None)
    y = m @ c
    return np.hypot(c[0], c[1]), x - y, y - c[2]

def best_fit(x, f, fs):
    best = None
    for df in np.linspace(-0.02, 0.02, 401):
        a, r, y = fit(x, f * (1 + df), fs)
        if best is None or a > best[0]: best = (a, r, y, f * (1 + df))
    return best

def db(v): return 20 * np.log10(max(v, 1e-12))

def spur(x, fs):
    """the strongest line that is not the tone itself (dB under the tone), and where it is"""
    n = 1 << int(np.floor(np.log2(len(x))))
    p = np.abs(np.fft.rfft(x[:n] * np.blackman(n))) ** 2
    hz = np.arange(len(p)) * fs / n
    i0 = int(np.argmax(p))
    far = np.abs(hz - hz[i0]) > max(10.0, 6 * fs / n)
    far &= hz > 20
    j = int(np.argmax(np.where(far, p, 0)))
    return 10 * np.log10(max(p[j], 1e-30) / p[i0]), hz[j], hz[i0]

def harm(x, f, fs):
    n = 1 << int(np.floor(np.log2(len(x))))
    x = x[:n]
    w = np.blackman(n)
    p = np.abs(np.fft.rfft(x * w)) ** 2
    hz = np.arange(len(p)) * fs / n
    keep = np.zeros(len(p), bool)
    k = 1
    while k * f < fs / 2:
        keep |= np.abs(hz - k * f) < 8 * fs / n
        k += 1
    dc = hz < 20
    tot = p[~dc].sum()
    return 10 * np.log10(max(p[~dc & ~keep].sum(), 1e-30) / tot), k - 1

def main(d):
    man = json.load(open(f"{d}/manifest.json"))
    for extra in ("manifest_ra.json", "manifest_srt.json"):
        try: man += json.load(open(f"{d}/{extra}"))
        except FileNotFoundError: pass
    rows = []
    for c in man:
        x = seg(np.fromfile(f"{d}/{c['name']}.f32", dtype="<f4").astype(np.float64))
        if c["kind"] == "sine":
            a, r, y, fo = best_fit(x, c["fout"], c["fs"])
            thdn = db(np.sqrt(np.mean(r ** 2)) / np.sqrt(np.mean(y ** 2)))
            sp, at, main = spur(x, c["fs"])
            rows.append((c["name"], f"niveau {db(a / c['amp']):+6.2f} dB", f"THD+N {thdn:7.1f} dB   raie parasite {sp:6.1f} dB à {at:7.0f} Hz (son à {main:.0f} Hz)"))
        elif c["kind"] == "alias":
            a, r, y = fit(x, c["fout"], c["fs"])
            rows.append((c["name"], f"repli à {c['fout']:.0f} Hz", f"{db(a / c['amp']):7.1f} dB"))
        else:
            na, kh = harm(x, c["fout"], c["fs"])
            rows.append((c["name"], f"{kh} harmoniques sous Nyquist", f"repliement {na:7.1f} dB du total"))
    w = max(len(r[0]) for r in rows)
    for r in rows: print(f"{r[0]:<{w}}  {r[1]:<28} {r[2]}")
    # the output's 16 bits: rounded as the app does (clamp16), against TPDF dither
    fs, f = 44100.0, 1000.0
    rng = np.random.default_rng(1)
    t = np.arange(int(fs * 2)) / fs
    print()
    for lvl in (-40, -60, -80):
        s = 10 ** (lvl / 20) * 32768 * np.sin(2 * np.pi * f * t)
        q = np.round(s)
        dith = np.round(s + rng.uniform(-0.5, 0.5, len(s)) + rng.uniform(-0.5, 0.5, len(s)))
        for name, v in (("arrondi (app)", q), ("dither TPDF", dith)):
            h, _ = harm(v / 32768, f, fs)
            a, r, y = fit(v / 32768, f, fs)
            # the harmonics alone (distortion), against the noise: power in harmonic bins 2..
            n = 1 << 16; vv = (v / 32768)[:n]; win = np.blackman(n)
            p = np.abs(np.fft.rfft(vv * win)) ** 2; hz = np.arange(len(p)) * fs / n
            hb = np.zeros(len(p), bool)
            for k in range(2, 22): hb |= np.abs(hz - k * f) < 8 * fs / n
            fund = p[np.abs(hz - f) < 8 * fs / n].sum()
            print(f"16 bits {lvl} dBFS {name:<14} harmoniques {10*np.log10(max(p[hb].sum(),1e-30)/fund):7.1f} dB, "
                  f"THD+N {db(np.sqrt(np.mean(r**2))/np.sqrt(np.mean(y**2))):6.1f} dB")

if __name__ == "__main__":
    main(sys.argv[1])
