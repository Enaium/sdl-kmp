/*
 * C++ counterpart of the Kotlin :benchmarks module, used to compare the
 * sdl-kmp bindings against plain SDL3.
 *
 * The simulation (random squares bouncing off the window edges, optional
 * uniform-grid square/square collisions) and both draw paths (per-square
 * SDL_RenderFillRect and one batched SDL_RenderGeometryRaw call per frame)
 * mirror benchmarks/src/commonMain/kotlin/cn/enaium/sdl/benchmark/Benchmark.kt,
 * so BENCH_RESULT lines can be compared directly.
 *
 * Build (macOS, against the static SDL3 archive the bindings embed):
 *   clang++ -O2 -std=c++17 -ISDL/include bench/cpp/sdl_bench.cpp \
 *     sdl-kmp/build/native/macosArm64/libSDL3.a <frameworks> -o sdl_bench
 */

#include <SDL3/SDL.h>

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>

namespace {

struct Rng {
    Uint32 state;

    explicit Rng(Uint32 seed) : state(seed) {}

    Uint32 next() {
        state ^= state << 13;
        state ^= state >> 17;
        state ^= state << 5;
        return state;
    }

    int nextInt(int bound) { return static_cast<int>(next() % static_cast<Uint32>(bound)); }

    float nextFloat() { return static_cast<float>(next() & 0xFFFFFF) / static_cast<float>(0x1000000); }
};

struct Simulation {
    int count;
    float width;
    float height;
    bool collisions;

    std::vector<float> x, y, w, h, dx, dy;
    std::vector<int> r, g, b;

    float cellSize = 40.0f;
    int cols, rows;
    std::vector<int> cellHead, next;

    Simulation(int count_, float width_, float height_, bool collisions_, Uint32 seed)
        : count(count_), width(width_), height(height_), collisions(collisions_),
          x(count), y(count), w(count), h(count), dx(count), dy(count),
          r(count), g(count), b(count) {
        Rng rnd(seed);
        for (int i = 0; i < count; i++) {
            const float size = static_cast<float>(4 + rnd.nextInt(37));
            w[i] = size;
            h[i] = size;
            x[i] = rnd.nextFloat() * (width - size);
            y[i] = rnd.nextFloat() * (height - size);
            const float speed = 80.0f + rnd.nextFloat() * 520.0f;
            const float angle = rnd.nextFloat() * 2.0f * 3.14159265358979323846f;
            dx[i] = std::cos(angle) * speed;
            dy[i] = std::sin(angle) * speed;
            r[i] = rnd.nextInt(256);
            g[i] = rnd.nextInt(256);
            b[i] = rnd.nextInt(256);
        }
        cols = static_cast<int>(width / cellSize) + 1;
        rows = static_cast<int>(height / cellSize) + 1;
        cellHead.assign(static_cast<size_t>(cols) * rows, -1);
        next.assign(count, -1);
    }

    void update(float dt) {
        for (int i = 0; i < count; i++) {
            const float wi = w[i];
            const float hi = h[i];
            float px = x[i] + dx[i] * dt;
            float py = y[i] + dy[i] * dt;
            if (px < 0.0f) {
                px = 0.0f;
                dx[i] = -dx[i];
            } else if (px + wi > width) {
                px = width - wi;
                dx[i] = -dx[i];
            }
            if (py < 0.0f) {
                py = 0.0f;
                dy[i] = -dy[i];
            } else if (py + hi > height) {
                py = height - hi;
                dy[i] = -dy[i];
            }
            x[i] = px;
            y[i] = py;
        }
        if (collisions) resolve();
    }

    void resolve() {
        std::fill(cellHead.begin(), cellHead.end(), -1);
        for (int i = 0; i < count; i++) {
            const int cx0 = std::clamp(static_cast<int>(x[i] / cellSize), 0, cols - 1);
            const int cy0 = std::clamp(static_cast<int>(y[i] / cellSize), 0, rows - 1);
            const int cx1 = std::clamp(static_cast<int>((x[i] + w[i]) / cellSize), 0, cols - 1);
            const int cy1 = std::clamp(static_cast<int>((y[i] + h[i]) / cellSize), 0, rows - 1);
            for (int cy = cy0; cy <= cy1; cy++) {
                const int row = cy * cols;
                for (int cx = cx0; cx <= cx1; cx++) {
                    const int cell = row + cx;
                    next[i] = cellHead[cell];
                    cellHead[cell] = i;
                }
            }
        }
        for (int cell = 0; cell < cols * rows; cell++) {
            for (int a = cellHead[cell]; a >= 0; a = next[a]) {
                for (int b = next[a]; b >= 0; b = next[b]) collide(a, b);
            }
        }
    }

    void collide(int a, int b) {
        const float ax = x[a], ay = y[a], aw = w[a], ah = h[a];
        const float bx = x[b], by = y[b], bw = w[b], bh = h[b];
        if (ax + aw <= bx || bx + bw <= ax || ay + ah <= by || by + bh <= ay) return;
        const float overlapX = std::min(ax + aw, bx + bw) - std::max(ax, bx);
        const float overlapY = std::min(ay + ah, by + bh) - std::max(ay, by);
        if (overlapX < overlapY) {
            const float push = overlapX * 0.5f;
            if (ax < bx) {
                x[a] = ax - push;
                x[b] = bx + push;
            } else {
                x[a] = ax + push;
                x[b] = bx - push;
            }
            std::swap(dx[a], dx[b]);
        } else {
            const float push = overlapY * 0.5f;
            if (ay < by) {
                y[a] = ay - push;
                y[b] = by + push;
            } else {
                y[a] = ay + push;
                y[b] = by - push;
            }
            std::swap(dy[a], dy[b]);
        }
    }
};

struct Args {
    int squares = 5000;
    int frames = 600;
    int warmup = 60;
    int width = 1280;
    int height = 720;
    bool collisions = false;
    bool batched = false;
};

Args parse(int argc, char **argv) {
    Args a;
    for (int i = 1; i < argc; i++) {
        if (strcmp(argv[i], "-squares") == 0 && i + 1 < argc) a.squares = atoi(argv[++i]);
        else if (strcmp(argv[i], "-frames") == 0 && i + 1 < argc) a.frames = atoi(argv[++i]);
        else if (strcmp(argv[i], "-warmup") == 0 && i + 1 < argc) a.warmup = atoi(argv[++i]);
        else if (strcmp(argv[i], "-width") == 0 && i + 1 < argc) a.width = atoi(argv[++i]);
        else if (strcmp(argv[i], "-height") == 0 && i + 1 < argc) a.height = atoi(argv[++i]);
        else if (strcmp(argv[i], "-collisions") == 0) a.collisions = true;
        else if (strcmp(argv[i], "-batched") == 0) a.batched = true;
        else {
            fprintf(stderr, "unknown argument %s\n", argv[i]);
            exit(2);
        }
    }
    return a;
}

void pumpEvents() {
    SDL_Event event;
    while (SDL_PollEvent(&event)) {
        if (event.type == SDL_EVENT_KEY_DOWN && event.key.key == SDLK_ESCAPE) {
            exit(0);
        }
    }
}

void fillQuads(const Simulation &sim, std::vector<float> &xy, std::vector<float> &colors) {
    size_t v = 0;
    for (int i = 0; i < sim.count; i++) {
        const float x0 = sim.x[i], y0 = sim.y[i];
        const float x1 = x0 + sim.w[i], y1 = y0 + sim.h[i];
        const float cr = sim.r[i] / 255.0f, cg = sim.g[i] / 255.0f, cb = sim.b[i] / 255.0f;
        for (int k = 0; k < 6; k++) {
            float px, py;
            switch (k) {
                case 0: px = x0; py = y0; break;
                case 1: px = x1; py = y0; break;
                case 2: px = x1; py = y1; break;
                case 3: px = x0; py = y0; break;
                case 4: px = x1; py = y1; break;
                default: px = x0; py = y1; break;
            }
            xy[v * 2] = px;
            xy[v * 2 + 1] = py;
            colors[v * 4] = cr;
            colors[v * 4 + 1] = cg;
            colors[v * 4 + 2] = cb;
            colors[v * 4 + 3] = 1.0f;
            v++;
        }
    }
}

}  // namespace

int main(int argc, char **argv) {
    const Args args = parse(argc, argv);

    if (!SDL_Init(SDL_INIT_VIDEO | SDL_INIT_EVENTS)) {
        fprintf(stderr, "SDL_Init failed: %s\n", SDL_GetError());
        return 1;
    }
    const int sdlVersion = SDL_GetVersion();
    printf("BENCH_ENV cpp sdl=%d.%d.%d squares=%d frames=%d warmup=%d window=%dx%d collisions=%d batched=%d\n",
           sdlVersion / 1000000, (sdlVersion / 1000) % 1000, sdlVersion % 1000, args.squares,
           args.frames, args.warmup, args.width, args.height, args.collisions ? 1 : 0,
           args.batched ? 1 : 0);

    SDL_Window *window = SDL_CreateWindow("C++ SDL3 benchmark", args.width, args.height, 0);
    if (!window) {
        fprintf(stderr, "SDL_CreateWindow failed: %s\n", SDL_GetError());
        return 1;
    }
    SDL_Renderer *renderer = SDL_CreateRenderer(window, nullptr);
    if (!renderer) {
        fprintf(stderr, "SDL_CreateRenderer failed: %s\n", SDL_GetError());
        return 1;
    }
    SDL_SetRenderVSync(renderer, 0);
    printf("BENCH_INFO variant=renderer driver=%s batched=%d\n", SDL_GetRendererName(renderer),
           args.batched ? 1 : 0);

    Simulation sim(args.squares, static_cast<float>(args.width), static_cast<float>(args.height),
                   args.collisions, 0x5EEDu);
    const float dt = 1.0f / 60.0f;

    const int verticesPerQuad = 6;
    const size_t totalVertices = static_cast<size_t>(args.squares) * verticesPerQuad;
    std::vector<float> xy(totalVertices * 2);
    std::vector<float> colors(totalVertices * 4);
    std::vector<float> noUv;
    std::vector<int> indices;
    if (args.batched) {
        indices.resize(static_cast<size_t>(args.squares) * 6);
        for (int i = 0; i < args.squares; i++) {
            const int base = i * 4;
            const size_t o = static_cast<size_t>(i) * 6;
            indices[o] = base;
            indices[o + 1] = base + 1;
            indices[o + 2] = base + 2;
            indices[o + 3] = base;
            indices[o + 4] = base + 2;
            indices[o + 5] = base + 3;
        }
    }

    auto drawFrame = [&]() {
        SDL_SetRenderDrawColor(renderer, 0, 0, 0, 255);
        SDL_RenderClear(renderer);
        if (args.batched) {
            fillQuads(sim, xy, colors);
            SDL_RenderGeometryRaw(renderer, nullptr, xy.data(), 2 * static_cast<int>(sizeof(float)),
                                  reinterpret_cast<const SDL_FColor *>(colors.data()),
                                  4 * static_cast<int>(sizeof(float)),
                                  nullptr, 0, static_cast<int>(totalVertices),
                                  indices.data(), static_cast<int>(indices.size()),
                                  static_cast<int>(sizeof(int)));
        } else {
            for (int i = 0; i < sim.count; i++) {
                SDL_SetRenderDrawColor(renderer, static_cast<Uint8>(sim.r[i]),
                                       static_cast<Uint8>(sim.g[i]), static_cast<Uint8>(sim.b[i]), 255);
                const SDL_FRect rect{sim.x[i], sim.y[i], sim.w[i], sim.h[i]};
                SDL_RenderFillRect(renderer, &rect);
            }
        }
    };

    for (int f = 0; f < args.warmup; f++) {
        pumpEvents();
        sim.update(dt);
        drawFrame();
        SDL_RenderPresent(renderer);
    }

    Uint64 simNs = 0;
    Uint64 submitNs = 0;
    Uint64 waitNs = 0;
    const Uint64 start = SDL_GetTicksNS();
    Uint64 last = start;
    for (int f = 0; f < args.frames; f++) {
        pumpEvents();
        sim.update(dt);
        Uint64 now = SDL_GetTicksNS();
        simNs += now - last;
        last = now;

        drawFrame();
        now = SDL_GetTicksNS();
        submitNs += now - last;
        last = now;

        SDL_RenderPresent(renderer);
        now = SDL_GetTicksNS();
        waitNs += now - last;
        last = now;
    }
    const double totalMs = static_cast<double>(SDL_GetTicksNS() - start) / 1e6;
    const auto per = [&](Uint64 ns) { return static_cast<double>(ns) / 1e6 / args.frames; };
    printf("BENCH_RESULT variant=renderer.cxx frames=%d total_ms=%.3f avg_frame_ms=%.3f fps=%.3f "
           "sim_ms=%.3f submit_ms=%.3f wait_ms=%.3f collisions=%d batched=%d\n",
           args.frames, totalMs, totalMs / args.frames, args.frames * 1000.0 / totalMs, per(simNs),
           per(submitNs), per(waitNs), args.collisions ? 1 : 0, args.batched ? 1 : 0);

    SDL_DestroyRenderer(renderer);
    SDL_DestroyWindow(window);
    SDL_Quit();
    return 0;
}
