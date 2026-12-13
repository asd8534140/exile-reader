// Smoke test for asst::maapro::AdvisorShadow (link with the ON build's AdvisorShadow.cpp.o + opencv): post() must never block.
// usage: shadow_smoke <port> <lines> <frame_dir> [pad_bytes]
#include "Task/Roguelike/MaaPro/AdvisorShadow.h"
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <thread>
using namespace std::chrono;
int main(int argc, char** argv)
{
    int port = std::atoi(argv[1]);
    int n = std::atoi(argv[2]);
    asst::maapro::AdvisorShadow::Options o;
    o.port = port;
    o.frame_ring = 3;
    o.frame_interval_s = 0.2;
    o.frame_dir = argc > 3 ? argv[3] : "/tmp/maapro_frames";
    double worst = 0, worst_post = 0;
    std::string pad(argc > 4 ? std::atoi(argv[4]) : 0, 'x');
    int frames = 0;
    {
        asst::maapro::AdvisorShadow sh(o);
        auto id = sh.new_battle_id();
        cv::Mat img(720, 1280, CV_8UC3, cv::Scalar(10, 20, 30));
        for (int i = 1; i <= n; ++i) {
            auto t0 = steady_clock::now();
            std::string extra;
            if (auto p = sh.offer_frame(img)) { extra = ",\"image\":\"" + *p + "\""; ++frames; }
            std::string line = "{\"type\":\"frame\",\"battle_id\":\"" + id + "\",\"frame\":" + std::to_string(i) + extra + ",\"pad\":\"" + pad + "\"}";
            auto tp = steady_clock::now();
            sh.post(std::move(line));
            double pus = duration<double, std::micro>(steady_clock::now() - tp).count();
            if (pus > worst_post) worst_post = pus;
            double us = duration<double, std::micro>(steady_clock::now() - t0).count();
            if (us > worst) worst = us;
            std::this_thread::sleep_for(milliseconds(2));
        }
        std::this_thread::sleep_for(milliseconds(300));
        std::printf("posted=%d dropped=%llu worst_iter_us=%.0f worst_post_us=%.0f frames=%d\n", n, (unsigned long long)sh.dropped(), worst, worst_post, frames);
        auto t0 = steady_clock::now();
        // destructor joins worker
        (void)t0;
    }
    return 0;
}
