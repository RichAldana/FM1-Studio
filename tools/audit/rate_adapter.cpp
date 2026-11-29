// The pad's rate adapter (native/fx/resample.h) as the granular and resonator engines have it: the host's 44.1 kHz
// into the engine's rate (32 kHz by 32 frames, 48 kHz by 24) and back, with the engine passing its input through
// untouched, so what comes out is the two resamplers' work alone. Writes OUT_DIR/ra_<rate>_<f>.f32 (mono, raw) and
// adds them to OUT_DIR/manifest_ra.json for analyze.py.
//   clang++ -std=c++17 -O2 -I native/fx tools/audit/rate_adapter.cpp -o /tmp/ra && /tmp/ra OUT_DIR
#include <cmath>
#include <cstdio>
#include <string>
#include <vector>
#include "resample.h"

int main(int argc, char** argv) {
    const std::string dir = argc > 1 ? argv[1] : ".";
    const double fs = 44100;
    std::string man = "[\n";
    bool first = true;
    for (auto [rate, block] : {std::pair<double, int>{32000, 32}, {48000, 24}}) {
        for (double f : {1000.0, 5000.0, 10000.0, 14000.0, 15000.0, 18000.0}) {
            RateAdapter ra;
            ra.prepare(fs, rate, block);
            const int n = (int)(2 * fs);
            std::vector<float> l(n), r(n), ol(n), orr(n);
            for (int i = 0; i < n; i++) l[i] = r[i] = 0.5f * std::sin(2 * M_PI * f * i / fs);
            ra.process(l.data(), r.data(), ol.data(), orr.data(), n,
                       [](const float* a, const float* b, float* c, float* d, int k) {
                           for (int i = 0; i < k; i++) { c[i] = a[i]; d[i] = b[i]; }
                       });
            char name[64];
            std::snprintf(name, sizeof name, "ra_%d_%d", (int)rate, (int)f);
            FILE* o = std::fopen((dir + "/" + name + ".f32").c_str(), "wb");
            std::fwrite(ol.data(), 4, n, o);
            std::fclose(o);
            char row[200];
            std::snprintf(row, sizeof row, "%s{\"name\":\"%s\",\"kind\":\"sine\",\"fs\":44100,\"fin\":%g,\"fout\":%g,\"amp\":0.5}",
                          first ? "" : ",\n", name, f, f);
            man += row;
            first = false;
        }
    }
    man += "\n]\n";
    FILE* m = std::fopen((dir + "/manifest_ra.json").c_str(), "w");
    std::fputs(man.c_str(), m);
    std::fclose(m);
    return 0;
}
