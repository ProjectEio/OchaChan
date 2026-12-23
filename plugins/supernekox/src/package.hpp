#pragma once
#include "archive_index.hpp"

namespace ocha::pack {
// Per morkt/GARbro ArcFormats/SuperNekoX/ArcGPC.cs (Gpc7 offset table).
inline bool mountSuperNekoXGpc7(FILE *f, u64 fileSize, MountedPack &out) {
    u8 h[8];
    if (fileSize < 12 || !readExactAt(f, 0, h, 8) || memcmp(h, "Gpc7", 4))
        return false;
    u32 count = le(h + 4);
    u64 dataOff = 8ull + u64(count) * 4ull;
    if (!count || count > 200000 || dataOff > fileSize)
        return false;
    vector<u8> offs(static_cast<size_t>(count) * 4);
    if (!readExactAt(f, 8, offs.data(), offs.size()))
        return false;
    out.format = "Super NekoX Gpc7";
    out.entries.reserve(count);
    for (u32 i = 0; i < count; ++i) {
        u64 off = le(offs.data() + size_t(i) * 4);
        u64 next = (i + 1 < count) ? le(offs.data() + size_t(i + 1) * 4) : fileSize;
        if (off < dataOff || off >= fileSize || next < off || next > fileSize)
            return false;
        out.entries.push_back({"entry_" + to_string(i), off, next - off});
    }
    return true;
}
} // namespace ocha::pack
