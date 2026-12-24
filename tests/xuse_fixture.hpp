#pragma once
// Independent Xuse specimens. The paths and labels use arbitrary names so
// the test checks actual linking and dispatch.
namespace xfixture {
inline string word16(unsigned v){return little(v).substr(0,2);}
inline string checked(string data){
    unsigned value=0;
    for(unsigned char c:data){
        value^=unsigned(c)<<8;
        for(int i=0;i<8;++i)value=((value<<1)^((value&0x8000)?0x1021:0))&65535;
    }
    data+=char(value>>8);data+=char(value);
    return data;
}
inline string tile(int w,int h,unsigned color){
    auto size=unsigned(4*w*h);
    auto s="BM"+little(size+54)+little(0)+little(54)+little(40)+little(w)+little(h)+little(0x200001)+little(0)+little(size);
    s.resize(54);
    for(int y=0;y<h;++y)for(int x=0;x<w;++x)
        s+=little(color+((x/16+y/16)%2?0:0x101010));
    return s;
}
struct Unit {
    string code,data,symbols[3],plain[3];
    unsigned counts[3]={};
    static string raw(string v){
        for(auto &c:v)c^=0x53;
        return v;
    }
    void label(string name,int table=0,int adjust=0){
        auto address=little(unsigned(code.size())+adjust);
        auto text=little(unsigned(name.size()))+name;
        symbols[table]+=address+raw(text);plain[table]+=address+text;++counts[table];
    }
    void op(unsigned k,unsigned n=65535,unsigned value=~0u){
        code+=word16(k)+word16(n)+little(value);
    }
    void str(string text){
        op(5,unsigned(text.size()),unsigned(data.size()));
        data+=raw(text);
    }
    void invoke(unsigned k,initializer_list<int> args,unsigned z=0){
        op(k,unsigned(args.size()),0xffff0000|z);
        for(int i:args)op(4,65535,unsigned(i));
    }
    void say(const string&text){
        op(1,2,1);
        op(3,0,unsigned(data.size()));
        data+=little(1)+little(0);
        str(text);
    }
    string build(bool nori=false){
        string head=(nori?"NORI":"SMK ")+little(65536);
        string sym;
        for(int i=0;i<3;++i){
            head+=little(counts[i])+little(unsigned(symbols[i].size()));
            sym+=symbols[i]+checked(plain[i]).substr(plain[i].size());
        }
        return checked(head+little(unsigned(code.size()))+little(unsigned(data.size())))+sym+checked(code)+checked(data);
    }
};
inline string caller(int fault=0){
    Unit u;
    u.label("start",0,fault==1?4:0);
    u.op(0x21);u.op(6,32801);u.op(4,65535,8);
    u.say("Anchor");
    u.label("from-port",2);
    u.op(0x17,3,0x20002);
    u.str(fault==2?"missing":"from-port");u.str(fault==3?"absent":"arrive");u.str(fault==4?"none":"weather");
    u.op(0xf,4,0x10001);u.op(6,32801);u.op(4,65535,10);u.str("clear");u.op(2);
    u.say("Wrong branch");
    u.label("clear");
    if(fault==5)u.invoke(0x61,{0,42,0});
    if(fault==6)u.invoke(0x59,{34,0,256,0});
    if(fault==7)u.invoke(0x7c,{0,4,0,0,500});
    if(fault==8)u.invoke(0x66,{-100,0});
    if(fault==9)u.invoke(0x6c,{1,0,0});
    if(fault==10)u.invoke(0x7d,{});
    if(fault==11)u.invoke(0x94,{1,23,1,256,0,0,0});
    u.say("Clear sky");u.op(0xa);
    return u.build();
}
inline string callee(int fault=0){
    Unit u;
    u.label("arrive");
    if(fault==12)u.label("start");
    if(fault==13)u.label("arrive");
    u.op(0x22);u.op(6,32801);u.op(4,65535,2);
    u.invoke(0x61,{0,7,0});
    u.invoke(0x97,{0,1,8,3,4,120,260},1);
    u.say("Clouds");
    u.invoke(0x94,{1,8,1,500,0,560,360});
    u.invoke(0x95,{1,8,1,180,0,135});
    u.invoke(0x66,{500,0});
    u.invoke(0x7c,{0,4,0,0,250});
    u.invoke(0x63,{0,0,0,0x123355});
    u.invoke(0x7d,{});
    u.invoke(0x6c,{250,6,5,12});
    u.say("Horizon");u.op(0xa);
    auto bytes=u.build(true);
    if(fault==14)bytes.back()^=64;
    if(fault==15)bytes.at(47)^=1;
    return bytes;
}
inline string episode(bool second=false,int bad=0){
    string code,data,labels;
    auto op=[&](unsigned k,unsigned mode,unsigned arg){
        code+=word16(k)+word16(mode)+little(arg);
    };
    auto say=[&](string text){
        op(1,0,unsigned(data.size()));
        data+=little(1)+little(unsigned(text.size()))+text;
    };
    if(!second){
        say("Paths");
        op(31,2,unsigned(data.size()));
        data+=little(4)+"Road"+little(4)+"Hill";
        op(50,0,0x2ffff);
        op(37,86,0xaffff);
        op(60,bad==1?2:1,~0u);
        labels+=little(unsigned(code.size())+(bad==2));
        op(37,86,0xbffff);
        op(60,1,~0u);
    }else{
        op(52,0,0xb0056);
        say("Along road");
        op(5,65535,~0u);
        labels+=little(unsigned(code.size()));
        say("On hill");
        op(5,65535,~0u);
    }
    if(bad==3)code[12]=char(0xff);
    if(bad==4)data.pop_back();
    return little(unsigned(labels.size()))+little(unsigned(code.size()))+little(unsigned(data.size()))+labels+code+data;
}
inline string archive(int fault){
    Unit u;
    u.label("start");
    u.say("Under bridge");u.say("Afternoon");u.op(0xa);
    vector<string> raw={u.build(fault==1),"VAR\0"s+little(65536)};
    string magic=fault==1?"MIKO":"XARC";
    string header=checked(magic+little(2)+little(fault==1?0x1001df66:0x10013559)+little(0)+little(2));
    string ids,byName,byExtension;
    auto ref=[](unsigned value){return checked(word16(4097)+little(value));};
    for(int i=0;i<2;++i){
        string name=i?"labels.var":"unit.cd3";
        auto entry=ref(80+unsigned(ids.size()));
        byName+=entry;
        byExtension=entry+byExtension;
        ids+=checked(word16(4097)+word16(0)+word16(fault==2?0:i)+word16(unsigned(name.size())))+checked(name);
    }
    if(fault==3)byName.replace(8,8,byName.substr(0,8));
    if(fault==4)byExtension.replace(0,8,ref(79));
    auto start=80+unsigned(ids.size());
    auto dfnm=checked("DFNM"+little(start)+little(0));
    auto table=header+dfnm+"NDIX"+byName+"EDIX"+byExtension+"CTIF"+ids+"CADR";
    unsigned at=unsigned(table.size())+24;
    string addresses,body;
    for(int i=0;i<2;++i){
        addresses+=checked(word16(4097)+little(at+(fault==5&&i))+little(fault==6?1:0));
        auto rec=checked("DATA"+string(20,0)+little(unsigned(raw[i].size())+(fault==7)))+checked(raw[i]);
        body+=rec;
        at+=unsigned(rec.size());
    }
    auto result=table+addresses+body;
    if(fault>=8&&fault<=17){
        unsigned targets[]={20,35,47,65,89,101,start+2,start+15,start+56,at-2};
        result[targets[fault-8]]^=4;
    }
    if(fault==18)result.resize(at-1);
    if(fault==19)result+="junk";
    return result;
}
} // namespace xfixture
