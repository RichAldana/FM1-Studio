// Signalsmith Stretch run as a live effect (what the pad's Pitch could become): its latency, and what it costs per
// second of stereo sound, by blocks of 256 frames at 44.1 kHz, for the default and the cheaper presets.
//   clang++ -std=c++17 -O3 -I native/fx/third_party/signalsmith/stretch -I native/fx/third_party/signalsmith/linear/include tools/audit/stretch_rt.cpp -o /tmp/srt && /tmp/srt
#include "signalsmith-stretch.h"
#include <chrono>
#include <cmath>
#include <cstdio>
#include <vector>

int main(int argc, char** argv) {
    const int fs = 44100, block = 256, secs = 30;
    const char* names[] = {"presetDefault", "presetCheaper", "configure(1024, 256)", "configure(512, 128)"};
    const char* dir = argc > 1 ? argv[1] : nullptr;
    for (int cheap = 0; cheap < 4; cheap++) {
        signalsmith::stretch::SignalsmithStretch<float> s;
        if (cheap == 1) s.presetCheaper(2, fs); else if (cheap == 0) s.presetDefault(2, fs);
        else if (cheap == 2) s.configure(2, 1024, 256); else s.configure(2, 512, 128);
        std::vector<float> keep;
        s.setTransposeSemitones(7);
        std::vector<std::vector<float>> in(2, std::vector<float>(block)), out(2, std::vector<float>(block));
        double t = 0;
        auto t0 = std::chrono::steady_clock::now();
        for (int b = 0; b < fs * secs / block; b++) {
            for (int i = 0; i < block; i++, t++) in[0][i] = in[1][i] = 0.5f * std::sin(2 * M_PI * 440 * t / fs);
            s.process(in, block, out, block);
            keep.insert(keep.end(), out[0].begin(), out[0].end());
        }
        if (dir) {
            char path[512];
            std::snprintf(path, sizeof path, "%s/srt_%d.f32", dir, cheap);
            FILE* f = std::fopen(path, "wb"); std::fwrite(keep.data(), 4, keep.size(), f); std::fclose(f);
        }
        const double el = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
        std::printf("%s: latency %.1f ms (in %d + out %d frames), cost %.2f %% of one core\n", names[cheap],
                    1000.0 * (s.inputLatency() + s.outputLatency()) / fs, s.inputLatency(), s.outputLatency(), 100.0 * el / secs);
    }
}
