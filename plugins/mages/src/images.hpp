#pragma once
#include "script.hpp"
#include "runtime/stage.hpp"

namespace ocha::mages {
struct Book : Package {
    map<u32, Chapter> story;
    Bytes alpha;
    u32 initial = 0, messages = 0;
    bool loadStory() {
        u32 main = 0;
        for (auto &[id, name] : scripts) {
            if (name == "sg00_01.scx") initial = id;
            if (name == "main00.scx") main = id;
        }
        if (!initial) return false;
        auto source = [&](u32 id, Sc3 &code) {
            auto data = read("script/" + to_string(id), 256 << 10);
            fingerprint = (fingerprint ^ runtime::fnv1a(data.data(), data.size())) * 16777619u;
            return code.open(std::move(data));
        };
        Sc3 index;
        if (!source(main, index) || !routes(index, scripts, story) || !story.contains(initial)) {
            error = "MAIN00.SCX 章节索引无效";
            return false;
        }
        for (auto &[id, chapter] : story) {
            Sc3 script;
            if (!source(id, script) || !compile(script, chapter)) {
                error = "无法读取 SC3 剧本 " + scripts.at(id);
                return false;
            }
            for (u32 target : {chapter.next, chapter.alternate})
                if (target && (target <= id || !story.contains(target))) {
                    error = "无效的章节跳转 " + scripts.at(id);
                    return false;
                }
            messages += u32(chapter.lines.size());
            if (messages > 100000) {
                error = "剧本过大";
                return false;
            }
        }
        decodeImage = decode;
        return true;
    }

    bool loadFont();
    bool bitmapText(string_view run, Image &out) const;
    bool character(u32 id, u32 face, Image &out) const;
    static bool decode(const Resources &, const string &, Image &);
    void drawLine(Stage &stage, const string &run, float x, float y, float w, float h) const {
        if (!stage.ready || run.empty()) return;
        auto tex = stage.texture(*this, "text/" + run);
        if (!tex.id) return;
        float scale = min({w / tex.w, h / tex.h, w / (40 * 48)});
        stage.drawQuad(tex.id, x, y, tex.w * scale, tex.h * scale, 0xffffffff, false);
    }
};
} // namespace ocha::mages
