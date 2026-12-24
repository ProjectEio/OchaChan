// Startup regression over an unmodified public Xuse trial's scene directory.
// Does not print game text, include media, or invoke the original executable.
#include "frame_json.hpp"
#include "trial_display.hpp"
#include "runtime/inputs.hpp"
#include <filesystem>
#include <fstream>
#include <iostream>
#include <cassert>

using namespace std;
namespace fs=std::filesystem;
int main(int argc,char**argv){
    assert(argc==4);
    string plugin=argv[1],folder=argv[2];
    fs::path input=argv[3],root=folder;
    auto dest=root/"data/Game/HD/CDFiles";
    fs::create_directories(dest);
    ofstream index(root/"index.tsv",ios::binary|ios::trunc);
    unsigned count=0;
    for(auto &f:fs::directory_iterator(input)){
        auto name=f.path().filename();
        if(!f.is_regular_file()||name.extension()!=".cd")continue;
        fs::copy_file(f.path(),dest/name,fs::copy_options::overwrite_existing);
        index<<f.file_size()<<"\tGame/HD/CDFiles/"<<name.string()<<"\n";
        ++count;
    }
    index.close();
    assert(index&&count==128);
    ofstream(root/"title.txt")<<"Xuse CD";
    ocha::Engine host("",&plugin);
    auto info=host.analyze(folder,false);
    if(info.find("engine_id\txuse\n")==string::npos||info.find("playable\tyes\n")==string::npos){
        cerr<<"original CD did not start"<<endl;
        abort();
    }
    host.open(folder);
    TrialDisplay display(host);
    display.muteReader();
    display.attach(true);
    unsigned frames=0;
    auto tick=[&](float dt){
        auto out=ocha::test::frameJson(host,1,dt);
        ++frames;display.consume();
        for(auto msg:{"失败","无法","无效","暂不支持","中断"})if(out.find(msg)!=out.npos){
            cerr<<"error at frame "<<frames<<endl;abort();
        }
        return out;
    };
    auto key=[&](const char*name){
        host.dispatchInput(name,OCHA_PHASE_UP,0,0,OCHA_DEV_KEY);
        return tick(0);
    };
    auto menu=[](const string&s){
        return s.find("\"id\":150,")!=string::npos&&s.find("\"id\":151,")!=string::npos;
    };
    key("Enter");
    for(int i=0;i<11;++i)tick(.1f);
    assert(tick(0).find("\"texts\":[[")!=string::npos);
    auto before=key("Enter");
    assert(menu(before));
    key("F5");
    assert(!menu(key("Enter")));
    auto restore=key("F9");
    assert(menu(restore));
    key("ArrowDown");
    auto after=key("Enter");
    assert(menu(after)&&before!=after);
    key("F5");
    assert(!menu(key("Enter")));
    assert(menu(key("F9")));
    display.detach();
    OchaEvent e{};e.type=OCHA_STOP;host.dispatch(e);
    cout<<"PASS original scenes="<<count<<" menus=2 restores=2 branches=3 frames="<<frames<<endl;
}
