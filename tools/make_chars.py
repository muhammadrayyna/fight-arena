# Proses pose hasil chroma-key (/tmp/f1) -> PNG kecil + offset terhadap titik pijakan (anchor).
import numpy as np, cv2, os
SRC='/tmp/f1'; OUT='/home/claude/arena-fighter/app/src/main/assets/chars'
S=0.28
POSES=['idle','walk1','walk2','punch','kick','skill','block','jump','hurt','ko','win']
offs={}
def anchor_x(im):
    bgr=im[...,:3].astype(np.int32); a=im[...,3]
    mx=bgr.max(axis=2)
    blk=((mx<62)&((bgr[...,0]-bgr[...,2])<40)&(a>200)).astype(np.uint8)   # baju hitam (bukan jubah biru)
    blk=cv2.erode(blk,np.ones((13,13),np.uint8))                           # buang garis tepi tipis
    ys,xs=np.where(blk>0)
    if len(xs)<500:
        ys,xs=np.where(a>200)
    return float(np.median(xs))
for pose in POSES:
    im=cv2.imread(f'{SRC}/{pose}.png',cv2.IMREAD_UNCHANGED)
    wave=None
    if pose=='skill':
        # pisahkan gelombang energi (cyan/putih terang di kanan badan)
        hsv=cv2.cvtColor(im[...,:3],cv2.COLOR_BGR2HSV)
        H,Sa,V=hsv[...,0].astype(int),hsv[...,1].astype(int),hsv[...,2].astype(int)
        xx=np.arange(im.shape[1])[None,:].repeat(im.shape[0],0)
        cy=((H>=80)&(H<=125)&(V>150)&(Sa>40))|((V>215)&(Sa<110))
        E=(cy&(xx>1250)&(im[...,3]>10)).astype(np.uint8)
        E=cv2.morphologyEx(E,cv2.MORPH_CLOSE,np.ones((9,9),np.uint8))
        core=cv2.morphologyEx(E,cv2.MORPH_OPEN,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(35,35)))   # sisakan bagian tebal (bulan sabit)
        n,lab,st,_=cv2.connectedComponentsWithStats(core)
        big=1+int(np.argmax(st[1:,cv2.CC_STAT_AREA]))
        core=(lab==big).astype(np.uint8)
        keep=cv2.dilate(core,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(61,61)))&cv2.dilate(E,np.ones((5,5),np.uint8))
        keep=cv2.dilate(keep,np.ones((5,5),np.uint8))
        wave=im.copy(); wave[...,3]=(im[...,3]*keep).astype(np.uint8)
        im=im.copy(); im[...,3]=(im[...,3]*(1-keep)).astype(np.uint8)
        cv2.imwrite('/tmp/f1/skill_body.png',im); cv2.imwrite('/tmp/f1/skill_wave.png',wave)
    ax=anchor_x(im)
    ys,xs=np.where(im[...,3]>8)
    x0,x1,y0,y1=xs.min(),xs.max()+1,ys.min(),ys.max()+1
    offs[pose]=((x0-ax)*S,(y0-y1)*S)       # kiri-atas bitmap relatif anchor (anchor = tengah badan, dasar = telapak kaki)
    crop=im[y0:y1,x0:x1]
    small=cv2.resize(crop,(max(1,int((x1-x0)*S)),max(1,int((y1-y0)*S))),interpolation=cv2.INTER_AREA)
    cv2.imwrite(f'{OUT}/p1_{pose}.png',small,[cv2.IMWRITE_PNG_COMPRESSION,9])
    if wave is not None:
        ys,xs=np.where(wave[...,3]>8)
        wx0,wx1,wy0,wy1=xs.min(),xs.max()+1,ys.min(),ys.max()+1
        offs['wave']=((wx0-ax)*S,(wy0-y1)*S)
        wc=wave[wy0:wy1,wx0:wx1]
        cv2.imwrite(f'{OUT}/p1_wave.png',cv2.resize(wc,(int((wx1-wx0)*S),int((wy1-wy0)*S)),interpolation=cv2.INTER_AREA),[cv2.IMWRITE_PNG_COMPRESSION,9])
        print('wave',wx1-wx0,wy1-wy0)
    print(pose,'anchor',round(ax),'bbox',x0,y0,x1,y1)
im=cv2.imread(f'{SRC}/portrait.png',cv2.IMREAD_UNCHANGED)
# potret: kepala + bahu, persegi
crop=im[120:1500, 560:1940]
cv2.imwrite(f'{OUT}/p1_portrait.png',cv2.resize(crop,(192,192),interpolation=cv2.INTER_AREA))
with open(f'{OUT}/offsets.txt','w') as f:
    for k,v in offs.items(): f.write(f'{k} {v[0]:.1f} {v[1]:.1f}\n')
