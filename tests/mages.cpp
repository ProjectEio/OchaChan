#include "game.hpp"
#include <cassert>
#include <fstream>
#include <iostream>

using namespace ocha::mages;

static void formats(const filesystem::path &tmp) {
    // A glyph can contain a control byte or the string terminator.
    const u8 text[] = {1, 0x80, 0xff, 2, 0x81, 0, 9, 0x82, 2, 10, 0x83, 4, 11, 3, 255};
    string run;
    assert(glyphs(text, text + sizeof text, run));
    assert(run == string("\1\x80\xff\2\x81\0\x82\2", 8));
    assert(!glyphs(text, text + sizeof text - 1, run));
    const u8 truncated[] = {0x11, 1};
    assert(!glyphs(truncated, truncated + 2, run));
    run.clear();
    assert(glyphs(text, text + sizeof text, run, true));
    assert(run == string("\1\x80\xff\2\x81\0\x09\x82\2\x0a\x83\4\x0b", 13));

    Sc3 sc;
    assert(!sc.open({'S', 'C', '3', 0}));
    Bytes scene = {'S', 'C', '3', 0, 32, 0, 0, 0,  36, 0, 0, 0, 16, 0, 0, 0, 1,   11,  1,  12,
                   0,   128, 0,   0, 0,  0, 1, 13, 0,  0, 0, 0, 36, 0, 0, 0, 128, 255, 255};
    Chapter part;
    assert(sc.open(scene) && compile(sc, part));
    assert(part.cues.size() == 1 && part.cues[0].op == Op::Say);
    scene[32] = 8;
    part = {};
    assert(sc.open(scene) && !compile(sc, part));
    scene[32] = 36;
    scene[24] = 1;
    part = {};
    assert(sc.open(scene) && !compile(sc, part));

    filesystem::create_directories(tmp);
    auto file = tmp / "test.mpk";
    Bytes mpk(321);
    memcpy(mpk.data(), "MPK\0\0\0\2\0", 8);
    mpk[8] = mpk[73] = mpk[80] = mpk[88] = 1;
    mpk[72] = 64;
    memcpy(&mpk[96], "test.scx", 8);
    auto mount = [&]() {
        ofstream(file, ios::binary).write(reinterpret_cast<const char *>(mpk.data()), mpk.size());
        Package archive;
        return archive.mount(file.string(), "script");
    };
    assert(mount());
    mpk[76] = 1;
    assert(!mount());
    mpk[76] = 0;
    mpk[72] = 65;
    assert(!mount());
    mpk[72] = 63;
    assert(!mount());
    mpk[72] = 64;
    mpk[88] = 2;
    assert(!mount());
}

static void branches() {
    Book book;
    book.initial = 1;
    auto &part = book.story[1];
    part.lines = {"common", "one", "two", "end"};
    part.cues = {{Op::Say, 0},  {Op::Phone, 4}, {Op::Say, 1},
                 {Op::Jump, 5}, {Op::Say, 2},   {Op::Say, 3}};
    book.messages = 4;
    for (int answer : {0, 1}) {
        Player p;
        assert(p.restore(book, "", Bookmark{1}) && p.text == "common");
        assert(p.step() && p.choices.size() == 2);
        assert(p.step(answer) && p.text == (answer ? "one" : "two"));
        Player loaded;
        assert(loaded.restore(book, "", p.mark) && loaded.text == p.text);
        assert(loaded.step() && loaded.text == "end");
        assert(!loaded.step() && loaded.ended);
        p.mark.answers[0] = 2;
        assert(!Player{}.restore(book, "", p.mark));
    }
}

static void inboxReplay() {
    Book book;
    book.initial = 1;
    book.messages = 3;
    auto &part = book.story[1];
    part.lines = {"a", "b", "c"};
    part.cues = {{Op::Say, 0}, {Op::MailWork, 1421, 0}, {Op::Macro, 130},
                 {Op::Say, 1}, {Op::Expire, 0},         {Op::Say, 2}};
    book.mail.resize(3);
    book.mail[0].kind = 2;
    book.mail[0].keywords = {"answer"};
    book.mail[0].links = {1};
    book.mail[1].kind = 3;
    book.mail[1].links = {2};
    book.seeds[1] = {0, 999, 999, 999, 999};
    Player p;
    assert(p.restore(book, "", Bookmark{1}));
    assert(p.step() && p.menu == Player::Menu::Letter);
    assert(p.step(1) && p.text == "b");
    assert(p.reopen(0) && p.menu == Player::Menu::Reply && p.phone.has(0, 1));
    assert(p.step(0) && p.phone.pending[0] == 2 && p.phone.has(0, 4));
    assert(!p.reopen(0) && p.text == "c");
    Player loaded;
    assert(loaded.restore(book, "", p.mark) && loaded.phone.log == p.phone.log &&
           loaded.phone.pending == p.phone.pending && loaded.text == "c");
    auto invalid = p.mark;
    invalid.count = 3;
    assert(!loaded.restore(book, "", invalid));
    Player archived;
    assert(archived.restore(book, "", Bookmark{1}));
    assert(archived.step() && archived.step(1) && archived.step());
    assert(!archived.reopen(0) && archived.readInbox(0) && !archived.readInbox(0));
    assert(loaded.restore(book, "", archived.mark) && loaded.phone.has(0, 1) &&
           !loaded.phone.has(0, 4) && loaded.text == "c");
}

static void worldlines() {
    Book book;
    book.initial = 1;
    book.messages = 2;
    book.mail.resize(646);
    book.unreadCheck = {8, 310};
    auto &rule = book.timelines[241];
    rule.clearFrom = 297;
    rule.inspectUnread = true;
    rule.actions = {{8, 8}, {1, 0}, {1, 1}};
    auto &part = book.story[1];
    part.lines = {"before", "after"};
    part.cues = {
        {Op::MailFlag, 8},      {Op::MailFlag, 310}, {Op::MailFlag, 334}, {Op::MailFlag, 334, 1},
        {Op::Illustration, 15}, {Op::Say, 0},        {Op::Macro, 241},    {Op::Say, 1}};
    Player p;
    assert(p.restore(book, "", StoryMark{1}) && p.step());
    assert(p.phone.log == vector<u32>{1} && p.phone.has(1, 1) && p.unreadLost);
    assert(p.phone.has(334, 1) && !p.phone.has(334, 0));
    Player resumed;
    assert(resumed.restore(book, "", p.mark) && resumed.phone.log == p.phone.log &&
           !resumed.legacyMail);
    auto prior = p.mark;
    prior.line &= ~StoryMark::currentMail;
    assert(resumed.restore(book, "", prior) && resumed.legacyMail);
    assert((resumed.phone.log == vector<u32>{8, 310, 334}) && !resumed.unreadLost);
    RecordsData records;
    records.visit(p);
    records.visit(p);
    records.check();
    assert(records.countCG() == 1 && records.got(27) && !records.got(25) && !records.got(19));
    assert(p.restore(book, "", StoryMark{1}) && p.readInbox(8) && p.readInbox(310) && p.step());
    assert(!p.unreadLost);
    RecordsData migrated;
    migrated.fromPrevious(u64(31) << 48);
    assert(!migrated.got(19));
    migrated.fromPrevious(u64(1) << 53);
    assert(migrated.got(19) && !migrated.got(0) && migrated.countCG() == 0);
}

static void oldSaves() {
    Book book;
    book.initial = 1;
    book.fingerprint = 571;
    book.messages = 4;
    book.threads.resize(27);
    book.movies["imv004.bk2"] = "test";
    auto &part = book.story[1];
    part.lines = {"a", "b", "c", "d"};
    part.cues = {{Op::Say, 0},       {Op::Forum, 23, 1023}, {Op::Movie, 9, 13}, {Op::Say, 1},
                 {Op::Phone, 7, 47}, {Op::Say, 2},          {Op::Jump, 8},      {Op::Say, 3}};
    Saves v2;
    v2.fingerprint = 571;
    v2.latest.page = 5;
    v2.latest.count = 1;
    v2.latest.answers[0] = 1;
    v2.quick.page = 2;
    v2.slots[2] = v2.latest;
    v2.slots[1].page = 999999;
    StorySaves v3;
    assert(upgrade(book, v2, v3));
    assert(!v3.slots[1].page && v3.slots[2].page == v3.latest.page && v3.latest.count == 2);
    Player p;
    assert(p.restore(book, "", v3.latest) && p.text == "c" && p.boards.contains(23) &&
           p.videoLayer == 9);
    assert(p.restore(book, "", v3.quick) && p.text == "b" && p.backlog.size() == 2);
    v2.fingerprint++;
    assert(!upgrade(book, v2, v3));
}

static void deepControls(Game &game) {
    auto &book = game.arc;
    auto &p = game.player;
    game.atTitle = false;
    assert(p.restore(book, "", Bookmark{1}));
    game.automatic = 2;
    game.onPage();
    assert(!game.seen && game.automatic == 0);
    game.onPage();
    assert(game.seen);
    game.show(Panel::Settings);
    game.action(Game::SkipRead);
    assert(game.progress.skipAll);
    game.action(Game::SkipRead);
    game.show(Panel::None);
    for (int i = 0; i < 5; ++i)
        game.next();
    assert(p.backlog.size() == 6);
    auto snapshot = p.mark;
    game.show(Panel::Save);
    game.action(Game::NextSlots);
    game.action(Pc::SaveCell + 3);
    assert(game.saves.slots[11].page == snapshot.page && !game.saves.slots[2].page);
    game.show(Panel::History);
    game.action(Game::LogReturn);
    assert(p.mark.page == snapshot.page - 3 && p.backlog.size() == 3);
    game.show(Panel::Load);
    game.action(Pc::SaveCell + 3);
    assert(game.pc.question == 63 && p.mark.page == snapshot.page - 3);
    game.action(OCHA_ACT_CONFIRM); // default to cancel
    assert(game.pc.question == -1 && game.panel == Panel::Load);
    game.action(Pc::SaveCell + 3);
    game.action(OCHA_ACT_LEFT);
    game.action(OCHA_ACT_CONFIRM);
    assert(p.mark.page == snapshot.page && p.backlog.size() == 6);
    assert(p.date == 728 && Pc::calendar(p.date) == "7/28  (WED)" &&
           Pc::calendar(801) == "8/1  (SUN)");
    game.action(OCHA_ACT_SAVE);
    for (int i = 1; i < 10; ++i)
        game.action(Game::NextSlots);
    assert(game.slotPage == 5);
    game.action(Pc::SaveCell + 7);
    assert(game.markAt(47).page == snapshot.page);
    game.action(OCHA_ACT_SAVE);
    game.action(Pc::SavePage + 5);
    game.action(Pc::SaveLock + 7);
    assert(game.locked(47));
    game.action(Pc::SaveCell + 7);
    assert(game.pc.question == 78 && game.pc.overwrite == -1);
    game.action(OCHA_ACT_CONFIRM);
    game.action(Pc::LockCell);
    assert(!game.locked(47));
    // Legacy installs with data on pages 7-10 must retain access to those slots.
    game.pc.compatManual = true;
    game.action(Pc::SavePage + 9);
    game.action(Pc::SaveCell + 7);
    assert(game.markAt(79).page == snapshot.page);
    game.next();
    game.action(OCHA_ACT_SAVE);
    for (int i = 1; i < 10; ++i)
        game.action(Game::NextSlots);
    game.action(Pc::SaveCell + 7);
    assert(game.pc.overwrite == 79);
    game.action(Pc::SaveCancel);
    game.action(Close);
    assert(game.markAt(79).page == snapshot.page);
    game.action(OCHA_ACT_QSAVE);
    game.next();
    game.action(OCHA_ACT_QSAVE);
    game.action(Pc::QuickList);
    assert(game.pc.quick && game.markAt(1).page == snapshot.page + 1);
    game.action(Pc::SaveLock + 1);
    int lockedQuick = game.slotIndex(1);
    assert(game.locked(lockedQuick));
    game.action(Pc::SaveCell + 1);
    assert(game.hasPrompt());
    game.action(Pc::ConfirmYes);
    assert(game.locked(lockedQuick));
    assert(p.mark.page == snapshot.page + 1 && !game.pc.quick);
    game.action(Pc::System);
    assert(game.pc.system && game.buttons().size() == 12);
    game.action(OCHA_ACT_CONFIG);
    assert(game.panel == Panel::Settings);
    game.action(Pc::NextSetting);
    game.action(Pc::MovieVolume);
    assert(game.cinema.volume == 55);
    game.action(Pc::ResetPage);
    game.action(Pc::ConfirmYes);
    assert(game.pc.question == 55 && game.pc.settings.movie == 50);
    game.action(OCHA_ACT_CONFIRM);
    game.action(Pc::NextSetting);
    game.action(Pc::VoiceToggle);
    assert(game.pc.settings.voice[0] == 0);
    game.action(Pc::VoiceToggle);
    assert(game.pc.settings.voice[0] == 100);
    game.action(Close);
    game.action(Pc::OpenTitle);
    assert(!game.atTitle && game.pc.question == 38);
    game.action(Pc::ConfirmYes);
    assert(game.pc.splash && game.atTitle);
    game.action(OCHA_ACT_CONFIRM);
    assert(!game.pc.splash && game.buttons().size() == 5);
    game.action(Pc::Help);
    game.action(OCHA_ACT_RIGHT);
    assert(game.pc.help == 1);
    game.action(Pc::HelpBack);
    game.action(Pc::TitleExtra);
    assert(game.pc.sub == Pc::Extra);
    game.action(OCHA_ACT_BACK);
    game.action(Pc::TitleLoad);
    game.action(Pc::QuickResume);
    assert(!game.atTitle && p.mark.page == snapshot.page + 1);
    // At this point SC3 is holding the unlit phone on the right. It
    // blocks free operation until the first interactive handset window.
    auto beforePhone = p.mark;
    assert(p.handset.raised && p.handset.screen == 99 && !game.manualPhone());
    game.action(Pc::Handset);
    assert(game.pc.phone == Pc::Off);
    while (!game.manualPhone() || !p.choices.empty() || p.text.empty()) {
        assert(p.mark.page < 600);
        assert(p.step(p.choices.empty() ? -1 : 0));
    }
    game.onPage();
    game.action(Pc::Handset);
    assert(game.pc.phone == Pc::Standby);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.pc.phone == Pc::Home);
    game.action(OCHA_ACT_RIGHT);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.pc.phone == Pc::Contacts);
    game.action(OCHA_ACT_DOWN);
    assert(game.pc.address == 1);
    game.action(OCHA_ACT_BACK);
    game.action(Pc::PhoneSettings);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.tab == Game::Wallpaper && game.pc.phone == Pc::Off);
    game.action(OCHA_ACT_DOWN);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.pc.phonePopup == Pc::PickWallpaper && game.detail == -1);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.detail == 1 && game.collection.wallpaper == 0);
    game.action(OCHA_ACT_BACK);
    assert(game.detail == -1 && game.pc.phonePopup == Pc::PickWallpaper);
    game.action(OCHA_ACT_BACK);
    assert(game.tab == Game::Wallpaper && game.pc.phonePopup == Pc::NoPopup && game.pc.mobileFocus == 1);
    game.action(OCHA_ACT_BACK);
    assert(game.pc.phone == Pc::SettingsPage && game.tab == Game::Closed);
    game.action(Pc::DeviceRow + 2);
    assert(game.tab == Game::Ringtone && game.pc.sms);
    game.action(OCHA_ACT_DOWN);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.pc.phonePopup == Pc::PickTone && game.pc.settings.smsTone() == 0);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.pc.ringtoneBus >= 2 && game.pc.settings.smsTone() == 0 && game.detail==1);
    game.action(OCHA_ACT_BACK);
    assert(game.pc.ringtoneBus == -1 && game.detail==-1 && game.pc.phonePopup==Pc::NoPopup);
    game.action(OCHA_ACT_CONFIRM);
    game.action(OCHA_ACT_DOWN);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.tab == Game::Ringtone && game.pc.ringtoneBus == -1 && game.pc.phonePopup == Pc::NoPopup);
    game.action(OCHA_ACT_BACK);
    assert(game.pc.phone == Pc::SettingsPage && game.pc.settings.smsTone() == 1 && game.collection.tone == 0);
    game.action(Pc::DeviceRow + 3);
    game.action(Pc::DeviceRow + 2);
    assert(game.pc.settings.vibration(false) == 2 && game.pc.settings.vibration(true) == 0);
    game.action(Pc::DeviceRow + 4);
    game.action(Pc::DeviceRow + 3);
    assert(game.pc.settings.vibration(true) == 3 && game.pc.settings.vibration(false) == 2 && game.pc.settings.smsTone() == 1);
    game.action(Pc::DeviceRow + 1);
    assert(game.rows.front() == Settings::silentTone && game.pc.mobileFocus==1);
    game.action(OCHA_ACT_UP);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.collection.tone == Settings::silentTone && game.pc.settings.smsTone()==1);
    game.ringPhone(false);
    assert(game.pc.ringtoneBus == -1);
    game.action(OCHA_ACT_DOWN);
    game.action(OCHA_ACT_CONFIRM);
    game.action(OCHA_ACT_DOWN);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.collection.tone == 0);
    game.action(Pc::Handset);
    assert(game.pc.phone == Pc::Off && game.tab == Game::Closed);
    game.open(beforePhone);
    game.action(OCHA_ACT_CONFIG);
    game.action(Pc::NextSetting);
    assert(game.touchSetting(358, 298) && game.cinema.volume == 0);
    assert(game.touchSetting(603, 298) && game.cinema.volume == 100);
    game.action(Close);
    game.pc.settings.voice[0] = 2;
    game.applyVoice(0);
    assert(game.pc.settings.character("crs") == 0 && game.pc.settings.character("mix") == 11);
    game.pc.settings.voice[0] = 100;
    vector<Book::Edge> edges;
    Image dummy;
    assert(book.bitmapText(p.text, dummy, &edges) && !edges.empty());
    assert(p.mark.page == snapshot.page + 1);
    game.list(Game::Inbox);
    game.select(442);
    game.action(Game::Explore);
    assert(game.fileIndex == 0 && !game.pages.empty());
    game.action(Game::NextFile);
    assert(game.fileIndex == 1 && !game.pages.empty());
    game.action(Game::BackToMail);
    assert(game.fileIndex == -1 && game.detail == 442 && !game.pages.empty());
    game.select(17);
    game.action(Game::Explore);
    assert(!game.canUseFile(*game.attachment()));
    game.action(Game::BackToMail);
    game.select(508);
    game.action(Game::Explore);
    game.action(Game::NextFile);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.fileMenu && game.collection.wallpaper!=14);
    game.action(Pc::PhoneReturn);
    assert(!game.fileMenu && game.fileIndex==1);
    game.action(Pc::PhoneApply);
    game.action(OCHA_ACT_CONFIRM);
    assert(game.collection.wallpaper == 14);
    game.action(Game::BackToMail);
    game.select(607);
    game.action(Game::Explore);
    game.action(Game::NextFile);
    game.action(Game::UseFile);
    assert(game.collection.tone == 9 && game.collection.tones[9]);
    game.action(Game::BackToMail);
    game.list(Game::Forum);
    assert(game.rows.size() == 3 && game.rows[0] == 14 && game.rows[2] == 16);
    for (int i = 207; i < 218; ++i)
        game.collection.gallery[i] = 1;
    game.list(Game::Album);
    assert(game.pageSize() == 12 && game.variantAt(3) == 214 && game.variantAt(4) == -1);
    game.action(Game::Item + 3);
    assert(game.detail == 214 && game.page == 0);
    game.action(Game::NextCG);
    assert(game.detail == 215 && game.page == 0 && game.focus == 3);
    game.action(OCHA_ACT_LEFT);
    assert(game.detail == 214 && game.page == 0);
    game.action(Pc::ZoomIn);
    assert(game.pc.zoom == 1);
    game.action(Pc::NormalMode);
    assert(!game.pc.cgGuide);
    game.action(OCHA_ACT_BACK);
    game.action(Pc::AlbumPage + 6);
    assert(game.page == 6 && game.detail == -1);
    game.action(Game::Item + 7);
    assert(game.detail == -1);
    game.action(Pc::PageLater);
    assert(game.page == 0);
    for (int i = 207; i < 340; ++i)
        assert(Game::albumIndex(i) >= 0);
    assert(Game::albumIndex(207) == 0 && Game::albumIndex(331) == 10 &&
           Game::albumIndex(333) == 76 && Game::albumIndex(527) == 82);
    game.list(Game::Closed);
    game.forumPages(0);
    assert(game.pages.size()==2 && game.postPages==vector<int>({0,1}));
    assert(book.threadInk[0][0].size()==2 && book.threadInk[0][0][0].index==14);
    assert(book.threadInk[0][8][0].index==12 && book.threadInk[0][12][0].index==32);
    game.forumPages(24);
    assert(game.postPages.size() == 9 && game.pages.size()==68);
    game.list(Game::Forum);
    game.select(24);
    auto savedPage = p.mark.page;
    game.action(OCHA_ACT_RIGHT);
    assert(game.sheet==17);
    game.action(OCHA_ACT_LEFT);
    assert(game.sheet==0);
    game.action(Game::ScrollPosts);
    for (int i = 0; i < 16; ++i)
        game.tickPost(.25f);
    assert(game.scrolling && game.sheet>0 && game.postOffset<Game::postStride);
    game.action(Game::ScrollPosts);
    auto offset = game.postOffset;
    auto row = game.sheet;
    game.tickPost(.25f);
    assert(!game.scrolling && game.postOffset == offset && game.sheet==row);
    game.action(Game::ScrollPosts);
    for (int i = 0; i < 100000 && game.scrolling; ++i)
        game.tickPost(.25f);
    assert(!game.scrolling && game.sheet + 1 == int(game.pages.size()) && p.mark.page == savedPage);
    game.list(Game::Closed);
    game.slotPage = 0;
    game.collection = {};
    game.progress = {};
}

static void interfaceTest(Game &game) {
    auto &p = game.player;
    assert(p.restore(game.arc, "", Bookmark{1}));
    game.atTitle = false;
    bool sawDraft=false;
    while (p.menu != Player::Menu::Timer) {
        if (p.script==12 && p.currentLine==512 && !p.text.empty()) {
            assert(p.handset.screen==22 && p.handset.draft==8 && p.phone.draft==8);
            assert(p.holds.size()==6 && p.waitTicks()==720);
            for (unsigned i=0; i<6; ++i) {
                assert(p.holds[i].pose.draft==2+i && p.holds[i].until==120*(i+1));
                assert(!p.phone.has(2+i,0));
            }
            sawDraft=true;
        }
        assert(p.script <= 15);
        assert(p.step(p.choices.empty() ? -1 : 0));
    }
    assert(sawDraft && game.buttons().size() == 12);
    for (int trial = 0; trial < 10; ++trial) {
        for (int k : {11, 0, 1, 10})
            game.action(Game::Pad + k);
        assert(p.currentLine == 99 && p.mistakes == u32(trial + 1));
        while (p.menu != Player::Menu::Timer)
            assert(p.step());
    }
    Player retry;
    assert(retry.restore(game.arc, "", p.mark) && retry.mistakes == 10);
    for (int k : {0, 1, 10, 11})
        game.action(Game::Pad + k);
    assert(p.currentLine == 108 && (p.awards >> 47 & 1));
    while (p.menu != Player::Menu::Reply || p.replies.empty()) {
        assert(p.mark.page < 10000);
        assert(p.step(p.choices.empty() ? -1 : 0));
    }
    auto before = p.mark.page;
    auto reply = p.replies[0];
    game.action(Option);
    assert(game.composing == 0 && !p.phone.has(reply, 0));
    game.action(Game::Edit);
    assert(game.composing == -1 && before == p.mark.page);
    game.action(Option);
    game.action(Game::Send);
    assert(p.phone.has(reply, 0) && p.phone.has(reply, 1));
    game.list(Game::Sent);
    assert(find(game.rows.begin(), game.rows.end(), reply) != game.rows.end());
    game.list(Game::Inbox);
    assert(!game.rows.empty());
    game.select(game.rows.front());
    assert(!game.pages.empty());
    game.list(Game::Closed);

    // The second keyword in message 473 spans two lines. Each hit
    // rectangle needs a distinct ID and must select the same response.
    assert(p.restore(game.arc, "", Bookmark{1}));
    while (p.menu!=Player::Menu::Reply || p.target!=473) {
        assert(p.script<=20 && p.mark.page<2000);
        assert(p.step(p.choices.empty()?-1:0));
    }
    game.onPage();
    assert(p.replies.size()==3);
    set<int> controls;
    int fragment=-1;
    for (const auto &button:game.buttons()) {
        assert(controls.insert(button.command).second);
        if (button.command>=Pc::MailFragment && button.command<Pc::MailFragment+3*Game::mailLines)
            fragment=button.command;
    }
    assert(controls.contains(Option+1) && fragment>=0);
    auto original=p.mark;
    for (int command:{Option+1,fragment}) {
        game.action(command);
        assert(game.composing==1 && !p.phone.has(p.replies[1],0));
        game.action(Game::Edit);
        assert(game.composing<0 && p.mark.page==original.page && p.mark.count==original.count);
    }
}

// Run every collectible chain from fresh data through the same menus used
// by touch and keyboard. Normal lines can advance without rendering audio.
static void completion(Game &game) {
    auto &arc = game.arc;
    auto &p = game.player;
    game.records = {};
    game.progress = {};
    game.collection = {};
    set<u32> files, ends;
    auto openFile = [&](u32 id) {
        if (files.contains(id))
            return;
        auto item = game.attachment();
        if (!item)
            return;
        files.insert(id);
        auto mark = p.mark;
        game.action(Game::Explore);
        assert(game.fileIndex == 0);
        if (item->video()) {
            assert((id == 0 && game.videoLine == 0) || (id == 296 && game.videoLine == 11));
            if (id == 296) {
                game.action(OCHA_ACT_RIGHT);
                game.action(OCHA_ACT_LEFT);
                assert(game.videoLine == 11);
                for (int line = 11; line <= 112; line++) {
                    assert(game.videoLine == line);
                    game.action(OCHA_ACT_CONFIRM);
                }
            } else
                game.action(Game::BackToMail);
            assert(p.mark.page == mark.page && p.mark.count == mark.count && game.videoLine < 0);
        } else {
            for (size_t index = 0; index < item->count(); ++index) {
                if (index)
                    game.action(Game::NextFile);
                assert(game.fileIndex == int(index));
                if ((!item->images.empty() &&
                     item->images[index] + 3 < arc.wallpaperNames.size()) ||
                    !item->tones.empty())
                    game.action(Game::UseFile);
            }
            game.action(Game::BackToMail);
        }
        assert(game.fileIndex == -1);
    };
    static const map<u32, int> truePath = {{297, 1}, {301, 1}, {304, 0}, {308, 0}, {316, 0},
                                           {324, 0}, {335, 0}, {341, 0}, {344, 0}, {354, 2},
                                           {377, 0}, {381, 1}, {386, 0}};
    static const map<u32, int> bonus = {{297, 0}, {307, 1}, {418, 2}, {483, 1}, {488, 0},
                                        {550, 2}, {614, 0}, {617, 1}, {443, 1}};
    static const map<u32, int> plus = {{388, 0}, {391, 0}, {425, 0}, {429, 0}, {437, 0},
                                       {443, 0}, {504, 0}, {576, 1}, {583, 2}, {592, 1},
                                       {597, 0}, {614, 0}, {617, 2}, {625, 0}, {628, 2}};
    static const map<u32, int> last = {{592, 0}, {596, 0}, {341, 1}, {345, 2}, {359, 0}};
    static const map<u32, int> second = {{344, 2}};

    for (int route = 0; route < 9; ++route) {
        game.list(Game::Closed);
        game.open(StoryMark{1}, true);
        assert(!p.legacyMail && !game.atTitle);
        for (int steps = 0; !p.ended; ++steps) {
            assert(steps < 35000);
            if (p.filmActive()) {
                game.action(Game::SkipFilm);
                continue;
            }
            if (p.choices.empty()) {
                if (!game.records.got(24) && game.records.got(26)) {
                    game.action(Game::Tabs + int(Game::Sent));
                    assert(!game.rows.empty());
                    game.action(Game::Leave);
                }
                for (auto id : p.phone.log) {
                    if (files.contains(id) || id == p.available ||
                        arc.mail[id].attachment >= arc.attachments.size())
                        continue;
                    game.action(Game::Tabs +
                                int(arc.mail[id].incoming() ? Game::Inbox : Game::Sent));
                    auto it = find(game.rows.begin(), game.rows.end(), id);
                    assert(it != game.rows.end());
                    int pos = int(it - game.rows.begin());
                    for (int i = 0; i < pos / game.pageSize(); ++i)
                        game.action(Game::More);
                    game.action(Game::Item + pos % game.pageSize());
                    assert(game.detail == int(id));
                    openFile(id);
                    game.action(Game::Leave);
                }
                bool advanced = p.step();
                assert(advanced != p.ended);
                game.onPage();
                continue;
            }
            game.onPage();
            if (p.menu == Player::Menu::Timer) {
                if (route == 0 && p.mistakes < 10) {
                    for (int key : {11, 0, 1, 10})
                        game.action(Game::Pad + key);
                } else
                    for (int key : {0, 1, 10, 11})
                        game.action(Game::Pad + key);
                continue;
            }
            if (p.menu == Player::Menu::Reply)
                openFile(p.target);
            int pick = p.choices.empty() ? -1 : 0;
            if (p.menu == Player::Menu::Phone) {
                pick = route % 2;
                if (p.script == 123 || p.script == 138 || p.script == 153)
                    pick = (p.script == 123 && route == 0) || (p.script == 138 && route == 1) ||
                           (p.script == 153 && route == 2);
            } else if (p.menu == Player::Menu::Reply) {
                pick = int(p.replies.size());
                auto use = [&](const auto &m) {
                    if (auto it = m.find(p.target); it != m.end())
                        pick = it->second;
                };
                if (route < 3 || route > 4)
                    use(truePath);
                if (route == 3)
                    use(bonus);
                if (route == 4)
                    use(plus);
                if (route == 6)
                    use(last);
                if (route == 7)
                    use(second);
                if (route == 8 && p.target == 386)
                    pick = int(p.replies.size());
            }

            assert(pick >= 0 && size_t(pick) < p.choices.size());
            game.action(Option + pick);
            if (game.composing >= 0)
                game.action(Game::Send);
            if (game.readingMail) {
                openFile(p.phone.last);
                game.action(Game::ContinueMail);
            }
        }
        assert(p.ended);
        ends.insert(p.script);
        cout << "Collection pass " << route << " ending " << p.script << " CG "
             << game.records.countCG() << " achievements " << game.records.countAwards() << endl;
    }
    assert(ends.size() == 6 && game.hasBonus());
    assert(files.contains(0) && files.contains(296));
    assert(game.records.countCG() == 108 && !game.records.got(23));
    game.open(StoryMark{1}, true);
    while (p.filmActive())
        game.action(Game::SkipFilm);
    game.action(Game::Tabs);
    assert(game.rows.back() == 645 && game.unread(645));
    int pos = int(game.rows.size()) - 1;
    for (int i = 0; i < pos / game.pageSize(); ++i)
        game.action(Game::More);
    game.action(Game::Item + pos % game.pageSize());
    assert(!game.unread(645));
    openFile(645);
    game.action(Game::Tabs + int(Game::Album));
    assert(game.rows.back() == Game::albumMail + 15);
    game.action(Game::Tabs + int(Game::Records));
    assert(game.rows.size() == 48);
    cout << "Opened " << files.size() << " mail attachments. CG " << game.records.countCG()
         << " / 109, achievements " << game.records.countAwards() << " / 42" << endl;
    for (u32 i = 0; i < 42; ++i)
        if (!game.records.got(i))
            cerr << "Missing " << i << endl;
    assert(files.size() == arc.attachments.size() && files.contains(50));
    assert(game.records.pictures == 65535);
    assert(game.records.countCG() == 109 && game.records.earned == RecordsData::all);
    assert(count(game.collection.tips.begin(), game.collection.tips.end(), u8(1)) == 224);
    assert(count(game.progress.boards.begin(), game.progress.boards.end(), u8(1)) == 27);
}

static void regression(const string &folder) {
    Game game;
    auto &book = game.arc;
    for (string name : {"script", "bg", "chara", "system", "bgm", "voice", "se"})
        assert(book.mount(folder + "/" + name + ".mpk", name));
    if (!book.loadStory()) {
        cerr << book.error << endl;
        abort();
    }
    assert(book.loadFont());
    auto manual = filesystem::path(folder) / "manual.mpk";
    if (filesystem::exists(manual)) {
        auto fingerprint = book.fingerprint;
        assert(book.mount(manual.string(), "manual") && book.fingerprint == fingerprint);
        Image page;
        for (u32 i : {0, 1})
            assert(loadImage(book, "manual/" + to_string(i), page) && page.w == 1920 &&
                   page.h == 1080);
    }
    assert(book.messages == 32317 && book.story.size() == 176);
    // Check source text through the actual bitmap font. Parsed data alone
    // cannot tell whether a ruby pair or a wrapping boundary draws correctly.
    Image rendered;
    auto draw = [&](const string &s) { assert(s.empty() || book.bitmapText(s, rendered)); };
    for (const auto &entry : book.story)
        for (const auto &s : entry.second.lines)
            draw(s);
    for (const auto &mail : book.mail) {
        draw(mail.subject);
        draw(mail.contact);
        for (const auto &s : Game::paginate(mail.body, 33))
            draw(s);
        for (const auto &s : mail.keywords)
            draw(s);
    }
    for (u32 i = 0; i < book.threads.size(); ++i) {
        game.forumPages(i);
        for (const auto &s : game.pages)
            draw(s);
    }
    for (const auto &tip : book.tips) {
        draw(tip.title);
        for (const auto &s : Game::paginate(tip.body, 33))
            draw(s);
    }
    Player start;
    Image image;
    assert(start.restore(book, "", Bookmark{1}));
    assert(book.mail.size() == 646 && book.tips.size() == 224 && book.threads.size() == 27);
    assert(book.mail[297].keywords.size() == 3 && book.mail[297].links[1] == 299);
    assert(start.scene.voice == "voice/4937" && start.scene.background == "bg/59");
    assert(start.handset.raised && start.handset.screen == 99 && start.lensTicks == 128);
    assert(!book.mobileText[0].empty() && !book.mobileText[81].empty() && book.contacts.size() == 13);
    assert(!Game::letterLayout(book.mail[297]).empty());
    for (const auto &letter : book.mail) {
        assert(letter.keywordOffsets.size() == letter.keywords.size());
        auto lines = Game::letterLayout(letter);
        vector<string> keys(letter.keywords.size());
        for (auto &row : lines)
            for (auto &chunk : row)
                if (chunk.key >= 0)
                    keys.at(chunk.key) += chunk.text;
        assert(keys == letter.keywords);
    }
    assert(book.bitmapText(start.text, image) && image.h > 48);
    assert(loadImage(book, start.scene.background, image) && image.w == 1920);
    for (int i = 0; i < 4; ++i)
        assert(start.step());
    assert(start.scene.sprites.at(0).file == "actor/132/4" && start.handset.raised && !start.lensTicks);
    assert(loadImage(book, start.scene.sprites.at(0).file, image));
    assert(any_of(image.rgba.begin(), image.rgba.end(), [](u32 c) { return c >> 24; }));
    assert(loadImage(book, "title", image) && image.w == 1920);
    for (int id = 0; id < 19; ++id)
        assert(loadImage(book, "wall/" + to_string(id), image) && image.w == 414 && image.h == 476);
    assert(!loadImage(book, "wall/19", image));
    assert(book.contacts.size() == 13 && book.tones.size() == 11);
    assert(book.attachments.size() == 22);
    set<u32> pictures, tones, articles;
    for (auto &a : book.attachments) {
        pictures.insert(a.images.begin(), a.images.end());
        tones.insert(a.tones.begin(), a.tones.end());
        articles.insert(a.articles.begin(), a.articles.end());
    }
    assert(pictures.size() == 16 && tones.size() == 4 && articles.size() == 13);
    for (auto id : pictures)
        assert(loadImage(book, "attachment/" + to_string(id), image) && image.w == 680 &&
               image.h == 768);
    for (u32 id = 0; id < 6; ++id)
        assert(loadImage(book, "ending/" + to_string(id), image) && image.h == 168);
    assert(loadImage(book, "dialogue", image) && image.w == 1920);
    assert(loadImage(book, "thumb/207", image) && image.w == 320 && image.h == 180);
    assert(!loadImage(book, "attachment/16", image));
    assert(book.bitmapText(string("\x09\x81\0\x0a\x81\x01\x0b", 7), image) && image.h == 72);
    deepControls(game);
    interfaceTest(game);
    auto movies = filesystem::path(folder) / "movie/1280x720";
    if (!filesystem::is_directory(movies))
        movies = filesystem::path(folder) / "movie/1920x1080";
    if (filesystem::is_directory(movies)) {
        for (auto &file : filesystem::directory_iterator(movies))
            if (lower(file.path().extension().string()) == ".bk2")
                book.movies[lower(file.path().filename().string())] = file.path().string();
        assert(book.movies.size() == 37);
        Player intro;
        assert(intro.restore(book, "", Bookmark{1}) && intro.film == 34);
        assert(intro.step() && intro.film == 35);
        assert(Player{}.restore(book, "", intro.mark));
        assert(intro.step() && !intro.filmActive() && !intro.text.empty());
    }
    set<u32> endings, visited, clips, unlocked, boards, layers;
    for (int pass = 0; pass < 7; ++pass) {
        int route = min(pass, 5);
        Player p;
        Bookmark old{};
        assert(p.restore(book, "", Bookmark{1}));
        if (pass == 6)
            p.legacyMail = true;
        do {
            assert(p.mark.page < 35000);
            if (p.videoLayer != Player::empty)
                layers.insert(p.videoLayer);
            if (p.filmActive()) {
                clips.insert(p.film);
                assert(!book.film(p.film).empty());
                if (!p.step())
                    break;
                continue;
            }
            if (!p.text.empty())
                visited.insert(p.script);
            if (p.choices.empty()) {
                assert(!p.text.empty());
                for (auto &audio : {p.scene.music, p.scene.voice, p.scene.effect})
                    if (!audio.empty())
                        assert(book.find(audio + ".ogg"));
                for (auto &audio : p.effects)
                    if (!audio.empty())
                        assert(book.find(audio + ".ogg"));
                if (!p.step())
                    break;
                continue;
            }
            assert(p.choices.size() >= 1);
            int choice = 0;
            if (p.menu == Player::Menu::Phone) {
                choice = route % 2;
                if (p.script == 123 || p.script == 138 || p.script == 153)
                    choice = (p.script == 123 && route == 0) || (p.script == 138 && route == 1) ||
                             (p.script == 153 && route == 2);
            } else if (p.menu == Player::Menu::Letter) {
                choice = route == 3;
            } else if (p.menu == Player::Menu::Reply) {
                static const map<u32, int> words = {
                    {297, 1}, {301, 1}, {304, 0}, {308, 0}, {316, 0}, {324, 0}, {335, 0},
                    {341, 0}, {344, 0}, {354, 2}, {377, 0}, {381, 1}, {386, 0}};
                auto word = words.find(p.target);
                choice = word == words.end() || (route == 4 && p.target == 386)
                             ? int(p.replies.size())
                             : word->second;
                if (route == 5 && p.target == 354) {
                    Player resumed;
                    assert(resumed.restore(book, "", p.mark) && resumed.phone.log == p.phone.log &&
                           resumed.phone.pending == p.phone.pending &&
                           resumed.replies == p.replies);
                }
            }
            if (!(p.menu == Player::Menu::Forum && p.flag >= 1023 && p.flag <= 1026)) {
                assert(old.count < old.answers.size());
                old.answers[old.count++] = u8(choice);
            }
            if (!p.step(choice))
                break;
        } while (true);
        assert(p.ended);
        boards.insert(p.boards.begin(), p.boards.end());
        unlocked.insert(p.unlocked.begin(), p.unlocked.end());
        if (route >= 4) {
            assert(p.phone.has(386, 1) && p.phone.has(386, 4) == (route == 5));
            assert(p.script == (route == 5 ? 187u : 179u));
        }
        endings.insert(p.script);
        cout << "Last script " << book.scripts.at(p.script) << " at page " << p.mark.page << endl;
        if (route == 5) {
            Player loaded;
            assert(loaded.restore(book, "", p.mark) && loaded.script == p.script);
            assert(loaded.backlog.size() == 200);
            assert(loaded.legacyMail == (pass == 6));
            if (pass != 6)
                continue;
            old.page = p.mark.page - 4 + p.legacyMovies;
            assert(loaded.restore(book, "", old) && loaded.script == p.script &&
                   loaded.phone.state == p.phone.state && loaded.mark.page == p.mark.page &&
                   loaded.mark.count == p.mark.count);
        }
    }
    assert((endings == set<u32>{125, 141, 155, 176, 179, 187}));
    assert(visited.size() == 175);
    assert(unlocked.size() == book.tips.size());
    assert(boards.size() == 14 && boards.contains(23) && boards.contains(26));
    cout << unlocked.size() << " script-driven TIPS" << endl;
    if (!book.movies.empty()) {
        for (auto id : layers)
            cout << "Layer " << id << endl;
        for (u32 id : {6, 9, 23, 28})
            assert(layers.contains(id));
        cout << "Movie IDs ";
        for (u32 id : clips)
            cout << id << " ";
        cout << endl;
        for (u32 id : {1, 2, 3, 4, 5, 25, 26, 32, 34, 35, 36})
            assert(clips.contains(id));
    }
    cout << visited.size() << " scripts with visible pages" << endl;
    completion(game);
}

int main(int argc, char **argv) {
    assert(argc >= 2);
    formats(argv[1]);
    branches();
    inboxReplay();
    worldlines();
    oldSaves();
    if (argc == 3)
        regression(argv[2]);
    cout << "MAGES MPK, SC3, route and bookmark checks passed" << endl;
}
