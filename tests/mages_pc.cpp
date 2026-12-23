// Offscreen PC-layout and decoder regression. Usage: mages_pc USRDIR OUTPUT MEDIA [VORBIS]
#ifdef _WIN32
#define NOMINMAX
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#else
#include <dlfcn.h>
#endif
#include <set>
#include "game.hpp"
#include <iostream>
#include <cassert>
using namespace ocha::mages;
using namespace std;
#ifdef _WIN32
static auto load(const char *path) { return LoadLibraryW(filesystem::path(path).c_str()); }
static auto symbol(HMODULE library, const char *name) { return GetProcAddress(library, name); }
#else
static auto load(const char *path) { return dlopen(path, RTLD_NOW|RTLD_LOCAL); }
static auto symbol(void *library, const char *name) { return dlsym(library, name); }
#endif
string output;
void validate(const vector<Button> &items) {
    set<int> ids;
    for (auto &b : items) {
        if (b.label.empty()) continue;
        if (b.command <= 0 || !ids.insert(b.command).second || b.label.size() > 1024) {
            cerr<<"Invalid control "<< b.command << " " << b.label << endl;
            abort();
        }
    }
    assert(ids.size()<=OCHA_MAX_CONTROLS);
}
Game game;
Book &arc=game.arc;
Stage &stage=game.stage;
void capture(u32 i){
 glFinish();
 vector<u32> pixels(1280*720);
 glReadPixels(0,0,1280,720,GL_RGBA,GL_UNSIGNED_BYTE,pixels.data());
 auto f=fopen((output+"/shot"+to_string(i)+".bmp").c_str(),"wb");
 assert(f); assert(glGetError()==GL_NO_ERROR); fwrite("BM",1,2,f); u32 fields[]={54+1280*720*4,0,54,40,1280,720,0x200001,0,0,0,0,0,0};
 fwrite(fields,1,52,f);
 for(auto &v:pixels)v=(v&0xff00ff00)|((v&255)<<16)|((v>>16)&255);
 fwrite(pixels.data(),4,pixels.size(),f);fclose(f);
 stage.endFrame();
}
int main(int argc,char **argv){
 assert(argc==4||argc==5);
 string dir=argv[1];output=argv[2];filesystem::create_directories(output);
 for(string k: {"script","bg","chara","system","bgm","se","voice","manual"})assert(arc.mount(dir+"/"+k+".mpk",k));
 if(filesystem::exists(dir+"/mask.mpk")) assert(arc.mount(dir+"/mask.mpk","mask"));
 assert(arc.loadStory()&&arc.loadFont());
 assert(stage.attachWindow((void*)1,1280,720));


 for(auto &file:filesystem::directory_iterator(dir+(filesystem::exists(dir+"/movie/1280x720")?"/movie/1280x720":"/movie/1920x1080")))
  arc.movies[lower(file.path().filename().string())]=file.path().string();
 auto lib=load(argv[3]);assert(lib);
 auto &cinema=game.cinema;
 cinema.open=(decltype(cinema.open))symbol(lib,"ocha_media_open");
 cinema.next=(decltype(cinema.next))symbol(lib,"ocha_media_next");
 cinema.close=(decltype(cinema.close))symbol(lib,"ocha_media_close");
 assert(cinema.open&&cinema.next&&cinema.close);
 bool playing=false;
 auto show=[&](float dt=.03333f){
  assert(!game.customFrame(dt,playing));assert(stage.beginFrame());assert(game.customScreen());
  game.extraDisplay();auto b=game.buttons();validate(b);
  for(int k=0;k<int(b.size());k++)game.drawButton(b[k],b[k].active||(k==game.focus&&(game.atTitle||game.panel!=Panel::None||b[k].command>=Option)));
 };
 game.beginStartup();assert(game.pc.intro==Pc::Reading);game.pc.intro=Pc::Creating;show();capture(1600);game.action(Pc::SkipStartup);show();capture(1601);
 game.action(Pc::SkipStartup); game.pc.introTick=38;show();capture(1602);
 game.action(OCHA_ACT_SKIP);assert(game.pc.intro==Pc::Ready);
 for(int i=0;i<10;i++){show();stage.endFrame();}
 show();assert(playing && cinema.texture); capture(1500);
 // Exercise fully composited Bink frames and opaque prologue playback.
 auto reel=[&](int movie,int index,u32 shot) {
   cinema.stop(stage);
   assert(stage.beginFrame());
   auto paint=[&](float dt){
     if(movie==37)stage.picture(arc,"title");
     assert(cinema.show(stage,arc.film(movie),dt,true,false));
   };
   paint(0);
   assert(cinema.texture && cinema.pictureTime==0);
   if (movie==35) {
     assert(cinema.queued>=35000 && cinema.queued<=Cinema::audioLimit);
     cinema.pause(true);paint(.1f);
     assert(cinema.clock==0 && cinema.pictureTime==0);
     cinema.pause(false);
     cinema.suspend(true);paint(.1f);assert(cinema.clock==0);cinema.suspend(false);
   }
   int ticks=0;
   double interval=movie==7?1001./30000:movie==10?166833./5000000:1./30;
   double to=index*interval+.001;
   while(cinema.clock+.0001<to && ticks++<70)paint(float(min(.14,to-cinema.clock)));
   assert(cinema.texture && !cinema.finished);
   assert(abs(cinema.pictureTime-index*interval)<.002);
   assert(cinema.queued<Cinema::audioLimit);
   if(movie==37)game.titleMenu();
   capture(shot);
   cinema.stop(stage);
 };
 reel(35,50,1930);reel(35,110,1931);
 reel(10,18,1940);reel(10,122,1941);
 reel(7,29,1942);reel(7,45,1943);reel(7,85,1944);reel(7,123,1945);
 game.action(OCHA_ACT_CONFIRM);
 for(int k=0;k<11;++k){show();stage.endFrame();}show();capture(1501);
 reel(37,178,1932);
 game.action(Pc::TitleExtra);show();capture(1502);game.action(OCHA_ACT_BACK);
 game.pc.history.seconds=20;game.list(Game::Records);show();capture(1603);game.list(Game::Tips);show();capture(1604);game.list(Game::Closed);
 game.action(OCHA_ACT_LOAD);show();capture(1605);game.action(Close);
 game.action(OCHA_ACT_CONFIG);show();capture(1503);
 game.action(Pc::NextSetting);game.pc.pageTurn=0;show();capture(1504);
 game.action(Pc::NextSetting);game.pc.pageTurn=0;show();capture(1505);game.action(Pc::ResetPage);show();capture(1614);game.action(Pc::ConfirmNo);game.action(Close);
 game.action(Pc::Help);show();capture(1506);game.action(OCHA_ACT_BACK);
 show();string bmp;assert(game.writeScreenshot(output,bmp));
 assert(filesystem::file_size(output+"/"+bmp)==54+1280*720*4);stage.endFrame();
 game.action(Pc::ExitGame);show();capture(1615);game.action(Pc::ConfirmNo);
 game.action(Pc::TitleExtra);game.collection.music.fill(1);game.collection.films.fill(1);
 game.list(Game::Music);show();capture(1620);game.action(Game::Item+4);show();capture(1621);
 game.action(Pc::NormalMode);game.action(Pc::PageLater);game.action(Pc::PageLater);show();capture(1622);
 game.list(Game::Movies);show();capture(1623);game.action(Pc::PageLater);show();capture(1624);
 game.list(Game::Closed);
 auto &p=game.player;
 game.atTitle=false;
 assert(p.restore(arc,"",Bookmark{1}));
 for(int k=0;k<8;++k){if(!p.filmActive()){game.onPage();game.pc.revealed=true;
   if(k==2){
    assert(p.lensTicks==128&&game.pc.lensLeft==128&&p.handset.raised);
    for(int v:{180,164,140,116}){
      game.pc.lensLeft=float(v)*128/255+1.9998f;
      show();capture(1700+v);
    }
    game.finishLens();
   }
   show();capture(1630+k);if(k==3||k==6){game.action(OCHA_ACT_LOG);show();capture(1640+k);game.action(Close);}if(k==6){game.action(Pc::System);show();capture(1647);
game.action(OCHA_ACT_SAVE);show();capture(1650);assert(game.panel==Panel::Save);
game.action(Pc::SaveCell);assert(game.panel==Panel::Save&&game.pc.saveTick>0);
arc.previewDir=output+"/pc-shots";filesystem::create_directories(arc.previewDir);
auto &stamp=game.pc.history.cells[0];stamp.date=20261223;stamp.minute=906+(13<<16);stamp.elapsed=72;
assert(stage.beginFrame());stage.scene(arc,p,game.previous,1);game.scriptedPhone();
auto thumb=make_unique<PcPicture>();thumb->signature=stamp.signature;thumb->revision=stamp.revision;
assert(thumb->capture(stage));stage.endFrame();
assert(ocha::runtime::writeSaveFile(arc.previewDir.c_str(),PcPicture::file(0).c_str(),thumb.get(),sizeof *thumb));
show();capture(1651);game.pc.saveTick=0;show();capture(1652);
game.action(Pc::LockCell);show();capture(1653);game.action(Pc::LockCell);
game.action(Close);assert(game.pc.system&&game.focus==3);show();capture(1648);
game.action(Pc::HideSystem);
game.action(OCHA_ACT_LOAD);show();capture(1654);game.action(Pc::SaveCell);show();capture(1655);
game.action(OCHA_ACT_LEFT);show();capture(1656);
game.action(Pc::ConfirmNo);game.action(Close);
}}assert(p.step());}
 assert(p.restore(arc,"",Bookmark{1}));
for(int i=0;i<650&&(!game.manualPhone()||p.text.empty()||!p.choices.empty()||p.currentLine<374);++i) {
 if(p.currentLine==349 && !p.text.empty()) {
   game.onPage();if(game.entering())game.finishLens();game.pc.revealed=true;
   show();capture(1660);
   game.action(Pc::Handset);assert(game.pc.phone==Pc::Off);
 }
 assert(p.step(p.choices.empty()?-1:0));
}
assert(game.manualPhone()&&p.handset.scripted);
game.onPage();if(game.entering())game.finishLens();game.pc.revealed=true;
game.pc.tipSeconds=0;game.pc.quickTick=0;show();capture(1678);game.action(Pc::Handset);assert(game.pc.phone==Pc::Standby);
for(int i=0;i<8;++i){show();capture(1670+i);}
game.action(OCHA_ACT_CONFIRM);show();capture(1661);
game.action(OCHA_ACT_RIGHT);show();capture(1680);
game.action(OCHA_ACT_DOWN);show();capture(1681);
game.action(Pc::BookList);show();capture(1662);
game.action(OCHA_ACT_DOWN);game.action(OCHA_ACT_CONFIRM);show();capture(1663);
game.action(Pc::PhoneSettings);show();capture(1664);
game.action(OCHA_ACT_CONFIRM);show();capture(1665);
game.action(OCHA_ACT_DOWN);show();capture(1682);
game.action(OCHA_ACT_CONFIRM);show();capture(1683);
game.action(OCHA_ACT_CONFIRM);show();capture(1666);
game.action(OCHA_ACT_BACK);game.action(OCHA_ACT_DOWN);show();capture(1684);
game.action(OCHA_ACT_CONFIRM);show();capture(1685);
game.pc.toastTime=0;show();capture(1686);
game.action(OCHA_ACT_BACK);
game.action(Pc::DeviceRow+1);show();capture(1667);
game.action(OCHA_ACT_DOWN);show();capture(1687);
game.action(OCHA_ACT_CONFIRM);show();capture(1688);
game.action(OCHA_ACT_CONFIRM);show();capture(1689);
game.action(OCHA_ACT_BACK);show();capture(1690);
game.action(OCHA_ACT_BACK);game.action(Pc::DeviceRow+3);show();capture(1668);
game.action(Pc::Handset);game.action(Pc::Handset);game.pc.opening=1;
game.action(OCHA_ACT_CONFIRM);game.action(OCHA_ACT_CONFIRM);
assert(game.pc.phone==Pc::MailPage);show();capture(1691);
game.action(OCHA_ACT_CONFIRM);assert(game.tab==Game::Inbox);show();capture(1669);
game.action(OCHA_ACT_CONFIRM);assert(game.detail>=0);show();capture(1692);
game.action(OCHA_ACT_CONFIRM);assert(game.pc.phonePopup==Pc::OpenAttachment);show();capture(1693);
game.action(OCHA_ACT_CONFIRM);assert(game.fileIndex==0);show();capture(1694);
for(int i=0;i<6;++i){show(.15f);stage.endFrame();}show(.069f);capture(1695);
game.action(OCHA_ACT_BACK);game.action(Pc::Handset);
game.collection.wallpaper=0;
game.list(Game::Closed);
assert(p.restore(arc,"",Bookmark{1}));
bool sawLayer=false,ruby=false;
 for(int i=0;i<1200;i++){
  if(p.script>12)break;
  if(p.videoLayer==23 && !p.text.empty() && !sawLayer){
    sawLayer=true;game.onPage();
    for(int k=0;k<5;k++){show();stage.endFrame();}
    show();assert(cinema.texture && cinema.route==arc.film(23));capture(1302);
  }
  for(size_t t=0;t<p.text.size()&&!ruby;t+=u8(p.text[t])>=128||p.text[t]==4?2:1){
   if(p.text[t]==9){
    game.onPage();if(game.entering())game.finishLens();game.pc.revealed=true;show();capture(1507);
    game.action(Pc::System);show();capture(1508);
    game.action(OCHA_ACT_SAVE);game.action(Pc::SaveCell);
    game.action(OCHA_ACT_LOAD);show();capture(1509);game.action(Pc::SaveCell);show();capture(1606);game.action(Pc::ConfirmNo);game.action(Close);
    game.action(Pc::OpenTitle);show();capture(1607);game.action(Pc::ConfirmNo);
    game.action(OCHA_ACT_LOG);show();capture(1510);game.action(Close);
    game.action(Pc::Handset);for(int k=0;k<7;++k){show();stage.endFrame();}show();capture(1511);
    game.action(Pc::BookList);show();capture(1512);game.action(Pc::Handset);game.pc.revealed=false;game.pc.letterTime=0;for(int k=0;k<12;++k){show();stage.endFrame();}show();capture(1513);
    ruby=true;
   }
  }
  if(sawLayer&&ruby)break;
  if(!p.step(p.choices.empty()?-1:0))break;
 }
 assert(ruby&&sawLayer);
 cinema.stop(stage);game.playingLayer=false;
 for(int i=207;i<219;i++)game.collection.gallery[i]=1;
 game.list(Game::Album);game.onPage();if(game.entering())game.finishLens();
 assert(stage.beginFrame());assert(game.customScreen());capture(1303);
 for(int i=207;i<340;i++)game.collection.gallery[i]=1;
 game.list(Game::Album);show();capture(1610);
 game.action(Game::Item+3);show();capture(1611);
 game.action(Pc::ZoomIn);game.action(Pc::NormalMode);show();capture(1612);game.action(OCHA_ACT_BACK);
 game.action(Pc::AlbumPage+6);show();capture(1613);
 for(int id:{0,296,645}){
   game.list(Game::Inbox);game.select(id);game.action(Game::Explore);assert(game.fileIndex==0);
   if(id==296){
    for(int k=0;k<18;++k)game.action(Game::MoreText);
    assert(game.videoLine==29);
   }
   show();if(id==0)assert(cinema.texture&&cinema.route==arc.film(6));
   capture(1400+id);
   game.action(Game::BackToMail);
 }
 for (int id:{391,442,607}) {
   game.list(Game::Inbox);game.select(id);game.action(Game::Explore);
   assert(game.fileIndex==0);show();capture(8100+id);
   game.action(OCHA_ACT_RIGHT);assert(game.fileIndex==1);show();capture(8800+id);
   if (id!=442) {
      game.action(OCHA_ACT_CONFIRM);assert(game.fileMenu);show();capture(9600+id);
      game.action(OCHA_ACT_CONFIRM);assert(!game.fileMenu);show();capture(11000+id);
   }
   game.action(Game::BackToMail);assert(game.fileIndex<0);
 }
 game.list(Game::Album);
 game.select(527);
 show();capture(1450);
 game.list(Game::Forum);game.select(24);game.action(Game::ScrollPosts);
 for(int k=0;k<31;++k)game.tickPost(.25f);
 show();assert(game.scrolling&&playing);capture(1451);
 game.list(Game::Closed);
 assert(p.restore(arc,"",Bookmark{1}));
game.collection.tips.fill(0);
game.pc.recentTips.clear();
game.pc.reset();
set<int> sceneLines{4,8,10,11,20,32,35,45,50,59,75,97,99,104,107,108,119,120,143,144,146,148,156,161,164,165,171,173,183,185,187,189,190,196,204,207,209,210,212,216,217,218,227,230,239,250,252,255,270,282,300,319,332,341,342,344,349,350,351,352,353,354,355,360,361,362,371,373,374,438,502,512,528};
int tipsCaptured=0;
game.pc.enqueueNotice(36);game.pc.enqueueNotice(158);
assert(game.pc.noticeTip==36);
game.pc.nextNotice();assert(game.pc.noticeTip==158);
game.pc.nextNotice();assert(!game.pc.tipSeconds);
game.pc.quickTick=0;
for(int page=0;page<650 && p.script==12;++page) {
 if(!p.text.empty() && (sceneLines.contains(p.currentLine)||p.latestTip<arc.tips.size())){
   if (p.latestTip<arc.tips.size() && p.currentLine!=165 && p.currentLine!=232)
       game.pc.nextNotice();
   if (p.currentLine==232) game.pc.nextNotice();
   if (p.currentLine==341) game.pc.nextNotice();
   game.fade=p.scene.duration()?0.f:1.f;
   stage.captured=false;
   game.onPage(); game.pc.revealed=true;
   if (p.currentLine==4) {
       assert(game.entering()&&p.scene.fadeMs==266);
       show(0);capture(1920);
       game.fade=.875f;game.pc.cueTime=14;
       show(0);capture(1921);
   }
   if (p.currentLine==374) {
       assert(p.transition.cover==32&&p.transition.reveal==32&&p.waitTicks()==48);
       int k=0;
       for(float t:{29.f,53.f,95.f}) {
           game.pc.cueTime=t;show(0);capture(1937+k++);
       }
   }
   if (p.currentLine==32) {
       assert(p.transition.cover==32&&p.transition.reveal==32&&p.waitTicks()==48);
       int k=0;
       for(float t:{16.f,48.f,96.f}){
           game.pc.cueTime=t;
           show(0);capture(1922+k++);
       }
   }
   if(p.currentLine==342||p.currentLine==344||p.currentLine==239) {
       assert(game.entering()&&p.transition.ticks);
       game.pc.cueTime=p.transition.ticks*.5f;game.fade=.5f;
       show(0);capture(p.currentLine==239?1925:p.currentLine==342?1926:1927);
       if(arc.find("mask/2"))assert(game.wipeProgram && stage.captured);
   }
   if(p.currentLine==99)assert(p.transition.quake==24);
   cout<<"line "<<p.currentLine<<" bg="<<p.scene.background;
   for(auto &[slot,s]:p.scene.sprites)
     cout<<"("<<slot<<":"<<s.file<<" x"<<s.x<<" y"<<s.y<<" "<<s.width<<")";
   cout<<" tip "<<game.pc.noticeTip<<endl;
   if (p.currentLine >= 349 && p.currentLine <= 375) {
       if (p.currentLine==355)assert(p.waitTicks()==180&&p.handset.closeup&&p.videoLayer==6);
       if (p.currentLine==361)assert(!p.handset.closeup&&p.waitTicks()==210);
       cout << "wait " << p.currentLine << " = " << p.waitTicks() << endl;
       auto clock=game.pc.clock;
       if(p.currentLine==355) {
           show(0);stage.endFrame();
           show(.1003f);capture(1933);
           show(.06676f);capture(1934);
           show(.09997f);stage.endFrame();
           show(.1004f);capture(1935);
           game.finishLens();show(0);capture(1936);game.pc.cueTime=0;
       }
       for (int i=0;i<int(p.holds.size());++i) {
           if(p.currentLine==362)game.pc.clock=.03334f;
           game.pc.cueTime=float(i?p.holds[i-1].until:0);
           show();capture(3000+p.currentLine*10+i);
       }
       game.pc.clock=clock;
   }
   if (p.currentLine==512) {
       assert(p.holds.size()==6 && p.waitTicks()==720);
       for(int j=0;j<6;++j) {
           game.pc.cueTime=120.f*j;
           assert(game.currentPhone().draft==unsigned(2+j));
           show(0);capture(1950+j);
       }
   }
   if(game.entering()) game.finishLens();
   game.fade=1;
   if(p.currentLine>=340) game.pc.tipSeconds=0;
   if(p.currentLine==351) game.pc.clock=1.98f;
   if(p.currentLine==350) game.pc.clock=.13334f;
   show();capture(2000+p.currentLine);
   if (p.currentLine==227 || p.currentLine==252 || p.currentLine==438) {
       game.pc.force=true;game.automatic=2;
       show(0);capture(7000+p.currentLine);
       game.automatic=0;game.pc.force=false;
   }
   if(p.latestTip<arc.tips.size()&&tipsCaptured<6){show();capture(1900+tipsCaptured++);}
 }
 game.previous=p.scene;
 if(!p.step(p.choices.empty()?-1:0))break;
}
 // Keep original SC3 page IDs for the first branch, microwave timer,
 // manual replies and both flavors of @channel display.
 assert(p.restore(arc,"",Bookmark{1}));
 game.pc.reset();
 game.atTitle=false;
 game.collection.tips.fill(0);
 game.pc.recentTips.clear();
 game.pc.settings.autoSave=0;
 game.pc.settings.textSpeed=10;
 game.pc.settings.tips=1;
 set<unsigned> milestones{535,602,651,688,867,868,869,881,882,958,959,960,1502,1503,1625,1651,1652,1653,1654,1655,1656,1657,1693,1912,2119,2222,2223};
 for (int i=0;i<2240 && !milestones.empty();++i) {
    unsigned page=p.mark.page;
    if (milestones.erase(page)) {
        stage.captured=false;
        game.fade=1;game.elapsed=1000;
        game.onPage();
        if (game.entering()) game.finishLens();
        game.pc.clock=0;
        game.pc.revealed=true;
        game.pc.tipSeconds=game.pc.quickTick=0;
        if(page==602 || page==651 || page==688) {
           game.pc.enqueueNotice(page==602?50:page==651?75:69);
           if (page==602)game.pc.quickTick=1.5;
        }
        if(page==651) {game.automatic=2;game.pc.force=true;}
        show(0);capture(3000+page);
        game.automatic=0;game.pc.force=false;
        if (page==959 || page==1502) {
            game.action(Pc::Handset);
            game.pc.opening=1;show(0);capture(6000+page);
        }
        if (page==960 || page==1625) {
            game.action(Option+1);assert(game.composing==1);
            show(0);capture(6000+page);
            game.action(Game::Edit);assert(game.composing<0);
        }
        if (page==882) {
            for(int digit:{0,1,10})game.action(Game::Pad+digit);
            assert(game.digits=="120");
            show(0);capture(6000+page);
        }
        if(page==1653 || page==2223) {
            assert(game.inForum());
            game.action(Game::NextPost);
            show(0);capture(6000+page);
        }
    }
    game.previous=p.scene;
    if (!p.step(p.choices.empty()?-1:0))break;
 }
 assert(milestones.empty());
 cinema.stop(stage);
 game.releaseEffects();
 stage.clear();
 if(argc==5){auto &mix=game.sound;
auto &v=mix.lib;
auto dll=load(argv[4]);assert(dll);
#define VORBIS_SYMBOL(field,target) v.field=reinterpret_cast<decltype(v.field)>(symbol(dll,"stb_vorbis_" #target));assert(v.field)
VORBIS_SYMBOL(open,open_memory);
VORBIS_SYMBOL(info,get_info);
VORBIS_SYMBOL(rewind,seek_start);
VORBIS_SYMBOL(samples,get_samples_float_interleaved);
VORBIS_SYMBOL(close,close);
mix.playing=true;
game.collection.music.fill(1);game.list(Game::Music);
auto decode=[&](int bus,bool full){
 auto &track=mix.tracks[bus];
 assert(track && track->ogg);
 int blocks=0;double energy=0;
 while(track&&blocks<(full?30000:120)){
  float pcm[1920]{};
  if(!track->mix(pcm,960,1)) track.reset();
  ++blocks;
  for(auto k:pcm){assert(isfinite(k));energy+=k*k;}
 }
 if(full) assert(!track);
 return pair<double,double>{.020*blocks,energy};
};
double total=0;
assert(game.rows.size()==35);
for(int i=0;i<35;++i){
 game.playTrack(i);auto &track=mix.tracks[0];assert(track&&!track->loop);
 auto [seconds,energy]=decode(0,true);total+=seconds;
 cout<<i<<" "<<game.rows[i]<<" "<<arc.music[game.rows[i]]<<" "<<seconds<<" "<<energy<<endl;
 assert(seconds>1&&energy>0);
}
for(int mode=0;mode<4;mode++){
 game.pc.playMode=mode;game.playTrack(34);
 mix.tracks[0].reset();bool playing=false;game.tickMusic(.25f,playing);
 if(mode==0)assert(game.pc.nowPlaying==34&&playing);
 if(mode==1)assert(game.pc.nowPlaying==-1&&!playing);
 if(mode==2)assert(game.pc.nowPlaying==0&&playing);
 if(mode==3)assert(game.pc.nowPlaying>=0&&game.pc.nowPlaying<34&&playing);
}
game.stopMusic();
for(auto id:arc.tones){
 mix.play(arc,3,"se/"+to_string(id));
 auto [sec,sum]=decode(3,true);
 assert(sec>0&&sum>0);
}
mix.play(arc,1,"voice/4937");
auto [sec,sum]=decode(1,true);
assert(sec>0&&sum>0);
cout<<"music "<<total<<"s, "<<arc.tones.size()<<" tones, voice "<<sec<<"s, four modes passed"<<endl;
 mix.playing=false;
 }

 cout<<"render pass"<<endl;
}
