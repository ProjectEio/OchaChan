#pragma once
#include "package.hpp"
#include "runtime/resources.hpp"
#include <charconv>

namespace xuse {
using namespace ocha::playback;
// The first data offset fixes the XS2 bank width. An unused slot inside
// the bank retains the current data offset. Unused tail slots may be zero.
// KOTORI contains CRC-protected offsets to KOTORi sound descriptors.
// Durations are available without treating these streams as Vorbis.
struct Kotori {
    struct Entry {u32 offset,length,samples;};
    vector<Entry> items;
    bool read(const string&path){
        auto size=fileSize(path);
        if(size<50||size>UINT32_MAX)return false;
        auto data=[&](u8*p,u32 at,u32 len){
            return at<=size&&len<=size-at&&ocha::runtime::readFileAt(path.c_str(),at,p,len)==int(len);
        };
        u8 head[50];
        if(!data(head,0,sizeof head))return false;
        vector<u32> offsets;
        if(!memcmp(head,"KOTORI\0\x1a",8)){
            if(!ocha::pack::xuseValid(head,24))return false;
            u32 n=le16(head+20),start=24+6*n;
            if(!n||start>size)return false;
            Bytes index(n*6);
            if(!data(index.data(),24,u32(index.size())))return false;
            for(u32 i=0;i<n;++i){
                auto p=index.data()+6*i;
                auto pos=le(p);
                if(!ocha::pack::xuseValid(p,6)||pos<start||pos>size-50)return false;
                if(i?pos-offsets.back()<50||pos<=offsets.back():pos!=start)return false;
                offsets.push_back(pos);
            }
        }else if(!memcmp(head,"KOTORi\0\x1a",8))offsets.push_back(0);
        else return false;
        offsets.push_back(u32(size));
        for(size_t i=1;i<offsets.size();++i){
            auto pos=offsets[i-1];
            if(!data(head,pos,sizeof head)||memcmp(head,"KOTORi\0\x1a",8)||!ocha::pack::xuseValid(head,50))
                return false;
            items.push_back({pos,offsets[i]-pos,le(head+20)});
        }
        return true;
    }
};
struct Banks {
    map<string,u32> width;
    map<string,string> records;
    size_t clips=0;
    map<string,Kotori> indexed;
    map<string,u32> sampleCounts;
    static string key(const string&kind,u32 number){return kind+to_string(number);}
    bool mount(Resources &game,const string&file,const string&path) {
        auto base=lower(file.substr(file.rfind('/')+1));
        if(base.ends_with(".xs2")||base.ends_with(".bin"))base.resize(base.size()-4);
        else if(!base.starts_with("bv"))return false;
        u32 number=0;
        if(base!="silent"){
            if(base.size()<5)return false;
            auto end=base.data()+base.size();
            auto [ptr,ec]=from_chars(end-4,end,number);
            if(ec!=errc{}||ptr!=end)return false;
            base.resize(base.size()-4);
            if(base!="bv"&&base!="bm"&&base!="k")return false;
        }
        auto size=fileSize(path);
        if(size<20||size>UINT32_MAX)return false;
        array<u8,8004> header{};
        auto n=u32(min<u64>(header.size(),size));
        if(ocha::runtime::readFileAt(path.c_str(),0,header.data(),n)!=int(n) || le(header.data())!=1)
            return false;
        u32 start=le(header.data()+8);
        if(start<20 || start>header.size() || (start-4)%16)return false;
        if(start>n)return false;
        u32 slots=(start-4)/16;
        if(width.contains(base)&&width.at(base)!=slots)return false;
        width[base]=slots;
        if(records.size()+slots>262144)return false;
        u32 offset=start;
        bool tail=false;
        for(u32 i=0;i<slots;++i){
            // A short final bank can have non-zero reserved bytes after
            // the last occupied descriptor. Its last clip ends at EOF.
            auto p=header.data()+4+i*16;
            u32 length=le(p),at=le(p+4);
            if(offset==size&&offset!=start&&(at!=offset||length))break;
            if(le(p+8)||(!length&&le(p+12)))return false;
            if(!at&&!length){tail=true;continue;}
            if(tail||at!=offset||length>size-at||length>(32u<<20))return false;
            offset+=length;
            auto id=key(base,number*slots+i);
            auto [it,added]=records.emplace(id,string());
            if(!added)return false;
            if(!length)continue;
            if(length<27||game.files.contains(id+".ogg"))return false;
            game.put(id+".ogg",Entry{path,at,length});
            if(le(p+12))sampleCounts[id]=le(p+12);
            it->second=std::move(id);
            ++clips;
        }
        return offset==size;
    }
    const string* find(const string&kind,u32 id)const{
        auto it=records.find(key(kind,id));
        return it==records.end()?nullptr:&it->second;
    }
};
} // namespace xuse
