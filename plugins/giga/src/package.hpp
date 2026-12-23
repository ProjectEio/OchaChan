#pragma once
#include "archive_index.hpp"

namespace ocha::pack {
// GXP\0 archive header + index table bounds validator.
inline bool mountGigaGxp(FILE *f, u64 fileSize, MountedPack &out) {
    u8 h[0x30];
    if (fileSize < 0x30 || !readExactAt(f, 0, h, sizeof(h)) || memcmp(h, "GXP\0", 4))
        return false;
    u32 count = le(h + 0x18);
    u32 idxSize = le(h + 0x1C);
    u64 dataOff = le64(h + 0x28);
    if (!count || count > 200000 || idxSize < u64(count) * 0x20 || 0x30ull + idxSize > fileSize ||
        dataOff > fileSize || dataOff < 0x30ull + idxSize)
        return false;
    out.format = "GXP";
    out.entries.push_back({"__gxp_index__", 0x30, idxSize});
    return true;
}
} // namespace ocha::pack
