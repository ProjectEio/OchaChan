// Android ARM64 guest initialization regression. Use a private, hash-checked fixture.
#include "image64.hpp"
#include "machine64.hpp"
#include "win64.hpp"
#include "metadata.hpp"
#include <fcntl.h>
#include <sys/stat.h>
#include <stdio.h>
using namespace fusion64;
static WinRuntime *app;

int main(int argc, char **argv) {
    if (argc != 2 || chdir(argv[1])) return 2;
    setbuf(stderr,nullptr);
    setbuf(stdout,nullptr);
    int fd = open("GameAssembly.dll",O_RDONLY|O_CLOEXEC);
    struct stat st{};
    if (fd<0 || fstat(fd,&st) || st.st_size!=62642176) return 3;
    auto *bytes = static_cast<uint8_t *>(mmap(nullptr,st.st_size,PROT_READ,MAP_PRIVATE,fd,0));
    close(fd);
    if (bytes==MAP_FAILED) return 4;
    app = new WinRuntime;
    bool ready=app->open({bytes,static_cast<size_t>(st.st_size)},argv[1]);
    munmap(bytes,st.st_size);
    if (!ready) return 5;
    if(!app->boot()) return 6;
    auto call=[](const char *name, Args a={}) -> uintptr_t {
        uintptr_t ret=0;
        if(!app->invoke(name,a,ret)) {
            fprintf(stderr,"FAILED %s\n",name);
            _exit(7);
        }
        return ret;
    };
    auto path=std::string(argv[1])+"/il2cpp_data";
    call("il2cpp_set_data_dir",{uintptr_t(path.c_str())});
    const char *args[]={"PlantsVsZombiesRH.exe",nullptr};
    call("il2cpp_set_commandline_arguments",{1,uintptr_t(args)});
    if(!call("il2cpp_init",{uintptr_t("IL2CPP Root Domain")})) return 8;
    auto domain=call("il2cpp_domain_get");
    size_t count=0;
    if(!domain || !call("il2cpp_domain_get_assemblies",{domain,uintptr_t(&count)}) || count!=75)
        return 9;
    printf("assemblies=%zu\n",count);
    size_t fields=0,methods=0,verified=0;
    auto compare=[&](uintptr_t object,std::initializer_list<const char *> keys) {
        for(auto key:keys) {
            if(!scalarField(key)) return false;
            auto symbol=std::string("il2cpp_")+key;
            auto expected=call(symbol.c_str(),{object});
            if(symbol.find("_is_")!=symbol.npos) expected=uint8_t(expected);
            auto actual=readScalar(key,object);
            if(expected!=actual) {
                fprintf(stderr,"Incorrect %s result %lx expected %lx\n",key,actual,expected);
                return false;
            }
            ++verified;
        }
        return true;
    };
    for(auto row: {std::pair{"Assembly-CSharp",4860u}, {"mscorlib",1742u},{"UnityEngine.CoreModule",857u}}) {
        auto asmPtr=call("il2cpp_domain_assembly_open",{domain,uintptr_t(row.first)});
        if(!asmPtr) return 10;
        auto im=call("il2cpp_assembly_get_image",{asmPtr});
        if(!im) return 11;
        auto n=call("il2cpp_image_get_class_count",{im});
        auto name=reinterpret_cast<const char *>(call("il2cpp_image_get_name",{im}));
        if(!name || n!=row.second || std::string(row.first)+".dll"!=name) return 12;
        printf("%s %zu\n",name,n);
        for(size_t i=0;i<n;i+=47) {
            auto cls=call("il2cpp_image_get_class",{im,i});
            if(!cls || !compare(cls,{"class_get_name","class_get_namespace","class_get_parent",
                "class_get_type","class_get_element_class","class_is_valuetype","class_is_enum",
                "class_get_flags","class_get_rank","class_get_image","class_get_declaring_type",
                "class_num_fields","class_is_generic","class_is_inflated"})) return 13;
            auto type=call("il2cpp_class_get_type",{cls});
            if(!type || !compare(type,{"type_get_attrs","type_get_type","type_is_byref"})) return 14;
            uintptr_t iter=0;
            while(auto field=call("il2cpp_class_get_fields",{cls,uintptr_t(&iter)})) {
                if(!compare(field,{"field_get_name","field_get_type","field_get_offset",
                                   "field_get_parent","field_get_flags"})) return 15;
                ++fields;
            }
            iter=0;
            while(auto method=call("il2cpp_class_get_methods",{cls,uintptr_t(&iter)})) {
                if(!compare(method,{"method_get_name","method_get_class","method_is_generic",
                                    "method_is_inflated","method_is_instance"})) return 16;
                if(loadAt<uint8_t>(method,0x52)!=call("il2cpp_method_get_param_count",{method})) return 17;
                ++methods;
            }
        }
    }
    auto str=call("il2cpp_string_new",{uintptr_t("Fusion 4.2")});
    if(!str || !compare(str,{"object_get_class"}) ||
       call("il2cpp_string_length",{str})!=loadAt<uint32_t>(str,16)) return 18;
    if(!methods || !fields || verified<1000) return 19;
    printf("PASS %zu metadata comparisons, %zu fields, %zu methods\n",verified,fields,methods);
    call("il2cpp_shutdown");
    printf("PASS Android FEX guest shutdown\n");
    delete app;
    return 0;
}
