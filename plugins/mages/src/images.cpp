#include "images.hpp"
#include "runtime/bitmap.hpp"

namespace ocha::mages {
namespace {
constexpr int cell = 48, columns = 64, fontWidth = columns * cell, fontHeight = 72 * cell;

bool png(const Bytes &data, Image &out) {
    runtime::Bitmap bitmap;
    size_t budget = 8u << 20;
    if (!bitmap.decode(data, budget))
        return false;
    out.w = bitmap.w;
    out.h = bitmap.h;
    out.rgba = std::move(bitmap.pixels);
    for (auto &pixel : out.rgba) {
        u32 a = pixel >> 24;
        if (a == 255)
            continue;
        pixel = (a << 24) | ((pixel >> 16 & 255) * a / 255 << 16) |
                ((pixel >> 8 & 255) * a / 255 << 8) | ((pixel & 255) * a / 255);
    }
    return true;
}

// Depth of field in an event plate. Filter premultiplied RGBA once at
// upload time. Sliding sums keep the cost independent of the radius.
static void defocus(Image &out, int radius) {
    if (radius<=0 || out.w<2 || out.h<2) return;
    const int window=2*radius+1;
    vector<u32> temp(out.rgba.size());
    auto pass=[&](const auto &src,auto &dst,int width,int height) {
        auto channels=[](u32 c) {
            return u64(c&255) | (u64(c&0xff00)<<8) | (u64(c&0xff0000)<<16) |
                   (u64(c&0xff000000)<<24);
        };
        for(int y=0;y<height;++y) {
            const u32 *row=src.data()+size_t(y)*width;
            u64 sum=0;
            for(int i=-radius;i<=radius;++i) sum+=channels(row[clamp(i,0,width-1)]);
            for(int x=0;x<width;++x) {
                u32 pixel=0;
                for(int c=0;c<4;++c)
                    pixel|=u32((((sum>>(16*c))&65535)+radius)/window)<<(8*c);
                dst[size_t(x)*height+y]=pixel;
                sum-=channels(row[max(x-radius,0)]);
                sum+=channels(row[min(x+radius+1,width-1)]);
            }
        }
    };
    for(int iteration=0;iteration<2;++iteration) {
        pass(out.rgba,temp,int(out.w),int(out.h));
        pass(temp,out.rgba,int(out.h),int(out.w));
    }
}

bool artwork(const Book &book, unsigned id, Image &out) {
    if (!png(book.read("bg/" + to_string(id)), out))
        return false;
    // These event variants are cutouts. C02 layers share the 2100-wide
    // plate. C13 layers are centered on the wide panorama.
    unsigned plate = 0;
    if (id == 209 || id == 210)
        plate = 211;
    if (id >= 234 && id <= 241)
        plate = 231;
    if (!plate)
        return true;
    Image base;
    if (!png(book.read("bg/" + to_string(plate)), base) || base.w < out.w || !base.h)
        return false;
    for (u32 y = 0; y < out.h; ++y) {
        u32 offset = (y * base.h / out.h) * base.w + (base.w - out.w) / 2;
        for (u32 x = 0; x < out.w; ++x) {
            auto &pixel = out.rgba[y * out.w + x];
            auto opacity = pixel >> 24;
            if (opacity == 255)
                continue;
            u32 bg = base.rgba[offset + x];
            if (!opacity)
                pixel = bg;
            else
                for (int shift = 0; shift < 32; shift += 8)
                    pixel += (((bg >> shift) & 255) * (255 - opacity) / 255) << shift;
        }
    }
    return true;
}

// DXT5 sprites are stored in 4x4 blocks. Only expand the requested region,
// since the title and phone textures also contain unrelated UI elements.
bool dds(const Bytes &data, Image &out, int left, int top, int w, int h) {
    if (data.size() < 128 || memcmp(data.data(), "DDS ", 4) || memcmp(data.data() + 84, "DXT5", 4))
        return false;
    u32 width = le(&data[16]), height = le(&data[12]);
    if (left < 0 || top < 0 || w <= 0 || h <= 0 || width % 4 || height % 4 ||
        u64(width) * height > data.size() - 128 || width < u32(left + w) || height < u32(top + h))
        return false;
    out.w = w;
    out.h = h;
    out.rgba.resize(w * h);
    auto color = [](u32 n) {
        return array<u32, 3>{(n >> 11) * 255 / 31, (n >> 5 & 63) * 255 / 63, (n & 31) * 255 / 31};
    };
    for (int y = -(top & 3); y < h; y += 4) {
        for (int x = -(left & 3); x < w; x += 4) {
            auto p = &data[128 + ((top + y) * width + 4 * (left + x))];
            u32 alpha[8] = {p[0], p[1], 0, 0, 0, 0, 0, 255};
            int n = p[0] > p[1] ? 7 : 5;
            for (int i = 1; i < n; ++i)
                alpha[i + 1] = (p[0] * (n - i) + p[1] * i) / n;
            u64 mask = le(p + 2) | (u64(le16(p + 6)) << 32);
            auto a = color(le16(p + 8)), b = color(le16(p + 10));
            u32 indices = le(p + 12);
            for (int i = 0; i < 16; ++i) {
                if (u32(x + i % 4) >= u32(w) || u32(y + i / 4) >= u32(h))
                    continue;
                auto opacity = alpha[(mask >> (3 * i)) & 7];
                u32 id = (indices >> (2 * i)) & 3;
                u32 pixel = opacity << 24;
                for (int j = 0; j < 3; ++j) {
                    u32 v = id == 0   ? a[j]
                            : id == 1 ? b[j]
                                      : ((4 - id) * a[j] + (id - 1) * b[j]) / 3;
                    pixel |= v * opacity / 255 << (8 * j);
                }
                out.rgba[(y + i / 4) * w + x + i % 4] = pixel;
            }
        }
    }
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
    if (!pixels)
        return false;
    alpha.resize(w * h);
    for (size_t i = 0; i < alpha.size(); ++i)
        alpha[i] = pixels[i * 2 + 1];
    stbi_image_free(pixels);
    return true;
}

// The shipped translation replaces the atlas without a Unicode map. Build a
// premultiplied texture per visible page, shared by dialogue and scrollback.
bool Book::bitmapText(string_view run, Image &out, vector<Edge> *edges, int wrapPixels, int pitch, int surface, bool handset, bool centered) const {
    if (alpha.empty() || run.empty() || run.size() > 1024 ||
        wrapPixels < 0 || wrapPixels > 4096 || pitch < cell || pitch > 128)
        return false;
    struct Glyph {
        int id, x, y, size;
        u32 color;
    };
    vector<Glyph> glyphs;
    constexpr u32 white = 0xffffff, accent = 0xffd8a3;
    int x = 0, y = 0, width = 0;
    bool name = false;
    u32 ink = white;
    const int wrap = wrapPixels ? wrapPixels : (run.size() > 240 ? 48 : 40) * cell;
    auto advance = [handset](int id) {
        // PHONE uses fixed half-width cells for numbers and e-mail addresses.
        return handset ? PcText::phoneAdvance(id) : PcText::advance(id);
    };
    auto nextLine = [&] {
        if (x)
            y += pitch;
        x = 0;
    };
    // Collect complete ruby pairs first. A break must never separate the
    // reading from its base text. Long readings are scaled to the base width.
    auto get = [&](size_t &i) -> int {
        if (i + 1 >= run.size() || u8(run[i]) < 128 || u8(run[i]) >= 146)
            return -1;
        int id = (u8(run[i]) - 128) * 256 + u8(run[i + 1]);
        i += 2;
        return id;
    };
    size_t lineStart = 0;
    int lifted = -1;
    for (size_t i = 0; i < run.size();) {
        u8 c = run[i];
        if (c == 1) {
            name = true;
            ++i;
            continue;
        }
        if (!c || c == 2) {
            nextLine();
            lineStart = glyphs.size();
            if (c == 2) {
                name = false;
                ink = white;
            }
            ++i;
            continue;
        }
        if (c == 4) {
            if (++i == run.size())
                return false;
            u8 style = run[i++];
            ink = style == 2 ? 0x9ae3ff : style == 5 ? 0x96cbff : style == 10 ? 0xffdf87 : white;
            continue;
        }
        if (c >= 9 && c <= 11) {
            ++i;
            if (c != 9)
                continue;
            auto cursor = i;
            vector<int> base, reading;
            for (int id; (id = get(cursor)) >= 0;)
                base.push_back(id);
            if (cursor == run.size() || run[cursor++] != 10 || base.empty())
                continue;
            for (int id; (id = get(cursor)) >= 0;)
                reading.push_back(id);
            if (cursor == run.size() || run[cursor++] != 11 || reading.empty())
                continue;
            int span = 0;
            for (int id : base)
                span += advance(id);
            if (span > wrap)
                continue;
            if (x + span > wrap) {
                nextLine();
                lineStart = glyphs.size();
            }
            if (lifted != y) {
                for (size_t k = lineStart; k < glyphs.size(); ++k)
                    glyphs[k].y += 24;
                y += 24;
                lifted = y;
            }
            int size = min(23, span / int(reading.size()));
            int rx = x + (span - int(reading.size()) * size) / 2;
            if (size > 0)
                for (int id : reading) {
                    glyphs.push_back({id, rx, y - 24, size, accent});
                    rx += size;
                }
            for (int id : base) {
                glyphs.push_back({id, x, y, cell, name ? accent : ink});
                x += advance(id);
            }
            width = max(width, x);
            i = cursor;
            continue;
        }
        int id = get(i);
        if (id < 0)
            return false;
        if (x + advance(id) > wrap) {
            nextLine();
            lineStart = glyphs.size();
        }
        glyphs.push_back({id, x, y, cell, name ? accent : ink});
        x += advance(id);
        width = max(width, x);
    }
    if (glyphs.empty() || width <= 0 || y > 16 * pitch || u64(y + cell) * width > 4u * 1024 * 1024 ||
        alpha.size() != fontWidth * fontHeight)
        return false;
    if (edges) {
        edges->clear();
        int last = -1, top = 0;
        for (auto &g : glyphs)
            if (g.size == cell) {
                if (last != g.y) {
                    top = last < 0 ? 0 : last + cell;
                    last = g.y;
                }
                edges->push_back({g.x + advance(g.id), top, g.y + cell});
            }
        return !edges->empty();
    }
    if (surface) {
        // ADV and backlog use a 51-pixel glyph on a 48-pixel grid. Scaling
        // the complete string changes line breaks and the cursor position.
        // Filter each glyph at surface resolution once per cached line.
        if (surface < (centered ? 320 : 640) || surface > 1920)
            return false;
        auto px = [=](int n) { return (n * surface + 960) / 1920; };
        // Menus and PHONE position the enlarged glyph about the centre of each
        // cell (51/48 ink, unchanged 48/24 full and half advances).
        int pad=centered?(px(cell)+31)/32:0;
        out.w = centered?px(width)+2*pad:px(width+3);
        out.h = centered?px(y+cell)+2*pad:px(y+cell+3);
        out.rgba.assign(out.w * out.h, 0);
        for (auto &g : glyphs) {
            int x0 = px(g.x), y0 = px(g.y);
            int span = max(1,px(g.size));
            int size = centered ? span+2*pad : max(1, px(g.size == cell ? 51 : g.size));
            int src = (g.id / columns * fontWidth + g.id % columns) * cell;
            struct Filter { int i, f; };
            Filter filter[52];
            for (int j = 0; j < size; ++j) {
                int z = clamp((2*j+1) * cell * 128 / size - 128, 0, (cell-1)*256);
                if(centered) {
                    // Map output pixel centres into the 48x48 original
                    // cell. The fractional border is part of the scale.
                    int mid=(cell-1)*128;
                    z=clamp(mid+((2*j+1-size)*cell*128*48)/(span*51),0,(cell-1)*256);
                }
                int i = min(z / 256, cell - 2);
                filter[j] = {i, z - i * 256};
            }
            for (int j = 0; j < size && y0 + j < int(out.h); ++j) {
                auto [v, fy] = filter[j];
                auto p = &alpha[src + v * fontWidth];
                auto row = out.rgba.data() + (y0 + j) * out.w + x0;
                for (int i = 0; i < size && x0 + i < int(out.w); ++i) {
                    auto [u, fx] = filter[i];
                    auto bilinear = [&](int k) { return p[k] * (256 - fx) + p[k + 1] * fx; };
                    u32 a = (bilinear(u) * (256 - fy) + bilinear(u + fontWidth) * fy + 32768) >> 16;
                    if (a <= row[i] >> 24)
                        continue;
                    row[i] = (a << 24) | (((g.color >> 16) * a / 255) << 16) |
                             (((g.color >> 8 & 255) * a / 255) << 8) | ((g.color & 255) * a / 255);
                }
            }
        }
        return true;
    }
    out.w = width;
    out.h = y + cell;
    out.rgba.assign(out.w * out.h, 0);
    for (auto g : glyphs) {
        int src = (g.id / columns * fontWidth + g.id % columns) * cell;
        for (int j = 0; j < g.size; ++j) {
            auto row = out.rgba.data() + (g.y + j) * width + g.x;
            for (int i = 0; i < g.size && g.x + i < width; ++i) {
                int index = src + j * cell / g.size * fontWidth + i * cell / g.size;
                u32 a = alpha[index];
                if (g.size < cell)
                    a = (a + alpha[index + 1] + alpha[index + fontWidth] +
                         alpha[index + fontWidth + 1]) /
                        4;
                // The unused part of a half-width cell can overlap the
                // preceding or following glyph. Never erase a previous stroke.
                if (!a || (row[i] >> 24) >= a)
                    continue;
                if (g.color == white)
                    row[i] = a * 0x01010101u;
                else
                    row[i] = (a << 24) | (((g.color >> 16) * a / 255) << 16) |
                             (((g.color >> 8 & 255) * a / 255) << 8) | ((g.color & 255) * a / 255);
            }
        }
    }
    return true;
}

// LAY states index a shared list of 30x30 blocks, with one texel of padding
// around each block in the PNG. Coordinates are relative to the actor centre.
bool Book::character(u32 id, u32 face, Image &out, u32 mouth) const {
    const auto lay = read("chara/" + to_string(id + 1), 1 << 20);
    if (lay.size() < 8)
        return false;
    u32 states = le(lay.data()), count = le(lay.data() + 4);
    if (!states || states > 512 || !count || count > 16384 ||
        8 + 12 * states + 16 * count > lay.size())
        return false;
    map<u32, pair<u32, u32>> layers;
    for (u32 i = 0; i < states; ++i) {
        auto p = lay.data() + 8 + i * 12;
        u32 first = le(p + 4), n = le(p + 8);
        if (first > count || n > count - first)
            return false;
        layers.emplace(le(p), pair{first, n});
    }
    if (!layers.contains(1) && !layers.contains(0x20000001))
        return false;
    if (!layers.contains(0x20000000u | face))
        face = 1;
    if (atlasId != id) {
        atlasId = UINT32_MAX;
        if (!png(read("chara/" + to_string(id)), atlas))
            return false;
        atlasId = id;
    }
    out.w = 1920;
    out.h = 1080;
    out.rgba.assign(out.w * out.h, 0);
    u32 lips = 0x40000000u | (face << 8);
    if (layers.contains(lips | mouth))
        lips |= mouth;
    for (u32 layer : {1u, 0x20000000u | face, lips}) {
        auto [first, n] = layers[layer];
        for (u32 i = first; i < first + n; ++i) {
            auto tile = lay.data() + 8 + 12 * states + i * 16;
            int pos[4];
            for (int k = 0; k < 4; ++k) {
                float v = runtime::real(tile + k * 4);
                if (!isfinite(v) || abs(v) > 8192)
                    return false;
                pos[k] = int(roundf(v));
            }
            int x = pos[0] + 960, y = pos[1] + 540, u = pos[2], v = pos[3];
            if (u < 0 || v < 0 || u + 30 > int(atlas.w) || v + 30 > int(atlas.h))
                return false;
            for (int dy = max(0, -y); dy < min(30, int(out.h) - y); ++dy) {
                for (int dx = max(0, -x); dx < min(30, int(out.w) - x); ++dx) {
                    u32 src = atlas.rgba[(v + dy) * atlas.w + u + dx];
                    auto &dst = out.rgba[(y + dy) * out.w + x + dx];
                    u32 opacity = src >> 24;
                    if (opacity == 255 || !dst)
                        dst = src;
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
    if (key.starts_with("matte/")) {
        // Mask art stores its ramp in alpha. The RGB channels are a
        // different gradient. Shifting the threshold relative to the
        // softness gives both the opaque hold and the feathered edge.
        unsigned color, mask, cut, softness;
        if (sscanf(key.c_str() + 6, "%u/%u/%u/%u", &color, &mask, &cut, &softness) != 4 ||
            cut > 512 || !softness || softness > 256)
            return false;
        if (mask == UINT32_MAX) {
            image.w = image.h = 1;
            image.rgba.assign(1, 0);
        } else if (mask >= 256 || !png(book.read("mask/" + to_string(mask)), image))
            return false;
        for (auto &pixel : image.rgba) {
            int value = int(cut) - int(pixel >> 24);
            u32 alpha = 255u * clamp(value, 0, int(softness)) / softness;
            pixel = alpha << 24 | ((color >> 16 & 255) * alpha / 255) |
                    ((color >> 8 & 255) * alpha / 255 << 8) | ((color & 255) * alpha / 255 << 16);
        }
        return true;
    }
    if (key == "manual/0" || key == "manual/1")
        return png(book.read(key), image);
    if (key.starts_with("snap/"))
        return PcPicture::load(book.previewDir, key, image);
    if (key.starts_with("ui/")) {
        char name[25]{};
        int x, y, w, h;
        if (sscanf(key.c_str() + 3, "%24[a-z0-9_]/%d/%d/%d/%d", name, &x, &y, &w, &h) != 5 ||
            x < 0 || y < 0 || x > 4096 || y > 4096 || w < 1 || h < 1 || w > 3072 || h > 2048)
            return false;
        return dds(book.read(string(name) + ".dds", 16 << 20), image, x, y, w, h);
    }
    if (key == "dialogue")
        return dds(book.read("data01.dds"), image, 1152, 1206, 1920, 330);
    if (key.starts_with("attachment/")) {
        unsigned id;
        if (sscanf(key.c_str() + 11, "%u", &id) != 1 || id >= 16)
            return false;
        return dds(book.read("pacg.dds"), image, (id % 6) * 681, (id / 6) * 770, 680, 768);
    }
    if (key.starts_with("ending/")) {
        unsigned id;
        if (sscanf(key.c_str() + 7, "%u", &id) != 1 || id >= 6)
            return false;
        constexpr int rows[] = {0, 848, 679, 509, 170, 340};
        return dds(book.read("clearlist.dds"), image, 1920, rows[id], 792, 168);
    }
    if (key == "title")
        return dds(book.read("title_chip.dds"), image, 0, 0, 1920, 1080);
    if (key == "phone")
        return dds(book.read("phone.dds"), image, 0, 0, 552, 892);
    if (key.starts_with("wall/")) {
        unsigned id;
        if (sscanf(key.c_str() + 5, "%u", &id) != 1 || id >= 19)
            return false;
        int x = int(id % 9) * 415;
        int y = int(id / 9) * 477;
        return dds(book.read("pwcg.dds", 12 << 20), image, x, y, 414, 476);
    }
    if (key.starts_with("adv/") || key.starts_with("log/")) {
        int w = 0;
        auto index = key.find('/', 4);
        bool log = key[0] == 'l';
        if (index == string::npos || index > 8 || sscanf(key.c_str()+4, "%d/", &w) != 1 || !w)
            return false;
        return book.bitmapText(string_view(key).substr(index+1), image, nullptr,
                               Book::messageWidth, log ? 51 : Book::messagePitch, w);
    }
    if (key.starts_with("line/"))
        return book.bitmapText(string_view(key).substr(5), image, nullptr, Book::messageWidth,
                               Book::messagePitch);
    if (key.starts_with("mask/"))
        return png(book.read(key),image);
    if (key.starts_with("hand/") || key.starts_with("face/")) {
        int cellPixels=0;
        auto index=key.find('/',5);
        if(index==string::npos || index>7 || sscanf(key.c_str()+5,"%d/", &cellPixels)!=1 ||
           cellPixels<8 || cellPixels>48) return false;
        return book.bitmapText(string_view(key).substr(index+1),image,nullptr,0,54,cellPixels*40,key[0]=='h',true);
    }
    if (key.starts_with("text/"))
        return book.bitmapText(string_view(key).substr(5), image);
    if (key.starts_with("actor/")) {
        unsigned id, face, lips = 0;
        return sscanf(key.c_str() + 6, "%u/%u/%u", &id, &face, &lips) >= 2 && id < 32768 &&
               face < 256 && lips <= 2 && book.character(id, face, image, lips);
    }
    if (key.starts_with("thumb/")) {
        unsigned id;
        if (sscanf(key.c_str() + 6, "%u", &id) != 1 || id < 207 || id >= 340)
            return false;
        // Show the actual unlocked variant. The stock thumbnail sheet groups
        // multiple events and can otherwise display a different CG.
        Image full;
        if (!artwork(book, id, full) || !full.w || !full.h)
            return false;
        image.w = 320;
        image.h = 180;
        image.rgba.resize(image.w * image.h);
        for (u32 y = 0; y < image.h; ++y)
            for (u32 x = 0; x < image.w; ++x)
                image.rgba[y * image.w + x] =
                    full.rgba[((2 * y + 1) * full.h / (2 * image.h)) * full.w +
                              (2 * x + 1) * full.w / (2 * image.w)];
        return true;
    }
    unsigned id;
    if(key.starts_with("art/") && sscanf(key.c_str()+4,"%u",&id)==1)
        return artwork(book,id,image);
    if(key.starts_with("depth/")) {
        unsigned strength=0;
        if(sscanf(key.c_str()+6,"%u/%u",&strength,&id)!=2 || !strength || strength>16 ||
           !png(book.read("bg/"+to_string(id)),image)) return false;
        defocus(image,int((strength*5+4)/8));
        return true;
    }
    // In the story, transparent CG variants sit on other moving planes.
    // Flattening here would cover the SC3 camera and depth instructions.
    return key.starts_with("bg/") && png(book.read(key),image);
}
} // namespace ocha::mages
