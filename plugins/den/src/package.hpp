#pragma once
#include "archive_index.hpp"

namespace ocha::pack {
// Per morkt/GARbro ArcFormats/DenSDK/ArcDAF.cs (DAF1 archive layout).
inline bool mountDenDaf1(FILE *f, u64 fileSize, MountedPack &out) {
    u8 h[0x18];
    if (fileSize < 0x18 || !readExactAt(f, 0, h, sizeof(h)) || memcmp(h, "DAF1", 4))
        return false;
    u64 indexOff = le(h + 4);
    u32 count = le(h + 8);
    u64 dataOff = le(h + 0x10);
    if (!count || count > 200000 || indexOff < 0x18 || indexOff >= fileSize ||
        dataOff <= indexOff || dataOff > fileSize)
        return false;
    u64 idxBytes = dataOff - indexOff;
    if (idxBytes > 32ull * 1024 * 1024)
        return false;
    vector<u8> idx(static_cast<size_t>(idxBytes));
    if (!readExactAt(f, indexOff, idx.data(), idx.size()))
        return false;
    size_t pos = 0;
    out.format = "DenSDK DAF1";
    out.entries.reserve(count);
    for (u32 i = 0; i < count; ++i) {
        if (pos + 0x18 > idx.size())
            return false;
        u32 entrySize = le(idx.data() + pos);
        if (entrySize <= 0x18 || pos + entrySize > idx.size())
            return false;
        u64 off = le(idx.data() + pos + 4);
        u64 sz = le(idx.data() + pos + 8);
        if (off < dataOff || off + sz > fileSize || entrySize > 0x1018)
            return false;
        out.entries.push_back({fixedString(idx.data() + pos + 0x18, entrySize - 0x18), off, sz});
        pos += entrySize;
    }
    return true;
}
} // namespace ocha::pack
