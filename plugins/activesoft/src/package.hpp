#pragma once
#include "archive_index.hpp"

namespace ocha::pack {
// Per morkt/GARbro ArcFormats/ActiveSoft/ArcADPACK.cs (ADPACK32 layout).
inline bool mountAdpack32(FILE *f, u64 fileSize, MountedPack &out) {
    u8 h[16];
    if (fileSize < 16 || !readExactAt(f, 0, h, 16) || memcmp(h, "ADPACK32", 8))
        return false;
    u32 rawCount = le(h + 12);
    if (rawCount <= 1 || rawCount > 200000)
        return false;
    u32 count = rawCount - 1;
    // Table has rawCount entries (last entry holds the end offset sentinel).
    u64 tableBytes = u64(rawCount) * 32ull;
    if (16ull + tableBytes > fileSize)
        return false;
    vector<u8> table(static_cast<size_t>(tableBytes));
    if (!readExactAt(f, 16, table.data(), table.size()))
        return false;
    out.format = "ActiveSoft ADPACK32";
    out.entries.reserve(count);
    for (u32 i = 0; i < count; ++i) {
        const u8 *e = table.data() + size_t(i) * 32;
        const u8 *next = table.data() + size_t(i + 1) * 32;
        u64 off = le(e + 0x1c);
        u64 endOff = le(next + 0x1c);
        if (endOff < off || endOff > fileSize || off < 16ull + tableBytes)
            return false;
        out.entries.push_back({fixedString(e, 0x18), off, endOff - off});
    }
    return true;
}
} // namespace ocha::pack
