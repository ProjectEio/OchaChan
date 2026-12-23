#pragma once
#include "package.hpp"

namespace ocha::mages {
// Only the immediate-expression subset used by the PC scenario compiler.
// The last two bytes are the priority and end of expression.
struct Sc3 {
    Bytes bytes;
    u32 code = 0, strings = 0, heap = 0;
    bool open(Bytes data) {
        bytes = std::move(data);
        if (bytes.size() < 16 || memcmp(bytes.data(), "SC3\0", 4)) return false;
        strings = le(&bytes[4]);
        heap = le(&bytes[8]);
        code = le(&bytes[12]);
        return code >= 16 && code % 4 == 0 && code <= strings && strings <= heap &&
               heap <= bytes.size() && (heap - strings) % 4 == 0;
    }
    u32 label(u32 id) const {
        if (id >= (code - 12) / 4) return 0;
        u32 p = le(&bytes[12 + 4 * id]);
        return p >= code && p < strings ? p : 0;
    }
    template <size_t N> bool at(u32 p, const char (&tag)[N]) const {
        return p < strings && N - 1 <= strings - p && !memcmp(&bytes[p], tag, N - 1);
    }
    bool number(u32 &p, u32 &value) const {
        if (p >= strings || bytes[p] < 0x80) return false;
        u8 tag = bytes[p];
        constexpr unsigned lengths[] = {1, 2, 3, 5};
        u32 n = lengths[(tag >> 5) - 4];
        if (strings - p < n + 2 || bytes[p + n] || bytes[p + n + 1]) return false;
        if (n == 1) value = tag & 31;
        if (n == 2) value = (tag & 31) * 256 + bytes[p + 1];
        if (n == 3) value = le16(&bytes[p + 1]);
        if (n == 5) value = le(&bytes[p + 1]);
        p += n + 2;
        return true;
    }
    bool message(u32 &p, u32 id, u32 &voice) const {
        if (p >= strings) return false;
        u8 flags = bytes[p++];
        if ((flags != 0 && flags != 3) || !number(p, voice)) return false;
        if (flags) {
            u32 actor;
            if (at(p, "\x28\x0a")) {
                p += 2;
                if (p >= strings || bytes[p] < 0x80 || bytes[p] >= 0xc0) return false;
                p += bytes[p] < 0xa0 ? 1 : 2;
                if (!at(p, "\x14\0")) return false;
                p += 2;
            } else if (!number(p, actor)) return false;
            if (!number(p, actor)) return false;
        } else if (voice) return false;
        if (!at(p + 2, "\x01\x0d\0") || le16(&bytes[p]) != id) return false;
        p += 5;
        return true;
    }
};

enum class Op { Say, Background, Swap, Visibility, LoadActor, ActorField, HideActors,
                Music, Effect, StopEffect, Jump, Phone, Route };
struct Cue {
    Op op;
    u32 a, b = 0;
};
struct Chapter {
    u32 start = 0, next = 0, alternate = 0;
    vector<Cue> cues;
    vector<string> lines;
};

// MAIN00 selects scripts with Load(3, file) / CallFar(3, label). Its switch
// cases, phone tests and jumps join paths or return to the clear-flag script.
inline bool routes(const Sc3 &main, const map<u32, string> &names, map<u32, Chapter> &out) {
    struct Call { u32 pos, end, script, start; };
    vector<Call> calls;
    for (u32 i = main.code; i < main.strings; ++i) {
        if (!main.at(i, "\0\4\x83\0\0")) continue;
        u32 p = i + 5, id;
        if (!main.number(p, id) || !main.at(p, "\0\x0d\x83\0\0") || main.strings - p < 9)
            return false;
        auto it = names.find(id);
        if (it == names.end() || calls.size() >= 512) return false;
        if (it->second == "clrflg.scx") id = 0;
        else if (!it->second.starts_with("sg")) return false;
        calls.push_back({i, p + 9, id, le16(&main.bytes[p + 5])});
    }
    if (calls.empty() || calls.back().script) return false;
    for (size_t n = 0; n + 1 < calls.size(); ++n) {
        auto [pos, end, id, start] = calls[n];
        if (!id) continue;
        if (out.contains(id)) return false;
        auto &part = out[id];
        part.start = start;
        part.next = calls[n + 1].script;
        auto target = [&](u32 address) -> u32 {
            if (address + 2 > main.strings) return 0;
            u32 dest = main.label(le16(&main.bytes[address]));
            if (dest <= pos) return 0;
            for (size_t j = n + 1; j < calls.size(); ++j)
                if (calls[j].pos >= dest) return calls[j].script;
            return 0;
        };
        if (main.at(end, "\0\7")) {
            part.next = target(end + 2);
        } else if (main.at(end, "\0\x1f\x28\x0a\xa3\xff\x14\0")) {
            u32 p = end + 8;
            for (auto dest : {&part.next, &part.alternate}) {
                if (!main.at(p, "\0\x20")) return false;
                p += 2;
                if (!main.number(p, *dest) || !*dest || target(p) != *dest) return false;
                p += 2;
            }
        } else if (main.at(end, "\x10\x37\2")) {
            u32 p = end + 4, mail;
            if (!main.number(p, mail)) return false;
            part.alternate = target(p);
            if (main.at(p + 2, "\0\7")) part.next = target(p + 4);
        }
    }
    return !out.empty();
}

// Preserve glyph indices, including 00/ff inside a two-byte glyph. Discard
// formatting controls and ruby readings, keeping their base spelling.
inline bool glyphs(const u8 *p, const u8 *end, string &line) {
    bool ruby = false;
    while (p < end) {
        u8 c = *p++;
        if (c == 0xff) return p == end && !line.empty();
        if (c >= 0x80) {
            if (p == end || c >= 0x92) return false;
            if (!ruby) {
                line += char(c);
                line += char(*p);
            }
            ++p;
        } else if (c == 0 || c == 2) {
            if (!ruby) line += char(c);
        } else if (c == 10 || c == 11) {
            ruby = c == 10;
        } else if (c == 12 || c == 17 || c == 18 || c == 19) {
            if (end - p < 2) return false;
            p += 2;
        } else if (c == 4 || c == 21) {
            // Color and inline-expression controls include a priority byte.
            while (p < end && *p) {
                u8 token = *p++;
                int extra = token < 0xa0 ? 1 : token < 0xc0 ? 2 : token < 0xe0 ? 3 : 5;
                if (end - p < extra) return false;
                p += extra;
            }
            if (p == end) return false;
            ++p;
        } else if (c != 1 && c != 3 && c != 8 && c != 9 && c != 15) return false;
    }
    return false;
}

inline bool compile(const Sc3 &s, Chapter &part) {
    u32 count = (s.heap - s.strings) / 4;
    if (count > 8192 || !s.label(part.start)) return false;
    for (u32 i = 0; i < count; ++i) {
        auto ptr = &s.bytes[s.strings + i * 4];
        u32 from = le(ptr), to = i + 1 == count ? u32(s.bytes.size()) : le(ptr + 4);
        if (from < s.heap || to <= from || to > s.bytes.size() || to - from > 1024 ||
            !glyphs(s.bytes.data() + from, s.bytes.data() + to, part.lines.emplace_back()))
            return false;
    }

    // Only compile cues we can identify. Do not interpret the label tables,
    // the return-address table, or the string heap as VM instructions.
    auto &cues = part.cues;
    vector<u32> addresses;
    set<u32> joins;
    u32 line = 0, phoneTarget = 0;
    for (u32 i = s.label(part.start); i < s.strings && line < count;) {
        u32 p = i + 2, a, b;
        if (cues.size() >= 32768) return false;
        auto before = cues.size();
        if (s.at(i, "\1\x0b\1\x0c")) {
            p = i + 4;
            if (!s.message(p, line, a)) return false;
            cues.push_back({Op::Say, line++, a});
        } else if (s.at(i, "\x01\x09\0")) {
            p = i + 5; // page number
        } else if (s.at(i, "\0\x0d\x86\0\0") && s.strings - i >= 9) {
            // MACROSYS uses groups of six fade variants for each actor mask.
            u32 macro = le16(&s.bytes[i + 5]);
            constexpr u32 masks[] = {1,2,4,8,3,5,9,6,10,12,7,11,13,14,15};
            if (macro >= 248 && macro <= 337)
                cues.push_back({Op::HideActors, masks[(macro - 248) / 6]});
            p = i + 9;
        } else if ((s.at(i, "\x10\1") || s.at(i, "\x10\2")) &&
                   s.number(p, a) && s.number(p, b)) {
            cues.push_back({s.bytes[i + 1] == 1 ? Op::Background : Op::Swap, a, b});
        } else if (s.at(i, "\x10\5\0") && s.number(++p, a) && s.number(p, b)) {
            cues.push_back({Op::LoadActor, a, b});
        } else if (s.at(i, "\xfe\x28\x0a\xc0") && s.at(i + 6, "\x14\x14\0")) {
            p = i + 9;
            a = le16(&s.bytes[i + 4]);
            if (!s.number(p, b)) { ++i; continue; }
            if (a >= 5100 && a < 5420) cues.push_back({Op::ActorField, a - 5100, b});
        } else if ((s.at(i, "\0\x12") || s.at(i, "\0\x13")) && s.number(p, a)) {
            if (a >= 2400 && a < 2414)
                cues.push_back({Op::Visibility, a - 2400, u32(s.bytes[i + 1] == 0x12)});
        } else if (s.at(i, "\0\x21") && s.strings - i > 3 && s.bytes[i + 2] <= 1 &&
                   s.number(++p, a)) {
            cues.push_back({Op::Music, a});
        } else if (s.at(i, "\0\x22\0")) {
            cues.push_back({Op::Music, UINT32_MAX});
            p = i + 3;
        } else if (s.at(i, "\0\x23") && s.strings - i > 4 && s.bytes[i + 2] <= 3 &&
                   !s.bytes[i + 3] && s.number(p += 2, a) && s.number(p, b)) {
            cues.push_back({Op::Effect, a});
        } else if (s.at(i, "\0\x24\0")) {
            cues.push_back({Op::StopEffect, 0});
            p = i + 3;
        } else if (s.at(i, "\0\x10\1\xaa") && s.strings - i >= 9 && s.at(i + 5, "\0\0")) {
            phoneTarget = s.label(le16(&s.bytes[i + 7]));
            p = i + 9;
        } else if (s.at(i, "\0\7") && s.strings - i >= 4) {
            p = i + 4;
            u32 dest = s.label(le16(&s.bytes[i + 2]));
            if (dest > p && phoneTarget == p) {
                cues.push_back({Op::Phone, dest});
                // A second forward jump just before the other block joins the paths.
                if (s.at(dest - 4, "\0\7")) {
                    u32 join = s.label(le16(&s.bytes[dest - 2]));
                    if (join > dest) joins.insert(dest - 4);
                }
            } else if (joins.contains(i)) cues.push_back({Op::Jump, dest});
        } else if (part.alternate && s.at(i, "\xfe\x28\x0a\xa3\xff\x14\x14\0")) {
            p = i + 8;
            if (!s.number(p, a)) { ++i; continue; }
            if (s.at(p, "\0\x0e") && (a == part.next || a == part.alternate))
                cues.push_back({Op::Route, a});
        } else {
            ++i;
            continue;
        }
        if (cues.size() != before) addresses.push_back(i);
        i = p;
    }
    if (line != count) return false;
    for (auto &cue : cues) {
        if (cue.op != Op::Phone && cue.op != Op::Jump) continue;
        cue.a = u32(lower_bound(addresses.begin(), addresses.end(), cue.a) - addresses.begin());
    }
    return true;
}
} // namespace ocha::mages
