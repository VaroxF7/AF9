// Runs the SuperBatch compute passes on Mesa llvmpipe with random commands and checks exact-once coverage, batch choice, chunking.
#include <EGL/egl.h>
#define GL_GLEXT_PROTOTYPES
#include <GL/glcorearb.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
static char* rd(const char*p){FILE*f=fopen(p,"rb");fseek(f,0,2);long n=ftell(f);fseek(f,0,0);char*b=malloc(n+1);if(fread(b,1,n,f)!=(size_t)n)exit(2);b[n]=0;fclose(f);return b;}
static GLuint prog(const char*p){GLuint s=glCreateShader(GL_COMPUTE_SHADER);const char*src=rd(p);glShaderSource(s,1,&src,0);glCompileShader(s);GLint ok;glGetShaderiv(s,GL_COMPILE_STATUS,&ok);if(!ok){char l[8192];glGetShaderInfoLog(s,8192,0,l);printf("%s\n%s",p,l);exit(1);}GLuint pr=glCreateProgram();glAttachShader(pr,s);glLinkProgram(pr);glGetProgramiv(pr,GL_LINK_STATUS,&ok);if(!ok){printf("link %s\n",p);exit(1);}return pr;}
static GLuint buf(size_t n,const void*d){GLuint b;glCreateBuffers(1,&b);glNamedBufferData(b,n,d,GL_DYNAMIC_COPY);if(!d){static char z[1<<20];(void)z;void*zz=calloc(1,n);glNamedBufferSubData(b,0,n,zz);free(zz);}return b;}
typedef struct{uint32_t count,inst,first;int32_t baseVertex;uint32_t baseInstance;}Cmd;
#define CHUNK 100
#define MAXCH 61
#define FBCAP 4000
#define MAXRUNS 64
static uint32_t rng=12345;static uint32_t rnd(void){rng^=rng<<13;rng^=rng>>17;rng^=rng<<5;return rng;}
int main(int argc,char**argv){
  int trials=argc>1?atoi(argv[1]):20;
  EGLDisplay d=eglGetDisplay(EGL_DEFAULT_DISPLAY);eglInitialize(d,0,0);eglBindAPI(EGL_OPENGL_API);
  EGLint ca[]={EGL_CONTEXT_MAJOR_VERSION,4,EGL_CONTEXT_MINOR_VERSION,6,EGL_CONTEXT_OPENGL_PROFILE_MASK,EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT,EGL_NONE};
  EGLContext c=eglCreateContext(d,0,EGL_NO_CONTEXT,ca);eglMakeCurrent(d,EGL_NO_SURFACE,EGL_NO_SURFACE,c);
  GLuint pc=prog("sb_compact.glsl"),pe=prog("sb_expand.glsl"),pm=prog("sb_cmds.glsl");
  int fails=0;
  for(int t=0;t<trials;t++){
    int nSec=100,nOp=20+rnd()%200,nTe=rnd()%60; if(t==0){nOp=0;nTe=0;}
    uint32_t meta[100*8];int sx[100],sy[100],sz[100],sd[100];
    for(int i=0;i<nSec;i++){sd[i]=rnd()%3;sx[i]=(int)(rnd()%41)-20;sy[i]=(int)(rnd()%9)-4;sz[i]=(int)(rnd()%41)-20;
      // position in detail units (ipos), the section spans [(ipos<<detail)*32, +32<<detail)
      int x=sx[i]>>sd[i],y=sy[i]>>sd[i],z=sz[i]>>sd[i];sx[i]=x;sy[i]=y;sz[i]=z;
      uint32_t ax=((uint32_t)sd[i]<<28)|(((uint32_t)y&0xFF)<<20)|(((uint32_t)z>>4)&0xFFFFF);
      uint32_t ay=(((uint32_t)x&0xFFFFFF)<<4)|(((uint32_t)z&15)<<28);
      memset(&meta[i*8],0,32);meta[i*8]=ax;meta[i*8+1]=ay;}
    // indirect lookup: drawId -> section
    int nDraw=300;uint32_t*look=calloc(1+nDraw,4);look[0]=nDraw;int drawSec[300];for(int i=0;i<nDraw;i++){drawSec[i]=rnd()%nSec;look[1+i]=drawSec[i];}
    Cmd*src=calloc(6000,sizeof(Cmd));uint32_t q=0;
    for(int i=0;i<nOp+nTe;i++){Cmd cm={0};uint32_t n=(rnd()%8==0)?0:1+rnd()%300;cm.count=n*6;cm.inst=1;cm.baseVertex=(int)(q*4);cm.baseInstance=rnd()%nDraw;q+=n+rnd()%5;
      if(i<nOp)src[i]=cm;else src[5000+(i-nOp)]=cm;}
    uint32_t dc[16]={0};dc[3]=nOp;dc[5]=nTe;
    float ubo[24]={0};float farSq=(t%3==0)?0.f:(float)(150*150);
    uint32_t cap[4]={3000,6000,800,800},base[4]={0,3000,9000,9800};
    uint32_t st[64]={0};for(int i=0;i<4;i++){st[12+i]=base[i];st[16+i]=cap[i];}
    GLuint bU=buf(sizeof ubo,ubo),bSt=buf(sizeof st,st),bSrc=buf(6000*sizeof(Cmd),src),bDc=buf(sizeof dc,dc),bMeta=buf(sizeof meta,meta),bRuns=buf(4*MAXRUNS*16,0),bLook=buf((1+nDraw)*4,look),bFb=buf(2*FBCAP*sizeof(Cmd),0),bRefs=buf(10600*8,0),bOc=buf(4*MAXCH*sizeof(Cmd),0),bCnt=buf(64,0);
    glUseProgram(pc);glUniform1f(0,farSq);glBindBufferBase(GL_UNIFORM_BUFFER,0,bU);
    GLuint b0[]={bSt,bSrc,bDc,bMeta,bRuns,bLook,bFb};for(int i=0;i<7;i++)glBindBufferBase(GL_SHADER_STORAGE_BUFFER,i,b0[i]);
    glDispatchCompute(1+rnd()%8,1,1);glMemoryBarrier(GL_ALL_BARRIER_BITS);
    glUseProgram(pe);glBindBufferBase(GL_SHADER_STORAGE_BUFFER,0,bSt);glBindBufferBase(GL_SHADER_STORAGE_BUFFER,4,bRuns);glBindBufferBase(GL_SHADER_STORAGE_BUFFER,5,bRefs);
    glDispatchCompute(1+rnd()%16,1,1);glMemoryBarrier(GL_ALL_BARRIER_BITS);
    glUseProgram(pm);glBindBufferBase(GL_SHADER_STORAGE_BUFFER,0,bSt);glBindBufferBase(GL_SHADER_STORAGE_BUFFER,1,bOc);glBindBufferBase(GL_SHADER_STORAGE_BUFFER,2,bCnt);
    glDispatchCompute(1,1,1);glMemoryBarrier(GL_ALL_BARRIER_BITS);glFinish();
    uint32_t*refs=malloc(10600*8);glGetNamedBufferSubData(bRefs,0,10600*8,refs);Cmd*oc=malloc(4*MAXCH*sizeof(Cmd));glGetNamedBufferSubData(bOc,0,4*MAXCH*sizeof(Cmd),oc);
    uint32_t cnt[16];glGetNamedBufferSubData(bCnt,0,64,cnt);Cmd*fb=malloc(2*FBCAP*sizeof(Cmd));glGetNamedBufferSubData(bFb,0,2*FBCAP*sizeof(Cmd),fb);
    uint32_t sto[64];glGetNamedBufferSubData(bSt,0,256,sto);
    // expected multiset per kind: count of (quad,draw) occurrences; quads are unique per command so key on quad index, value draw id
    int err=0;
    for(int kind=0;kind<2;kind++){
      int*seen=calloc(q+400,sizeof(int));int*want=calloc(q+400,sizeof(int));int*wdraw=calloc(q+400,sizeof(int));int*wbatch=calloc(q+400,sizeof(int));
      int n=kind?nTe:nOp;
      for(int i=0;i<n;i++){Cmd cm=kind?src[5000+i]:src[i];uint32_t nq=cm.count/6;int s=drawSec[cm.baseInstance];
        float lo[3]={(float)((sx[s]<<sd[s])*32),(float)((sy[s]<<sd[s])*32),(float)((sz[s]<<sd[s])*32)};float sz_=(float)(32<<sd[s]);double dd=0;
        for(int a=0;a<3;a++){float hi=lo[a]+sz_;float nn=0<lo[a]?lo[a]:(0>hi?hi:0);dd+=nn*nn;}
        int far=farSq>0&&dd>farSq;
        for(uint32_t k=0;k<nq;k++){uint32_t qi=cm.baseVertex/4+k;want[qi]++;wdraw[qi]=cm.baseInstance;wbatch[qi]=kind*2+far;}}
      for(int b=kind*2;b<kind*2+2;b++){
        uint32_t total=0;for(uint32_t k=0;k<cnt[b];k++){Cmd cm=oc[b*MAXCH+k];if(cm.count>CHUNK*6||cm.baseVertex!=(int)((base[b]+k*CHUNK)*4)||cm.inst!=1){printf("bad chunk b%d k%u\n",b,k);err++;}total+=cm.count/6;}
        uint32_t exp=sto[b]<cap[b]?sto[b]:cap[b];if(total!=exp){printf("batch %d total %u != %u\n",b,total,exp);err++;}
        for(uint32_t i=0;i<total;i++){uint32_t qi=refs[(base[b]+i)*2],dr=refs[(base[b]+i)*2+1];if(qi>=q+400){printf("garbage ref b%d i%u\n",b,i);err++;break;}seen[qi]++;if(wdraw[qi]!=(int)dr||wbatch[qi]!=b){printf("wrong draw/batch q%u\n",qi);err++;break;}}}
      if(cnt[4+kind]!=sto[8+kind]){printf("fallback count\n");err++;}
      for(uint32_t f=0;f<cnt[4+kind];f++){Cmd cm=fb[kind*FBCAP+f];for(uint32_t k=0;k<cm.count/6;k++)seen[cm.baseVertex/4+k]++;}
      for(uint32_t i=0;i<q;i++)if(seen[i]!=want[i]){printf("kind %d quad %u seen %d want %d\n",kind,i,seen[i],want[i]);err++;break;}
      free(seen);free(want);free(wdraw);free(wbatch);}
    printf("trial %2d: opaque %3d temporal %2d cmds, far %s, runs %u/%u/%u/%u, fallback %u/%u, overflow %u -> %s\n",t,nOp,nTe,farSq>0?"on ":"off",sto[4],sto[5],sto[6],sto[7],cnt[4],cnt[5],sto[10],err?"FAIL":"ok");
    fails+=err!=0;
  }
  printf(fails?"SUPERBATCH TEST FAILED\n":"SUPERBATCH TEST PASSED\n");return fails!=0;}
