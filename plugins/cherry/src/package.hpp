#pragma once
#include "archive_index.hpp"

namespace ocha::pack {
// Per morkt/GARbro ArcFormats/Cherry/ArcCherry.cs (CHERRY PACK 2.0/3.0 uncompressed).
inline bool mountCherryPak(FILE *f, u64 fileSize, MountedPack &out) {
    u8 h[0x1c];
    if (fileSize < 0x1c || !readExactAt(f, 0, h, sizeof(h)))
        return false;
    bool isV2 = !memcmp(h, "CHERRY PACK 2.0\0", 16);
    bool isV3 = !memcmp(h, "CHERRY PACK 3.0\0", 16);
    if (!isV2 && !isV3)
        return false;
    bool compressed = le(h + 0x10) != 0;
    u32 count = le(h + 0x14);
    u64 baseOff = le(h + 0x18);
    if (compressed || !count || count > 200000 || baseOff >= fileSize ||
        (isV2 && baseOff != 0x1cull + u64(count) * 0x18ull))
        return false;
    u64 tableBytes = u64(count) * 0x18ull;
    if (0x1cull + tableBytes > baseOff)
        return false;
    vector<u8> table(static_cast<size_t>(tableBytes));
    if (!readExactAt(f, 0x1c, table.data(), table.size()))
        return false;
    out.format = isV2 ? "CHERRY PACK 2.0" : "CHERRY PACK 3.0";
    out.entries.reserve(count);
    for (u32 i = 0; i < count; ++i) {
        const u8 *e = table.data() + size_t(i) * 0x18;
        u64 off = baseOff + le(e + 0x10);
        u64 sz = le(e + 0x14);
        if (off + sz > fileSize)
            return false;
        out.entries.push_back({fixedString(e, 0x10), off, sz});
    }
    return true;
}
} // namespace ocha::pack
