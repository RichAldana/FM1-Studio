// SPDX-License-Identifier: GPL-3.0-only
// FM1 Mix's pad effects (the brief "moteur d'effets XY"): every effect behind one C interface (fxengine.h), so the
// engine (native/src/fx.rs: the XY layer, the slots, the clock) never knows which DSP library is underneath.
//   - Faust effects: native/fx/faust/*.dsp compiled to C++ (native/fx/generated, `faust -lang cpp -nvi -i`), their
//     sliders found by name through a UI that keeps their addresses (as Faust's MapUI does);
//   - effects written here: the tape stop and the beat repeat (a ring buffer and a read head; they need the clock);
//   - the other engines' wrappers, each in its own file (effect.h: make_airwin, make_surge, make_mi).
// Audio thread rules: process, set_param and on_touch allocate nothing and take no lock; everything is allocated in
// fx_new / fx_prepare.
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <math.h>
#include <string>
#include <vector>
#include "fxengine.h"
#include "effect.h"
#include "quality.h"
#if defined(__x86_64__) || defined(__i386__)
#include <xmmintrin.h>
#include <pmmintrin.h>
#endif

#ifndef FAUSTFLOAT
#define FAUSTFLOAT float
#endif

/// 0.97: a slice of the ring `buf` (`len` stereo frames) from `start`, copied into `cap`: what is repeated no longer
/// changes when the ring comes round (after 4 s for the stutter, 8 for the beat repeat)
static void copy_slice(const std::vector<float>& buf, size_t len, size_t start, size_t n, std::vector<float>& cap) {
    const size_t a = std::min(n, len - start);
    std::memcpy(cap.data(), buf.data() + 2 * start, a * 2 * sizeof(float));
    std::memcpy(cap.data() + 2 * a, buf.data(), (n - a) * 2 * sizeof(float));
}

// ---------------------------------------------------------------- what Faust's generated code expects

struct Meta {
    virtual ~Meta() {}
    virtual void declare(const char*, const char*) {}
};
struct Soundfile;
struct UI {
    virtual ~UI() {}
    virtual void openTabBox(const char*) {}
    virtual void openHorizontalBox(const char*) {}
    virtual void openVerticalBox(const char*) {}
    virtual void closeBox() {}
    virtual void addButton(const char*, FAUSTFLOAT*) {}
    virtual void addCheckButton(const char*, FAUSTFLOAT*) {}
    virtual void addVerticalSlider(const char*, FAUSTFLOAT*, FAUSTFLOAT, FAUSTFLOAT, FAUSTFLOAT, FAUSTFLOAT) {}
    virtual void addHorizontalSlider(const char*, FAUSTFLOAT*, FAUSTFLOAT, FAUSTFLOAT, FAUSTFLOAT, FAUSTFLOAT) {}
    virtual void addNumEntry(const char*, FAUSTFLOAT*, FAUSTFLOAT, FAUSTFLOAT, FAUSTFLOAT, FAUSTFLOAT) {}
    virtual void addHorizontalBargraph(const char*, FAUSTFLOAT*, FAUSTFLOAT, FAUSTFLOAT) {}
    virtual void addVerticalBargraph(const char*, FAUSTFLOAT*, FAUSTFLOAT, FAUSTFLOAT) {}
    virtual void addSoundfile(const char*, const char*, Soundfile**) {}
    virtual void declare(FAUSTFLOAT*, const char*, const char*) {}
};
struct FaustDsp {};

// each generated class in a namespace of its own (their helpers and tables are file statics)
namespace fx_moog {
#include "generated/moog.h"
}
namespace fx_echo {
#include "generated/echo.h"
}
namespace fx_zita {
#include "generated/zita.h"
}
namespace fx_greyhole {
#include "generated/greyhole.h"
}
namespace fx_phaser {
#include "generated/phaser.h"
}
namespace fx_flanger {
#include "generated/flanger.h"
}
namespace fx_drive {
#include "generated/drive.h"
}
namespace fx_pump {
#include "generated/pump.h"
}

// ---------------------------------------------------------------- Faust

struct ParamUI : UI {
    std::vector<std::string> names;
    std::vector<FAUSTFLOAT*> zones;
    std::vector<float> lo, hi;
    void add(const char* label, FAUSTFLOAT* z, FAUSTFLOAT mn, FAUSTFLOAT mx) {
        names.push_back(label);
        zones.push_back(z);
        lo.push_back(mn);
        hi.push_back(mx);
    }
    void addHorizontalSlider(const char* l, FAUSTFLOAT* z, FAUSTFLOAT, FAUSTFLOAT mn, FAUSTFLOAT mx, FAUSTFLOAT) override { add(l, z, mn, mx); }
    void addVerticalSlider(const char* l, FAUSTFLOAT* z, FAUSTFLOAT, FAUSTFLOAT mn, FAUSTFLOAT mx, FAUSTFLOAT) override { add(l, z, mn, mx); }
    void addNumEntry(const char* l, FAUSTFLOAT* z, FAUSTFLOAT, FAUSTFLOAT mn, FAUSTFLOAT mx, FAUSTFLOAT) override { add(l, z, mn, mx); }
};

template <class D>
class FaustEffect : public IEffect {
    D* dsp = nullptr;      // (on the heap: some hold large delay lines)
    ParamUI ui;
    int sr = 44100;
public:
    FaustEffect() { dsp = new D(); }
    ~FaustEffect() override { delete dsp; }
    void prepare(double sampleRate, int) override {
        sr = (int)sampleRate;
        dsp->init(sr);
        ui = ParamUI();
        dsp->buildUserInterface(&ui);
    }
    void reset() override { dsp->instanceClear(); }
    void process(const float* inL, const float* inR, float* outL, float* outR, int n, const TransportInfo&) override {
        FAUSTFLOAT* in[2] = {const_cast<float*>(inL), const_cast<float*>(inR)};
        FAUSTFLOAT* out[2] = {outL, outR};
        dsp->compute(n, in, out);
    }
    void setParam(int i, float v) override {
        if (i >= 0 && i < (int)ui.zones.size()) *ui.zones[i] = std::min(ui.hi[i], std::max(ui.lo[i], v));
    }
    void onTouch(bool) override {}
    int numParams() const override { return (int)ui.zones.size(); }
    const char* paramName(int i) const override { return i >= 0 && i < (int)ui.names.size() ? ui.names[i].c_str() : ""; }
};

// ---------------------------------------------------------------- tape stop (written here)

// The finger down: the tape slows down in `fall` seconds to `depth` of its speed (0: a full stop; the pitch going down
// with it); lifted: it spins up again in 0.15 s and, once at speed, joins the live sound again by a 30 ms crossfade.
// The wet level is the slot's.
class TapeStop : public IEffect {
    std::vector<float> buf;   // interleaved stereo
    size_t len = 0, w = 0;
    double r = 0;             // the read head (frames, may lag the write head)
    double speed = 1;
    float fall = 0.6f;
    float depth = 1.f;        // how far it falls, 0..1 (the pitch goes down evenly: 4 octaves at 0.93; above, a full stop)
    bool down = false;
    int join = 0;             // frames of the crossfade back to live left
    double r2 = 0;            // 0.97: held slow, the head falls behind until the ring comes round: before that it joins
    int hop = 0;              // a place nearer the present (r2), crossfaded over `hop` frames
    double sr = 44100;
    bool active = false;
    /// the ring at `at`, with linear interpolation
    void read(double at, float& l, float& rr) const {
        const size_t i0 = (size_t)at % len, i1 = (i0 + 1) % len;
        const float f = (float)(at - std::floor(at));
        l = buf[2 * i0] * (1 - f) + buf[2 * i1] * f;
        rr = buf[2 * i0 + 1] * (1 - f) + buf[2 * i1 + 1] * f;
    }
    void step(double& at) const { at += speed; if (at >= (double)len) at -= (double)len; }
public:
    void prepare(double sampleRate, int) override {
        sr = sampleRate;
        len = (size_t)(sampleRate * 4);
        buf.assign(len * 2, 0.f);
        reset();
    }
    void reset() override {
        std::fill(buf.begin(), buf.end(), 0.f);
        w = 0; r = 0; speed = 1; down = false; join = 0; active = false; r2 = 0; hop = 0;
    }
    void process(const float* inL, const float* inR, float* outL, float* outR, int n, const TransportInfo&) override {
        const double fallStep = 1.0 / std::max(0.02, (double)fall * sr);
        const double upStep = 1.0 / (0.15 * sr);
        const int joinLen = (int)(0.03 * sr), hopLen = (int)(0.05 * sr);
        for (int i = 0; i < n; i++) {
            buf[2 * w] = inL[i];
            buf[2 * w + 1] = inR[i];
            if (!active) {
                hop = 0;
                r = (double)w;
                outL[i] = inL[i];
                outR[i] = inR[i];
            } else {
                const double target = depth >= 0.93f ? 0.0 : std::pow(2.0, -(double)depth * 4.3);
                if (down) speed = std::max(target, speed - fallStep);
                else speed = std::min(1.0, speed + upStep);
                // nearly a whole ring behind: on to a place a quarter of a second behind, in 50 ms
                const double lag = std::fmod((double)w - r + (double)len, (double)len);
                if (hop == 0 && lag > (double)len - 0.2 * sr) {
                    hop = hopLen;
                    r2 = std::fmod((double)w - 0.25 * sr + (double)len, (double)len);
                }
                float l, rr;
                read(r, l, rr);
                if (hop > 0) {
                    float l2, rr2;
                    read(r2, l2, rr2);
                    const float g = (float)hop / (float)hopLen;
                    l = l * g + l2 * (1 - g);
                    rr = rr * g + rr2 * (1 - g);
                    step(r2);
                    if (--hop == 0) r = r2; else step(r);
                } else step(r);
                // (stopped, the head stands on one value: silent, as a tape is)
                const float still = (float)std::min(1.0, speed * 40.0);
                l *= still; rr *= still;
                if (!down && speed >= 1.0) {
                    if (join == 0) join = joinLen;
                    float g = (float)join / (float)joinLen;     // 1 .. 0: from the tape to live
                    l = l * g + inL[i] * (1 - g);
                    rr = rr * g + inR[i] * (1 - g);
                    if (--join == 0) active = false;
                }
                outL[i] = l;
                outR[i] = rr;
            }
            w = (w + 1) % len;
        }
    }
    void setParam(int i, float v) override {
        if (i == 0) fall = std::min(3.0f, std::max(0.03f, v));
        if (i == 1) depth = std::min(1.0f, std::max(0.f, v));
    }
    void onTouch(bool d) override {
        down = d;
        if (d) { active = true; join = 0; }
    }
    int numParams() const override { return 2; }
    const char* paramName(int i) const override { return i == 0 ? "fall" : i == 1 ? "depth" : ""; }
};

// ---------------------------------------------------------------- beat repeat (written here)

// The finger down arms it; at the next line of the grid (`length` beats: 1/4 .. 1/64 of a whole note, so 1 .. 1/16
// beat) it repeats the slice that just went by, again and again until the finger lifts: `repeats` times at full level,
// then each time `decay` quieter; `filter` (0..1) closes a lowpass a little more at each repeat. Loop edges have 2 ms
// fades. Its clock: the transport's beat position (the MIDI clock or the internal tempo).
class BeatRepeat : public IEffect {
    std::vector<float> buf, cap;   // the last seconds; the slice repeated
    size_t len = 0, w = 0;
    double sr = 44100;
    float lengthBeats = 0.25f;
    float decay = 0.5f;
    float repeats = 4.f;      // at full level, before the decay
    float filter = 0.f;
    int rep = 0;              // repeats played
    float lpL = 0, lpR = 0;
    bool armed = false, repeating = false, release = false;
    size_t since = 0, sliceLen = 1, pos = 0;
    float gain = 1, relGain = 1;
    double lastBeat = -1;
public:
    void prepare(double sampleRate, int) override {
        sr = sampleRate;
        len = (size_t)(sampleRate * 8);
        buf.assign(len * 2, 0.f);
        cap.assign(len, 0.f);     // (half of it: the longest slice)
        reset();
    }
    void reset() override {
        std::fill(buf.begin(), buf.end(), 0.f);
        w = 0; armed = repeating = release = false; gain = 1; relGain = 1; lastBeat = -1;
    }
    void process(const float* inL, const float* inR, float* outL, float* outR, int n, const TransportInfo& t) override {
        const double perSample = t.bpm / 60.0 / sr;
        const size_t fade = (size_t)(0.002 * sr);
        for (int i = 0; i < n; i++) {
            buf[2 * w] = inL[i];
            buf[2 * w + 1] = inR[i];
            const double beat = t.beatPosition + i * perSample;
            // the grid: a line each `lengthBeats`
            const double q = std::max(1.0 / 64.0, (double)lengthBeats);
            const bool line = lastBeat >= 0 && std::floor(beat / q) != std::floor(lastBeat / q);
            lastBeat = beat;
            if (armed && line) {
                armed = false;
                repeating = true;
                sliceLen = std::max<size_t>(64, std::min(len / 2, (size_t)(q * 60.0 / std::max(20.0, t.bpm) * sr)));
                copy_slice(buf, len, (w + len - sliceLen) % len, sliceLen, cap);
                since = 0;
                pos = 0;
                gain = 1;
                rep = 0;
                lpL = lpR = 0;
            }
            float l = inL[i], r = inR[i];
            if (repeating) {
                const float live = since < fade ? 1.f - (float)since++ / fade : 0.f;   // from the live sound in 2 ms
                const size_t k = pos;
                float e = 1;
                if (pos < fade) e = (float)pos / fade;
                else if (sliceLen - pos < fade) e = (float)(sliceLen - pos) / fade;
                float g = gain * e * relGain;
                float rl = cap[2 * k] * g, rr = cap[2 * k + 1] * g;
                if (filter > 0) {
                    // a one-pole lowpass, closing with the repeats (none on the first pass)
                    const float a = filter * 0.97f * (1.f - std::pow(0.7f, (float)rep));
                    lpL += (1 - a) * (rl - lpL);
                    lpR += (1 - a) * (rr - lpR);
                    rl = lpL; rr = lpR;
                }
                if (release) {
                    // back to live in 10 ms
                    relGain = std::max(0.f, relGain - (float)(1.0 / (0.01 * sr)));
                    l = rl + l * (1 - relGain);
                    r = rr + r * (1 - relGain);
                    if (relGain <= 0) { repeating = false; release = false; relGain = 1; }
                } else { l = rl + l * live; r = rr + r * live; }
                if (++pos >= sliceLen) {
                    pos = 0;
                    // (0.97: down to -9 dB and no further: held, short repeats died out in a second)
                    if (++rep >= (int)repeats) gain = std::max(0.35f, gain * (1.f - 0.6f * decay));
                }
            }
            outL[i] = l;
            outR[i] = r;
            w = (w + 1) % len;
        }
    }
    void setParam(int i, float v) override {
        if (i == 0) lengthBeats = std::min(1.0f, std::max(1.0f / 16.0f, v));
        if (i == 1) decay = std::min(1.0f, std::max(0.f, v));
        if (i == 2) repeats = std::min(64.f, std::max(1.f, v));
        if (i == 3) filter = std::min(1.0f, std::max(0.f, v));
    }
    void onTouch(bool d) override {
        if (d) { armed = true; release = false; relGain = 1; }
        else { armed = false; if (repeating) release = true; }
    }
    int numParams() const override { return 4; }
    const char* paramName(int i) const override {
        return i == 0 ? "length" : i == 1 ? "decay" : i == 2 ? "repeats" : i == 3 ? "filter" : "";
    }
};


/// Stutter: at the touch, the last slice of the sound (a tempo division) is played again and again from its start, each
/// repeat chopped by the gate and, with the ramp, shorter than the one before (the repeats speed up, as on a retrig).
class Stutter : public IEffect {
    std::vector<float> buf, cap;   // the last seconds; the slice repeated
    size_t len = 0, w = 0;
    double sr = 44100;
    float lengthBeats = 0.125f, gate = 1.f, ramp = 0.f;
    bool armed = false, repeating = false, release = false;
    size_t since = 0, sliceLen = 1, pos = 0, period = 1, played = 1;
    int rep = 0;
    float relGain = 1;
    double lastBeat = -1;
    void newPeriod() {
        // each repeat is shorter than the one before by a fixed ratio (0.65 at the top of the pad): the speed-up is
        // heard over the whole height, and stops at a sixteenth of the slice (a buzz below that is no longer a repeat)
        const double ratio = 1.0 - 0.35 * std::min(1.0, (double)ramp);
        const double floorLen = std::min((double)sliceLen, std::max(384.0, (double)sliceLen / 16.0));
        period = (size_t)std::max(floorLen, (double)sliceLen * std::pow(ratio, std::min(rep, 30)));
        played = std::max<size_t>(64, (size_t)(period * gate));
        pos = 0;
    }
public:
    void prepare(double sampleRate, int) override {
        sr = sampleRate;
        len = (size_t)(sampleRate * 4);
        buf.assign(len * 2, 0.f);
        cap.assign(len, 0.f);     // (half of it: the longest slice)
        reset();
    }
    void reset() override {
        std::fill(buf.begin(), buf.end(), 0.f);
        w = 0; armed = repeating = release = false; relGain = 1; lastBeat = -1; rep = 0;
    }
    void process(const float* inL, const float* inR, float* outL, float* outR, int n, const TransportInfo& t) override {
        const double perSample = t.bpm / 60.0 / sr;
        const size_t fade = (size_t)(0.002 * sr);
        for (int i = 0; i < n; i++) {
            buf[2 * w] = inL[i];
            buf[2 * w + 1] = inR[i];
            const double beat = t.beatPosition + i * perSample;
            const double q = std::max(1.0 / 64.0, (double)lengthBeats);
            const bool line = lastBeat >= 0 && std::floor(beat / q) != std::floor(lastBeat / q);
            lastBeat = beat;
            if (armed && line) {
                armed = false;
                repeating = true;
                sliceLen = std::max<size_t>(256, std::min(len / 2, (size_t)(q * 60.0 / std::max(20.0, t.bpm) * sr)));
                copy_slice(buf, len, (w + len - sliceLen) % len, sliceLen, cap);
                since = 0;
                rep = 0;
                newPeriod();
            }
            float l = inL[i], r = inR[i];
            if (repeating) {
                const float live = since < fade ? 1.f - (float)since++ / fade : 0.f;   // from the live sound in 2 ms
                float rl = 0, rr = 0;
                if (pos < played) {
                    const size_t k = pos;
                    float e = 1;
                    if (pos < fade) e = (float)pos / fade;
                    else if (played - pos < fade) e = (float)(played - pos) / fade;
                    rl = cap[2 * k] * e * relGain; rr = cap[2 * k + 1] * e * relGain;   // (0.97: relGain: let go, it stopped dead: a click)
                }
                if (release) {
                    relGain = std::max(0.f, relGain - (float)(1.0 / (0.01 * sr)));
                    l = rl + l * (1 - relGain);
                    r = rr + r * (1 - relGain);
                    if (relGain <= 0) { repeating = false; release = false; relGain = 1; }
                } else { l = rl + l * live; r = rr + r * live; }
                if (++pos >= period) { rep++; newPeriod(); }
            }
            outL[i] = l;
            outR[i] = r;
            w = (w + 1) % len;
        }
    }
    void setParam(int i, float v) override {
        if (i == 0) lengthBeats = std::min(1.0f, std::max(1.0f / 16.0f, v));
        if (i == 1) gate = std::min(1.0f, std::max(0.1f, v));
        if (i == 2) ramp = std::min(1.0f, std::max(0.f, v));
    }
    void onTouch(bool d) override {
        if (d) { armed = true; release = false; relGain = 1; }
        else { armed = false; if (repeating) release = true; }
    }
    int numParams() const override { return 3; }
    const char* paramName(int i) const override { return i == 0 ? "length" : i == 1 ? "gate" : i == 2 ? "ramp" : ""; }
};

// ---------------------------------------------------------------- the C interface

/// `used`: it has played since it was prepared or reset (0.97: a new one is clean already, clearing its delays again on
/// the audio thread was for nothing)
struct FxEffect { IEffect* e; bool used = false; };

extern "C" {

FxEffect* fx_new(const char* id) {
    std::string s(id ? id : "");
    IEffect* e = nullptr;
    if (s == "faust.moog") e = new FaustEffect<fx_moog::MoogDsp>();
    else if (s == "faust.echo") e = new FaustEffect<fx_echo::EchoDsp>();
    else if (s == "faust.zita") e = new FaustEffect<fx_zita::ZitaDsp>();
    else if (s == "faust.greyhole") e = new FaustEffect<fx_greyhole::GreyholeDsp>();
    else if (s == "faust.phaser") e = new FaustEffect<fx_phaser::PhaserDsp>();
    else if (s == "faust.flanger") e = new FaustEffect<fx_flanger::FlangerDsp>();
    else if (s == "faust.drive") e = new Oversampled(new FaustEffect<fx_drive::DriveDsp>());
    else if (s == "faust.pitch") e = new PitchShift();
    else if (s == "faust.pump") e = new FaustEffect<fx_pump::PumpDsp>();
    else if (s == "cpp.tapestop") e = new TapeStop();
    else if (s == "cpp.beatrepeat") e = new BeatRepeat();
    else if (s == "cpp.stutter") e = new Stutter();
    if (!e) e = make_airwin(s);
    if (!e) e = make_surge(s);
    if (!e) e = make_mi(s);
    return e ? new FxEffect{e} : nullptr;
}

void fx_free(FxEffect* f) { if (f) { delete f->e; delete f; } }
void fx_prepare(FxEffect* f, double sr, int block) { f->e->prepare(sr, block); f->used = false; }
void fx_reset(FxEffect* f) { if (f->used) { f->e->reset(); f->used = false; } }
int fx_num_params(FxEffect* f) { return f->e->numParams(); }
const char* fx_param_name(FxEffect* f, int i) { return f->e->paramName(i); }
void fx_set_param(FxEffect* f, int i, float v) { f->e->setParam(i, v); }
void fx_on_touch(FxEffect* f, int down) { f->used = true; f->e->onTouch(down != 0); }
// Denormals flushed to zero while an effect runs (a reverb's tail fading out would otherwise slow the processor
// down many times over): FPCR's FZ bit on arm64, MXCSR's FTZ and DAZ on x86 (the tests), put back after.
void fx_process(FxEffect* f, const float* inL, const float* inR, float* outL, float* outR, int n,
                double bpm, double beat, int running) {
    f->used = true;
    TransportInfo t{bpm, beat, running != 0};
#if defined(__aarch64__)
    uint64_t fpcr;
    __asm__ volatile("mrs %0, fpcr" : "=r"(fpcr));
    __asm__ volatile("msr fpcr, %0" : : "r"(fpcr | (1ull << 24)));
    f->e->process(inL, inR, outL, outR, n, t);
    __asm__ volatile("msr fpcr, %0" : : "r"(fpcr));
#elif defined(__x86_64__) || defined(__i386__)
    unsigned int csr = _mm_getcsr();
    _mm_setcsr(csr | 0x8040);
    f->e->process(inL, inR, outL, outR, n, t);
    _mm_setcsr(csr);
#else
    f->e->process(inL, inR, outL, outR, n, t);
#endif
}

}
