#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Exercise the production HBM journal with controlled CMDQ completion callbacks."""
import pathlib,re,subprocess,tempfile,resource
resource.setrlimit(resource.RLIMIT_CORE, (0, 0))
root=next(p for p in pathlib.Path(__file__).resolve().parents if (p/'build/envsetup.sh').is_file())
repo=root/'kernel/nothing/tetris-device-modules';rel='drivers/gpu/drm/mediatek/mediatek_v2/mtk_drm_crtc.c'
source=(repo/rel).read_text()
rule='rec->quarantined = error != 0;'
assert source.count(rule)==1
sources={'before':source.replace(rule,'rec->quarantined = error != 0 || rec->diagnostic_error != 0;'),'after':source}
def function(s,n):
 m=re.search(r'^static (?:void|struct tetris_hbm_transaction \*)\s*'+n+r'\(',s,re.M);assert m,n
 p=s.index('{',m.start());i=p+1;depth=1
 while depth:depth+=(s[i]=='{')-(s[i]=='}');i+=1
 return s[m.start():i]
prefix=r'''
#include <assert.h>
#include <stdbool.h>
#include <stdint.h>
#include <stddef.h>
#include <stdio.h>
#include <string.h>
#include <errno.h>
typedef uint32_t u32;typedef uint64_t u64;
#define TETRIS_HBM_TRANSACTION_SLOTS 8
#define TETRIS_HBM_COMPLETION_BYTES 8
#define BIT(n) (1U<<(n))
#define CLIENT_CFG 0
#define CRTC_PROP_HBM_ENABLE 0
#define MTK_DRM_OPT_HBM 1
#define DSI_HBM_GET_STATE 0
#define DISP_SLOT_TETRIS_HBM_TIMING(n) ((n)*2)
#define spin_lock_irqsave(l,f) ((void)(l),(f)=0)
#define spin_unlock_irqrestore(l,f) ((void)(l),(void)(f))
#define READ_ONCE(v) (v)
#define dma_rmb() ((void)0)
static int tetris_hbm_lock;static u64 ticks;
struct cmdq_pkt {void *user_priv,*cl;};
struct mtk_drm_private {void *helper_opt;};
struct dev {void *dev_private;};
struct drm_crtc {struct dev *dev;};
struct mtk_drm_crtc {struct drm_crtc base;bool enabled,hbm_requested,is_mml,is_mml_dl;struct {void *client[1];struct {void *va_base;} buf;} gce_obj;u32 words[16];};
struct mtk_crtc_state {bool prop_val[1];struct {int adjusted_mode;} base;struct cmdq_pkt *cmdq_handle;};
static bool test_en;
struct mtk_ddp_comp {struct {int (*io_cmd)(struct mtk_ddp_comp *,void *,int,bool *);} *funcs;};
static int io_cmd(struct mtk_ddp_comp *c,void *p,int op,bool *state){(void)c;(void)p;(void)op;*state=!test_en;return 0;}
static struct mtk_ddp_comp *mtk_ddp_comp_request_output(struct mtk_drm_crtc *c){(void)c;static __typeof__(*(((struct mtk_ddp_comp*)0)->funcs)) ops={io_cmd};static struct mtk_ddp_comp comp={&ops};return &comp;}
static bool mtk_crtc_is_tetris_vdo_panel(struct mtk_drm_crtc *c){(void)c;return true;}
static bool mtk_crtc_is_dc_mode(struct drm_crtc *c){(void)c;return false;}
static int mtk_drm_helper_get_opt(void *o,int n){(void)o;(void)n;return 1;}
static int drm_mode_vrefresh(int *m){return *m;}
static u64 ktime_get_ns(void){return ++ticks;}
static u32 *mtk_get_gce_backup_slot_va(struct mtk_drm_crtc *c,int n){return c->words+n;}
'''
main=r'''
int main(void){
 struct mtk_drm_private priv={0};struct dev dev={&priv};struct mtk_drm_crtc crtc={.base={&dev},.enabled=true,.gce_obj={.client={(void*)1},.buf={(void*)1}}};
 struct mtk_crtc_state state={.base={.adjusted_mode=120}};unsigned allocations=0;
 for(unsigned i=0;i<200;i++){
  struct cmdq_pkt pkt={.cl=(void*)1};test_en=(i&1)==0;state.prop_val[0]=test_en;
  tetris_hbm_transaction_begin(&crtc,&pkt,&state);
  if(!pkt.user_priv)continue;
  allocations++;
  struct tetris_hbm_transaction *rec=tetris_hbm_transaction_find(&crtc,&pkt);assert(rec);
  unsigned slot=rec-tetris_hbm_transactions;
  rec->markers=BIT(TETRIS_HBM_MARKER_BEGIN);rec->marker_error=(i%2)==0;
  crtc.words[slot*2]=rec->seq; /* Deliberately omit the diagnostic END write. */
  tetris_hbm_transaction_complete(&crtc,&pkt,0);
  assert(!pkt.user_priv && !rec->pending);
 }
 assert(allocations==200 && tetris_hbm_transactions_dropped==0);
 /* The record is reusable only after its owning packet completes. */
 struct cmdq_pkt pending={.cl=(void*)1},wrong=pending;state.prop_val[0]=test_en=true;
 tetris_hbm_transaction_begin(&crtc,&pending,&state);assert(pending.user_priv);
 struct tetris_hbm_transaction *rec=tetris_hbm_transaction_find(&crtc,&pending);assert(rec);wrong.user_priv=pending.user_priv;
 tetris_hbm_transaction_complete(&crtc,&wrong,0);assert(rec->pending && rec->owner==&pending);
 unsigned slot=rec-tetris_hbm_transactions;crtc.words[slot*2]=crtc.words[slot*2+1]=rec->seq;rec->markers=TETRIS_HBM_MARKERS_ALL;
 tetris_hbm_transaction_complete(&crtc,&pending,-ETIMEDOUT);assert(rec->quarantined && rec->status==-ETIMEDOUT);
 struct tetris_hbm_transaction *failed=rec;
 for(unsigned i=0;i<32;i++){
  struct cmdq_pkt pkt={.cl=(void*)1};tetris_hbm_transaction_begin(&crtc,&pkt,&state);assert(pkt.user_priv);
  rec=tetris_hbm_transaction_find(&crtc,&pkt);assert(rec && rec!=failed);slot=rec-tetris_hbm_transactions;
  crtc.words[slot*2]=crtc.words[slot*2+1]=rec->seq;rec->markers=TETRIS_HBM_MARKERS_ALL;
  tetris_hbm_transaction_complete(&crtc,&pkt,0);assert(!rec->quarantined && !rec->status);
 }
 assert(failed->quarantined && !tetris_hbm_transactions_dropped);
 puts("PASS: 200 incomplete-marker transitions retain sequencing capacity; successful callbacks recycle, hardware timeouts remain quarantined, foreign callbacks cannot free pending owners");
}
'''
with tempfile.TemporaryDirectory() as d:
 for name,s in sources.items():
  declarations=s[s.index('enum tetris_hbm_marker {'):s.index('static DEFINE_SPINLOCK(tetris_hbm_lock);')]
  globals='static struct tetris_hbm_transaction tetris_hbm_transactions[8];static u32 tetris_hbm_transaction_seq,tetris_hbm_transactions_dropped;\n'
  stub='static struct tetris_hbm_scan_snapshot tetris_hbm_scan_claim_locked(struct mtk_drm_crtc *c,bool en){(void)c;(void)en;return (struct tetris_hbm_scan_snapshot){0};}\n'
  text=prefix+declarations+globals+stub+'\n'.join(function(s,n) for n in ('tetris_hbm_transaction_find','tetris_hbm_transaction_begin','tetris_hbm_transaction_complete'))+main
  p=pathlib.Path(d)/(name+'.c');p.write_text(text);exe=p.with_suffix('')
  subprocess.run(['cc','-std=gnu11','-Wall','-Wextra','-Werror','-fsanitize=address,undefined','-g',str(p),'-o',str(exe)],check=True)
  r=subprocess.run([str(exe)],capture_output=True,text=True,env={'ASAN_OPTIONS':'detect_leaks=0'})
  print(name,r.returncode,r.stdout.strip(),r.stderr[-300:])
  assert (r.returncode==0)==(name=='after')
