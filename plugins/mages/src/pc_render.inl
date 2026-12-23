// Source rectangles are in the PC atlas's 1920x1080 coordinate system.
void chip(const char *sheet, int sx, int sy, int sw, int sh, float x, float y, float w, float h,
          u32 tint = white) {
    if (!stage.ready)
        return;
    auto key = "ui/" + string(sheet) + "/" + to_string(sx) + "/" + to_string(sy) + "/" +
               to_string(sw) + "/" + to_string(sh);
    auto t = stage.texture(arc, key);
    if (t.id)
        stage.drawQuad(t.id, x, y, w, h, tint, false);
}
void pcChip(const char *sheet, int sx, int sy, int w, int h, float x, float y, u32 tint = white) {
    if (string_view(sheet)=="phone") {
        // The later chapters swap the complete telephone atlas, including
        // its LCD frame, icons, mail colors and the fold-out keypad.
        static constexpr const char *models[]={"phone","phone_b","phone_c","phone_d","phone_e"};
        u32 model=currentPhone().model;
        if (model<std::size(models)) sheet=models[model];
    }
    chip(sheet, sx, sy, w, h, layout::px(x), layout::px(y), layout::px(w), layout::px(h), tint);
}
void highlight(float x, float y, float width, int color = 0) {
    chip("data01", 65, color * 32, 94, 32, layout::px(x), layout::px(y), layout::px(width), layout::px(32));
}
enum class Prompt { Select, Back, CG, Settings, History, Help, Save, Library, Tracks, Glossary, Choose };
void prompt(Prompt p) {
    // The original has keyboard legends for each screen in data01.
    static constexpr layout::Box hints[] = {
        {29,1536,473,41}, {29,1579,172,41}, {29,1621,918,40}, {29,1663,476,41},
        {29,1705,550,40}, {29,1747,329,41}, {1565,1536,698,41}, {1565,1579,650,41},
        {1565,1621,874,40}, {1565,1663,739,41}, {1565,1705,355,40}};
    auto r = hints[int(p)];
    pcChip("data01", r.x, r.y, r.w, r.h, 29, p == Prompt::Glossary ? 995.5f : 994.f);
}
void titleMenu() {
    // Annotation leaders are independent sprites over the moving satellite.
    // Its Bink frame has transparency, so all of these must be painted last.
    int tick = int(fmod(pc.clock, 4.f) * 60);
    pcChip("title_chip", 277, 1135, 229, 103, 150, 602);
    for (int i = 0; i <= (tick / 20) % 3; ++i)
        pcChip("title_chip", 353 + (i == 2 ? 93 : i * 47), 1361, 44, 6, 157 + i * 46.5f, 743);
    auto leader = [&](int start, int length, int u, int v, int w, int h, float x, float y) {
        int age = (tick + 240 - start) % 240;
        if (age >= length)
            return;
        auto light = u32(min(255, min(age, length - age) * 32));
        pcChip("title_chip", u, v, w, h, x, y, (light << 24) | 0xffffff);
    };
    leader(0, 165, 0, 1130, 265, 108, 132, -1);
    leader(57, 154, 0, 1243, 395, 108, 96, 287);
    leader(92, 171, 0, 1355, 340, 116, 96, 453);
    pcChip("title_chip", 0, 1497, 576, 15, 648, 148);
    if (pc.splash) {
        auto glow = u32(146 + 109 * sin(pc.clock * 3.14159265f));
        pcChip("title_chip", 124, 1080, 378, 47, 790.5f, 621, (glow << 24) | 0xffffff);
        return;
    }
    for (int i = 0; i < 5; ++i) {
        auto r = layout::title[i];
        bool selected = pc.sub == Pc::Main ? (pressed ? pressed == Pc::mainActions[i] : focus == i)
                                          : (pc.sub == Pc::Load ? i == 1 : i == 2);
        int u = (i == 4 ? 2324 : 1922) + (selected ? 0 : 201);
        int v = i == 4 ? 0 : i * 50;
        pcChip("title_chip", u, v, 198, 48, r.x + 2.5f, 114.75f + i * 118.5f);
    }
    if (pc.sub != Pc::Main) {
        int start = pc.sub == Pc::Load ? 5 : fullExtra() ? 9 : 7;
        int end = start == 9 ? 13 : start + 1;
        float first = layout::px(layout::title[start].y + 18);
        float last = layout::px(layout::title[end].y + 18);
        stage.drawColorRect(1031, first, 1, last - first + 1, 0xdde1e5ed);
        for (int i = start; i <= end; ++i)
            stage.drawColorRect(1021, layout::px(layout::title[i].y + 18), 11, 1, 0xdde1e5ed);
        int link = pc.sub == Pc::Load ? 1 : 2;
        stage.drawColorRect(1031, layout::px(layout::title[link].y + 23), 8, 1, 0xdde1e5ed);
    }
    prompt(Prompt::Select);
}
void backdrop(const char *sheet) {
    chip(sheet, 0, 0, 1920, 1080, 0, 0, 1280, 720, 0xffffffff);
}
void ink(const string &text, float x, float y, float size, float width, u32 color = white,
         bool center = false) {
    label(text, x + 1, y + 1, size, width, 0xdc000000, center);
    label(text, x, y, size, width, color, center);
}
// Draw script-native text at a fixed design size. Do not send these glyph
// indices through a UTF-8 label or the host's platform text layout.
void glyphQuad(const auto &t, float x, float y, float w, float h, u32 color, bool outline) {
    if (outline) {
        u32 shade = (color & 0xff000000u);
        for (int d : {-1, 1})
            stage.drawQuad(t.id, x + d, y + d, w, h, shade, false);
    }
    stage.drawQuad(t.id, x, y, w, h, color, false);
}
float pcText(const string &run, float x, float y, float size, float w, u32 color = white,
             bool center = false, bool outline = true, float h = 1080) {
    if (!stage.ready || run.empty() || w <= 0 || h <= 0)
        return 0;
    int surface=clamp(int(stage.surfaceW),640,1920);
    float ppd=surface/1920.f, unit=1280.f/surface;
    int pixels=int(roundf(size*ppd));
    if(pixels>=8 && pixels<=48) {
        int pad=(pixels+31)/32;
        auto glyphs=stage.texture(arc,"face/"+to_string(pixels)+"/"+run);
        if(!glyphs.id || glyphs.w<=u32(2*pad) || glyphs.h<=u32(2*pad)) return 0;
        float fit=min({1.f,w*ppd/(glyphs.w-2*pad),h*ppd/(glyphs.h-2*pad)});
        float width=(glyphs.w-2*pad)*fit;
        float left=x*ppd+(center?(w*ppd-width)*.5f:0.f);
        glyphQuad(glyphs,(roundf(left)-pad)*unit,(roundf(y*ppd)-pad)*unit,
                  glyphs.w*fit*unit,glyphs.h*fit*unit,color,outline);
        return width/ppd;
    }
    auto t = stage.texture(arc, "text/" + run);
    if (!t.id || !t.w || !t.h)
        return 0;
    float scale = min({size / 48, w / t.w, h / t.h});
    if (center)
        x += (w - t.w * scale) * .5f;
    glyphQuad(t, layout::px(x), layout::px(y), layout::px(t.w * scale),
              layout::px(t.h * scale), color, outline);
    return t.w * scale;
}
void messageWindow(initializer_list<int> texts, u32 color = white) {
    float w = 549;
    vector<string> lines;
    for (int id : texts) {
        const auto &line = arc.words.get(id, true);
        lines.push_back(line);
        if (stage.ready) {
            auto t = stage.texture(arc, "text/" + line);
            w = max(w, min(1494.f, float(t.w) + 93));
        }
    }
    float left = 957 - w / 2;
    chip("data01", 0, 1270, 795, 259, layout::px(left), 228, layout::px(w), 174, color);
    float y = 354;
    for (const auto &line : lines) {
        pcText(line, left + 56, y, 48, w - 93, color);
        y += 51;
    }
}
void startupScreen() {
    stage.drawColorRect(0, 0, 1280, 720, 0xff000000);
    if (!stage.ready)
        return;
    if (pc.intro == Pc::Creating)
        messageWindow({90, 91});
    else if (pc.intro == Pc::Writing)
        messageWindow({92, 93});
    else if (pc.intro == Pc::Reading)
        messageWindow({88});
    else if (pc.intro >= Pc::Mages && pc.intro <= Pc::Bink) {
        auto tex = stage.texture(arc, "bg/" + to_string(Pc::logos[pc.intro - Pc::Mages]));
        float opacity = clamp(min(pc.introTick, 152 - pc.introTick) / 16.f, 0.f, 1.f);
        if (tex.id)
            stage.drawQuad(tex.id, 0, 0, 1280, 720, (u32(255 * opacity) << 24) | 0xffffff, false);
    }
}
void scriptedPhone() {
    if (stage.ready && currentPhone().raised && !currentPhone().closeup && pc.phone == Pc::Off) {
        phoneBody();
        scriptedPhoneScreen();
        if (currentPhone().screen!=99) phoneGlass();
    }
}
void drawDialogue() {
    if (pc.lensLeft > 0 && player.lensTicks && stage.ready) {
        float progress = clamp(pc.lensLeft / player.lensTicks, 0.f, 1.f);
        u32 mask = (u32(roundf(progress * 255)) << 24) | 0xffffff;
        auto lens = stage.texture(arc, "bg/340");
        if (lens.id) {
#if defined(__ANDROID__) || defined(OCHA_TEST_PBUFFER)
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_COLOR);
#endif
            float height = 1280.f * lens.h / lens.w;
            stage.drawQuad(lens.id, 0, roundf((720-height) * (1 - progress * progress)),
                           1280, height, mask, false);
#if defined(__ANDROID__) || defined(OCHA_TEST_PBUFFER)
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
#endif
        }
        scriptedPhone();
        stage.drawColorRect(0, 0, 1280, 720, mask);
        return;
    }
    if (pc.cueTime < pc.cueTicks) {
        if (player.transition.total()) {
            phoneCalendar();
            tipNotice();
        } else if (!activeHold() || activeHold()->hideWindow) {
            scriptedPhone();
            phoneCalendar();
            tipNotice();
        } else {
            scriptedPhone();
            phoneCalendar();
            stage.picture(arc,"dialogue",0,501,1280,220);
            for (int i=0;i<2;++i)
                pcChip("data01",110*i,720,110,44,110*i,1036);
        }
        return;
    }
    scriptedPhone();
    phoneCalendar();
    drawWords();
}
void drawWords() {
    // Holding Ctrl keeps the scene and new TIP ticker visible between
    // fast steps. The dialogue layer reappears when the key is released.
    if (!stage.ready || hidden || player.text.empty() || (pc.force && automatic==2))
        return;
    drawMessageText(pc.speaker,pc.body,white,true);
}
void drawMessageText(const string &speaker, const string &body, u32 tint, bool story) {
    auto box=stage.texture(arc,"dialogue");
    if(box.id) stage.drawQuad(box.id,0,501,1280,220,tint,false);
    if (!speaker.empty()) {
        float width = pcText(speaker, 480, 998, 31.5f, 960, tint, true);
        float margin = (1920 - width) / 2 - 9;
        pcChip("data01", 1152, 1182, 294, 18, margin - 294, 1011,tint);
        pcChip("data01", 1450, 1182, 294, 18, 1920 - margin, 1011,tint);
    }
    if (body.empty())
        return;
    int surface = clamp(int(stage.surfaceW), 640, 1920);
    auto tex = stage.texture(arc, "adv/" + to_string(surface) + "/" + body);
    if (!tex.id)
        return;
    constexpr float x = 160, y = 521;
    float scale = min(1280.f / surface, layout::px(212) / tex.h);
    float grid = scale * surface / 1920.f;
    auto paint = [&] {
        glyphQuad(tex, x, y, tex.w * scale, tex.h * scale, tint, true);
    };
    if (!story || !isTyping() || pc.edges.empty()) {
        paint();
        if (story && isReading() && !automatic) {
            if (pc.edges.empty()) {
                Image dummy;
                arc.bitmapText(pc.body, dummy, &pc.edges, Pc::dialogueWidth, Pc::dialoguePitch);
            }
            if (!pc.edges.empty()) {
                auto edge = pc.edges.back();
                auto gear = stage.texture(arc, "ui/data01/0/144/51/51");
                if (gear.id)
                    stage.drawQuad(gear.id, x + edge.x * grid + 2, y + edge.bottom * grid - 28, 34,
                                   34, white, false, pc.clock * 3.14159265f);
            }
        }
        return;
    }
#if defined(__ANDROID__) || defined(OCHA_TEST_PBUFFER)
    // Clip the laid-out glyphs. The speaker, wrapping and ruby positions
    // are stable throughout the reveal.
    auto edge = pc.edges[min(size_t(pc.letterTime), pc.edges.size() - 1)];
    auto part = [&](float top, float bottom, float right) {
        if (bottom <= top)
            return;
        float sx = stage.surfaceW / 1280.f, sy = stage.surfaceH / 720.f;
        int low = int(roundf((720 - y - bottom * grid) * sy)),
            high = int(roundf((720 - y - top * grid) * sy));
        glScissor(int(x * sx) - 2, low, int(ceilf(right * grid * sx)) + 4, high - low);
        paint();
    };
    glEnable(GL_SCISSOR_TEST);
    part(0, edge.top, float(tex.w));
    part(edge.top, edge.bottom + 3, edge.x);
    glDisable(GL_SCISSOR_TEST);
#else
    paint();
#endif
}
bool desktopScreen() {
    captureSlot();
    if (tab == Music || tab == Movies) {
        mediaScreen();
        return true;
    }
    if (tab == Album) {
        albumScreen();
        return true;
    }
    if (tab == Tips) {
        tipsScreen();
        return true;
    }
    if (tab == Records && !pc.achievements) {
        clearList();
        return true;
    }
    if (pc.intro != Pc::Ready) {
        startupScreen();
        return true;
    }
    if (forumPanel()) {
        boardScreen();
        return true;
    }
    if (mobilePanel()) {
        mobileScreen();
        return true;
    }
    if (pc.help >= 0) {
        tell(OCHA_NOTICE_MODAL, "1");
        stage.drawColorRect(0, 0, 1280, 720, 0xff081322);
        string name = "manual/" + to_string(pc.help);
        if (arc.find(name)) {
            if (stage.ready)
                stage.picture(arc, name);
            for (int i = 0; i < 2; ++i) {
                auto r = layout::help[1 + i];
                pcChip("savemenu", 1920 + 87 * int(pc.help != i), 228, 84, 40, r.x - 12, r.y - 3);
            }
            prompt(Prompt::Help);
        } else {
            label(pc.help ? "手柄操作" : "键盘与鼠标", 144, 80, 38, 932, cyan);
            const char *keyboard[] = {
                "回车 / 空格    确认          退格 / Esc    返回          1    系统菜单",
                "F1    帮助          F2    回看          F3    自动          F4    TIPS",
                "F5    读取          F6    保存          F7    快速读取          F8    快速保存",
                "F9    设置          F10    返回标题          Shift    隐藏文字",
                "Z / C    手机          E    快进          按住 Ctrl    强制快进"};
            const char *pad[] = {"方向键    选择          A    确认          B    返回",
                                 "X    自动          右肩键    快进",
                                 "Start    系统菜单          Select    TIPS",
                                 "左扳机 / 右扳机    手机", "右摇杆按下    快速保存"};
            for (int i = 0; i < 5; ++i)
                label(pc.help ? pad[i] : keyboard[i], 146, 185 + 74.f * i, 26, 1030);
        }
        return true;
    }
    if (panel == Panel::Load || panel == Panel::Save) {
        slotScreen();
        return true;
    }
    if (panel == Panel::Settings) {
        configScreen();
        return true;
    }
    if (pc.system) {
        tell(OCHA_NOTICE_MODAL, "1");
        if (stage.ready) {
            sceneWithMovie(false);
            drawDialogue();
            for (int i = 0; i < 2; ++i)
                pcChip("data01", 110 * i, 720, 110, 44, 110 * i, 1036);
            pcChip("data01", 2327, 0, 516, 753, 0, 0);
            pcChip("data01", 2845, 0, 227, 753, 1693, 0);
            pcChip("data01", 1270, 39, 65, 716, 102, 165);
        }
        prompt(Prompt::Select);
        return true;
    }
    return false;
}
bool desktopButton(const Button &b, bool selected) {
    if (pc.intro != Pc::Ready || hasPrompt() || tab == Music || tab == Movies || tab == Album || tab == Tips || (tab == Records && !pc.achievements))
        return true;
    if (pc.help >= 0)
        return true;
    int id = b.command;
    if (mobilePanel() || forumPanel() || fileIndex>=0)
        return true;
    if (panel == Panel::Load || panel == Panel::Save || panel == Panel::Settings)
        return true;
    if (tab != Closed || panel != Panel::None || hidden || fileIndex >= 0)
        return false;
    if (atTitle) {
        if (pc.splash || pc.sub == Pc::Main)
            return true;
        int row = id == Pc::QuickList         ? 0
                  : id == OCHA_ACT_LOAD       ? 1
                  : id == Tabs + int(Records) ? 2
                  : id == Tabs + int(Album)   ? 3
                  : id == Tabs + int(Music)   ? 4
                  : id == Tabs + int(Movies)  ? 5
                  : id == Tabs + int(Tips)    ? 6
                                              : -1;
        if (row < 0)
            return true;
        int target = row < 2 ? 5 + row : fullExtra() ? 7 + row : row == 2 ? 7 : 8;
        auto r = layout::title[target];
        int v = 200 + row * 39;
        if (selected)
            pcChip("title_chip", 1922, v, 33, 37, r.x + 2, r.y);
        pcChip("title_chip", selected ? 1958 : 2246, v, 247, 37, r.x + 36, r.y);
        return true;
    }
    if (pc.system) {
        int i = clamp(int(roundf((b.y * 1.5f - 177) / 57)), 0, 11);
        float y = 177.5f + 56 * i;
        selected = pressed ? pressed == b.command : focus == i;
        // These three strips contain the icon silhouette, normal and lit states.
        int v = i * 65;
        pcChip("data01", 759, v, 63, 65, 101, y + 1);
        pcChip("data01", selected ? 918 : 839, v, 63, 65, selected ? 100.5f : 102, y);
        if (selected)
            pcChip("data01", 995, v, 243, 65, 153, y);
        return true;
    }
    if (!player.choices.empty())
        return false;
    if (id == OCHA_ACT_AUTO || id == OCHA_ACT_SKIP) {
        if (pc.force && automatic==2) return true;
        auto r = layout::dialogue[id == OCHA_ACT_AUTO ? 1 : 2];
        pcChip("data01", id == OCHA_ACT_AUTO ? 0 : 110, selected ? 764 : 720, 110, 44, r.x, r.y);
        return true;
    }
    if (id == Pc::System || id == Replay || id == Pc::Handset)
        return true;
    if (id == LatestTip) {
        tipNotice();
        return true;
    }
    return false;
}
void tipNotice() {
    if (!pc.settings.tips || pc.tipSeconds<=0 || pc.noticeTip>=arc.tips.size()) return;
    float fadeOut = clamp(pc.tipSeconds * 4, 0.f, 1.f);
        pcChip("data01", 1459, 0, 747, 100, 571, 40, (u32(192 * fadeOut) << 24) | 0xffffff);
    pcText(arc.tips[pc.noticeTip].title, 614, 102, 30, 672,
           (u32(255 * fadeOut) << 24) | 0x0985ce);
}
