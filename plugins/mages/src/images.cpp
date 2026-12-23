#include "images.hpp"
#define STBI_ONLY_PNG
#define STBI_NO_STDIO
#define STBI_MAX_DIMENSIONS 8192
#define STB_IMAGE_IMPLEMENTATION
#include "../../../third_party/stb/stb_image.h"

namespace ocha::mages {
namespace {
constexpr int cell = 48, columns = 64, fontWidth = columns * cell, fontHeight = 72 * cell;

bool png(const Bytes &data, Image &out) {
    int w, h;
    if (data.empty() || data.size() > (16 << 20) ||
        !stbi_info_from_memory(data.data(), int(data.size()), &w, &h, nullptr) ||
        w <= 0 || h <= 0 || u64(w) * h > 12u << 20)
        return false;
    auto pixels = stbi_load_from_memory(data.data(), int(data.size()), &w, &h, nullptr, 4);
    if (!pixels) return false;
    out.w = w;
    out.h = h;
    out.rgba.resize(size_t(w) * h);
    for (size_t i = 0; i < out.rgba.size(); ++i) {
        auto p = pixels + 4 * i;
        u32 a = p[3];
        out.rgba[i] = (a << 24) | (p[2] * a / 255 << 16) |
                      (p[1] * a / 255 << 8) | (p[0] * a / 255);
    }
    stbi_image_free(pixels);
    return true;
}
} // namespace

bool Book::loadFont() {
    auto bytes = read("font.png", 8 << 20);
    int w, h;
    if (bytes.empty() || !stbi_info_from_memory(bytes.data(), int(bytes.size()), &w, &h, nullptr) ||
        w != fontWidth || h != fontHeight)
        return false;
    auto pixels = stbi_load_from_memory(bytes.data(), int(bytes.size()), &w, &h, nullptr, 2);
    if (!pixels) return false;
    alpha.resize(w * h);
    for (size_t i = 0; i < alpha.size(); ++i) alpha[i] = pixels[i * 2 + 1];
    stbi_image_free(pixels);
    return true;
}

// The shipped translation replaces the atlas without a Unicode map. Build a
// premultiplied texture per visible page, shared by dialogue and scrollback.
bool Book::bitmapText(string_view run, Image &out) const {
    if (alpha.empty() || run.empty() || run.size() > 1024) return false;
    struct Glyph { int id, x, y; bool speaker; };
    vector<Glyph> glyphs;
    int x = 0, y = 0, width = 0;
    bool name = run.find(char(2)) != string_view::npos;
    const int wrap = run.size() > 240 ? 48 : 40;
    for (size_t i = 0; i < run.size();) {
        u8 c = run[i++];
        if (!c || c == 2) {
            if (x) y += cell + 6;
            x = 0;
            if (c == 2) name = false;
            continue;
        }
        if (c < 0x80 || c >= 0x92 || i == run.size()) return false;
        int id = (c - 128) * 256 + u8(run[i++]);
        if (x + cell > wrap * cell) {
            x = 0;
            y += cell + 6;
        }
        if (y > 16 * (cell + 6)) return false;
        glyphs.push_back({id, x, y, name});
        width = max(width, x + cell);
        x += cell;
    }
    if (glyphs.empty()) return false;
    out.w = width;
    out.h = y + cell;
    out.rgba.assign(out.w * out.h, 0);
    for (auto g : glyphs) {
        int src = (g.id / columns * fontWidth + g.id % columns) * cell;
        for (int j = 0; j < cell; ++j) {
            auto row = out.rgba.data() + (g.y + j) * width + g.x;
            for (int i = 0; i < cell; ++i) {
                u32 a = alpha[src + j * fontWidth + i];
                row[i] = g.speaker ? (a << 24) | (a << 16) | (a * 200 / 255 << 8) |
                                     (a * 217 / 255) : a * 0x01010101u;
            }
        }
    }
    return true;
}

// LAY states index a shared list of 30x30 blocks, with one texel of padding
// around each block in the PNG. Coordinates are relative to the actor centre.
bool Book::character(u32 id, u32 face, Image &out) const {
    const auto lay = read("chara/" + to_string(id + 1), 1 << 20);
    if (lay.size() < 8) return false;
    u32 states = le(lay.data()), count = le(lay.data() + 4);
    if (!states || states > 512 || !count || count > 16384 ||
        8 + 12 * states + 16 * count > lay.size()) return false;
    map<u32, pair<u32, u32>> layers;
    for (u32 i = 0; i < states; ++i) {
        auto p = lay.data() + 8 + i * 12;
        u32 first = le(p + 4), n = le(p + 8);
        if (first > count || n > count - first) return false;
        layers.emplace(le(p), pair{first, n});
    }
    if (!layers.contains(1)) return false;
    if (!layers.contains(0x20000000u | face)) face = 1;
    Image atlas;
    if (!png(read("chara/" + to_string(id)), atlas)) return false;
    out.w = 1920;
    out.h = 1080;
    out.rgba.assign(out.w * out.h, 0);
    for (u32 layer : {1u, 0x20000000u | face, 0x40000000u | (face << 8)}) {
        auto [first, n] = layers[layer];
        for (u32 i = first; i < first + n; ++i) {
            auto tile = lay.data() + 8 + 12 * states + i * 16;
            int pos[4];
            for (int k = 0; k < 4; ++k) {
                float v = runtime::real(tile + k * 4);
                if (!isfinite(v) || abs(v) > 8192) return false;
                pos[k] = int(roundf(v));
            }
            int x = pos[0] + 960, y = pos[1] + 540, u = pos[2], v = pos[3];
            if (u < 0 || v < 0 || u + 30 > int(atlas.w) || v + 30 > int(atlas.h)) return false;
            for (int dy = max(0, -y); dy < min(30, int(out.h) - y); ++dy) {
                for (int dx = max(0, -x); dx < min(30, int(out.w) - x); ++dx) {
                    u32 src = atlas.rgba[(v + dy) * atlas.w + u + dx];
                    auto &dst = out.rgba[(y + dy) * out.w + x + dx];
                    u32 opacity = src >> 24;
                    if (opacity == 255 || !dst) dst = src;
                    else if (opacity) {
                        u32 under = 0;
                        for (int k = 0; k < 32; k += 8)
                            under |= ((dst >> k & 255) * (255 - opacity) / 255) << k;
                        dst = src + under;
                    }
                }
            }
        }
    }
    return true;
}

bool Book::decode(const Resources &arc, const string &key, Image &image) {
    auto &book = static_cast<const Book &>(arc);
    if (key.starts_with("text/")) return book.bitmapText(string_view(key).substr(5), image);
    if (key.starts_with("actor/")) {
        unsigned id, face;
        return sscanf(key.c_str() + 6, "%u/%u", &id, &face) == 2 && id < 32768 && face < 256 &&
               book.character(id, face, image);
    }
    return key.starts_with("bg/") && png(book.read(key), image);
}
} // namespace ocha::mages
