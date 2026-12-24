#pragma once
#include "frame_buffer.hpp"
#include <cstdint>
#include <string_view>

namespace ocha {

// Compact binary TLV records for private host/Dart control calls (native byte order).
// Wire format: [tag: u8] [length: u32] [value: length bytes].
enum TlvTag : uint8_t {
    TlvText = 0x01,
    TlvFormats = 0x02,
    TlvBytes = 0x03,
    TlvError = 0x7f,
};

inline void writeTlv(FrameBuffer &out, TlvTag tag, const void *data, size_t size) {
    if (size > UINT32_MAX) throw std::length_error("oversize TLV payload");
    const uint8_t t = static_cast<uint8_t>(tag);
    out.append(&t, 1);
    out.number(static_cast<uint32_t>(size));
    if (size) out.append(data, size);
}

inline void writeTlvText(FrameBuffer &out, std::string_view text) {
    writeTlv(out, TlvText, text.data(), text.size());
}

inline void writeTlvBytes(FrameBuffer &out, std::string_view bytes) {
    writeTlv(out, TlvBytes, bytes.data(), bytes.size());
}

inline void writeTlvError(FrameBuffer &out, std::string_view message) {
    writeTlv(out, TlvError, message.data(), message.size());
}

// Reader over a borrowed TLV buffer. Throws on truncation or tag mismatch.
struct TlvReader {
    const uint8_t *data;
    size_t length, offset = 0;

    void need(size_t n) const {
        if (n > length - offset) throw std::runtime_error("truncated TLV payload");
    }
    uint32_t u32() {
        need(4);
        uint32_t v;
        std::memcpy(&v, data + offset, 4);
        offset += 4;
        return v;
    }
    std::pair<TlvTag, std::string_view> next() {
        need(5);
        const auto tag = static_cast<TlvTag>(data[offset++]);
        const uint32_t n = u32();
        need(n);
        std::string_view view(reinterpret_cast<const char *>(data + offset), n);
        offset += n;
        return {tag, view};
    }
    std::string_view expect(TlvTag expected) {
        auto [tag, value] = next();
        if (tag != expected) throw std::runtime_error("unexpected TLV tag");
        return value;
    }
};

} // namespace ocha
