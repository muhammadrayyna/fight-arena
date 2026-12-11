# Video -> urutan frame animasi. Sumber: /tmp/v3/key_<klip>/NNN.png (sudah dihapus hijaunya, BGRA).
import numpy as np, cv2, glob, os
SRC='/tmp/v3'; OUT='/home/claude/fight-arena/app/src/main/assets/chars'
for f in glob.glob(OUT+'/*.png'):
    if not f.endswith('p1_wave.png'): os.remove(f)
def load(n): return [cv2.imread(f,cv2.IMREAD_UNCHANGED) for f in sorted(glob.glob(f'{SRC}/key_{n}/*.png'))]
def body_bottom(im):
    a=im[...,3]; hsv=cv2.cvtColor(im[...,:3],cv2.COLOR_BGR2HSV)
    m=(a>200)&~((hsv[...,2]>140)&(hsv[...,1]<70))     # abaikan debu/asap terang
    ys,xs=np.where(m); return ys.max()
def anchor_x(im):
    bgr=im[...,:3].astype(np.int32); a=im[...,3]
    blk=((bgr.max(axis=2)<70)&(a>200)).astype(np.uint8)
    blk=cv2.erode(blk,np.ones((7,7),np.uint8)); ys,xs=np.where(blk>0)
    if len(xs)<200: ys,xs=np.where(a>200)
    return float(np.median(xs))
def mask(im): return (im[...,3]>128).astype(np.uint8)
def loop_len(fr,lo,hi):
    m0=mask(fr[0]); best=None
    for L in range(lo,min(hi,len(fr)-1)+1):
        d=np.abs(mask(fr[L]).astype(int)-m0).sum()
        if best is None or d<best[0]: best=(d,L)
    return best[1]
RANGES={ # nama: (klip, awal, akhir, jumlah, perataan_bawah_tiap_frame)
 'punch':('punch',14,64,34,False),'kick':('kick',8,56,32,False),'skill':('skillc',6,66,31,False),
 'block':('block',8,60,12,False),'jumppre':('jump',6,16,8,True),'jumpair':('jump',16,34,14,True),'land':('jump',34,52,14,True),
 'hurt':('hurt',8,44,25,False),'ko':('ko',2,48,24,False),'win':('win',20,68,24,False)}
clips={n:load(n) for n in 'idle walk punch kick skillc block jump hurt ko win beam'.split()}
info={}
H0=None
def feather(im,r=70):
    h,w=im.shape[:2]; a=im[...,3].astype(np.float32)
    xs=np.arange(w,dtype=np.float32); ys=np.arange(h,dtype=np.float32)
    fx=np.clip(np.minimum(xs,w-1-xs)/r,0,1); fy=np.clip(ys/r,0,1)
    fx=fx*fx*(3-2*fx); fy=fy*fy*(3-2*fy)
    out=im.copy(); out[...,3]=(a*fx[None,:]*fy[:,None]).astype(np.uint8); return out
def save(name,frames,ref,perframe,loopsec):
    global H0
    ax=anchor_x(ref); base=body_bottom(ref)
    lines=[]
    for i,im in enumerate(frames):
        im=feather(im)
        a=im[...,3]; ys,xs=np.where(a>8); x0,x1,y0,y1=xs.min(),xs.max()+1,ys.min(),ys.max()+1
        b=body_bottom(im) if perframe else base
        cv2.imwrite(f'{OUT}/{name}_{i}.png',im[y0:y1,x0:x1],[cv2.IMWRITE_PNG_COMPRESSION,9])
        lines.append(f'f {name} {i} {x0-ax:.1f} {y0-b-1:.1f}')
    return [f'a {name} {len(frames)} {loopsec:.3f}']+lines
man=[]
idle=clips['idle']; L=loop_len(idle,40,95); sel=[idle[int(round(i*L/L))] for i in range(L)]
man+=save('idle',sel,idle[0],False,L/24.0)
ys,xs=np.where(idle[0][...,3]>128); H0=ys.max()-ys.min()
walk=clips['walk']; L=loop_len(walk,20,95); sel=[walk[int(round(i*L/(L//2)))] for i in range(L//2)]
man+=save('walk',sel,walk[0],False,L/24.0)
for name,(clip,a,b,n,pf) in RANGES.items():
    fr=clips[clip]; idx=[int(round(x)) for x in np.linspace(a,min(b,len(fr)-1),n)]
    man+=save(name,[fr[i] for i in idx],fr[0],pf,0.0)
# tangan di pose dorong (frame 36-50 klip skill) dalam koordinat anchor
sc_=clips['skillc']; ax=anchor_x(sc_[0]); bs=body_bottom(sc_[0])
hx=[];hy=[]
for fi in range(36,50):
    a=sc_[fi][...,3]>128; ys,xs=np.where(a); m=xs>xs.max()-20
    hx.append(xs.max()); hy.append(ys[m].mean())
HX=float(np.mean(hx))-ax; HY=float(np.mean(hy))-bs-1
bm=clips['beam']; o0=bm[5][...,3]>40; oy_,ox_=np.where(o0); OCX=ox_.mean(); OCY=oy_.mean()
bsel=[bm[i] for i in range(3,59)]
bl=[f'a beam {len(bsel)} 0.000']
for i,im in enumerate(bsel):
    im=feather(im)
    a=im[...,3]; ys,xs=np.where(a>6); x0,x1,y0,y1=xs.min(),xs.max()+1,ys.min(),ys.max()+1
    cv2.imwrite(f'{OUT}/beam_{i}.png',im[y0:y1,x0:x1],[cv2.IMWRITE_PNG_COMPRESSION,9])
    bl.append(f'f beam {i} {HX+(x0-OCX):.1f} {HY+(y0-OCY):.1f}')
man+=bl
draw=346.0/H0
open(OUT+'/anims.txt','w').write(f'draw {draw:.4f}\n'+'\n'.join(man)+'\n')
# potret: kepala dan bahu dari frame idle pertama
im=idle[0]; ys,xs=np.where(im[...,3]>128); y0=ys.min(); cx=int(np.median(xs[ys<y0+60]))
s=int(H0*0.32); crop=im[max(0,y0-6):y0-6+s, cx-s//2:cx+s//2]
cv2.imwrite(OUT+'/p1_portrait.png',cv2.resize(crop,(192,192),interpolation=cv2.INTER_AREA))
print('H0',H0,'draw',draw,'files',len(os.listdir(OUT)))
