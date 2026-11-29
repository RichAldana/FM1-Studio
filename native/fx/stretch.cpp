// SPDX-License-Identifier: GPL-3.0-only
// FM1 Mix, the loops' pitch and time stretch, rendered once off the audio thread (native/src/loops.rs).
// Copyright (C) 2026 RichAldana. Uses Signalsmith Stretch and Signalsmith Linear (MIT, fx/third_party/signalsmith).
#include "signalsmith-stretch.h"
#include <algorithm>
#include <vector>

// A loop of `n` frames (two channels) made `outN` frames long and moved by `semis` semitones, as a loop: what is before
// its start is its end and what follows its end is its start, so the join stays seamless. 0, or -1 when refused.
extern "C" int fm1_stretch_loop(const float* inL, const float* inR, int n, int sr, double semis, float* outL, float* outR, int outN) {
    if (n < 64 || outN < 64 || sr < 8000) return -1;
    signalsmith::stretch::SignalsmithStretch<float> s;
    s.presetDefault(2, sr);
    s.setTransposeSemitones((float)semis);
    const int il = s.inputLatency(), ol = s.outputLatency();
    // the context before the start: the loop's end (as many frames as the input latency, wrapping round short loops)
    std::vector<float> preL(il), preR(il), postL(il), postR(il);
    for (int k = 0; k < il; k++) {
        int a = ((n - il + k) % n + n) % n, b = k % n;
        preL[k] = inL[a]; preR[k] = inR[a]; postL[k] = inL[b]; postR[k] = inR[b];
    }
    std::vector<float> oL(outN + ol), oR(outN + ol);
    const float* pre[2] = {preL.data(), preR.data()};
    s.seek(pre, il, (double)n / outN);
    // the loop itself, then its start again as what follows its end
    const int body = outN;                               // (the output of the loop's own n frames)
    const float* in[2] = {inL, inR};
    float* o1[2] = {oL.data(), oR.data()};
    s.process(in, n, o1, body);
    const float* post[2] = {postL.data(), postR.data()};
    // the time the input latency takes at the output rate
    int tailOut = (int)((long long)il * outN / n);
    std::vector<float> tL(tailOut + 1), tR(tailOut + 1);
    float* o2[2] = {tL.data(), tR.data()};
    s.process(post, il, o2, tailOut);
    std::vector<float> fL(ol), fR(ol);
    float* o3[2] = {fL.data(), fR.data()};
    s.flush(o3, ol);
    // the output stream: oL[0..body) then tL[0..tailOut) then fL[0..ol); it lags its input by `ol` frames, so the
    // loop is frames [ol, ol + outN) of that stream
    std::vector<float> allL, allR;
    allL.reserve(body + tailOut + ol); allR.reserve(body + tailOut + ol);
    allL.insert(allL.end(), oL.begin(), oL.begin() + body); allR.insert(allR.end(), oR.begin(), oR.begin() + body);
    allL.insert(allL.end(), tL.begin(), tL.begin() + tailOut); allR.insert(allR.end(), tR.begin(), tR.begin() + tailOut);
    allL.insert(allL.end(), fL.begin(), fL.end()); allR.insert(allR.end(), fR.begin(), fR.end());
    for (int k = 0; k < outN; k++) {
        size_t i = (size_t)(ol + k);
        outL[k] = i < allL.size() ? allL[i] : 0.f;
        outR[k] = i < allR.size() ? allR[i] : 0.f;
    }
    // the join: the stream goes on past the loop's end with its start rendered again, in step with the end; the loop's
    // first frames fade from that continuation into themselves, so the end runs into the start without a click
    int x = std::min(std::min(tailOut, 4096), outN / 4);
    for (int k = 0; k < x; k++) {
        size_t c = (size_t)(ol + outN + k);
        if (c >= allL.size()) break;
        float a = (k + 0.5f) / x;                       // 0: the continuation, 1: the loop's own
        outL[k] = allL[c] * (1.f - a) + outL[k] * a;
        outR[k] = allR[c] * (1.f - a) + outR[k] * a;
    }
    return 0;
}
