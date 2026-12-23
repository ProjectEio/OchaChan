// A transition belongs to the line which follows it. The old composition
// is kept in Stage's snapshot, so a wipe does not upload a new bitmap per
// frame, even when the scene contains animated actors.
#if defined(__ANDROID__) || defined(OCHA_TEST_PBUFFER)
GLuint wipeProgram = 0;
GLint wipeParams = -1;
bool triedWipe = false;
bool prepareWipe() {
    if (triedWipe) return wipeProgram!=0;
    triedWipe=true;
    static constexpr const char *vs=R"(#version 300 es
out highp vec2 uv;
void main() {
    uv=vec2((gl_VertexID<<1)&2,gl_VertexID&2);
    gl_Position=vec4(uv*2.0-1.0,0.0,1.0);
})";
    static constexpr const char *fs=R"(#version 300 es
precision highp float;
in highp vec2 uv;
uniform sampler2D outgoing;
uniform sampler2D maskImage;
uniform vec3 params;
out vec4 pixel;
void main() {
    float ramp=texture(maskImage,vec2(uv.x,1.0-uv.y)).a;
    float edge=mix(ramp,1.0-ramp,params.z);
    float amount=clamp((params.x*(1.0+params.y)-edge)/params.y,0.0,1.0);
    pixel=texture(outgoing,uv)*(1.0-amount);
})";
    auto v=Stage::compileShader(GL_VERTEX_SHADER,vs);
    auto f=Stage::compileShader(GL_FRAGMENT_SHADER,fs);
    GLuint program=v&&f ? glCreateProgram() : 0;
    if (program) {
        glAttachShader(program,v);
        glAttachShader(program,f);
        glLinkProgram(program);
    }
    if (v) glDeleteShader(v);
    if (f) glDeleteShader(f);
    if (!program) return false;
    GLint linked=0;
    glGetProgramiv(program,GL_LINK_STATUS,&linked);
    if (!linked) {
        glDeleteProgram(program);
        return false;
    }
    glUseProgram(program);
    glUniform1i(glGetUniformLocation(program,"outgoing"),0);
    glUniform1i(glGetUniformLocation(program,"maskImage"),1);
    wipeParams=glGetUniformLocation(program,"params");
    glUseProgram(stage.program);
    wipeProgram=program;
    return true;
}
bool wipeScene() {
    const auto &t=player.transition;
    if (!t.ticks || t.mask>=256 || pc.cueTime>=t.ticks || pc.cueTime>=pc.cueTicks ||
        !arc.find("mask/"+to_string(t.mask)) || !prepareWipe() ||
        !stage.captureScene(arc,player,previous,u64(previousTime))) return false;
    stage.compose(arc,player,player.scene,previous,fade*player.scene.duration(),u64(elapsed));
    auto mask=stage.texture(arc,"mask/"+to_string(t.mask));
    if (!mask.id) return false;
    glUseProgram(wipeProgram);
    glBindTexture(GL_TEXTURE_2D,stage.snapshot);
    glActiveTexture(GL_TEXTURE1);
    glBindTexture(GL_TEXTURE_2D,mask.id);
    glUniform3f(wipeParams,pc.cueTime/t.ticks,max(1u,t.softness)/255.f,t.inverse?1.f:0.f);
    glDrawArrays(GL_TRIANGLES,0,3);
    glBindTexture(GL_TEXTURE_2D,0);
    glActiveTexture(GL_TEXTURE0);
    glUseProgram(stage.program);
    return true;
}
void releaseEffects() {
    if (wipeProgram && stage.makeCurrent())
        glDeleteProgram(wipeProgram);
    wipeProgram=0;
    triedWipe=false;
}
#else
bool wipeScene() { return false; }
void releaseEffects() {}
#endif

// IMV001 contains the animated static with transparency. Its housing and
// reception bar are drawn from PHONE2, not from the smaller live handset.
void closeupFrame() {
    backdrop("phone2");
    pcChip("phone2",1,1081,829,71,545.5f,0);
}
void movieLayer(bool advance) {
    if (!stage.ready) return;
    if (currentPhone().closeup) closeupFrame();
    if (player.videoLayer==Player::empty) return;
    if (playingLayer && advance)
        cinema.show(stage,arc.film(player.videoLayer),layerTime,true,player.videoLayer!=28);
    else if (cinema.texture && cinema.route==arc.film(player.videoLayer))
        stage.drawQuad(cinema.texture,0,0,1280,720,white,false);
}
void sceneWithMovie(bool advance) {
    stage.scene(arc,player,previous,fade,u64(elapsed),u64(previousTime));
    movieLayer(advance);
}
void storyStage() {
    const auto &t=player.transition;
    const bool enteringPage=pc.cueTime<pc.cueTicks;
    auto shade=[&](u32 rgb,float opacity) {
        u32 a=u32(roundf(255*clamp(opacity,0.f,1.f)));
        if (a) stage.drawColorRect(0,0,1280,720,(a<<24)|(rgb&0xffffff));
    };
    if (enteringPage && t.cover && pc.cueTime<t.cover) {
        stage.compose(arc,player,previous,previous,previous.duration(),u64(previousTime));
        shade(t.color,pc.cueTime/t.cover);
        return;
    }
    float tick=pc.cueTime-t.cover-player.waitTicks();
    if (enteringPage && tick<0 && (t.cover||t.reveal)) {
        shade(t.color,1);
        return;
    }
    if (!wipeScene()) {
        if (enteringPage && t.total())
            stage.compose(arc,player,player.scene,previous,player.scene.duration(),u64(elapsed));
        else
            stage.scene(arc,player,previous,fade,u64(elapsed),u64(previousTime));
    }
    movieLayer(true);
    if (!enteringPage) return;
    if (t.reveal && tick<t.reveal)
        shade(t.color,1-tick/t.reveal);
    tick-=t.reveal;
    if (t.flash && tick>=0 && tick<t.flash)
        shade(t.flashColor,1-tick/t.flash);
}
