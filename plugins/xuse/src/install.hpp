#pragma once
#include "game.hpp"
#include <filesystem>
namespace xuse {
struct Installation {
    Library&game;
    const string&path;
    ocha_session env;
    static string dir(const string&name){return name.substr(0,name.rfind('/')+1);}
    static string leaf(const string&name){return name.substr(name.rfind('/')+1);}
    static bool decimal(string_view s){
        return !s.empty()&&s.size()<=6&&all_of(s.begin(),s.end(),[](char c){return c>='0'&&c<='9';});
    }
    template<typename F>bool each(const string&suffix,const string&prefix,F f){
        auto list=ocha_list_files(env,suffix.c_str());
        char file[1025];
        if(!list)return false;
        int status=0;
        while((status=ocha_next_path(&list,file,sizeof file))>0){
            if(!ocha_valid_path(file))return false;
            string key=file;
            if(!key.starts_with(prefix))continue;
            if(!f(key))return false;
        }
        return !status;
    }
    bool numbered(const string&prefix,map<string,string>&entries){
        // This dialect uses filenames with no extension. Enumerate only its
        // scenario directory and confirm each file is in the import index.
        namespace fs=std::filesystem;
        auto folder=path+"/"+prefix;
        std::error_code ec;
        fs::directory_iterator it(fs::path(u8string(folder.begin(),folder.end())),ec),end;
        if(ec)return false;
        for(;it!=end;it.increment(ec)){
            if(ec||entries.size()>4096)return false;
            auto bytes=it->path().filename().u8string();
            string key(bytes.begin(),bytes.end());
            if(key.size()!=4||!decimal(key))continue;
            if(!each(key,prefix,[&](const string&name){
                return dir(name)!=prefix||entries.emplace(key,name).second;
            }))return false;
        }
        return !ec;
    }
    bool bank(const string&rel){
        string name=lower(leaf(rel));
        auto stem=name.substr(0,name.rfind('.'));
        auto group=stem.size()>4?stem.substr(0,stem.size()-4):string{};
        if(stem!="silent"&&((group!="bv"&&group!="bm"&&group!="k"&&group!="se"&&group!="v"&&group!="bgm")||
             !decimal(string_view(stem).substr(group.size()))))return true;
        auto file=path+"/"+rel;
        u8 head[8]{};
        if(ocha::runtime::readFileAt(file.c_str(),0,head,8)!=8)return false;
        if(!memcmp(head,"KOTOR",5)){
            auto key=group=="v"?"bv":group=="se"?"k":group=="bgm"?"bm":group;
            Kotori index;
            if(!index.read(file))return false;
            game.audio.indexed.emplace(key,std::move(index));
            return true;
        }
        return game.audio.mount(game,name,file);
    }
    bool picture(const string&rel){
        auto name=lower(leaf(rel));
        if(!name.starts_with("bg")&&!name.starts_with("bu"))return true;
        auto digits=string_view(name).substr(2,name.size()-6);
        if(!decimal(digits))return true;
        auto length=fileSize(path+"/"+rel);
        if(!length||length>32u<<20)return false;
        u32 id=0;
        if(from_chars(digits.data(),digits.data()+digits.size(),id).ec!=errc{})return false;
        auto key=resourceName(rel);
        if(!game.images[name.substr(0,2)].emplace(id,key).second)return false;
        game.put(key,Entry{path+"/"+rel,0,u32(length)});
        return true;
    }
    bool media(string prefix){
        auto sub=lower(prefix);
        if(sub.ends_with("cdfiles/")||sub.ends_with("scenario/"))prefix=dir(prefix.substr(0,prefix.size()-1));
        if(lower(prefix).ends_with("hd/"))prefix=dir(prefix.substr(0,prefix.size()-1));
        game.decodeImage=Library::image;
        for(auto extension:{".xs2",".bin",".bmp",".png"}){
            if(!each(extension,prefix,[&](const string&name){
                auto ext=string_view(extension);
                return ext==".bmp"||ext==".png"?picture(name):bank(name);
            }))return game.fail("Xuse 媒体目录、编号或格式无效");
        }
        for(auto stem:{"bv","v"}){
            // Both banks are numbered in contiguous groups of 100, with
            // independent voice and battle banks starting at 0000 and 0100.
            for(int group=0;group<2;++group)for(int n=0;n<100;++n){
                string key=stem+to_string(10000+100*group+n).substr(1);
                bool found=false;
                if(!each(key,prefix,[&](const string&name){
                    found=true;return bank(name);
                }))return game.fail("Xuse 语音库无法读取");
                if(!found)break;
            }
        }
        return true;
    }
    bool archive(const string&full){
        ocha::pack::MountedPack pack;
        if(!ocha::pack::mountArchive<ocha::pack::mountXuseXarc>(full.c_str(),pack))
            return game.fail("XARC 或 MIKO 目录、边界或校验无效");
        for(auto &item:pack.entries){
            if(item.size<4)continue;
            u8 magic[4];
            if(ocha::runtime::readFileAt(full.c_str(),item.offset,magic,4)!=4)return game.fail("归档成员读取失败");
            if(memcmp(magic,"SMK ",4)&&memcmp(magic,"NORI",4))continue;
            if(item.offset>UINT32_MAX||item.size>32u<<20)return game.fail("CD3 模块过大");
            Entry member{full,u32(item.offset),u32(item.size)};
            if(!game.add(leaf(item.name),member.read()))return false;
        }
        return game.link();
    }
    bool loose(string source,bool bare){
        auto prefix=dir(source);
        map<string,string> files;
        if(bare){
            if(!numbered(prefix,files))return game.fail("CD 编号目录无效");
        }else{
            auto ext=lower(source.substr(source.rfind('.')));
            if(!each(ext,prefix,[&](const string&key){
                if(dir(key)!=prefix)return true;
                auto base=lower(leaf(key));
                return files.emplace(base.substr(0,base.size()-ext.size()),key).second;
            }))return game.fail("Xuse 场景重名");
        }
        bool episode=bare||lower(source).ends_with(".cd");
        for(auto &[name,key]:files){
            auto full=path+"/"+key;
            auto size=fileSize(full);
            if(!size||size>32u<<20)return game.fail("Xuse 场景长度无效");
            auto b=Entry{full,0,u32(size)}.read();
            if(episode){
                if(!game.addEpisode(name,b,!bare))return false;
            }else if(!game.add(name,b))return false;
        }
        return episode?game.sequence():game.link();
    }
    bool validate(){
        Player vm;
        if(!vm.restore(game,{},Bookmark{1}))return game.fail(vm.issue.empty()?"Xuse 未到达第一条显示指令":vm.issue);
        bool shown=false;
        do{
            shown|=!vm.text.empty()||!vm.scene.background.empty()||!vm.scene.sprites.empty();
            if(!vm.choices.empty())return true;
        }while(vm.step());
        if(!vm.issue.empty())return game.fail(vm.issue);
        return (vm.ended&&shown)||game.fail("Xuse 未到达有效显示或结束位置");
    }
    int load(const string&source){
        auto full=path+"/"+source;
        auto name=lower(source);
        bool bare=leaf(name)=="0000";
        if(bare||name.ends_with(".cd")){
            auto n=fileSize(full);
            if(!n||n>32u<<20)return OCHA_DECLINED;
            auto data=Entry{full,0,u32(n)}.read();
            if(!bare&&Script::layout(data)){
                size_t files=0;
                if(!each(".cd",dir(source),[&](const string&f){if(dir(f)==dir(source))++files;return true;})||
                   files!=1||!game.cd(data,source))
                    return ocha_index_only(env,"CD 校验、跳转表或场景集合无效");
                game.fingerprint=ocha::runtime::fnv1a(data.data(),u32(data.size()));
                return OCHA_READY;
            }
            if(!Episode::layout(data))return OCHA_DECLINED;
        }
        bool packed=name.ends_with(".arc")||name.ends_with(".xarc");
        if(!(packed?archive(full):loose(source,bare))||!media(dir(source))||!validate())
            return ocha_index_only(env,game.problem.c_str());
        return OCHA_READY;
    }
};
} // namespace xuse
