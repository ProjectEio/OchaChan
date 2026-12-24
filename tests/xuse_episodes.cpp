#include "formats.hpp"
#include "../plugins/xuse/src/episode.hpp"
#include <iostream>
#include <cassert>
#include <filesystem>
namespace fs=std::filesystem;
int main(int argc,char**argv){
    using namespace xuse;
    assert(argc==3);
    for(int i=1;i<argc;++i){
        size_t total=0,valid=0,text=0,jumps=0,menus=0,labels=0,ops=0;
        map<string,int> errors;
        for(auto &item:fs::directory_iterator(argv[i])){
            if(!item.is_regular_file())continue;
            auto path=item.path().string();
            auto stem=item.path().stem().string();
            ++total;
            Episode e;
            auto raw=Entry{path,0,u32(fileSize(path))}.read();
            assert(Episode::layout(raw));
            if(!e.parse(raw,u32(stoul(stem)),i==1)){
                if(errors.empty())cerr<<"error "<<e.issue<<endl;
                ++errors[e.issue.substr(e.issue.rfind(' ')+1)];
                continue;
            }
            ++valid;text+=e.pages.size();menus+=e.menus.size();
            labels+=e.labels.size();ops+=e.code.size();
            for(auto&op:e.code)jumps+=op.op>=0x31&&op.op<=0x42;
        }
        for(auto &[reason,n]:errors)cerr<<reason<<" "<<n<<endl;
        cout<<"total="<<total<<" valid="<<valid<<" labels="<<labels<<" cmds="<<ops<<" messages="<<text<<" menus="<<menus<<" jumps="<<jumps<<endl;
    }
}
