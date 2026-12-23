#pragma once
#include "archive.hpp"
#include "../../shared/runtime/scene_state.hpp"
#include "../../shared/runtime/image.hpp"

namespace ocha::majiro {

struct Box {
    int x=0,y=0,w=0,h=0;
    bool valid() const {
        return x>=-65536 && x<=65536 && y>=-65536 && y<=65536 && w>0 && w<=65536 && h>0 && h<=65536;
    }
    bool full(int width, int height) const { return !x && !y && w==width && h==height; }
};
struct Picture;
struct Paper;
struct Slice {
    shared_ptr<const Paper> source;
    Box clip;
};
struct Blit {
    Slice image;
    Box dest;
    u32 color=0;
    bool alphaOnly=false;
};

// A page is a deferred drawing list. Copies hold the source as it looked
// when grp_copy ran, even after page_release or a later write to the same page.
struct Paper {
    int w=0,h=0,depth=0;
    bool alpha=false;
    string file;
    vector<Blit> blits;
    shared_ptr<const Picture> screen;
};
struct Picture : Scene {
    map<int,Slice> tiles;
    vector<Blit> paint;
    int actorX=0,actorY=0;
    void remove(int slot) {
        Scene::remove(slot);
        tiles.erase(slot);
    }
    void setBackground(const string &key) {
        Scene::setBackground(key);
        tiles.clear();
        paint.clear();
        actorX=actorY=0;
    }
};

inline bool dimensions(const Archive &arc,const string &key,int &w,int &h) {
    if(key.empty())return false;
    for(auto ext:{".rct",".rc8",".bmp",".png",".jpg",".jpeg",".webp"}) {
        auto f=arc.find(key+ext);
        if(!f)continue;
        u8 head[32]{};
        int n=int(min<u32>(sizeof head,f->size));
        if(n<16||runtime::readFileAt(f->path.c_str(),f->offset,head,n)!=n)return false;
        if(!memcmp(head,"\x98\x5a\x92\x9a",4) &&
           (!memcmp(head+4,"TC0",3)||!memcmp(head+4,"8_00",4))){
            w=int(le(head+8));h=int(le(head+12));
        } else if(n>=26 && head[0]=='B' && head[1]=='M'){
            w=int(le(head+18));int y=int(le(head+22));
            if(y==INT32_MIN)return false;
            h=abs(y);
        } else if(n>=24 && !memcmp(head,"\x89PNG\r\n\x1a\n",8)){
            auto be=[](const u8 *p){return int(u32(p[0])<<24 | u32(p[1])<<16 | u32(p[2])<<8 | p[3]);};
            w=be(head+16);h=be(head+20);
        } else {
            Image img;
            if(!loadImage(arc,key,img))return false;
            w=int(img.w);h=int(img.h);
        }
        return w>0 && h>0 && w<=32768 && h<=32768 && u64(w)*h<=(8u<<20);
    }
    return false;
}

struct Pages {
    map<int,shared_ptr<Paper>> live;
    int serial=0;
    static constexpr int alphaPlane=1<<24;
    int add(int w,int h,bool alpha,string file={}) {
        if(w<=0||h<=0||w>32768||h>32768||u64(w)*h>(8u<<20)||
           live.size()>=256 || serial>=1000000)return 0;
        auto p=make_shared<Paper>();p->w=w;p->h=h;p->alpha=alpha;p->file=std::move(file);
        live.emplace(++serial,std::move(p));
        return serial;
    }
    int open(const Archive &arc,const string &name,bool alpha) {
        int w=0,h=0;
        return dimensions(arc,name,w,h)?add(w,h,alpha,name):0;
    }
    shared_ptr<const Paper> get(int id) const {
        auto it=live.find(id);
        return it==live.end()?nullptr:it->second;
    }
    bool write(Picture &scene,int id,Blit op) {
        if(!op.dest.valid()||(op.image.source&&!op.image.clip.valid()))return false;
        if(id==0) {
            if(scene.paint.size()>=128)return false;
            scene.paint.push_back(std::move(op));
            return true;
        }
        op.alphaOnly=(id&alphaPlane)!=0;
        auto it=live.find(id&~alphaPlane);
        if(it==live.end())return false;
        auto &dest=it->second;
        if(dest.use_count()>1)dest=make_shared<Paper>(*dest);
        if(!op.alphaOnly && op.dest.full(dest->w,dest->h)) {
            dest->file.clear();
            dest->blits.clear();
            dest->screen.reset();
            dest->depth=0;
        }
        if(dest->blits.size()>=128)return false;
        if(auto &src=op.image.source){
            if(src->depth>=12)return false;
            dest->depth=max(dest->depth,src->depth+1);
        }
        dest->blits.push_back(std::move(op));
        return true;
    }
    static shared_ptr<const Paper> capture(const Picture &scene,int width,int height){
        auto frame=make_shared<Paper>();
        frame->w=width;
        frame->h=height;
        for(auto &[i,part]:scene.tiles)if(part.source)
            frame->depth=max(frame->depth,part.source->depth+1);
        for(auto &op:scene.paint)if(op.image.source)
            frame->depth=max(frame->depth,op.image.source->depth+1);
        if(frame->depth>=12)return {};
        frame->screen=make_shared<Picture>(scene);
        return frame;
    }

    template<class Values,class Result>
    bool run(u32 id,const Values &a, const Archive &arc, Picture &scene, int width,int height,Result &ret,bool &failed) {
        size_t n=a.size();
        auto bad=[&](){failed=true;return true;};
        auto arg=[&](size_t i){return i<n?a[i].i:0;};
        auto file=[&](size_t i){
            string s=i<n?resourceName(a[i].s):string{};
            auto p=s.rfind('.');
            if(p!=string::npos && arc.hasImage(s.substr(0,p))) s.resize(p);
            return s;
        };
        int slot=arg(0);
        switch(id){
        case 0x8c283f7f:case 0xe06200c4:
            if(n)return bad();
            ret=id==0x8c283f7f?height:width;
            break;
        case 0x3e11f2c5: // get_frontbuffer
            if(n)return bad();
            ret=0;
            break;
        case 0x83d81f59:case 0xf94b3586: // page_create, page_create_withalfa
            if(n<2||n>3)return bad();
            ret=add(slot,arg(1),id==0xf94b3586);
            if(!ret.i)return bad();
            break;
        case 0xdad96289:case 0x57efa275: // page_create_file, withalfa
            if(n!=1)return bad();
            ret=open(arc,file(0),id==0x57efa275);
            if(!ret.i)return bad();
            break;
        case 0x8d84b83f:
            if(n!=1)return bad();
            ret=int(slot==0 || live.contains(slot));
            break;
        case 0xc50dfd06: // page_release
            if(n!=1 || !live.erase(slot))return bad();
            break;
        case 0x70612db5: { // get_alfapage
            auto p=get(slot);
            if(n!=1 || !p || !p->alpha)return bad();
            ret=slot|alphaPlane;
            break;
        }
        case 0x5e4e3063: // page_drawmode
            if(n!=2||!get(slot)||arg(1)<0||arg(1)>1)return bad();
            if(live[slot].use_count()>1)live[slot]=make_shared<Paper>(*live[slot]);
            live[slot]->alpha=arg(1)!=0;
            break;
        case 0x539b07bc:case 0xce94e6ca:{ // pic_len_x, pic_len_y
            if(n!=1)return bad();
            int w=0,h=0;
            if(dimensions(arc,file(0),w,h))ret=id==0x539b07bc?w:h;
            break;
        }
        case 0xf8fd08f6:case 0x65f2e980: {
            if(n!=1)return bad();
            auto p=get(slot);
            if(slot&&!p)return bad();
            ret=id==0xf8fd08f6?(p?p->w:width):(p?p->h:height);
            break;
        }
        case 0x56bbba3a: // grp_copy
        case 0xac796720: { // grp_modify_copy
            bool modify=id==0xac796720;
            if(modify?n!=13:(n!=6&&n!=8))return bad();
            auto src=slot?get(slot):capture(scene,width,height);
            if(!src)return bad();
            Box from{arg(1),arg(2),arg(3),arg(4)};
            if(!from.valid()||from.x<0||from.y<0||from.x>=src->w||from.y>=src->h)return bad();
            from.w=min(from.w,src->w-from.x);from.h=min(from.h,src->h-from.y);
            Box to{arg(6),arg(7),modify?arg(8):from.w,modify?arg(9):from.h};
            if(modify&&arg(10))return bad();
            if(!write(scene,arg(5),{{src,from},to}))return bad();
            break;
        }
        case 0x5eb974f7: { // pic_unpack
            if(n!=2&&n!=4)return bad();
            int i=open(arc,file(1),true);
            if(!i)return bad();
            auto src=get(i);live.erase(i);
            if(!write(scene,slot,{{src,{0,0,src->w,src->h}},{arg(2),arg(3),src->w,src->h}}))return bad();
            break;
        }
        case 0xd01be374:case 0xfddf6c40: { // grp_boxfill, grp_extboxfill
            if(n!=6 && n!=7)return bad();
            auto p=get(slot&~alphaPlane);
            if(slot&&!p)return bad();
            Box to{arg(1),arg(2),min(arg(3),p?p->w:width),min(arg(4),p?p->h:height)};
            u32 color=u32(arg(5))&0xffffffu;
            if(n==6)color|=0xff000000u;
            else color|=u32(clamp(arg(6),0,255))<<24;
            if(!write(scene,slot,{{},to,color}))return bad();
            break;
        }
        default: return false;
        }
        return true;
    }
};
} // namespace ocha::majiro
