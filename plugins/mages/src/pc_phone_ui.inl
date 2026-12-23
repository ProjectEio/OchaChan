// PC coordinate space. The visible handset area is one 414 x 476 screen
// below a separate 48-pixel status bar, shared with the zoomed-in view.
static constexpr u32 mobileInk = 0xff111627, mobileBlue = 0xff31549c;
void phoneRect(int x, int y, int w, int h, u32 color) {
    stage.drawColorRect(layout::px(x),layout::px(y),layout::px(w),layout::px(h),color);
}
void phoneString(const string &line, int x, int y, int width, u32 color = white, int size = 30,
                 bool center = false) {
    if (!stage.ready || line.empty() || width <= 0) return;
    auto t=stage.texture(arc,"hand/"+line);
    if (!t.id || !t.w || !t.h) return;
    float scale=min({size/48.f, float(width)/t.w, 36.f/t.h});
    float left=x+(center?(width-t.w*scale)*.5f:0);
    stage.drawQuad(t.id,layout::px(left),layout::px(y),layout::px(t.w*scale),
                   layout::px(t.h*scale),color,false);
}
void phoneWord(int id,int x,int y,int width,u32 color=white,int size=30,bool center=false) {
    if (size_t(id)<arc.mobileText.size())
        phoneString(arc.mobileText[id],x,y,width,color,size,center);
}
void phoneBody() {
    pcChip("phone",0,0,564,1080,1282.5f,1.5f);
}
bool phoneUnseen() const {
    if (auto h=activeHold(); h && h->unread) return true;
    return any_of(player.phone.log.begin(),player.phone.log.end(),[&](u32 i){
        return i<arc.mail.size() && arc.mail[i].incoming() && unread(i);
    });
}
void phoneCalendar() {
    // 2010/07/28 is Wednesday. The PC version prints the date with
    // individual seven-segment sprites and a separate weekday tile.
    unsigned m = player.date / 100, d = player.date % 100;
    if (!stage.ready || !currentPhone().enabled || hidden || m < 7 || m > 9 || !d || d > 31)
        return;
    bool incoming=currentPhone().incoming || (phoneEvent() && !pc.mobileRaised &&
        (player.menu == Player::Menu::Letter || player.flag == 46));
    if (incoming) pcChip("phone",947,1120,392,125,82,41);
    else pcChip("phone",580,1120,360,90,99,58);
    if (phoneUnseen())
        pcChip("phone",418,1212,35,24,324,72);
    pcChip("phone",454,1212,42,24,359,72);
    pcChip("phone",498,1212,36,24,403,72);
    if (incoming) {
        phoneWord(20,144,111,265,white,30);
        return;
    }
    int numbers[]{int(m),13,int(d/10),int(d%10)};
    for(int i=0;i<4;++i) {
        pcChip("phone",502+numbers[i]*36,1365,34,48,150+36*i,90);
    }
    unsigned day=((m-7)*31+d+3)%7;
    int x=day==3?417:504+76*(day<3?int(day):int(day)-4);
    int y=day<3?1237:1263;
    pcChip("phone",x,y,66,27,307,109);
}
void phoneStatus(bool network = true) {
    pcChip("phone",2656,network ? 0 : 48,414,48,1360.5f,170.5f);
    if (phoneUnseen())
        pcChip("phone",832,1292,48,32,1652,178);
}
void phoneMenu() {
    pcChip("phone",2656,284,414,476,1360,217);
    for (int i=0;i<4;++i) {
        bool active = i != 2 || hasForum();
        pcChip("phone",2658+i*102,focus==i?1423:1321,99,97,
               1439+(i%2)*156,282+128*(i/2),active?white:0x70ffffff);
    }
    int labels[] = {35,36,37,38};
    phoneWord(labels[clamp(focus,0,3)],1369,572,396,white,30,true);
}
void phoneSheet(bool settings) {
    phoneRect(1360,217,414,476,0xffeeeeef);
    pcChip("phone",2656,settings ? 1060 : 762,414,76,1360,217);
}
void phoneSelection(int y, bool chosen, int height = 36) {
    if (chosen)
        phoneRect(1360,y,414,height,mobileBlue);
}
void phoneOptions() {
    phoneSheet(true);
    if (pc.phone == Pc::Vibrate) {
        phoneWord(pc.sms?8:7,1370,238,394,white,31,true);
        for (int i=0;i<4;++i) {
            int y=307+i*36;
            phoneSelection(y,i==focus);
            auto color = i==focus?white:mobileInk;
            phoneWord(23+i,1381,y+3,332,color);
            if (i==int(pc.settings.vibration(pc.sms)))
                pcChip("phone",2435,1010,21,41,1733,y-2);
        }
    } else {
        phoneWord(22,1370,238,394,white,32,true);
        for (int i=0;i<5;++i) {
            int y=307+i*36;
            phoneSelection(y,i==focus);
            phoneWord(4+i,1380,y+3,377,i==focus?white:mobileInk);
        }
        phoneWord(45+clamp(focus,0,4),1376,614,382,0xff46526a,25,true);
    }
}
void addressList(int position, bool details) {
    mailPaper();
    pcChip("phone",2656,190,414,44,1360.5f,217.5f);
    phoneWord(41,1409,220,348,white,36);
    auto contacts=visibleContacts();
    if (contacts.empty()) return;
    position=clamp(position,0,int(contacts.size())-1);
    int start=clamp(position-11,0,max(0,int(contacts.size())-12));
    if (!details) {
        for (int i=0;i<12 && start+i<int(contacts.size());++i) {
            auto &contact=arc.contacts[contacts[start+i]];
            int y=260+36*i;
            if (position==start+i) phoneRect(1360,y,414,36,0xffffb993);
            if (contact.first.empty()) phoneWord(3,1360,y+1,414,0xff000000,36);
            else phoneString(contact.first,1360,y+1,414,0xff000000,36);
        }
        if (contacts.size()>12) {
            int y=260+int(386.f*position/(contacts.size()-1));
            phoneRect(1766,y,7,44,0xff56b2e9);
        }
    } else {
        auto &[name,number]=arc.contacts[contacts[position]];
        phoneString(name.empty()?arc.mobileText[3]:name,1374,353,386,mobileInk,33,true);
        phoneString(number,1370,422,394,mobileInk,33,true);
    }
}
void storyAddresses(bool prompt) {
    auto contacts=visibleContacts();
    auto &pose=currentPhone();
    auto it=find(contacts.begin(),contacts.end(),pose.person);
    addressList(it==contacts.end()?int(pose.entry):int(it-contacts.begin()),false);
    if (prompt) phoneFileMenu(16);
}
void phoneAssets() {
    if (tab==Wallpaper && detail>=0 && detail < int(collection.pictures.size())) {
        stage.picture(arc,"wall/"+to_string(detail),layout::px(1360),layout::px(217),276,layout::px(476));
        return;
    }
    phoneSheet(true);
    phoneWord(tab==Wallpaper?4:pc.sms?6:5,1370,237,394,white,30,true);
    for (int i=0;i<10 && pc.mobileFirst+i<int(rows.size());++i) {
        int y=300+36*i;
        u32 id=rows[pc.mobileFirst+i];
        bool on = pc.mobileFirst+i == pc.mobileFocus;
        phoneSelection(y,on);
        auto &names = tab==Wallpaper?arc.wallpaperNames:arc.soundNames;
        if (id>=names.size()) continue;
        phoneString(names[id],1375,y+3,349,on?white:mobileInk);
        u32 current = tab==Wallpaper ? collection.wallpaper : pc.sms ? pc.settings.smsTone() : collection.tone;
        if (id==current) pcChip("phone",2435,1010,21,41,1733,y-2);
    }
    phoneWord(tab==Wallpaper?76:21,1370,662,394,0xff485a74,26,true);
}
string letterDate(const Letter &letter) const {
    u32 date=letter.date, time=letter.time;
    return PcText::latin(to_string(date/100)+"/"+two(date%100)+" "+two(time/100)+":"+two(time%100));
}
void phoneGlass() {
    pcChip("phone",616,631,414,370,1360.5f,169.5f);
}
void mailPaper() {
    phoneRect(1360,217,414,476,0xffffffff);
    pcChip("phone",2239,464,414,433,1360.5f,260);
}
void mailHeading(int word) {
    pcChip("phone",2656,97,414,44,1360.5f,217.5f);
    phoneWord(word,1409,220,348,white,36);
}
void displayInbox(const vector<u32> &messages, bool sent, int top, int selected, bool justReceived) {
    mailPaper();
    mailHeading(sent?1:0);
    if (messages.empty()) {
        phoneWord(2,1360,408,414,0xff000000,30,true);
        return;
    }
    auto counter=PcText::latin(to_string(selected+1)+"/"+to_string(messages.size()));
    pcText(counter,1708,228,27,60,white,true,false);
    for (int i=0;i<6 && i+top<int(messages.size());++i) {
        int pos=i+top;
        u32 id=messages[pos];
        if (id>=arc.mail.size()) continue;
        const auto &m=arc.mail[id];
        int y=260+i*72;
        bool on = pos==selected;
        if (on) phoneRect(1360,y,414,36,0xffffb993);
        if (!m.subject.empty()) {
            if (on) phoneRect(1360,y+36,414,36,0xffffc8ad);
            phoneString(m.subject,1400,y+36,366,0xff000000,35);
        }
        int icon=sent ? 697 : justReceived||unread(id) ? 619 : 658;
        pcChip("phone",icon,580,32,35,1363.5f,y+3);
        phoneString(PcText::latin(to_string(m.date/100)+"/"+two(m.date%100)),1414,y,96,0xff000000,36);
        int x=1510;
        if (m.attachment!=999) {
            pcChip("phone",741,579,22,36,1514,y+1);
            x=1539;
        }
        // The native list clips long addresses at the right edge.
        auto name=m.contact;
        int advance=0;
        for(size_t p=0;p+1<name.size();p+=2) {
            int id=((u8(name[p])&127)<<8)|u8(name[p+1]);
            advance+=PcText::phoneAdvance(id,36);
            if (advance>1772-x) {
                name.resize(p);
                break;
            }
        }
        phoneString(name,x,y+1,1774-x,0xff000000,36);
    }
}
void phoneMailbox() {
    displayInbox(rows, tab==Sent, pc.mobileFirst, pc.mobileFocus,false);
}
void scriptedInbox() {
    vector<u32> letters;
    for (auto it=player.phone.log.rbegin();it!=player.phone.log.rend();++it)
        if (*it<arc.mail.size() && arc.mail[*it].incoming()) letters.push_back(*it);
    displayInbox(letters,false,0,0,true);
}
void phoneMail(const Letter &item) {
    mailPaper();
    if (composing>=0) {
        for (int i=0;i<2;++i) {
            auto box=layout::phone[24+i];
            phoneRect(box.x,box.y,box.w,box.h,i==focus?mobileBlue:0xff676c79);
            phoneWord(i?10:54,box.x,box.y+5,box.w,white,30,true);
        }
    } else {
        mailHeading(item.incoming()?40:39);
    }
    for (int i=0;i<3;++i)
        pcChip("phone",2239+(i==0?0:i==1?(item.incoming()?1:2):3)*39,1011,36,36,1360,260+36*i);
    phoneString(letterDate(item),1414,261,300,0xff000000,36);
    phoneString(item.contact,1396,297,376,0xff000000,36);
    phoneString(item.subject,1396,333,376,0xff000000,34);
    if (item.attachment<arc.attachments.size() && composing<0)
        pcChip("phone",2395,1011,36,36,1738,260);
    phoneRect(1360,368,414,1,0xff151515);
    auto lines = letterLayout(item);
    for (int i=0; i<mailLines && pc.mailOffset+i<int(lines.size()); ++i)
        for (auto &p : lines[i+pc.mailOffset]) {
            bool key = player.menu==Player::Menu::Reply && tab==Closed && composing<0 &&
                       p.key>=0 && size_t(p.key)<player.replies.size();
            int x=1372+p.left, y=373+36*i;
            if (key && p.key==focus)
                phoneRect(x-2,y,p.width+4,36,mobileBlue);
            phoneString(p.text,x,y+3,390-p.left,key ? (p.key==focus?white:0xff126aca) : mobileInk);
            if (key && p.key!=focus) phoneRect(x,y+34,p.width,2,0xff126aca);
        }
    if (pc.mailOffset)
        pcChip("phone",2239,943,414,15,1360,369);
    if (pc.mailOffset+mailLines<int(lines.size()))
        pcChip("phone",2239,959,414,15,1360,674);
}
void phoneFileMenu(int label=11) {
    pcChip("phone",2267,251,359,206,1387.5f,386.5f);
    pcChip("phone",2436,1018,18,24,1404.5f,403);
    phoneWord(label,1432,398,278,0xffff0000,30);
}
void incomingPhone(bool call) {
    pcChip("phone",2656,284,414,476,1360,217);
    phoneWord(call?81:80,1370,278,394,white,30,true);
    int n = int(player.choices.size());
    pcChip("phone",2267,251,359,206,1387,357);
    for (int k=0;k<n;++k) {
        int y=396+k*36-(n-2)*18;
        bool on=k==focus;
        if (on) phoneRect(1390,y,353,36,mobileBlue);
        auto color=on?white:mobileInk;
        if (player.flag>=54 && k+1<n && size_t(player.choices[k].result)<arc.contacts.size()) {
            auto &[name,number]=arc.contacts[player.choices[k].result];
            phoneString(name.empty()?number:name,1397,y+3,339,color,27,true);
        } else if (k+1==n)
            phoneString(arc.words.get(77,true),1397,y+3,339,color,27,true);
        else phoneWord(call?16:player.flag==55?17:42,1397,y+3,339,color,27,true);
    }
    if (call && player.phone.caller<arc.contacts.size()) {
        auto &[name,number]=arc.contacts[player.phone.caller];
        phoneString(name,1367,581,400,white,31,true);
        phoneString(number,1367,622,400,white,26,true);
    }
}
void phoneTransfer(int message) {
    // Four evenly spaced lights run around a 12 by 6 box. PHONE.DDS
    // contains all eight intensities of one light, including the dark tile.
    int phase = int(fmod(pc.clock, 8.f) * 30) % 8;
    constexpr int source[]{503,520,536,553,569,586,602,619};
    for (int i=0;i<32;++i) {
        int x=i<12?i:i<16?11:i<28?27-i:0;
        int y=i<12?0:i<16?i-11:i<28?5:32-i;
        int level=(i+8-phase)%8;
        pcChip("phone",source[level],1351,12,12,1460+18*x,281+18*y);
    }
    phoneWord(message,1360,313,414,white,36,true);
}
void phoneNumber(const string &number,int x,int y) {
    for (size_t i=0;i+1<number.size() && i<22;i+=2) {
        int id=((u8(number[i])&127)<<8)|u8(number[i+1]);
        int digit=id==73 ? 10 : id==76 ? 11 : id==34 ? 12 : id-1;
        if (digit>=0 && digit<=12)
            pcChip("phone",502+digit*36,1365,34,48,x+int(i)*18,y);
    }
}
void outgoingCall(u32 contact) {
    phoneTransfer(15);
    if (contact>=arc.contacts.size()) return;
    const auto &[name,number]=arc.contacts[contact];
    phoneString(name.empty()?arc.mobileText[3]:name,1388,480,370,white,36);
    phoneNumber(number,1370,534);
}
void scriptedPhoneScreen() {
    const auto &pose=currentPhone();
    u32 screen=pose.screen;
    if (screen == 99) return;
    phoneStatus();
    if (pose.incoming) {
        stage.picture(arc,"wall/"+to_string(collection.wallpaper),layout::px(1360),layout::px(217),
                      276,layout::px(476));
        pcChip("phone",2239,0,414,241,1360,330);
        if (int(fmod(pc.clock,1.f)*6)&1)
            pcChip("phone",2242,1339,86,66,1519,357);
        else
            pcChip("phone",2340,1339,78,66,1523,357);
        phoneWord(9,1360,442,414,0xffff0000,36,true);
    } else if (screen==4)
        scriptedInbox();
    else if (screen==25)
        phoneTransfer(18);
    else if (screen==10)
        outgoingCall(player.phone.caller);
    else if (screen==1)
        phoneMenu();
    else if (screen==6 || screen==39)
        storyAddresses(screen==39);
    else if (screen==20) {
        phoneSheet(false);
        for (int i=0;i<2;++i) {
            int y=307+36*i;
            if (i==int(pose.mailbox)) phoneRect(1360,y,414,36,0xffffb993);
            phoneWord(i,1360,y,414,0xff000000,36);
        }
    }
    else if (screen==3) {
        vector<u32> messages;
        for (auto it=player.phone.log.rbegin();it!=player.phone.log.rend();++it)
            if (*it<arc.mail.size() && !arc.mail[*it].incoming()) messages.push_back(*it);
        displayInbox(messages,true,0,0,false);
    }
    else if ((screen==19 || screen==24 || screen==26 || screen==5)
             && player.phone.last<arc.mail.size()) {
        if (screen==24 || screen==26) {
            phoneWord(9,1370,414,394,white,30,true);
            pcChip("phone",2242,1339,86,61,1524,324);
        } else {
            phoneMail(arc.mail[player.phone.last]);
            if (screen==19) phoneFileMenu();
        }
    } else {
        stage.picture(arc,"wall/"+to_string(collection.wallpaper),layout::px(1360),layout::px(217),
                      276,layout::px(476));
        if (screen==9 || screen==11 || screen==12 || screen==22 || screen==23) {
            phoneWord(screen==9?13:15,1370,304,394,white,30,true);
            if (player.phone.caller<arc.contacts.size()) {
                auto &[name,number]=arc.contacts[player.phone.caller];
                phoneString(name,1370,388,394,white,30,true);
                phoneString(number,1370,446,394,white,28,true);
            }
        }
    }
}
void mobileTimer() {
    // The physical key grid in PHONE.DDS is separate from its lit state.
    stage.drawColorRect(0,0,1280,720,0x72000000);
    pcChip("phone",1032,367,503,366,708,349);
    phoneRect(717,251,486,103,0xff101821);
    phoneString(PcText::latin(digits),748,281,424,0xffbdedff,36,true);
    int i=clamp(focus,0,11);
    auto r=layout::phone[34+i];
    pcChip("phone",1032+r.x-708,737+r.y-349,r.w,r.h,r.x,r.y);
}
void mobileScreen() {
    tell(OCHA_NOTICE_MODAL,"1");
    if (!stage.ready) return;
    sceneWithMovie(true);
    phoneCalendar();
    if (phoneEvent() && player.menu == Player::Menu::Timer) {
        mobileTimer();
        return;
    }
    if (phoneEvent() && !pc.mobileRaised) {
        bool call=player.menu==Player::Menu::Phone && player.flag==47;
        int tick = int(pc.clock * 8) % 7;
        float x = 1746 + (pc.vibrationTime>0 ? 5.f*sinf(pc.clock*72.f) : 0);
        pcChip("data01",0,319+tick*48,48,48,x,63);
        if (!call) pcChip("phone",2242,1339,86,61,x-96,56);
        return;
    }
    if ((pc.phone!=Pc::Off || pc.mobileRaised) && pc.opening<1) {
        // The opening flip is an authored sprite sequence.
        static constexpr int pxs[]={1452,1830,2228,2646,0,440,882};
        int i=clamp(int(pc.opening*7),0,6);
        int x=pxs[i], y=i<4?0:766;
        int width=i==0?162:i==1?268:i==2?354:426;
        float w=width*1.282f;
        chip("phone3",x,y,width,756,1044.5f-layout::px(w*.5f),
             layout::px(8+505*(1-pc.opening)),layout::px(w),layout::px(965));
        drawWords();
        return;
    }
    phoneBody();
    phoneStatus();
    if (pc.phone==Pc::Home)
        phoneMenu();
    else if (pc.phone==Pc::Standby)
        stage.picture(arc,"wall/"+to_string(collection.wallpaper),layout::px(1360),layout::px(217),
                      276,layout::px(476));
    else if (pc.phone==Pc::Contacts || pc.phone==Pc::ContactDetails)
        addressList(pc.address,pc.phone==Pc::ContactDetails);
    else if (pc.phone==Pc::SettingsPage || pc.phone==Pc::Vibrate)
        phoneOptions();
    else if (const auto *letter=mobileLetter())
        phoneMail(*letter);
    else if (tab==Inbox || tab==Sent)
        phoneMailbox();
    else if (tab==Wallpaper || tab==Ringtone)
        phoneAssets();
    else if (phoneEvent())
        incomingPhone(player.menu==Player::Menu::Phone && player.flag==47);
    phoneGlass();
    // Opening the free phone only hides the advance gear and the two
    // fast-mode buttons. The underlying text stays above the keypad.
    drawWords();
    if (pc.mobileToast>=0 && pc.toastTime>0) {
        pcChip("phone",2267,251,359,206,1387,354);
        phoneWord(pc.mobileToast,1396,438,341,mobileInk,28,true);
    }
}
