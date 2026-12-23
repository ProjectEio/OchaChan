#pragma once
#include "archive.hpp"

namespace ocha::majiro {
// MJO string positions count characters. Values in the VM are already UTF-8.
inline int characters(string_view value) {
    return int(count_if(value.begin(), value.end(), [](u8 c) { return (c & 0xc0) != 0x80; }));
}
inline size_t byteOffset(string_view value, int index) {
    if (index <= 0)
        return 0;
    for (size_t i = 0; i < value.size(); ++i)
        if ((u8(value[i]) & 0xc0) != 0x80 && index-- == 0)
            return i;
    return value.size();
}
inline string upper(string value) {
    for (char &c : value)
        if (c >= 'a' && c <= 'z')
            c -= 'a' - 'A';
    for (size_t i = 0; i + 2 < value.size(); ++i)
        if (u8(value[i]) == 0xef && u8(value[i + 1]) == 0xbd && u8(value[i + 2]) >= 0x81 &&
            u8(value[i + 2]) <= 0x9a) {
            value[i + 1] = char(0xbc);
            value[i + 2] = char(u8(value[i + 2]) + 0x20);
            i += 2;
        }
    return value;
}
template <class Values, class Result>
bool strings(u32 id, const Values &args, Result &ret, bool &failed) {
    size_t n;
    switch (id) {
    case 0xb0c8f550: // strlen
    case 0x266a3c79: // strupr$
    case 0xad74d9ac: // strlwr$
        n=1;
        break;
    case 0x69db4512: // strstr
    case 0x5c823701: // strcmp
    case 0x45815f6d: // stricmp
    case 0x06906970: // strleft$
    case 0x25401a1f: // strright$
        n=2;
        break;
    case 0x8aef9167: // strmid$
        n=3;
        break;
    default: return false;
    }
    if(args.size()!=n) return failed=true;
    const auto &s=args[0].s;
    switch(id) {
    case 0xb0c8f550: ret = characters(s); break;
    case 0x266a3c79: ret = upper(s); break;
    case 0xad74d9ac: ret = lower(s); break;
    case 0x5c823701: ret = args[1].s.compare(s); break;
    case 0x45815f6d: ret = lower(args[1].s).compare(lower(s)); break;
    case 0x69db4512: {
        auto pos=lower(s).find(lower(args[1].s));
        ret=pos==string::npos ? -1 : characters(string_view(s).substr(0,pos));
        break;
    }
    default: {
        int count=args[n-1].i;
        int first=n==3?args[1].i:id==0x25401a1f && count>=0?max(0,characters(s)-count):0;
        if(first<0){ret=string{}; break;}
        auto v=string_view(s).substr(byteOffset(s,first));
        ret=string(v.substr(0,count<0?v.size():byteOffset(v,count)));
    }
    }
    return true;
}
} // namespace ocha::majiro
