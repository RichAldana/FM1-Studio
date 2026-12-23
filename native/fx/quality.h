// SPDX-License-Identifier: GPL-3.0-only
// FM1 Mix 0.98: what makes some effects cleaner.
//   - Oversampled: any effect run at four times the rate between two linear-phase filters. A distortion makes harmonics
//     above what 44.1 kHz can hold; at that rate they fold back as notes that are not in the sound. Here they have room
//     and are filtered out before coming back.
//   - PitchShift: a delay read faster or slower, that jumps back (or on) when it runs out, each jump where the sound
//     looks most like itself (found by correlation): a held note goes on without the flutter of a blind crossfade.
// Audio thread rules (effect.h): everything is allocated in prepare().
#pragma once
#include <algorithm>
#include <cmath>
#include <cstring>
#include <memory>
#include <vector>
#include "effect.h"

/// two sums of products at once, four by four (n a multiple of 4): what the compiler can put on the processor's vectors
template <int n>
inline void dot2(const float* h, const float* l, const float* r, float& a, float& b) {
    float x[4] = {}, y[4] = {};
    for (int j = 0; j < n; j += 4) for (int q = 0; q < 4; q++) { x[q] += h[j + q] * l[j + q]; y[q] += h[j + q] * r[j + q]; }
    a = x[0] + x[1] + x[2] + x[3];
    b = y[0] + y[1] + y[2] + y[3];
}

class Oversampled : public IEffect {
    static constexpr int R = 4, P = 24, T = R * P;      // four times, 24 taps a phase
    static constexpr int B = 64;                        // host frames at a time
    std::unique_ptr<IEffect> e;
    float h[T], hp[R][P];                               // the filter; each phase's taps, oldest input first
    float upL[P + B], upR[P + B];                       // the input with its history before it
    float dnL[T + R * B], dnR[T + R * B];               // the effect's output, the same
    float iL[R * B], iR[R * B];
    static double bessel(double x) { double s = 1, t = 1; for (int k = 1; k < 30; k++) { t *= (x / (2 * k)) * (x / (2 * k)); s += t; } return s; }
public:
    explicit Oversampled(IEffect* inner) : e(inner) {
        // a Kaiser lowpass at 20.5 kHz (of 176.4), about -80 dB from 25 kHz
        double sum = 0;
        for (int i = 0; i < T; i++) {
            const double x = i - (T - 1) / 2.0, fc = 0.93 / R;
            const double s = std::sin(M_PI * fc * x) / (M_PI * fc * x), u = 2.0 * i / (T - 1) - 1;
            h[i] = (float)(s * bessel(8.0 * std::sqrt(std::max(0.0, 1 - u * u))) / bessel(8.0));
            sum += h[i];
        }
        for (float& v : h) v = (float)(v / sum);
        for (int k = 0; k < R; k++) for (int j = 0; j < P; j++) hp[k][P - 1 - j] = h[j * R + k] * R;
        clear();
    }
    void clear() { std::memset(upL, 0, sizeof upL); std::memset(upR, 0, sizeof upR); std::memset(dnL, 0, sizeof dnL); std::memset(dnR, 0, sizeof dnR); }
    void prepare(double sr, int) override { e->prepare(sr * R, R * B); clear(); }
    void reset() override { e->reset(); clear(); }
    void process(const float* inL, const float* inR, float* outL, float* outR, int n, const TransportInfo& t) override {
        for (int i0 = 0; i0 < n; i0 += B) {
            const int m = std::min(B, n - i0);
            std::memcpy(upL + P, inL + i0, m * sizeof(float));
            std::memcpy(upR + P, inR + i0, m * sizeof(float));
            for (int i = 0; i < m; i++) for (int k = 0; k < R; k++) {
                dot2<P>(hp[k], upL + i + 1, upR + i + 1, iL[i * R + k], iR[i * R + k]);
            }
            std::memmove(upL, upL + m, P * sizeof(float));
            std::memmove(upR, upR + m, P * sizeof(float));
            e->process(iL, iR, dnL + T, dnR + T, m * R, t);
            for (int i = 0; i < m; i++) {
                const float *l = dnL + T + i * R - T + 1, *r = dnR + T + i * R - T + 1;   // (h is symmetric)
                dot2<T>(h, l, r, outL[i0 + i], outR[i0 + i]);
            }
            std::memmove(dnL, dnL + m * R, T * sizeof(float));
            std::memmove(dnR, dnR + m * R, T * sizeof(float));
        }
    }
    void setParam(int i, float v) override { e->setParam(i, v); }
    void onTouch(bool d) override { e->onTouch(d); }
    int numParams() const override { return e->numParams(); }
    const char* paramName(int i) const override { return e->paramName(i); }
};

class PitchShift : public IEffect {
    static constexpr int N = 8192, M = N - 1;           // the ring
    static constexpr int K = 8, Q = 128, C = 5;         // half the taps, the phases, the cutoffs (going up, highs that would fold are cut)
    static constexpr int X = 320;                       // the crossfade, frames
    static constexpr int LMIN = 320, LMAX = 1100;       // how far a jump goes (up to a period of 40 Hz)
    static constexpr int PAST = 512;                    // what is compared: this much before the head, and the crossfade
    std::vector<float> bl, br, mo, table;
    std::vector<float> dec;                             // the mono sound, one frame in four, for the first search
    int w = 0;
    double d = 0, d2 = 0;                               // the heads, frames behind the newest
    float shift = 0;
    double ratio = 1;
    int cut = 0, fade = 0;
    float alike = 1;
    float plain = 0;                                    // on the note 0: the sound itself, at once (no comb with the dry)
    float at(const std::vector<float>& b, int i) const { return b[i & M]; }
    void read(double back, float& l, float& r) const {
        const double p = (double)(w + N) - back;
        const int i = (int)std::floor(p);
        const double f = (p - i) * Q;
        const int q = std::min((int)f, Q - 1);
        const float a = (float)(f - q);
        const float *t0 = &table[(cut * (Q + 1) + q) * 2 * K], *t1 = t0 + 2 * K;
        l = r = 0;
        for (int j = 0; j < 2 * K; j++) {
            const float c = t0[j] + a * (t1[j] - t0[j]);
            const int k = (i - K + 1 + j) & M;
            l += c * bl[k]; r += c * br[k];
        }
    }
    /// how far to jump (frames), from the head: `dir` +1 back in time, -1 on. Sets `alike`, how close the two are.
    double seek(int dir) {
        const int head = w + 2 * N - (int)std::lround(d);
        const int ahead = (int)(X * ratio);
        // coarse: one frame in four
        const int h4 = head / 4, n4 = (PAST + ahead) / 4, s4 = h4 - PAST / 4, D = N / 4 - 1;
        float best = -2; int bl4 = LMAX / 4;
        float e0 = 1e-9f;
        for (int k = 0; k < n4; k++) { const float v = dec[(s4 + k) & D]; e0 += v * v; }
        for (int L = LMIN / 4; L <= LMAX / 4; L++) {
            float c = 0, e1 = 1e-9f;
            for (int k = 0; k < n4; k++) { const float v = dec[(s4 + k) & D], u = dec[(s4 + k - dir * L) & D]; c += v * u; e1 += u * u; }
            const float s = c / std::sqrt(e0 * e1) + 0.03f * L * 4 / LMAX;      // (as good: the longer jump, fewer of them)
            if (s > best) { best = s; bl4 = L; }
        }
        // then each frame around it
        best = -2; int bl1 = 0; float sc[9];
        const int s0 = head - PAST, n1 = PAST + ahead;
        for (int m = 0; m < 9; m++) {
            const int L = bl4 * 4 - 4 + m;
            float c = 0, e1 = 1e-9f, e2 = 1e-9f;
            for (int k = 0; k < n1; k += 2) { const float v = at(mo, s0 + k), u = at(mo, s0 + k - dir * L); c += v * u; e1 += u * u; e2 += v * v; }
            sc[m] = c / std::sqrt(e1 * e2);
            if (sc[m] > best) { best = sc[m]; bl1 = m; }
        }
        alike = std::min(1.f, std::max(0.f, best));
        // between two frames (the top of the curve through the three around it): the highs join up too
        double part = 0;
        if (bl1 > 0 && bl1 < 8) {
            const float a = sc[bl1 - 1], b = sc[bl1], c = sc[bl1 + 1], q = a - 2 * b + c;
            if (q < -1e-9f) part = std::min(0.5, std::max(-0.5, 0.5 * (a - c) / q));
        }
        return bl4 * 4 - 4 + bl1 + part;
    }
    double nearest() const { return K + 2 + X * std::max(1.0, ratio) + 8; }
public:
    void prepare(double, int) override {
        bl.assign(N, 0.f); br.assign(N, 0.f); mo.assign(N, 0.f); dec.assign(N / 4, 0.f);
        table.assign((size_t)C * (Q + 1) * 2 * K, 0.f);
        for (int c = 0; c < C; c++) {
            const double fc = 0.92 * std::pow(2.0, -c / 4.0);
            for (int q = 0; q <= Q; q++) {
                float* t = &table[(c * (Q + 1) + q) * 2 * K];
                double sum = 0;
                for (int j = 0; j < 2 * K; j++) {
                    const double x = (double)(j - K + 1) - (double)q / Q;
                    const double s = x == 0 ? 1.0 : std::sin(M_PI * fc * x) / (M_PI * fc * x);
                    const double v = std::fabs(x) < K ? s * (0.42 + 0.5 * std::cos(M_PI * x / K) + 0.08 * std::cos(2 * M_PI * x / K)) : 0.0;
                    t[j] = (float)v; sum += v;
                }
                for (int j = 0; j < 2 * K; j++) t[j] = (float)(t[j] / sum);
            }
        }
        reset();
    }
    void reset() override {
        for (auto* b : {&bl, &br, &mo, &dec}) std::fill(b->begin(), b->end(), 0.f);
        w = 0; fade = 0; plain = 0; d = nearest() + 100;
    }
    void process(const float* inL, const float* inR, float* outL, float* outR, int n, const TransportInfo&) override {
        for (int i = 0; i < n; i++) {
            w = (w + 1) & M;
            bl[w] = inL[i]; br[w] = inR[i]; mo[w] = 0.5f * (inL[i] + inR[i]);
            if ((w & 3) == 3) dec[w >> 2] = 0.25f * (mo[w] + mo[w - 1] + mo[w - 2] + mo[w - 3]);
            if (fade == 0) {
                const double lo = nearest();
                if (d < lo) { d2 = d + seek(1); fade = X; }
                else if (d > lo + LMAX && ratio <= 1.0) { d2 = d - seek(-1); fade = X; }
            }
            float l, r;
            read(d, l, r);
            if (fade > 0) {
                float l2, r2;
                read(d2, l2, r2);
                const float g = 0.5f - 0.5f * std::cos((float)M_PI * (float)(X - fade) / X), f = 1 - g;
                // (the level kept whether the two are alike or not)
                const float k = 1.f / std::sqrt(f * f + g * g + 2 * f * g * alike);
                l = (l * f + l2 * g) * k; r = (r * f + r2 * g) * k;
                d2 += 1.0 - ratio;
                d += 1.0 - ratio;
                if (--fade == 0) d = d2;
            } else d += 1.0 - ratio;
            plain += ((shift == 0 ? 1.f : 0.f) - plain) * 0.004f;
            outL[i] = l + (inL[i] - l) * plain; outR[i] = r + (inR[i] - r) * plain;
        }
    }
    void setParam(int i, float v) override {
        if (i != 0) return;
        v = std::min(12.f, std::max(-12.f, v));
        if (v == shift) return;
        shift = v;
        ratio = std::pow(2.0, v / 12.0);
        cut = ratio <= 1.0 ? 0 : std::min(C - 1, (int)std::ceil(std::log2(ratio) * 4 - 1e-6));
    }
    void onTouch(bool) override {}
    int numParams() const override { return 1; }
    const char* paramName(int i) const override { return i == 0 ? "shift" : ""; }
};
