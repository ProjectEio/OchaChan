#pragma once
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <limits>
#include <new>
#include <stdexcept>
#include <string_view>

namespace ocha {

// Private host/Dart transport, independent of the public plugin ABI.
// The native session transfers nonempty payloads to its listener, which
// releases data with ocha_release. Unchanged frames need no allocation.
// Records are tightly packed in native byte order, including after UTF-8 text.
enum FrameFlags : int {
    Animating = 1, Modal = 2, TextChanged = 4, FontChanged = 8,
    PanelChanged = 16, Notices = 32, Stale = 64, PanelValues = 128,
};
// Bits 8..22 carry the requested timer interval in ms (0 disables it).
// This is scheduling state, independent of the optional UI payload.
constexpr unsigned TimerShift = 8;

struct FrameBuffer {
    uint8_t *data;
    size_t length, capacity;

    void append(const void *source, size_t bytes) {
        if (bytes > capacity - length) grow(bytes);
        if (bytes) std::memcpy(data + length, source, bytes);
        length += bytes;
    }
    void integer(int32_t v) { append(&v, sizeof(v)); }
    void number(uint32_t v) { append(&v, sizeof(v)); }
    void scalar(float v) { append(&v, sizeof(v)); }
    void text(std::string_view v) {
        if (v.size() > UINT32_MAX) throw std::length_error("oversize frame string");
        number(static_cast<uint32_t>(v.size()));
        append(v.data(), v.size());
    }

  private:
    void grow(size_t bytes) {
        if (bytes > std::numeric_limits<size_t>::max() - length) throw std::bad_alloc();
        auto next = capacity ? capacity * 2 : size_t{1024};
        if (next < length + bytes) next = length + bytes;
        auto *p = static_cast<uint8_t *>(std::realloc(data, next));
        if (!p) throw std::bad_alloc();
        data = p;
        capacity = next;
    }
};

} // namespace ocha
