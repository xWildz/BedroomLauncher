// A tiny Game Boy Advance program for testing the shiny hunter. It is NOT a Pokemon game: no graphics, no text,
// just memory laid out the way pokeemerald-expansion lays it out, and screens that react to buttons at the same
// kind of pace. Build with -DSCENE=0 (legendary), 1 (first starter), 2 (wild grass), and -DSHIFT=n to move things.
typedef unsigned char u8; typedef unsigned short u16; typedef unsigned int u32; typedef signed short s16;
#define KEYINPUT (*(volatile u16*)0x04000130)
#define VCOUNT (*(volatile u16*)0x04000006)
#define DISPCNT (*(volatile u16*)0x04000000)
#define BACKDROP (*(volatile u16*)0x05000000)
#define SRAM ((volatile u8*)0x0E000000)
#define EW __attribute__((section(".ewram")))
enum { A=1,B=2,SEL=4,START=8,RIGHT=16,LEFT=32,UP=64,DOWN=128 };
#ifndef ODDS
#define ODDS 12
#endif
const char saveType[] __attribute__((used,aligned(4))) = "SRAM_V113";

typedef void (*Cb)(void);
struct Main { Cb cb1, cb2, saved, vbl, hbl, vcount, serial; u16 intrCheck; u32 vc1, vc2; u16 raw, newRaw, held, newk, rep, cnt, w1, w2; u8 oam[0x400]; u8 state; u8 flags; };
struct Mon { u32 pid, ot; u8 nick[10]; u8 lang, flags, otName[7], marks; u16 sum, hpl; u32 sec[12]; u32 status; u8 level, mail; u16 hp, maxhp, st[5]; };
_Static_assert(sizeof(struct Mon)==100,"mon"); _Static_assert(__builtin_offsetof(struct Main,vc2)==0x24,"vc2");
_Static_assert(__builtin_offsetof(struct Main,raw)==0x28,"raw"); _Static_assert(__builtin_offsetof(struct Main,state)==0x438,"state");

u32 iwJunk[37+SHIFT*5] = {1};
struct Main gMain;
u8 *gSave; u8 *gSaveOld;
u32 rng[2];
struct { u32 a,b,c,ctr; } gRng; // the game's own generator, as in pokeemerald-expansion
u8 ewJunk[0x1234+SHIFT*0x40] EW;
struct { char magic[8]; u32 met, shinyMet, moves, items, resets, balls[3], x, y, lastShiny, ran, lost, ranFromShiny; } truth EW;
u8 partyCount[4] EW;
struct Mon party[4][6] EW;
u8 box[300][80] EW;
u8 saveHeap[0x2000] EW;
static const u8 off0[24]={0,0,0,0,0,0,1,1,2,3,2,3,1,1,2,3,2,3,1,1,2,3,2,3};
#define MYOT 0x3A7F51C2u

static u32 rnd(void){ u32 a=rng[0]*1664525u+1013904223u; rng[0]=a; a^=a>>15; a*=0x2c1b3c6d; a^=a>>12; return a; }
static u32 R32(void){ u32 o=gRng.a+gRng.b+gRng.ctr; gRng.ctr++; gRng.a=gRng.b^(gRng.b>>9); gRng.b=gRng.c*9; gRng.c=o+((gRng.c<<21)|(gRng.c>>11)); return o; }
static void seed(u32 s){ gRng.a=gRng.b=0; gRng.c=s; gRng.ctr=1; for(int i=0;i<16;i++)R32(); }
#ifndef CHARM
#define CHARM 0
#endif
static void copy(void*d,const void*s,u32 n){u8*a=d;const u8*b=s;while(n--)*a++=*b++;}
static void zero(void*d,u32 n){u8*a=d;while(n--)*a++=0;}
static u32 sv(u32 o,u32 p){ return (o>>16)^(o&0xffff)^(p>>16)^(p&0xffff); }

#ifndef SURE
#define SURE 0
#endif
static u32 rollIvs(void){ // SetBoxMonIVs (one number for all six), or ResolveIVs (-DSIX: one each); SURE = perfectIVCount
  u32 iv[6], left[6]; for(int i=0;i<6;i++) left[i]=i;
#ifdef SIX
  for(int i=0;i<6;i++) iv[i]=(R32()>>16)%32;
#else
  u32 v=R32(); iv[0]=v&31; iv[1]=(v>>5)&31; iv[2]=(v>>10)&31; v>>=16; iv[3]=v&31; iv[4]=(v>>5)&31; iv[5]=(v>>10)&31;
#endif
  for(int i=0;i<SURE;i++){ u32 k=(R32()>>16)%(6-i); iv[left[k]]=31; for(int j=k;j<5;j++) left[j]=left[j+1]; }
  u32 w=0; for(int i=5;i>=0;i--) w=(w<<5)|iv[i]; return w;
}
static const u8 off3[24]={3,2,3,2,1,1,3,2,3,2,1,1,3,2,3,2,1,1,0,0,0,0,0,0};
static void make(struct Mon*m,u32 species,const char*name,u32 lvl,u32 ot,int canShine){
  zero(m,100); u32 iv=rnd()&0x3fffffff; u32 p=rnd(); int want = canShine && (rnd()>>8)%ODDS==0;
  int mod = want && (rnd()&1);                       // half of the shinies come from the "extra roll" flag
  if(want&&!mod){ p&=0xffff; p|=((p^(ot>>16)^(ot&0xffff)^(rnd()&7))&0xffff)<<16; } else while(sv(ot,p)<8) p=rnd();
#ifdef NATURAL
  if(canShine){ // exactly like CreateBoxMon + ComputePlayerShinyOdds
    p=R32(); u32 x=p; int rolls=CHARM; while(sv(ot,x)>=8&&rolls>0){x=R32();rolls--;} mod=(sv(ot,x)<8)!=(sv(ot,p)<8); iv=rollIvs(); }
#endif
  m->pid=p; m->ot=ot;
  for(int i=0;i<10;i++) m->nick[i]=0xff;
  u32 n11=0xff,n12=0xff;
  for(int i=0;name[i];i++){ u8 c=name[i]; u8 g = c>='a'?0xD5+c-'a': c>='A'?0xBB+c-'A':0; if(i<10)m->nick[i]=g; else if(i==10)n11=g; else n12=g; }
  m->flags=2; m->level=lvl; m->maxhp=20+lvl*2; m->hp=m->maxhp; m->hpl = mod?0x4000:0;
  u32 s[12]; for(int i=0;i<12;i++) s[i]=rnd();
  u32 g=off0[p%24]*3; s[g]=species|(5u<<11); s[g+1]=12345|(n11<<21); s[g+2]=(s[g+2]&0xffff)|((4|(n12<<6))<<16);
  s[off3[p%24]*3+1]=iv;
  u32 sum=0; for(int i=0;i<12;i++){ sum+=s[i]+(s[i]>>16); m->sec[i]=s[i]^p^ot; } m->sum=sum;
}
static int isShiny(struct Mon*m){ return (sv(m->ot,m->pid)<8) != ((m->hpl>>14)&1); }

static u32 t, sub, sel, cur, moving, face=99, dir; static s16 tx,ty;
static void boot(void); static void title(void); static void menu(void); static void load(void); static void field(void);
static void choose(void); static void initBattle(void); static void battle(void); static void bag(void); static void endBattle(void);
static void cb1(void){} static void isr(void){}
static void go(Cb c){ gMain.cb2=c; t=0; sub=0; }
#define POS ((s16*)gSave)

static void placeSave(void){ u8*to=saveHeap+((rnd()>>5)&127)*4; if(gSave==to) to+=8; static u8 tmp[0x600] EW; copy(tmp,gSave,0x600); for(int i=0;i<0x2000;i+=4)*(u32*)(saveHeap+i)=rnd()&0x3fffffff; copy(to,tmp,0x600); gSave=to; }
static void boot(void){ if(++t>70) go(title); }
static void title(void){ if(++t>40&&(gMain.newk&(A|START))) go(menu); }
static void menu(void){ if(++t>30&&(gMain.newk&A)) go(load); }
static void load(void){
  if(++t==1){
    zero(party,sizeof party); zero(partyCount,4);
    for(int i=0;i<0x2000;i+=4)*(u32*)(saveHeap+i)=rnd()&0x3fffffff;
    gSave=saveHeap+((rnd()>>5)&127)*4; zero(gSave,0x600);
    POS[0]=10; POS[1]=12; gSave[4]=3; gSave[5]=7; *(u16*)(gSave+0x32)=44;
    u32 keep=rng[0]; rng[0]=777; // the saved party is always the same
#if SCENE!=1
    make(&party[0][0],260,"SWAMPERT",60,MYOT,0); make(&party[0][1],25,"Flutter Mane",33,0x11112222,0); partyCount[0]=2;
#endif
    rng[0]=keep;
    gSave[0x234]=partyCount[0]; copy(gSave+0x238,party[0],600);
    *(u32*)(gSave+0x490)=rnd();
  }
  if(t>35){ gMain.cb1=cb1; face=99; moving=0; go(field); }
}
static void meet(u32 sp,const char*n,u32 l){ make(&party[1][0],sp,n,l,MYOT,1); partyCount[1]=1; truth.met++; truth.lastShiny=isShiny(&party[1][0]); truth.shinyMet+=truth.lastShiny; }
static void field(void){
  t++;
#if SCENE==0
  if(sub==0){ if(gMain.newk&A){sub=1;t=0;} }
  else if(sub<3){ if(t>45&&(gMain.newk&(A|B))){sub++;t=0;} }
  else if(sub==3){ if(t>50){ meet(150,"Mewtwo",75); sub=4;t=0; } }
  else if(t>60) go(initBattle);
#elif SCENE==1
  if(sub==0){ if(gMain.newk&A){sub=1;t=0;} } else if(t>30){ sel=1; go(choose); }
#else
  if(moving){ if(--moving==0 && (rnd()>>7)%6==0 && POS[0]>=5&&POS[0]<=15){ meet(1+(rnd()>>9)%1000,"Gastrodon",24);
#ifdef TRAINER
    if(truth.met==TRAINER) make(&party[1][0],261,"Poochyena",24,0x77778888,0); // someone else's Pokemon: a trainer
#endif
    sub=9; t=0; } return; }
  if(sub==9){ if(t>40) go(initBattle); return; }
  u32 k=gMain.held&(LEFT|RIGHT|UP|DOWN); if(!k) return;
  if(k!=face){ face=k; if(dir!=k){dir=k; t=0;} return; }
  if(t<8) return;
  int nx=POS[0]+(k==RIGHT)-(k==LEFT), ny=POS[1]+(k==DOWN)-(k==UP);
  #ifdef WALLS
  if(nx!=10) return; if(ny<11||ny>14) return;
  #endif
  if(nx<2||nx>18||ny<2||ny>20) return; POS[0]=nx; POS[1]=ny; moving=16;
#endif
}
static void choose(void){
  t++; u32 k=gMain.newk;
  if(sub==0){ if(k&A){sub=1;t=0;} else if((k&LEFT)&&sel>0){sel--;} else if((k&RIGHT)&&sel<2){sel++;} }
  else if(sub==1){ if(t>55){sub=2;t=0;} }
  else if(sub==2){ if(k&A){ static const char*const n[3]={"Treecko","Torchic","Mudkip"}; make(&party[0][0],252+sel*3,n[sel],5,MYOT,1); partyCount[0]=1;
      truth.met++; truth.balls[sel]++; truth.lastShiny=isShiny(&party[0][0]); truth.shinyMet+=truth.lastShiny; sub=3;t=0; } else if(k&B){sub=0;t=0;} }
  else if(t>45){ make(&party[1][0],263,"Zigzagoon",2,MYOT,0); go(initBattle); }
}
static void initBattle(void){ gMain.cb1=0; gMain.flags|=2; if(++t>60){ cur=0; go(battle);} }
static void battle(void){
  t++; u32 k=gMain.newk;
  if(sub==0){ if(t>220||(t>120&&(k&(A|B)))){sub=1;t=0;cur=0;} }          // intro, can be hurried
  else if(sub==1){                                                       // FIGHT BAG / POKEMON RUN
    if(t<20) return;
    if(k&A){ t=0; if(cur==0)sub=2; else if(cur==1)go(bag); else if(cur==2)go(bag); else { if(rnd()%5)sub=4; else {sub=5; party[0][0].hp-=2;} } }
    else if(k&LEFT)cur&=~1; else if(k&RIGHT)cur|=1; else if(k&UP)cur&=~2; else if(k&DOWN)cur|=2; }
  else if(sub==2){ if(t<10) return; if(k&A){truth.moves++;sub=5;t=0;} else if(k&B){sub=1;t=0;} }
  else if(sub==4){ if(t>50){ truth.ran++; if(truth.lastShiny)truth.ranFromShiny++; go(endBattle);} }
  else if(sub==5){ if(t>150){sub=1;t=0;} }
}
static void bag(void){ t++; if(sub==0){ if(t<40)return; if(gMain.newk&A){sub=1;t=0;} else if(gMain.newk&B){go(battle);sub=1;} } else { if(gMain.newk&A){truth.items++;go(battle);sub=5;} else if(gMain.newk&B)sub=0; } }
static void endBattle(void){ if(++t==1){ gMain.flags&=~2; placeSave(); } if(t>30){ gMain.cb1=cb1; face=99; moving=0; go(field);} }

int main(void){
  DISPCNT=0;
  for(int i=0;i<37;i++) iwJunk[i]=0x08000101+i*8; // pointer-looking decoys
  u32 c = SRAM[0]|(SRAM[1]<<8); c++; SRAM[0]=c; SRAM[1]=c>>8;
  seed(c*77777u); rng[0]=c*0x9E3779B9u; for(int i=0;i<20;i++)rnd();
  zero(&gMain,sizeof gMain);
  { u32 keep=rng[0]; rng[0]=4242; for(int i=0;i<300;i++){ static struct Mon m EW; make(&m,1+i,"Boxed",50,MYOT,0); copy(box[i],&m,80);} for(u32 i=0;i<sizeof ewJunk;i+=4)*(u32*)(ewJunk+i)=rnd(); rng[0]=keep; }
  copy(truth.magic,"TRUTH!!",8); truth.resets=c;
  gMain.vbl=isr; gMain.hbl=isr; gMain.vcount=isr; gMain.serial=isr;
  go(boot);
  for(;;){
    while(VCOUNT>=160); while(VCOUNT<160);
    gMain.vc2++; gMain.vc1=rnd()&0xffff; R32();
    if(gMain.cb2==field&&sub==0&&(rnd()>>9)%50==0) R32(); // people walking about
    u16 k=~KEYINPUT&0x3ff; gMain.newRaw=k&~gMain.raw; gMain.raw=k; gMain.newk=gMain.newRaw; gMain.held=k;
    if((k&(A|B|START|SEL))==(A|B|START|SEL)){ while((~KEYINPUT&0x3ff)==(A|B|START|SEL)); __asm__ volatile("mov r3,#0x80\n lsl r3,r3,#0x14\n bx r3":::"r3"); }
    gMain.cb2(); if(gSave){truth.x=POS[0];truth.y=POS[1];}
    BACKDROP = gMain.vc2;
  }
}
