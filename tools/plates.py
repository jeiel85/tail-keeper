"""art/plates 의 원본 그림으로 앱이 쓰는 터널 그림 네 장을 만든다.
쓰는 법: python tools/plates.py [나올 폴더]   (기본값은 res/drawable-nodpi)

1. 켜짐·앞차·정전 그림을 기준 그림(ref)에 맞춰 1픽셀 안으로 겹친다.
2. 벽의 선이 모두 셰이더의 소실점 (474, 895)로 모이게 편다.
3. 앞차를 오려 네 배 크기의 가까운 그림으로 바꾸고, 후미등이 길과 벽에 비춘 빛만 따로 뽑는다."""
import pathlib, sys
import cv2, numpy as np
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[1]
OUT = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "app/src/main/res/drawable-nodpi"
read = lambda name: np.asarray(Image.open(ROOT / f"art/plates/{name}.webp").convert("RGB"))[..., ::-1].copy()
plates = {}

ref=read('ref'); H,W=ref.shape[:2]
def feat(im): 
    g=cv2.cvtColor(im,cv2.COLOR_BGR2GRAY).astype(np.float32)/255
    g=np.log(g+.02); g=cv2.GaussianBlur(g,(0,0),1.5)-cv2.GaussianBlur(g,(0,0),14); return g.astype(np.float32)
mask=np.full((H,W),255,np.uint8); mask[830:1500,360:590]=0; mask[1150:]=0; mask[860:930]=0
R=feat(ref)
for o in ('lit','car','dark'):
    im=read(o); h,w=im.shape[:2]
    M=np.array([[w/W,0,0],[0,h/H,0]],np.float32)
    s=cv2.warpAffine(im,M,(W,H),flags=cv2.INTER_CUBIC|cv2.WARP_INVERSE_MAP)
    cc0=cv2.computeECC(R,feat(s),mask)
    M2=np.eye(2,3,dtype=np.float32)
    cc,M2=cv2.findTransformECC(R,feat(s),M2,cv2.MOTION_AFFINE,(3,200,1e-7),mask,5)
    T=np.vstack([M,[0,0,1]])@np.vstack([M2,[0,0,1]]); M=T[:2].astype(np.float32)
    out=cv2.warpAffine(im,M,(W,H),flags=cv2.INTER_CUBIC|cv2.WARP_INVERSE_MAP,borderMode=cv2.BORDER_REPLICATE)
    plates[o]=out; print(o,'before %.3f after %.3f'%(cc0,cc),M.round(4).tolist())

VPX,VPY=474.,895.
# 세로로 뻗은 선들이 그림마다 조금씩 다른 점으로 모인다. 기울기별로 재서 한 점으로 모은다.
S=np.array([-3,-.457,.303,1.18,1.776,2.4]); Y=np.array([876,876,891.6,906,911,912.])
gx,gy=np.meshgrid(np.arange(W,dtype=np.float32),np.arange(H,dtype=np.float32))
s=(VPY-gy)/np.maximum(np.abs(gx-VPX),1); yv=np.interp(s,S,Y)
# 소실점 바로 옆에서는 접히지 않게 한 값으로 옮긴다
r=np.hypot(gx-VPX,gy-VPY); t=np.clip((r-40)/130,0,1); t=t*t*(3-2*t)
src=(gy+(yv-VPY)*t-10*(1-t)).astype(np.float32); src=cv2.GaussianBlur(src-gy,(0,0),6)+gy
fix=lambda im:cv2.remap(im,gx,src,cv2.INTER_CUBIC,borderMode=cv2.BORDER_REPLICATE)
lit,dark=[fix(plates[n]).astype(np.float32) for n in('lit','dark')]

def save(a,n,q=90,al=None):
    a=np.clip(a,0,255).astype(np.uint8)[...,::-1]
    im=Image.fromarray(a if al is None else np.dstack([a,np.clip(al*255,0,255).astype(np.uint8)])); im.save(OUT/(n+'.webp'),quality=q,method=6)
save(lit,'tunnel_lit',91); save(dark,'tunnel_dark',90)
car,emp=[plates[n].astype(np.float32) for n in('car','lit')]
# 차 몸체. 작은 그림의 차이로 자리를 잡고 큰 그림에서 가장자리를 다듬는다
gc=np.full((H,W),cv2.GC_BGD,np.uint8); df=np.abs(car-emp).max(2); y0,y1,x0,x1=836,950,388,560
gc[y0:y1,x0:x1]=cv2.GC_PR_BGD; gc[(df>22)&(gc==cv2.GC_PR_BGD)]=cv2.GC_PR_FGD; gc[868:930,408:542]=cv2.GC_FGD
cv2.grabCut(np.clip(car*1.6,0,255).astype(np.uint8),gc,None,np.zeros((1,65)),np.zeros((1,65)),5,cv2.GC_INIT_WITH_MASK)
def big(m):
    m=cv2.morphologyEx(m,cv2.MORPH_CLOSE,np.ones((5,5),np.uint8)); n,l,s,c=cv2.connectedComponentsWithStats(m); return (l==1+np.argmax(s[1:,4])).astype(np.uint8)
low=big(((gc==1)|(gc==3)).astype(np.uint8))
hi=cv2.resize(read('car_close'),(960,720),interpolation=cv2.INTER_AREA)
g=cv2.resize(low[806:986,354:594],(960,720),interpolation=cv2.INTER_LINEAR); core=cv2.erode(g,np.ones((25,25),np.uint8)); outer=cv2.dilate(g,np.ones((21,21),np.uint8))
gc=np.where(outer==0,cv2.GC_BGD,np.where(core>0,cv2.GC_FGD,np.where(g>0,cv2.GC_PR_FGD,cv2.GC_PR_BGD))).astype(np.uint8); gc[575:]=cv2.GC_BGD
cv2.grabCut(np.clip(hi.astype(np.float32)*1.5,0,255).astype(np.uint8),gc,None,np.zeros((1,65)),np.zeros((1,65)),6,cv2.GC_INIT_WITH_MASK)
m=big(((gc==1)|(gc==3)).astype(np.uint8)); m=cv2.medianBlur(m*255,9)
for x0,x1 in((154,254),(706,802)): cv2.rectangle(m,(x0,430),(x1,556),255,-1); cv2.ellipse(m,((x0+x1)//2,556),((x1-x0)//2,14),0,0,180,255,-1)
cv2.rectangle(m,(180,470),(780,520),255,-1)
a=cv2.GaussianBlur(m.astype(np.float32)/255,(0,0),1.3); a=np.clip((a-.35)/.65,0,1)
h=hi.astype(np.float32); red=np.clip(h[...,2]-1.25*np.maximum(h[...,1],h[...,0]),0,255); red[(red<70)]=0; red[480:]=0
hot=cv2.dilate(red,np.ones((3,3),np.uint8)); bloom=cv2.GaussianBlur(hot,(0,0),5)*1.1+cv2.GaussianBlur(hot,(0,0),16)*1.3+cv2.GaussianBlur(hot,(0,0),42)*1.2
body=h*.92; body[...,2]=np.maximum(body[...,2],hot)+bloom; w=np.clip((hot-150)/105,0,1)*150; body[...,1]+=w; body[...,0]+=w*.8
# 바닥에 닿은 그늘
sh=np.zeros((720,960),np.float32); cv2.ellipse(sh,(480,556),(330,30),0,0,360,1.0,-1); cv2.rectangle(sh,(190,515),(770,560),1.0,-1); sh=cv2.GaussianBlur(sh,(0,0),13)*.94
out=a+sh*(1-a); body=body*(a/np.maximum(out,1e-3))[...,None]; save(body,'tunnel_car',90,out)
# 후미등이 비춘 빛
g=np.clip(car-emp,0,255); red=np.clip(g[...,2]-np.maximum(g[...,1],g[...,0]),0,255)
red*=1-cv2.GaussianBlur(cv2.dilate(low,np.ones((5,5),np.uint8)).astype(np.float32),(0,0),1.5)
yy,xx=np.mgrid[0:H,0:W].astype(np.float32); floor=np.clip(((yy-885)/np.maximum(np.abs(xx-474),1)-.24)/.08,0,1)
wall=red*(1-floor); wall[(xx>170)&(xx<222)|(xx>726)&(xx<778)|(xx>322)&(xx<346)|(xx>604)&(xx<628)]=0; wall[yy<840]=0
wall=cv2.GaussianBlur(wall,(0,0),sigmaX=34,sigmaY=9)*.85*np.clip(np.minimum(xx,W-1-xx)/140,0,1)
side=red*floor; side[(np.abs(xx-474)>110)]=0; side=np.where(np.abs(xx-474)>85,cv2.GaussianBlur(side,(0,0),4),side)
halo=np.zeros((H,W),np.float32); halo[806:986,354:594]=cv2.resize(cv2.GaussianBlur(hot,(0,0),34)*(1-a)*.9,(240,180),interpolation=cv2.INTER_AREA)
G=wall+side*1.05+halo; G=np.roll(G,10,axis=0); G[:10]=0
save(cv2.resize(np.dstack([G*.07,G*.035,G]),(W//2,H//2),interpolation=cv2.INTER_AREA),'tunnel_glow',90)
