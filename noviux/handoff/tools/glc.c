// headless GL shader compile checker: glc <type:comp|vert|frag> file [type file ...] ; links all given stages into one program
#include <EGL/egl.h>
#include <EGL/eglext.h>
#define GL_GLEXT_PROTOTYPES
#include <GL/glcorearb.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
static char* rd(const char*p){FILE*f=fopen(p,"rb");if(!f){perror(p);exit(2);}fseek(f,0,2);long n=ftell(f);fseek(f,0,0);char*b=malloc(n+1);fread(b,1,n,f);b[n]=0;fclose(f);return b;}
int main(int argc,char**argv){
  EGLDisplay d=eglGetDisplay(EGL_DEFAULT_DISPLAY);
  if(!eglInitialize(d,0,0)){fprintf(stderr,"egl init failed\n");return 3;}
  eglBindAPI(EGL_OPENGL_API);
  EGLint ca[]={EGL_CONTEXT_MAJOR_VERSION,4,EGL_CONTEXT_MINOR_VERSION,6,EGL_CONTEXT_OPENGL_PROFILE_MASK,EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT,EGL_NONE};
  EGLint cfa[]={EGL_RENDERABLE_TYPE,EGL_OPENGL_BIT,EGL_NONE};EGLConfig cfg;EGLint nc;
  eglChooseConfig(d,cfa,&cfg,1,&nc);
  EGLContext c=eglCreateContext(d,nc?cfg:0,EGL_NO_CONTEXT,ca);
  if(!c){fprintf(stderr,"ctx failed %x\n",eglGetError());return 3;}
  eglMakeCurrent(d,EGL_NO_SURFACE,EGL_NO_SURFACE,c);
  if(argc<2){printf("%s | %s | %s\n",glGetString(GL_RENDERER),glGetString(GL_VERSION),glGetString(GL_SHADING_LANGUAGE_VERSION));GLint n;glGetIntegerv(GL_NUM_EXTENSIONS,&n);for(int i=0;i<n;i++){const char*e=(const char*)glGetStringi(GL_EXTENSIONS,i);if(strstr(e,"subgroup")||strstr(e,"int64")||strstr(e,"clip_control")||strstr(e,"indirect"))printf(" %s\n",e);}return 0;}
  GLuint prog=glCreateProgram();int ok=1;
  for(int i=1;i+1<argc;i+=2){GLenum t=!strcmp(argv[i],"comp")?GL_COMPUTE_SHADER:!strcmp(argv[i],"vert")?GL_VERTEX_SHADER:GL_FRAGMENT_SHADER;
    GLuint s=glCreateShader(t);const char*src=rd(argv[i+1]);glShaderSource(s,1,&src,0);glCompileShader(s);GLint st;glGetShaderiv(s,GL_COMPILE_STATUS,&st);
    char log[16384];glGetShaderInfoLog(s,sizeof log,0,log);if(!st||log[0])printf("[%s %s] %s\n%s",argv[i],argv[i+1],st?"warn":"COMPILE FAILED",log);if(!st)ok=0;glAttachShader(prog,s);}
  if(ok){glLinkProgram(prog);GLint st;glGetProgramiv(prog,GL_LINK_STATUS,&st);char log[16384];glGetProgramInfoLog(prog,sizeof log,0,log);if(!st){printf("LINK FAILED\n%s",log);ok=0;}}
  printf(ok?"OK\n":"FAIL\n");return ok?0:1;}
