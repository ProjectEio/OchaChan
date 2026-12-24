#pragma once
#include "runtime/resources.hpp"

namespace activesoft {
using namespace ocha::playback;

// Microsoft ADPCM (WAVE format 2). Prediction coefficients belong to the
// file, predictors and histories to one independently decodable block.
// https://learn.microsoft.com/windows/win32/xaudio2/adpcm-overview
struct Adpcm {
    int a, b, last, previous, step;
    int sample(unsigned nibble) {
        static constexpr int scale[16] = {230, 230, 230, 230, 307, 409, 512, 614,
                                          768, 614, 512, 409, 307, 230, 230, 230};
        // Signed division truncates toward zero, including for negative predictions.
        auto predicted = (int64_t(last) * a + int64_t(previous) * b) / 256;
        int error = int(nibble) - (nibble >= 8 ? 16 : 0);
        int value = int(clamp<int64_t>(predicted + error * step, -32768, 32767));
        previous = last;
        last = value;
        step = clamp((step * scale[nibble]) >> 8, 16, INT32_MAX / 768);
        return value;
    }
};

inline Bytes expandWave(const Bytes &in) {
    if (in.size() < 44 || memcmp(in.data(), "RIFF", 4) || memcmp(in.data() + 8, "WAVE", 4) ||
        le(in.data() + 4) != in.size() - 8)
        return {};
    const u8 *format = nullptr, *data = nullptr;
    u32 frames = 0, bytes = 0, size = 0;
    for (size_t i = 12; i + 8 <= in.size();) {
        auto p = in.data() + i;
        auto n = le(p + 4);
        if (n > in.size() - i - 8)
            return {};
        if (!memcmp(p, "fmt ", 4)) {
            if (format || n < 16)
                return {};
            format = p + 8;
            size = n;
        } else if (!memcmp(p, "data", 4)) {
            if (data || !n)
                return {};
            data = p + 8;
            bytes = n;
        } else if (!memcmp(p, "fact", 4) && n >= 4)
            frames = le(p + 8);
        i += 8 + n + (n & 1);
    }
    if (data && format && le16(format) == 1 && le16(format + 14) == 16)
        return in;
    if (!data || !format || size < 26 || le16(format) != 2 || le16(format + 14) != 4)
        return {};
    const unsigned channels = le16(format + 2), rate = le(format + 4), block = le16(format + 12);
    const unsigned count = le16(format + 20);
    if (!channels || channels > 2 || rate < 8000 || rate > 192000 || !count || count > 256 ||
        size < 22 + 4 * count || le16(format + 16) < 4 + 4 * count ||
        le16(format + 16) > size - 18 || block < 7 * channels ||
        le16(format + 18) != 2 * block / channels - 12)
        return {};
    const u32 full = le16(format + 18), tail = bytes % block;
    if (tail && tail < 7 * channels)
        return {};
    const u64 capacity = u64(full) * (bytes / block) + (tail ? tail * 2 / channels - 12 : 0);
    // A final odd sample can be rounded up by one in a mono fact field.
    if (!capacity || capacity * channels * 2 > (64u << 20) || frames > capacity + (channels == 1))
        return {};
    frames = frames ? min(frames, u32(capacity)) : u32(capacity);
    const u32 n = frames * channels * 2;
    Bytes out(44 + n);
    memcpy(out.data(), "RIFF\0\0\0\0WAVEfmt ", 16);
    auto put = [&](size_t i, u32 x, int length = 4) {
        for (int j = 0; j < length; ++j)
            out[i + j] = u8(x >> (8 * j));
    };
    put(4, n + 36);
    put(16, 16);
    put(20, 1, 2);
    put(22, channels, 2);
    put(24, rate);
    put(28, rate * channels * 2);
    put(32, channels * 2, 2);
    put(34, 16, 2);
    memcpy(out.data() + 36, "data", 4);
    put(40, n);
    size_t cursor = 44;
    auto emit = [&](int sample) {
        if (cursor < out.size()) {
            put(cursor, u32(sample), 2);
            cursor += 2;
        }
    };
    for (u32 offset = 0; offset < bytes; offset += block) {
        auto p = data + offset;
        auto length = min(block, bytes - offset);
        Adpcm state[2]{};
        for (unsigned c = 0; c < channels; ++c) {
            if (p[c] >= count)
                return {};
            auto coefs = format + 22 + p[c] * 4;
            auto field = [&](int i) { return int16_t(le16(p + i * channels + c * 2)); };
            state[c] = {int16_t(le16(coefs)), int16_t(le16(coefs + 2)), field(3), field(5),
                        field(1)};
            if (state[c].step < 0)
                return {};
        }
        for (unsigned c = 0; c < channels; ++c)
            emit(state[c].previous);
        for (unsigned c = 0; c < channels; ++c)
            emit(state[c].last);
        for (unsigned j = 7 * channels; j < length; ++j) {
            emit(state[0].sample(p[j] >> 4));
            emit(state[channels - 1].sample(p[j] & 15));
        }
    }
    return cursor == out.size() ? std::move(out) : Bytes{};
}

inline void bindWave(Entry &entry) {
    if (entry.unpack)
        return;
    array<u8, 22> header{};
    if (entry.size < header.size() ||
        ocha::runtime::readFileAt(entry.path.c_str(), entry.offset, header.data(), header.size()) !=
            int(header.size()))
        return;
    if (!memcmp(header.data(), "RIFF", 4) && !memcmp(header.data() + 8, "WAVE", 4) &&
        (memcmp(header.data() + 12, "fmt ", 4) || le16(header.data() + 20) == 2)) {
        entry.unpack = [source = entry]() { return expandWave(source.read()); };
    }
}
} // namespace activesoft
