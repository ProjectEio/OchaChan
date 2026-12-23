#pragma once
#include "messages.hpp"
#include "runtime/scene_state.hpp"
namespace lambda_cls {
struct Archive : Resources {
    map<string, Entry> members;
    map<string, vector<Frame>> pictures;
    map<unsigned, Section> opening;
    vector<string> introduction;
    set<string> assets;
    string error;
    bool fail(string s) {
        if (error.empty())
            error = std::move(s);
        return false;
    }
    void hash(string_view data) {
        for (unsigned char c : data)
            fingerprint = (fingerprint ^ c) * 16777619u;
        fingerprint = (fingerprint ^ 0xff) * 16777619u;
    }
    static bool manifest(const string &path, vector<string> &paths) {
        auto n = fileSize(path);
        if (!n || n > 65536)
            return false;
        auto b = Entry{path, 0, u32(n)}.read();
        if (b.empty())
            return false;
        string list = utf8(string_view(reinterpret_cast<const char *>(b.data()), b.size()));
        string_view rest = list;
        set<string> names;
        while (!rest.empty()) {
            auto len = rest.find('\n');
            auto name = rest.substr(0, len);
            rest.remove_prefix(len == rest.npos ? rest.size() : len + 1);
            if (name.ends_with('\r'))
                name.remove_suffix(1);
            if (name.empty())
                continue;
            auto key = lower(string(name));
            if (!keyName(key) || key.find('\0') != key.npos ||
                key.find("\xef\xbf\xbd") != key.npos || !key.ends_with(".dat") ||
                !names.insert(key).second || paths.size() >= 256)
                return false;
            paths.push_back(key);
        }
        return !paths.empty();
    }
    bool mount(const string &path) {
        using namespace ocha::pack;
        MountedPack pack;
        if (!mountArchive<mountLambdaCls>(path.c_str(), pack))
            return fail("Lambda 资源包结构不完整或版本不支持");
        set<string> names;
        vector<pair<u64, u64>> ranges;
        for (auto &item : pack.entries) {
            auto key = lower(utf8(item.name));
            if (!keyName(key) || key.find("\xef\xbf\xbd") != key.npos || item.offset < 32 ||
                item.offset > UINT32_MAX || !item.size || item.size > UINT32_MAX ||
                !names.insert(key).second)
                return fail("Lambda 文件名重复或成员范围无效");
            ranges.emplace_back(item.offset, item.offset + item.size);
            // A later file in BOOT.DAT is a publisher update of earlier members.
            members.insert_or_assign(key, Entry{path, u32(item.offset), u32(item.size)});
            hash(key);
            hash(to_string(item.size));
        }
        sort(ranges.begin(), ranges.end());
        for (size_t i = 1; i < ranges.size(); ++i)
            if (ranges[i].first < ranges[i - 1].second)
                return fail("Lambda 文件数据重叠");
        return members.size() <= 200000 || fail("Lambda 资源过多");
    }

    bool bind(const string &key, bool visual) {
        auto it = members.find(key);
        if (it == members.end())
            return fail("Lambda 缺少原始资源 " + key);
        if (assets.contains(key))
            return visual == pictures.contains(key) || fail("Lambda 同一资源被用作不同类型 " + key);
        auto b = it->second.read(64u << 20);
        if (visual) {
            vector<Frame> info;
            Image pic;
            if (!frames(b, info))
                return fail("Lambda TEXFILE 头损坏 " + key);
            for (auto &f : info)
                if (!decode(b, f, pic))
                    return fail("Lambda TEXFILE 像素数据损坏 " + key);
            pictures.emplace(key, std::move(info));
            files.emplace(key, it->second);
        } else {
            if (b.size() < 58 || b.size() > 32u << 20 || memcmp(b.data(), "OggS", 4))
                return fail("Lambda 声音资源损坏 " + key);
            size_t at = 0;
            bool end = false;
            while (at < b.size()) {
                if (end || b.size() - at < 27 || memcmp(b.data() + at, "OggS", 4) || b[at + 4])
                    return fail("Lambda Ogg 数据页无效 " + key);
                unsigned count = b[at + 26];
                if (at + 27 + count > b.size())
                    return fail("Lambda Ogg 段表越界");
                size_t length = 0;
                for (unsigned i = 0; i < count; ++i)
                    length += b[at + 27 + i];
                if (at + 27 + count + length > b.size())
                    return fail("Lambda Ogg 数据不完整");
                if (!at) {
                    auto id = b.data() + 27 + count;
                    if (length < 30 || memcmp(id, "\x01vorbis", 7) || !id[11] || id[11] > 2 ||
                        le(id + 12) < 8000 || le(id + 12) > 192000)
                        return fail("Lambda 需要 Vorbis 音轨");
                }
                end = b[at + 5] & 4;
                at += 27 + count + length;
            }
            if (!end)
                return fail("Lambda Ogg 缺少末页");
            files.emplace(key + ".ogg", it->second);
        }
        assets.insert(key);
        return true;
    }
    bool load() {
        u64 total = 0;
        decodeImage = [](const Resources &arc, const string &key, Image &image) {
            auto &self = static_cast<const Archive &>(arc);
            auto it = self.pictures.find(key);
            return it != self.pictures.end() &&
                   decode(self.members.at(key).read(64u << 20), it->second.back(), image);
        };
        for (auto &[key, src] : members) {
            u8 head[4];
            if (src.size < 4 ||
                ocha::runtime::readFileAt(src.path.c_str(), src.offset, head, 4) != 4)
                continue;
            bool binary = !memcmp(head, "CLS\0", 4);
            if (!binary && memcmp(head, "MBT0", 4))
                continue;
            if ((total += src.size) > (128u << 20))
                return fail("Lambda 剧本超过容量上限");
            auto b = src.read(16u << 20);
            if (b.empty())
                return fail("Lambda 剧本无法读取");
            hash(string_view(reinterpret_cast<const char *>(b.data()), b.size()));
            if (binary) {
                Unit item;
                if (!item.parse(b))
                    return fail("Lambda CLS 入口、操作数或文本不完整 " + key);
                // The opening entries are numbered by their internal label, not
                // by archive order or the compiler's source file path.
                for (auto &[name, section] : item.sections) {
                    if (!name.starts_with("open"))
                        continue;
                    unsigned index = 1;
                    if (name.size() > 4) {
                        auto end = name.data() + name.size();
                        auto parsed = from_chars(name.data() + 4, end, index);
                        if (parsed.ec != errc() || parsed.ptr != end)
                            continue;
                    }
                    if (!index || index > 256 || !opening.emplace(index, std::move(section)).second)
                        return fail("Lambda 开场编号无效或重复");
                }
            } else {
                Messages book;
                if (!book.parse(b))
                    return fail("Lambda MBT0 消息表无效 " + key);
                for (auto &group : book.groups) {
                    if (!group.count || book.lines[group.first] != "#TYPE_OP")
                        continue;
                    if (!introduction.empty())
                        return fail("Lambda 有多个 #TYPE_OP 入口");
                    auto it = book.lines.begin() + group.first;
                    introduction.assign(it, it + group.count);
                }
            }
        }
        if (opening.empty() == introduction.empty())
            return fail("Lambda 需要唯一的开场脚本或 #TYPE_OP 消息组");
        if (!opening.empty()) {
            if (opening.rbegin()->first != opening.size())
                return fail("Lambda 开场脚本编号不连续");
            for (auto &[number, section] : opening)
                for (auto &c : section) {
                    if (c.op == Op::Background || c.op == Op::Actor) {
                        if (!bind(c.value, true))
                            return false;
                    } else if (c.op == Op::Music || c.op == Op::Voice) {
                        if (!bind(c.value, false))
                            return false;
                    }
                }
        }
        return true;
    }
};
} // namespace lambda_cls
