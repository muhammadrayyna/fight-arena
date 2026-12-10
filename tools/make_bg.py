# Latar arena malam (placeholder prosedural, lebar 3200 supaya kamera bisa menggulir).
import numpy as np, random, math
from PIL import Image, ImageDraw, ImageFilter
random.seed(11); np.random.seed(11)
W,H=3200,1080; HZ=626
yy=np.linspace(0,1,H)[:,None,None]
top=np.array([5,9,38.]);hor=np.array([88,62,128.])
sky=top*(1-yy)+hor*yy
sky=np.repeat(sky,W,axis=1)
img=Image.fromarray(np.clip(sky,0,255).astype(np.uint8))
d=ImageDraw.Draw(img)
for _ in range(260):
    x=random.randint(0,W);y=random.randint(0,int(HZ*0.8));r=random.choice([1,1,1,2]);b=random.randint(150,255)
    d.ellipse([x-r,y-r,x+r,y+r],fill=(b,b,255))
# bulan + cahaya
mx,my=2250,250
glow=Image.new('L',(W,H),0);gd=ImageDraw.Draw(glow)
for r,a in [(420,25),(300,40),(210,70),(150,120)]: gd.ellipse([mx-r,my-r,mx+r,my+r],fill=a)
glow=glow.filter(ImageFilter.GaussianBlur(40));img.paste(Image.new('RGB',(W,H),(190,200,255)),(0,0),glow)
d=ImageDraw.Draw(img); d.ellipse([mx-110,my-110,mx+110,my+110],fill=(240,244,255))
d.ellipse([mx-60,my-30,mx-20,my+10],fill=(220,226,245));d.ellipse([mx+20,my+30,mx+70,my+80],fill=(224,230,248))
# gunung
def ridge(base,amp,col,seed):
    rnd=random.Random(seed);pts=[(0,HZ+5)];y=base
    for x in range(0,W+40,40):
        y+=rnd.uniform(-amp,amp);y=max(base-amp*4,min(base+amp*2,y));pts.append((x,y))
    pts.append((W,HZ+5));d.polygon(pts,fill=col)
ridge(HZ-190,38,(40,40,92),1);ridge(HZ-120,30,(28,28,70),2);ridge(HZ-60,22,(18,18,52),3)
# pilar reruntuhan
def pillar(x,h,w,col):
    d.rectangle([x-w//2,HZ-h,x+w//2,HZ+6],fill=col)
    d.rectangle([x-w//2-14,HZ-h-26,x+w//2+14,HZ-h],fill=col)
    d.rectangle([x-w//2-8,HZ-30,x+w//2+8,HZ+6],fill=tuple(int(c*0.85) for c in col))
    for k in range(1,4): d.line([(x-w//2+k*w//4,HZ-h+10),(x-w//2+k*w//4,HZ-30)],fill=tuple(int(c*0.7) for c in col),width=3)
for x,h,w in [(300,330,64),(760,260,54),(1200,360,70),(1950,300,60),(2700,340,66),(3050,250,52)]: pillar(x,h,w,(34,34,76))
# lentera menyala
lan=Image.new('L',(W,H),0);ld=ImageDraw.Draw(lan);pts=[]
for x in [520,980,1480,1760,2300,2880]:
    y=HZ-120-random.randint(0,40);pts.append((x,y))
    d.line([(x,y-120),(x,y-20)],fill=(30,30,60),width=3)
    d.rounded_rectangle([x-16,y-20,x+16,y+34],6,fill=(255,170,80))
    ld.ellipse([x-90,y-80,x+90,y+100],fill=110)
lan=lan.filter(ImageFilter.GaussianBlur(35));img.paste(Image.new('RGB',(W,H),(255,150,70)),(0,0),lan)
a=np.array(img).astype(np.float32)
# lantai batu
yg,xg=np.mgrid[HZ:H,0:W]
k=(yg-HZ)/(H-HZ)
fl=np.array([62,64,104.])*(1-k[...,None])+np.array([22,22,44.])*k[...,None]
a[HZ:]=fl
# garis ubin perspektif
vx=W/2;line=Image.new('L',(W,H),0);dl=ImageDraw.Draw(line)
n=0;y=HZ+4;step=6
while y<H:
    dl.line([(0,y),(W,y)],fill=int(70+120*(y-HZ)/(H-HZ)),width=2);y+=step;step*=1.23
for i in range(-26,27):
    dl.line([(vx+i*40,HZ),(vx+i*340,H)],fill=60,width=2)
line=line.filter(ImageFilter.GaussianBlur(0.8))
la=np.array(line).astype(np.float32)/255.0
a=a*(1-0.25*la[...,None])+np.array([150,150,220.])*0.45*la[...,None]
# noise batu + pantulan bulan
nz=np.random.rand(H,W)*14-7;a[HZ:]+=nz[HZ:,:,None]
refl=np.exp(-((xg-mx)/260.0)**2)*np.clip(1-k*1.1,0,1)*0.30
a[HZ:]+=refl[...,None]*np.array([120,130,190.])
# vignette tepi
xx=np.linspace(-1,1,W)[None,:]; v=1-0.35*np.clip(np.abs(xx)**3,0,1)
a*=v[...,None]
out=Image.fromarray(np.clip(a,0,255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(0.7))
out.save('/home/claude/arena-fighter/app/src/main/assets/bg_arena.jpg',quality=84)
out.resize((1600,540)).save('/tmp/f1/bg_preview.jpg')
