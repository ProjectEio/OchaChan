#pragma once
#include "archive_index.hpp"

namespace ocha::pack {
// Per morkt/GARbro ArcFormats/Winters/ArcIFP.cs (IAGS_IFP_01 archive layout).
inline bool mountWintersIfp(FILE *f, u64 fileSize, MountedPack &out) {
    u8 h[0x20];
    if (fileSize < 0x20 || !readExactAt(f, 0, h, sizeof(h)))
        return false;
    if (memcmp(h, "IAGS_IFP_01     ", 16) || le(h + 0x10) != 1)
        return false;
    u32 raw = le(h + 0x18);
    if (raw < 0x20 || raw % 0x10 != 0)
        return false;
    u32 count = raw / 0x10 - 1;
    if (!count || count > 200000 || 0x20ull + u64(count) * 0x10ull > fileSize)
        return false;
    vector<u8> table(static_cast<size_t>(count) * 0x10);
    if (!readExactAt(f, 0x20, table.data(), table.size()))
        return false;
    out.format = "Winters IFP";
    out.entries.reserve(count);
    for (u32 i = 0; i < count; ++i) {
        const u8 *e = table.data() + size_t(i) * 0x10;
        u64 off = le(e + 4);
        u64 sz = le(e + 8);
        u64 mask = le(e + 12);
        if (off < 0x20ull + u64(count) * 0x10ull || off + sz + mask > fileSize)
            return false;
        out.entries.push_back({"entry_" + to_string(i), off, sz});
    }
    return true;
}
} // namespace ocha::pack
