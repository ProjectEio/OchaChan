// Shared handset controller for the free phone and SC3 scripted calls.
// The mailbox, address book and all route choices still belong to Player.
bool phoneTab() const { return tab == Inbox || tab == Sent || tab == Wallpaper || tab == Ringtone; }
bool phoneEvent() const {
    return tab == Closed && (player.menu == Player::Menu::Letter ||
                             player.menu == Player::Menu::Reply ||
                             player.menu == Player::Menu::Timer ||
                             player.menu == Player::Menu::Phone);
}
bool mobilePanel() const {
    return !atTitle && !showing() && panel == Panel::None && fileIndex < 0 && !pc.system &&
           pc.help < 0 && (pc.phone != Pc::Off || phoneTab() || phoneEvent());
}
bool manualPhone() const {
    return !player.handset.scripted || (player.handset.enabled && !player.handset.blocked && !player.handset.raised);
}
void stopRingtone() {
    if (pc.ringtoneBus >= 2 && pc.ringtoneBus < 6) {
        int bus = exchange(pc.ringtoneBus, -1);
        const auto &name = player.loops[bus - 2];
        sound.play(arc, bus, name, !name.empty());
    }
    pc.vibrationTime = 0;
}
void ringPhone(bool sms, bool preview = false, int index = -1) {
    stopRingtone();
    u32 tone = index < 0 ? (sms ? pc.settings.smsTone() : collection.tone) : u32(index);
    if (tone < arc.tones.size()) {
        // Avoid cutting a looping environmental sound while a phone rings.
        int bus = 5;
        while (bus > 2 && !player.loops[bus-2].empty()) --bus;
        pc.ringtoneBus = bus;
        sound.play(arc, bus, "se/" + to_string(arc.tones[tone]), !sms && !preview);
    }
    if (!preview)
        vibratePhone(sms);
}
void vibratePhone(bool sms) {
    unsigned pattern = pc.settings.vibration(sms);
    if (pattern) {
        pc.vibrationTime = .18f + pattern * .12f;
        auto intensity = to_string(pattern);
        tell(OCHA_NOTICE_HAPTIC, intensity.c_str());
    }
}
void phoneToast(int line) {
    pc.mobileToast = line;
    pc.toastTime = 1.4f;
}
void phonePage() {
    stopRingtone();
    pc.mobileRaised = false;
    pc.mobileToast = -1;
    pc.phonePopup = Pc::NoPopup;
    pc.videoReturn=0;
    pc.mobileFirst = pc.mobileFocus = pc.phoneChoice = pc.mailOffset = 0;
    pc.toastTime = 0;
    if (player.menu == Player::Menu::Phone && (player.flag == 46 || player.flag == 47))
        ringPhone(player.flag == 46);
    else if (player.menu == Player::Menu::Letter || player.mailArrived) {
        ringPhone(true);
        if (pc.settings.phoneStop) automatic = 0;
    } else if (player.handset.raised && player.handset.screen==25)
        ringPhone(true);
    else if (player.menu == Player::Menu::Reply || player.menu == Player::Menu::Timer ||
             player.menu == Player::Menu::Phone) {
        pc.mobileRaised = true;
        pc.opening = 1;
    }
}
void openPhone(Pc::PhonePage page, int position = 0) {
    pc.phone = page;
    pc.phonePopup = Pc::NoPopup;
    automatic = 0;
    pc.mobileFocus = pc.mobileFirst = pc.mailOffset = 0;
    focus = position;
}
void phoneTabOpen(Tab target) {
    pc.phone = Pc::Off;
    pc.phonePopup = Pc::NoPopup;
    list(target);
    pc.mobileFirst = pc.mobileFocus = pc.mailOffset = 0;
    if (target == Ringtone || target == Wallpaper) {
        u32 current = target == Wallpaper ? collection.wallpaper :
                      pc.sms ? pc.settings.smsTone() : collection.tone;
        auto p = find(rows.begin(), rows.end(), current);
        if (p != rows.end())
            pc.mobileFocus = int(p - rows.begin());
    }
}
void closePhone() {
    stopRingtone();
    if (phoneTab()) list(Closed);
    pc.phone = Pc::Off;
    pc.phonePopup = Pc::NoPopup;
    pc.mobileRaised = false;
    pc.mobileToast = -1;
    pc.toastTime = 0;
    pc.opening = 0;
    focus = 0;
}
void setPhoneChoice(int value) {
    int count = int(rows.size());
    pc.mobileFocus = clamp(value, 0, max(0, count - 1));
    int lines = tab == Ringtone ? 12 : 6;
    pc.mobileFirst = pc.mobileFocus / lines * lines;
}
bool mobileMenuAction(int cmd) {
    bool back = cmd == OCHA_ACT_BACK || cmd == Pc::PhoneReturn || cmd == Close;
    bool direction = cmd >= OCHA_ACT_UP && cmd <= OCHA_ACT_RIGHT;
    bool ok = cmd == OCHA_ACT_CONFIRM;
    int delta = cmd == OCHA_ACT_UP || cmd == OCHA_ACT_LEFT || cmd == Prev ? -1 : 1;
    if (cmd == Pc::Handset) {
        closePhone();
        return true;
    }
    if (cmd == Pc::PhoneMenu && pc.phone == Pc::Home) {
        openPhone(Pc::MailPage);
        return true;
    }
    if (cmd == Tabs || cmd == Tabs + int(Sent)) {
        phoneTabOpen(cmd == Tabs ? Inbox : Sent);
        return true;
    }
    if (cmd == Pc::BookList) {
        pc.address = 0;
        openPhone(Pc::Contacts);
        return true;
    }
    if (cmd == Pc::PhoneSettings) {
        openPhone(Pc::SettingsPage);
        return true;
    }
    if (cmd == Tabs + int(Forum)) {
        pc.phone = Pc::Off;
        list(Forum);
        return true;
    }
    if (back) {
        if (pc.phone == Pc::ContactDetails)
            openPhone(Pc::Contacts, pc.address);
        else if (pc.phone == Pc::Vibrate)
            openPhone(Pc::SettingsPage, pc.sms ? 2 : 1);
        else if (pc.phone == Pc::MailPage)
            openPhone(Pc::Home);
        else if (pc.phone == Pc::Contacts || pc.phone == Pc::SettingsPage)
            openPhone(Pc::Home, pc.phone == Pc::Contacts ? 1 : 3);
        else if (pc.phone == Pc::Home && player.handset.scripted)
            openPhone(Pc::Standby);
        else
            closePhone();
        return true;
    }
    if (pc.phone == Pc::Standby) {
        if (ok || cmd == Pc::PhoneMenu)
            openPhone(Pc::Home);
    } else if (pc.phone == Pc::Home) {
        if (direction) {
            int option = focus ^ ((cmd == OCHA_ACT_UP || cmd == OCHA_ACT_DOWN) ? 2 : 1);
            if (option == 2 && !hasForum())
                option = focus == 0 ? 3 : 0;
            focus = option;
        } else if (ok) {
            const int ids[] = {Pc::PhoneMenu, Pc::BookList, Tabs + int(Forum), Pc::PhoneSettings};
            return mobileMenuAction(ids[clamp(focus,0,3)]);
        }
    } else if (pc.phone == Pc::MailPage) {
        if (direction) focus ^= 1;
        if (ok) phoneTabOpen(focus==0 ? Inbox : Sent);
    } else if (pc.phone == Pc::Contacts || pc.phone == Pc::ContactDetails) {
        int n = int(visibleContacts().size());
        if (!n) return true;
        if (cmd >= Pc::DeviceRow && cmd < Pc::DeviceRow + n) {
            pc.address = cmd - Pc::DeviceRow;
            ok = true;
        }
        if (direction || cmd == Prev || cmd == More) {
            pc.address = (pc.address + delta + n) % n;
            focus = pc.address;
        } else if (ok || cmd == Pc::PhoneBookDetail) {
            openPhone(pc.phone == Pc::Contacts ? Pc::ContactDetails : Pc::Contacts, pc.address);
        }
    } else if (pc.phone == Pc::SettingsPage) {
        if (cmd==Pc::PhoneVibration && focus>0) cmd=Pc::DeviceRow+2+focus;
        if (direction) focus = (focus+3+delta)%3;
        if (cmd >= Pc::DeviceRow && cmd < Pc::DeviceRow + 5) {
            focus = cmd - Pc::DeviceRow;
            ok = true;
        }
        if (ok || cmd == Tabs + int(Wallpaper) || cmd == Tabs + int(Ringtone)) {
            int entry = cmd == Tabs + int(Wallpaper) ? 0 : cmd == Tabs + int(Ringtone) ? 1 : focus;
            pc.sms = entry == 2 || entry == 4;
            if (entry < 3) {
                phoneTabOpen(entry ? Ringtone : Wallpaper);
                setPhoneChoice(pc.mobileFocus);
            } else
                openPhone(Pc::Vibrate, int(pc.settings.vibration(pc.sms)));
        }
    } else if (pc.phone == Pc::Vibrate) {
        if (direction)
            focus = (focus + 4 + delta) % 4;
        if (cmd >= Pc::DeviceRow && cmd < Pc::DeviceRow + 4) {
            focus = cmd - Pc::DeviceRow;
            ok = true;
        }
        if (ok) {
            pc.settings.vibration(pc.sms, focus);
            storeSettings();
            vibratePhone(pc.sms);
            openPhone(Pc::SettingsPage, pc.sms ? 2 : 1);
            phoneToast(pc.sms ? 53 : 52);
        }
    }
    return true;
}
bool hasForum() const {
    for (size_t i = 0; i < min(progress.boards.size(), arc.threads.size()); ++i)
        if (progress.boards[i])
            return true;
    return false;
}
// A keyword can begin halfway across a line or wrap onto the next one.
// Store its range in the original binary glyph run, not a string search.
struct MailSpan { int key, left, width; string text; };
using MailLines = vector<vector<MailSpan>>;
static MailLines letterLayout(const Letter &mail) {
    MailLines lines(1);
    int x = 0;
    size_t nextKey = 0, end = 0;
    for (size_t i = 0; i < mail.body.size();) {
        if (nextKey < min(mail.keywordOffsets.size(), mail.keywords.size()) &&
            i == mail.keywordOffsets[nextKey]) {
            end = i + mail.keywords[nextKey++].size();
        }
        int key = i < end ? int(nextKey) - 1 : -1;
        if (!mail.body[i]) {
            ++i;
            x = 0;
            lines.emplace_back();
            continue;
        }
        if (u8(mail.body[i]) < 128 || i + 1 >= mail.body.size())
            break;
        int id = (u8(mail.body[i]) - 128) * 256 + u8(mail.body[i+1]);
        int w = PcText::phoneAdvance(id,30);
        if (x + w > 390) {
            lines.emplace_back();
            x = 0;
        }
        auto &spans = lines.back();
        if (spans.empty() || spans.back().key != key)
            spans.push_back({key,x,0,{}});
        spans.back().text.append(mail.body, i, 2);
        spans.back().width += w;
        i += 2;
        x += w;
    }
    return lines;
}
const Letter *mobileLetter() const {
    u32 id = UINT32_MAX;
    if (tab == Inbox || tab == Sent)
        id = u32(detail);
    else if (readingMail)
        id = player.phone.last;
    else if (player.menu == Player::Menu::Reply)
        id = size_t(composing) < player.replies.size() ? player.replies[composing] : player.target;
    if (id >= arc.mail.size()) return nullptr;
    return &arc.mail[id];
}
static constexpr int mailLines = 8;
void scrollLetter(int change, int selected = -1) {
    auto *item = mobileLetter();
    if (!item) return;
    auto layout = letterLayout(*item);
    int target = pc.mailOffset + change;
    for (int i = 0; selected >= 0 && i < int(layout.size()); ++i)
        for (auto &p : layout[i])
            if (p.key == selected)
                target = clamp(target, i - mailLines + 1, i);
    pc.mailOffset = clamp(target, 0, max(0, int(layout.size()) - mailLines));
}
bool phoneListInput(int cmd) {
    bool inbox = tab == Inbox || tab == Sent;
    if (cmd >= Tabs && cmd < Tabs + int(Closed)) {
        if (cmd == Tabs || cmd == Tabs + int(Sent)) {
            phoneTabOpen(cmd == Tabs ? Inbox : Sent);
            return true;
        }
        return false;
    }
    if (cmd == Explore || cmd == Leave || cmd == ApplyWall || (cmd >= Item && cmd < Item + 7))
        return false;
    if (cmd == Pc::Handset) {
        closePhone();
        return true;
    }
    bool back=cmd==OCHA_ACT_BACK || cmd==Pc::PhoneReturn || cmd==ReturnList;
    if (tab==Ringtone && detail>=0) {
        if(back || cmd==OCHA_ACT_CONFIRM || cmd==Pc::PhonePreview) {
            stopRingtone();
            detail=-1;
            pc.phonePopup=Pc::NoPopup;
        }
        return true;
    }
    if (tab==Wallpaper && detail>=0) {
        if (back || cmd==OCHA_ACT_CONFIRM || cmd==Pc::PhonePreview) {
            detail=-1;
            pc.phonePopup=Pc::PickWallpaper;
            return true;
        }
        if (cmd!=Pc::PhoneApply) return true;
    }
    if (pc.phonePopup==Pc::PickWallpaper || pc.phonePopup==Pc::PickTone) {
        if (back) {
            stopRingtone();
            pc.phonePopup=Pc::NoPopup;
            return true;
        }
        if (cmd==OCHA_ACT_UP || cmd==OCHA_ACT_DOWN) {
            pc.phoneChoice^=1;
            return true;
        }
        if (cmd==OCHA_ACT_CONFIRM) cmd=pc.phoneChoice?Pc::PhoneApply:Pc::PhonePreview;
        if (cmd!=Pc::PhonePreview && cmd!=Pc::PhoneApply) return true;
    }
    if (back) {
        stopRingtone();
        if (detail >= 0) {
            detail = -1;
            pc.mailOffset = 0;
            sheet = focus = 0;
            pages.clear();
        } else {
            int position = inbox ? int(tab==Sent) : tab == Wallpaper ? 0 : pc.sms ? 2 : 1;
            list(Closed);
            openPhone(inbox ? Pc::MailPage : Pc::SettingsPage, position);
        }
        return true;
    }
    if (cmd == Pc::PhoneTop || cmd == Pc::PhoneBottom || cmd == MoreText || cmd == PrevText) {
        scrollLetter(cmd == Pc::PhoneTop || cmd == PrevText ? -mailLines : mailLines);
        return true;
    }
    if (inbox && detail >= 0) {
        if (cmd == OCHA_ACT_DOWN || cmd == OCHA_ACT_UP)
            scrollLetter(cmd == OCHA_ACT_DOWN ? 1 : -1);
        else if (cmd == OCHA_ACT_LEFT || cmd == OCHA_ACT_RIGHT ||
                 cmd == Pc::PageEarlier || cmd == Pc::PageLater) {
            setPhoneChoice(pc.mobileFocus + ((cmd == OCHA_ACT_LEFT || cmd == Pc::PageEarlier) ? -1 : 1));
            if (size_t(pc.mobileFocus) < rows.size()) {
                pc.mailOffset = 0;
                select(rows[pc.mobileFocus]);
            }
        } else if (cmd == OCHA_ACT_CONFIRM) {
            if (attachment()) viewFile(0);
            else phoneListInput(ReturnList);
        }
        return true;
    }
    if (inbox && (cmd == OCHA_ACT_LEFT || cmd == OCHA_ACT_RIGHT)) {
        phoneTabOpen(tab == Sent ? Inbox : Sent);
        return true;
    }
    if (rows.empty()) return true;
    if (cmd == OCHA_ACT_UP || cmd == OCHA_ACT_DOWN || cmd == Pc::PageEarlier ||
        cmd == Pc::PageLater || cmd == OCHA_ACT_LEFT || cmd == OCHA_ACT_RIGHT) {
        bool up = cmd == OCHA_ACT_UP || cmd == Pc::PageEarlier || cmd == OCHA_ACT_LEFT;
        int delta = cmd == OCHA_ACT_UP || cmd == OCHA_ACT_DOWN ? 1 : tab==Ringtone ? 12 : 6;
        setPhoneChoice(pc.mobileFocus + (up ? -delta : delta));
        if (tab == Wallpaper && detail >= 0)
            detail = int(rows[pc.mobileFocus]);
        return true;
    }
    if (cmd >= Pc::DeviceRow && cmd < Pc::DeviceRow + (tab==Ringtone ? 12 : 6)) {
        setPhoneChoice(pc.mobileFirst + cmd - Pc::DeviceRow);
        cmd = OCHA_ACT_CONFIRM;
    }
    if (size_t(pc.mobileFocus) >= rows.size())
        return true;
    u32 id = rows[pc.mobileFocus];
    if (!inbox && cmd==Pc::PhonePreview) {
        pc.phoneChoice=0;
        if (tab==Wallpaper) select(id);
        else if(id<arc.tones.size()) {
            pc.phonePopup=Pc::NoPopup;
            pc.previewSeconds=0;
            detail=int(id);
            ringPhone(pc.sms,true,int(id));
        }
        return true;
    }
    if(tab==Ringtone && id==Settings::silentTone && cmd==OCHA_ACT_CONFIRM) cmd=Pc::PhoneApply;
    if (!inbox && cmd==OCHA_ACT_CONFIRM) {
        pc.phoneChoice=0;
        pc.phonePopup=tab==Wallpaper?Pc::PickWallpaper:Pc::PickTone;
        return true;
    }
    if (cmd == OCHA_ACT_CONFIRM || cmd == Pc::PhoneApply) {
        if (inbox) {
            pc.mailOffset = 0;
            select(id);
        } else {
            int message = tab == Wallpaper ? 75 : pc.sms ? 51 : 34;
            pc.phonePopup=Pc::NoPopup;
            detail=-1;
            stopRingtone();
            if (tab == Wallpaper) {
                if (collection.wallpaper != id) records.give(28);
                collection.wallpaper = id;
            } else if (pc.sms) {
                if (pc.settings.smsTone() != id) records.give(29);
                pc.settings.smsTone(id);
                storeSettings();
            } else {
                if (collection.tone != id) records.give(29);
                collection.tone = id;
            }
            syncRecords();
            saveCollection();
            phoneToast(message);
        }
        return true;
    }
    return false;
}
bool mobileAction(int cmd) {
    if (player.menu==Player::Menu::Reply && pc.phonePopup==Pc::NoPopup && composing<0 &&
        cmd>=Pc::MailFragment && cmd<Pc::MailFragment+mailLines*int(player.replies.size())) {
        action(Option+(cmd-Pc::MailFragment)/mailLines);
        return true;
    }
    if (pc.phonePopup==Pc::OpenAttachment) {
        if (cmd==OCHA_ACT_BACK || cmd==Pc::PhoneReturn) pc.phonePopup=Pc::NoPopup;
        else if (cmd==OCHA_ACT_CONFIRM || cmd==Explore || cmd==Pc::PhoneFiles) {
            pc.phonePopup=Pc::NoPopup;
            viewFile(0);
        }
        return true;
    }
    if (cmd==Pc::PhoneFiles || (cmd==OCHA_ACT_CONFIRM &&
        ((phoneTab() && detail>=0 && (tab==Inbox||tab==Sent)) || readingMail))) {
        if (composing<0 && attachment()) {
            pc.phonePopup=Pc::OpenAttachment;
            return true;
        }
    }
    if (pc.phone != Pc::Off)
        return mobileMenuAction(cmd);
    if (phoneTab())
        return phoneListInput(cmd);
    if (!phoneEvent())
        return false;
    if (player.menu == Player::Menu::Timer) {
        if (cmd == Pc::System || (cmd >= Pc::Digit && cmd < Pc::Digit + 12)) {
            int k = cmd == Pc::System ? 1 : cmd - Pc::Digit;
            action(Pad + (k == 0 ? 10 : k == 10 ? 9 : k == 11 ? 11 : k-1));
            return true;
        }
        return false;
    }
    if (cmd == Pc::Handset || cmd == Pc::PhoneAlert) {
        if (!pc.mobileRaised) {
            pc.mobileRaised = true;
            pc.opening = 0;
            focus = 0;
        } else
            action(OCHA_ACT_BACK);
        return true;
    }
    if (cmd == Pc::PhoneTop || cmd == Pc::PhoneBottom || cmd == PrevText || cmd == MoreText ||
        cmd == Pc::PageEarlier || cmd == Pc::PageLater) {
        scrollLetter(cmd == Pc::PhoneTop || cmd == PrevText || cmd == Pc::PageEarlier ?
                     -mailLines : mailLines);
        return true;
    }
    if (cmd == OCHA_ACT_BACK || cmd == Pc::PhoneReturn) {
        if (composing >= 0) action(Edit);
        else if (readingMail) action(ContinueMail);
        else if (!player.choices.empty()) next(int(player.choices.size()) - 1);
        return true;
    }
    if (cmd == Explore) return false;
    if (cmd == Send || cmd == Edit || cmd == ContinueMail) {
        pc.mailOffset = 0;
        if (cmd == Edit) scrollLetter(0,composing);
        return false;
    }
    if (readingMail || composing >= 0) {
        if (cmd == OCHA_ACT_DOWN || cmd == OCHA_ACT_UP) {
            scrollLetter(cmd == OCHA_ACT_DOWN ? 1 : -1);
            return true;
        }
        return false;
    }
    if (cmd >= OCHA_ACT_UP && cmd <= OCHA_ACT_RIGHT && !player.choices.empty()) {
        bool previous = cmd == OCHA_ACT_UP || cmd == OCHA_ACT_LEFT;
        int n = int(player.choices.size());
        if (player.menu == Player::Menu::Reply && (cmd == OCHA_ACT_LEFT || cmd == OCHA_ACT_RIGHT))
            scrollLetter(previous ? -mailLines : mailLines);
        else {
            focus = (focus + (previous ? n - 1 : 1)) % n;
            if (player.menu == Player::Menu::Reply)
                scrollLetter(0, focus);
        }
        return true;
    }
    if (cmd == OCHA_ACT_CONFIRM || (cmd >= Option && cmd < Option + int(player.choices.size()))) {
        if (cmd == OCHA_ACT_CONFIRM && !pc.mobileRaised) {
            action(Pc::PhoneAlert);
            return true;
        }
        pc.mobileRaised = true;
        pc.mailOffset = 0;
        if (cmd != OCHA_ACT_CONFIRM)
            focus = cmd - Option;
        if (player.menu == Player::Menu::Phone && player.flag == 46 && !focus)
            stopRingtone();
        if (player.menu == Player::Menu::Reply && size_t(focus) >= player.replies.size()) {
            next(int(player.choices.size())-1);
            return true;
        }
        if (player.menu == Player::Menu::Phone && player.flag != 46) {
            next(focus);
            return true;
        }
        if (player.menu == Player::Menu::Letter) {
            next(focus);
            return true;
        }
    }
    return false;
}
void tickPhone(float dt, bool &playing) {
    if (pc.videoReturn>0) {
        pc.videoReturn=max(0.f,pc.videoReturn-dt*60);
        playing=true;
    }
    if ((tab==Ringtone && detail>=0) || fileIndex>=0) {
        pc.previewSeconds+=dt;
        if(tab==Ringtone || pc.ringtoneBus>=2 || (videoLine==0 && pc.previewSeconds<.25f))
            playing=true;
    }
    if (pc.toastTime > 0) {
        pc.toastTime = max(0.f, pc.toastTime - dt);
        if (!pc.toastTime) pc.mobileToast = -1;
        playing = true;
    }
    if (pc.vibrationTime > 0) {
        pc.vibrationTime = max(0.f, pc.vibrationTime - dt);
        playing = true;
    }
    if (mobilePanel() && (pc.phone != Pc::Off || pc.mobileRaised) && pc.opening < 1) {
        pc.opening = min(1.f, pc.opening + 4.4f * dt);
        playing = true;
    }
    if (phoneEvent() && !pc.mobileRaised && panel == Panel::None)
        playing = true;
}
vector<u32> visibleContacts() const { return player.phone.addressBook(arc.contacts.size()); }
int addressFirst() const {
    return clamp(pc.address - 11, 0, max(0, int(visibleContacts().size()) - 12));
}
void phoneButtons(vector<Button> &b) const {
    b.clear();
    auto hit = [&](int cmd, const string &name, layout::Box box) {
        b.push_back(Pc::region(cmd, name, box));
    };
    auto row = [&](int cmd, const string &label, int region) {
        hit(cmd,label,layout::phone[region]);
    };
    if (phoneEvent() && player.menu == Player::Menu::Timer) {
        static constexpr const char *pad[] = {"1","2","3","4","5","6","7","8","9","清除","0","#"};
        for (int i = 0; i < 12; ++i) row(Pad+i,pad[i],34+i);
        return;
    }
    if (phoneEvent() && !pc.mobileRaised) {
        hit(Pc::PhoneAlert, "打开手机", {1270,0,650,1080});
        hit(Pc::PhoneReturn, "忽略", {0,0,1270,1080});
        return;
    }
    if (pc.phone == Pc::Standby) {
        row(Pc::PhoneMenu,"主菜单",1);
        hit(Tabs,"邮件",{1356,781,100,110});
        hit(Pc::BookList,"通讯录",{1572,781,100,110});
    } else if (pc.phone == Pc::Home) {
        row(Pc::PhoneMenu,"邮件",2);
        row(Pc::BookList,"通讯录",3);
        if (hasForum()) hit(Tabs+int(Forum),"@channel",{1445,416,88,88});
        row(Pc::PhoneSettings,"设置",4);
    } else if (pc.phone == Pc::MailPage) {
        row(Tabs,"收件箱",5);
        row(Tabs+int(Sent),"发件箱",6);
    } else if (pc.phone == Pc::Contacts) {
        int start = addressFirst(), count = int(visibleContacts().size());
        for (int i = 0; i < 12 && i+start < count; ++i)
            row(Pc::DeviceRow + i + start, "联系人 " + to_string(1+i+start), 12+i);
        if (start) hit(Prev,"向上",{1360,217,207,43});
        if (start+12 < count) hit(More,"向下",{1567,217,207,43});
    } else if (pc.phone == Pc::ContactDetails) {
        row(Pc::PhoneBookDetail,"通讯录",1);
    } else if (pc.phone == Pc::SettingsPage) {
        static constexpr const char *settings[] = {"更改壁纸","来电铃声","短信铃声","来电振动","短信振动"};
        for (int i=0;i<3;++i) row(Pc::DeviceRow+i,settings[i],5+i);
        // The PC list has three items. The two Android-only vibration
        // controls use the spare soft keys, outside that list.
        hit(Pc::DeviceRow+3,settings[3],{1350,781,142,105});
        hit(Pc::DeviceRow+4,settings[4],{1500,781,146,105});
    } else if (pc.phone == Pc::Vibrate) {
        for (int i = 0; i < 4; ++i)
            row(Pc::DeviceRow+i,i ? "类型 " + to_string(i) : "关闭",5+i);
    } else if (auto letter = mobileLetter()) {
        auto lines = letterLayout(*letter);
        if (pc.phonePopup==Pc::OpenAttachment) {
            row(Explore,"打开附件",10);
            hit(Pc::PhoneReturn,"返回邮件",{1650,771,151,128});
            hit(OCHA_ACT_CONFIRM,"确认",{1450,902,231,160});
            return;
        }
        if (attachment() && composing < 0)
            hit(Pc::PhoneFiles,"打开附件",{1360,260,414,43});
        if (pc.mailOffset) row(Pc::PhoneTop,"上页",46);
        if (pc.mailOffset+mailLines < int(lines.size())) row(Pc::PhoneBottom,"下页",47);
        if (player.menu == Player::Menu::Reply && composing < 0 && tab == Closed) {
            // A keyword can wrap. Give every visible fragment its own
            // hit rectangle and control ID, preserving a single reply.
            int last=-1;
            for (int i = 0; i < mailLines && i + pc.mailOffset < int(lines.size()); ++i)
                for (auto &span : lines[i+pc.mailOffset])
                    if (span.key >= 0 && size_t(span.key) < player.replies.size()) {
                        int command=last==span.key?Pc::MailFragment+span.key*mailLines+i:Option+span.key;
                        hit(command,"回复 "+to_string(span.key+1),
                            {1369+span.left, 373+36*i, span.width+6,36});
                        last=span.key;
                    }
        }
        if (composing >= 0) {
            hit(Send,"发送",{1360,217,207,43});
            hit(Edit,"重选",{1567,217,207,43});
        } else if (readingMail)
            hit(ContinueMail,"继续",{1360,217,414,43});
        else if (tab != Closed)
            hit(ReturnList,"返回列表",{1360,217,414,43});
    } else if (tab == Inbox || tab == Sent) {
        row(Tabs,"收件箱",24);
        row(Tabs+int(Sent),"发件箱",25);
        for (int i=0; i<6 && i+pc.mobileFirst < int(rows.size()); ++i)
            row(Pc::DeviceRow+i, "邮件 "+to_string(i+pc.mobileFirst+1), 28+i);
    } else if (tab == Ringtone && detail >= 0)
        row(Pc::PhonePreview,"停止试听",1);
    else if (tab == Wallpaper && detail >= 0)
        row(Pc::PhonePreview,"返回预览菜单",1);
    else if (tab == Ringtone || tab == Wallpaper) {
        if (pc.phonePopup!=Pc::NoPopup) {
            row(Pc::PhonePreview,tab==Ringtone?"试听":"预览",10);
            row(Pc::PhoneApply,"设置",11);
        } else {
            for (int i=0; i<(tab==Ringtone?12:6) && i+pc.mobileFirst < int(rows.size()); ++i)
                row(Pc::DeviceRow+i,"选择 "+to_string(i+pc.mobileFirst+1),(tab==Ringtone?12:28)+i);
        }
    } else if (phoneEvent()) {
        for (int i=0;i<int(player.choices.size());++i) {
            int count = int(player.choices.size());
            hit(Option+i,player.choices[i].label,{1390,396+i*36-(count-2)*18,353,36});
        }
    }
    if (phoneTab() || mobileLetter()) {
        hit(Pc::PageEarlier, "上页", {1350,781,142,105});
        hit(Pc::PageLater, "下页", {1500,781,146,105});
    }
    hit(Pc::PhoneReturn,"返回",{1650,771,151,128});
    hit(OCHA_ACT_CONFIRM,"确认",{1450,902,231,160});
}
