#!/usr/bin/env python3
"""Writes the faders profiles that come with the app (assets/fader-profiles/*.txt).

Two sources: the input profiles of QLC+ (below) and, for the MiniLab 3, the MIDI implementation chart Arturia publishes.

Source: the input profiles of QLC+ (Q Light Controller Plus, Apache-2.0, resources/inputprofiles/*.qxi, read on
29 November 2026). In a .qxi, a channel number below 128 is a MIDI control change (CC) number; 128..255 is a note;
513 is the pitch wheel; with a MIDI channel in the 4 high bits (number >> 12) when the profile spans several channels.
A profile in this app is 8 faders, each one CC on one channel ("cc:channel:origin:value"), so only the CC faders and
knobs of a controller can be written here (the pitch-wheel faders of a Mackie-style surface, like the M-VAVE
SMC-Mixer's, cannot).  The QLC+ profiles do not say which MIDI channel a controller sends on: channel 1 is the factory
channel assumed here, and each fader's channel can be changed in the app."""
import os

OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "fader-profiles")

# (file stem, name, [(cc, channel)] x up to 8, where it comes from, what to check)
P = [
    ("korg-nanokontrol2-faders", "KORG nanoKONTROL2 - faders", [(c, 1) for c in range(0, 8)],
     "KORG-nanoKONTROL2.qxi, Slider 1-8 = CC 0-7", "factory scene, channel 1"),
    ("korg-nanokontrol2-knobs", "KORG nanoKONTROL2 - knobs", [(c, 1) for c in range(16, 24)],
     "KORG-nanoKONTROL2.qxi, Knob 1-8 = CC 16-23", "factory scene, channel 1"),
    ("novation-launch-control-xl-faders", "Novation Launch Control XL - faders", [(c, 1) for c in range(77, 85)],
     "Novation-LaunchControlXL.qxi, User 1 sliders = CC 77-84", "user template 1, channel 1"),
    ("novation-launch-control-xl-knobs-a", "Novation Launch Control XL - knobs row A", [(c, 1) for c in range(13, 21)],
     "Novation-LaunchControlXL.qxi, User 1 knobs A = CC 13-20", "user template 1, channel 1"),
    ("behringer-x-touch-compact-faders", "Behringer X-Touch Compact - faders", [(c, 1) for c in range(1, 9)],
     "Behringer-X-Touch-Compact.qxi, Fader 1A-8A = CC 1-8", "layer A, channel 1"),
    ("behringer-bcf2000-faders", "Behringer BCF2000 - faders", [(c, 1) for c in range(81, 89)],
     "Behringer-BCF2000.qxi, Slider 1-8 = CC 81-88", "channel 1; the BCF2000 is reprogrammable, check its preset"),
    ("akai-apc-mini-faders", "Akai APC mini - faders", [(c, 1) for c in range(48, 56)],
     "Akai-APCMini.qxi, Slider 1-8 = CC 48-55", "channel 1"),
    ("mvave-smc-pad-knobs", "M-VAVE SMC-PAD - knobs", [(c, 1) for c in range(30, 38)],
     "M-VAVE-SMC-PAD.qxi, Knob 1-8 = CC 30-37", "channel 1 assumed; the profile does not say"),
    ("arturia-minilab-3-knobs", "Arturia MiniLab 3 - encoders", [(c, 1) for c in (74, 71, 76, 77, 93, 18, 19, 16)],
     "Arturia MIDI implementation chart (support.arturia.com, MiniLab 3 General Questions): encoders 1-8 = CC 74, 71, 76, 77, 93, 18, 19, 16", "the chart gives no channel: 1 assumed"),
    ("arturia-minilab-3-faders", "Arturia MiniLab 3 - faders", [(c, 1) for c in (82, 83, 85, 17)],
     "Arturia MIDI implementation chart (support.arturia.com, MiniLab 3 General Questions): faders 1-4 = CC 82, 83, 85, 17", "the chart gives no channel: 1 assumed"),
    ("korg-nanopad2-xy", "KORG nanoPAD2 - XY pad", [(2, 1), (1, 1), (17, 1)],
     "KORG-nanoPAD2.qxi, X axis = CC 2, Y axis = CC 1, click = CC 17", "channel 1 assumed; faders 1-3 = X, Y, click"),
]


def main():
    os.makedirs(OUT, exist_ok=True)
    for stem, name, ccs, src, check in P:
        parts = [f"{cc}:{ch}:0:0" for cc, ch in ccs] + ["-1:1:0:0"] * (8 - len(ccs))
        assert len(parts) == 8 and all(0 <= cc <= 127 for cc, _ in ccs)
        with open(os.path.join(OUT, stem + ".txt"), "w") as f:
            f.write(f"fm1mix-faders 1\n{name}\n{'|'.join(parts)}\nsource: {src if src.startswith('Arturia') else 'QLC+ (Apache-2.0) ' + src}; to check on the device: {check}\n")


if __name__ == "__main__":
    main()
