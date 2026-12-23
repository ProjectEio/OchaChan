// _ATCH keeps one authored row per entry. Script labels 194..203 and
// 206..209 point to the first visible row at each scroll stop.
u32 boardId=UINT32_MAX;
vector<int> postPages;
bool scrolling=false;
float postOffset=0;
static constexpr int postStride=30;
static int boardLines(u32 id) { return id>=23?25:30; }
void resetScroll() {
    scrolling=false;
    postOffset=0;
}
bool inForum() const {
    return !hidden && panel==Panel::None && fileIndex<0 &&
           ((tab==Forum && detail>=0) || (tab==Closed && !atTitle && player.menu==Player::Menu::Forum));
}
bool forumPanel() const {
    return inForum() || (tab==Forum && !hidden && panel==Panel::None && fileIndex<0);
}
void forumPages(u32 id) {
    boardId=id;
    resetScroll();
    sheet=0;
    pages.clear();
    postPages.clear();
    if (id>=arc.threads.size()) return;
    const auto &lines=arc.threads[id];
    int limit=max(0,int(lines.size())-boardLines(id));
    if (auto it=arc.forumStops.find(id);it!=arc.forumStops.end()) {
        for (unsigned row:it->second)
            if (row<=unsigned(limit)) postPages.push_back(int(row));
    }
    if (postPages.empty() || postPages.front()!=0) postPages.insert(postPages.begin(),0);
    if (postPages.back()<limit) postPages.push_back(limit);
    // One entry per legal scroll position. All consumers use the same
    // sheet index for arrows, the script's stops and continuous scrolling.
    for (int row=0;row<=limit;++row)
        pages.push_back(lines.empty()?string{}:lines[row]);
}
void tickPost(float dt) {
    if (!scrolling || inBackground || !inForum() || !isfinite(dt)) return;
    postOffset+=clamp(dt,0.f,.25f)*(12+3*min(4u,u32(saves.speed)));
    while (postOffset>=postStride && sheet+1<int(pages.size())) {
        ++sheet;
        postOffset-=postStride;
        postTips();
    }
    if (sheet+1>=int(pages.size())) resetScroll();
}
void postTips() {
    if (tab!=Closed || player.menu!=Player::Menu::Forum || !pc.settings.tips) return;
    auto it=arc.forumTips.find(boardId<23?boardId:1000+boardId);
    if (it==arc.forumTips.end()) return;
    for (auto [row,id]:it->second)
        if (row<unsigned(sheet+boardLines(boardId)) && postNotices.erase(id)) {
            pc.enqueueNotice(id);
        }
}
set<u32> postNotices;
int threadFirst() const {
    return clamp(focus-11,0,max(0,int(rows.size())-12));
}
bool forumAction(int cmd) {
    bool back=cmd==OCHA_ACT_BACK || cmd==Pc::PhoneReturn || cmd==ReturnList;
    if (tab==Forum && detail<0) {
        int count=int(rows.size());
        if (cmd==Pc::Handset || cmd==Leave) list(Closed);
        else if (back || !count) {
            list(Closed);
            openPhone(Pc::Home,2);
        } else if (cmd==OCHA_ACT_UP || cmd==OCHA_ACT_DOWN ||
                   cmd==OCHA_ACT_LEFT || cmd==OCHA_ACT_RIGHT || cmd==Prev || cmd==More) {
            int delta=cmd==OCHA_ACT_UP?-1:cmd==OCHA_ACT_DOWN?1:
                      cmd==OCHA_ACT_LEFT || cmd==Prev?-12:12;
            focus=(focus+delta%count+count)%count;
        } else {
            if (cmd>=Pc::DeviceRow && cmd<Pc::DeviceRow+12) {
                focus=threadFirst()+cmd-Pc::DeviceRow;
                cmd=OCHA_ACT_CONFIRM;
            }
            if (cmd==OCHA_ACT_CONFIRM && unsigned(focus)<rows.size()) select(rows[focus]);
        }
        return true;
    }
    if (cmd==ScrollPosts) {
        scrolling=!scrolling && sheet+1<int(pages.size());
        return true;
    }
    if (cmd==Pc::Handset && tab==Forum) {
        list(Closed);
        return true;
    }
    if (back || cmd==Leave || (cmd==OCHA_ACT_CONFIRM && sheet+1>=int(pages.size()))) {
        if (tab==Closed) next(0);
        else {
            int previous=focus;
            list(Forum);
            focus=clamp(previous,0,max(0,int(rows.size())-1));
        }
        return true;
    }
    if (cmd==Option && tab==Closed) {
        next(0);
        return true;
    }
    resetScroll();
    if (cmd==OCHA_ACT_UP || cmd==PrevText) sheet=max(0,sheet-1);
    else if (cmd==OCHA_ACT_DOWN || cmd==MoreText)
        sheet=clamp(sheet+1,0,max(0,int(pages.size())-1));
    else if (cmd==PrevPost || cmd==OCHA_ACT_LEFT || cmd==Pc::PageEarlier) {
        auto it=lower_bound(postPages.begin(),postPages.end(),sheet);
        if (it!=postPages.begin()) sheet=*prev(it);
    } else if (cmd==NextPost || cmd==OCHA_ACT_RIGHT || cmd==OCHA_ACT_CONFIRM || cmd==Pc::PageLater) {
        auto it=upper_bound(postPages.begin(),postPages.end(),sheet);
        if (it!=postPages.end()) sheet=*it;
    }
    postTips();
    return true;
}
void forumButtons(vector<Button> &b) const {
    b.clear();
    auto hit=[&](int cmd,string label,layout::Box box){
        b.push_back(Pc::region(cmd,std::move(label),box));
    };
    if (tab==Forum && detail<0) {
        int start=threadFirst();
        for (int i=0;i<12 && i+start<int(rows.size());++i)
            hit(Pc::DeviceRow+i,"帖子 "+to_string(start+i+1),layout::phone[12+i]);
        if (start) hit(Prev,"向上",{1360,217,207,43});
        if (start+12<int(rows.size())) hit(More,"向下",{1567,217,207,43});
        hit(Pc::PhoneReturn,"返回",{1650,771,151,128});
        hit(OCHA_ACT_CONFIRM,"确认",{1450,902,231,160});
        return;
    }
    bool browser=boardId>=23;
    int x=browser?340:545,w=browser?1215:828,y=browser?235:71,h=browser?754:934;
    if (sheet) {
        hit(PrevText,"上一行",{x,y,w,94});
        hit(PrevPost,"上一帖",{0,y,x,h});
    }
    if (sheet+1<int(pages.size())) {
        hit(MoreText,"下一行",{x,y+h-94,w,94});
        hit(NextPost,"下一帖",{x+w,y,1920-x-w,h});
        hit(ScrollPosts,scrolling?"暂停滚动":"自动滚动",{x,0,w,y});
    }
    hit(OCHA_ACT_CONFIRM,sheet+1<int(pages.size())?"下一帖":tab==Closed?"继续剧情":"返回列表",
        {x,y+94,w,h-188});
    hit(Pc::PhoneReturn,tab==Closed?"关闭帖子":"返回列表",{0,1005,1920,75});
}
void drawBoardLine(u32 id,int row,int x,int y,int width) {
    const auto &line=arc.threads[id][row];
    if (line.empty()) return;
    int start=0,ink=0;
    auto segment=[&](int end){
        end=clamp(end,start,int(line.size()));
        if (end<=start || width<=0) return;
        u32 color=ink==32?0xff0000ee:ink==14?0xff008000:ink==12?0xffcc0000:0xff000000;
        string run=line.substr(start,end-start);
        int length=0;
        for (size_t i=0;i+1<run.size();i+=2) {
            unsigned glyph=((u8(run[i])&127)<<8)|u8(run[i+1]);
            length+=PcText::phoneAdvance(glyph,30);
        }
        int visible=min(width,length);
        phoneString(run,x,y,visible,color,30);
        if (ink==32) phoneRect(x,y+29,visible,1,color);
        x+=visible;
        width-=visible;
        start=end;
    };
    if (id<arc.threadInk.size() && size_t(row)<arc.threadInk[id].size())
        for (auto &change:arc.threadInk[id][row]) {
            segment(int(change.offset));
            ink=int(change.index);
        }
    segment(int(line.size()));
}
void threadPicker() {
    sceneWithMovie(true);
    phoneCalendar();
    phoneBody();
    phoneStatus();
    mailPaper();
    pcChip("phone",2656,190,414,44,1360.5f,217.5f);
    phoneString(PcText::latin("@channel"),1409,220,348,white,36);
    int start=threadFirst();
    for (int i=0;i<12 && i+start<int(rows.size());++i) {
        u32 id=rows[start+i];
        if (id>=arc.threads.size() || arc.threads[id].empty()) continue;
        int y=260+i*36;
        if (focus==start+i) phoneRect(1360,y,414,36,0xffffb993);
        auto title=arc.threads[id].front();
        int width=0;
        for(size_t j=0;j+1<title.size();j+=2) {
            width+=PcText::phoneAdvance(((u8(title[j])&127)<<8)|u8(title[j+1]),30);
            if (width>406) { title.resize(j);break; }
        }
        phoneString(title,1363,y+3,408,0xff000000,30);
    }
    phoneGlass();
    drawWords();
}
void boardScreen() {
    tell(OCHA_NOTICE_MODAL,"1");
    if (!stage.ready) return;
    if (tab==Forum && detail<0) {
        threadPicker();
        return;
    }
    if (boardId>=arc.threads.size()) return;
    bool browser=boardId>=23;
    if (browser)
        stage.picture(arc,"bg/477");
    else {
        pcChip("phone2",0,0,1920,1080,0,0);
        pcChip("phone2",1,1081,829,71,545.5f,0);
        phoneRect(545,71,828,934,0xffffffff);
    }
    int x=browser?340:545,y=browser?235:88,width=browser?1215:828,lines=boardLines(boardId);
#if defined(__ANDROID__) || defined(OCHA_TEST_PBUFFER)
    glEnable(GL_SCISSOR_TEST);
    glScissor(int(x*stage.surfaceW/1920),int((1080-y-lines*postStride)*stage.surfaceH/1080),
              int(width*stage.surfaceW/1920),int(lines*postStride*stage.surfaceH/1080));
#endif
    for (int i=0;i<lines+(postOffset>0);++i)
        if (unsigned(sheet+i)<arc.threads[boardId].size())
            drawBoardLine(boardId,sheet+i,x+5,y+i*postStride-int(postOffset),width-10);
#if defined(__ANDROID__) || defined(OCHA_TEST_PBUFFER)
    glDisable(GL_SCISSOR_TEST);
#endif
    if (!browser) {
        if (sheet) pcChip("phone2",2,1228,828,24,545,71);
        if (sheet+1<int(pages.size())) pcChip("phone2",2,1254,828,24,545,981);
    }
    if (tab==Closed) tipNotice();
}
