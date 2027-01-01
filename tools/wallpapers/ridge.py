from common import *
from PIL import ImageDraw
SS=2
def P(x,y): return ((x*S+X0)*SS,(y*S+Y0)*SS)
def fir(d,x,top,h,seed,w=.36):
    """a fir from its tip down: whorls of hanging branches, uneven as grown ones are"""
    r=np.random.default_rng(seed); half=h*w/2; d.polygon([P(x,top+h*.02),P(x+half*.62,top+h),P(x-half*.62,top+h)],fill=255); d.polygon([P(x,top-h*.012),P(x+h*.012,top+h),P(x-h*.012,top+h)],fill=255)
    n=int(np.clip(h/7.5,6,40)); side=[1.,1.]
    for i in range(n):
        t=(i+.35)/n; y=top+h*t*.985; th=h/n
        for k,sg in enumerate((-1,1)):
            side[k]=np.clip(side[k]+r.uniform(-.28,.28),.66,1.16); l=max(half*(t**.78)*1.22*side[k],h*.008); drop=l*r.uniform(.20,.44); up=-l*.07
            pts=[P(x,y-th*.9),P(x+sg*l*.35,y+drop*.30-th*.25),P(x+sg*l*.72,y+drop*.78-th*.05),P(x+sg*l,y+drop+up)]
            m=int(np.clip(l/9,1,7))
            for j in range(m):
                u=1-(j+.6)/(m+.4); pts.append(P(x+sg*l*(u+.09),y+drop*u+th*r.uniform(.45,1.25))); pts.append(P(x+sg*l*(u-.04),y+drop*u+th*r.uniform(.15,.45)))
            pts.append(P(x,y+th*1.2)); d.polygon(pts,fill=255)
def woods(c,trees,seed):
    """mask of everything under a slope with firs standing on it; trees: list of (spacing, h_lo, h_hi) by x"""
    m=Image.new("L",(W*SS,H*SS),0); d=ImageDraw.Draw(m)
    xs=np.linspace(-119,1067,600); ys=np.interp(xs,X,c); d.polygon([P(a,b) for a,b in zip(xs,ys)]+[P(1067,2260),P(-119,2260)],fill=255)
    r=np.random.default_rng(seed); x=-116.
    while x<1064:
        sp,lo,hi=[float(np.interp(x,[t[0] for t in trees],[t[k] for t in trees])) for k in (1,2,3)]
        h=lo+(hi-lo)*r.random()**1.9; fir(d,x,float(np.interp(x,X,c))-h*.86,h,int(r.integers(1e9)),r.uniform(.52,.72) if h<40 else r.uniform(.42,.54)); x+=sp*r.uniform(.45,1.5)
    return m,d
def flat(m): return np.asarray(m.resize((W,H),Image.BOX)).astype(np.float32)/255
def mist(c,top,base,fall,tone=None):
    d=np.maximum(Y[:,None]-c[None,:],0); f=fall if np.isscalar(fall) else fall[None,:]
    k=1-np.exp(-(d/f)**1.25); k=k*(1+.10*fog) ; k=np.clip(k,0,1)[...,None]
    return hexc(top)*(1-k)+hexc(base)*k
img=np.repeat(ramp([(-375,"#01100f"),(0,"#021616"),(200,"#02181a"),(400,"#021d1f"),(600,"#012527"),(800,"#033537"),(900,"#0a4443"),(1000,"#175f57"),(1060,"#2a7a68"),(1100,"#3d9176"),(1180,"#56a985")])[:,None,:],W,1)
fog=noise(21,150,4,stretch=(2.6,1)); MX,MY,MR=558,1043,87
d,_=disc(MX,MY,MR)
img+=hexc("#8fcf9f")*(.06*np.exp(-np.maximum(d-MR,0)/42)+.05*np.exp(-np.maximum(d-MR,0)/150))[...,None]
g=np.exp(-((X[None,:]-430)/520)**2)*np.exp(-((Y[:,None]-1150)/95)**2); img+=hexc("#5fc79a")*(.02*g)[...,None]
moon(img,HERE+"/moon-ridge.png",(99.5,100),86.5,MX,MY,MR)
# far mountains, their faces lit from the moon
base=curve([(-118,1168),(-60,1176),(0,1168),(50,1158),(120,1146),(200,1131),(245,1114),(280,1110),(320,1128),(400,1149),(470,1164),(545,1180),(600,1166),(660,1146),(700,1126),(740,1117),(790,1129),(841,1134),(900,1113),(950,1098),(1000,1116),(1065,1142)])
c=base-3+3.4*np.abs(line_noise(31,40,2,.5))*2+1.7*np.abs(line_noise(32,13,4,.55))
dd,m=below(c); dep=np.maximum(Y[:,None]-c[None,:],0)
col=mist(c,"#1c5e55","#56a886",96)
# spurs run down from the peaks and spread; each has a side in the light and one in the dark
fan=np.clip(np.gradient(gaussian_filter(base,26),X)*4.2,-1.7,1.7)
u=X[None,:]-dep*fan[None,:]+13*noise(33,30,4,gain=.6)+dep*.45*noise(35,48,3)
def spurs(seed,cell):
    k=np.random.default_rng(seed).random(400); q=(u+400)/cell; i=np.floor(q).astype(int)%398; f=q-np.floor(q); w=.35+.35*k[i]
    return np.where(f<w,f/w,-(1-(f-w)/(1-w)))*(.45+.55*k[i+1])
v=.50*spurs(36,33.)+.34*spurs(37,13.)+.55*noise(38,11,4,gain=.6); v=gaussian_filter(v,.8)
fade=np.exp(-dep/30)*np.clip(dep/5,0,1); lit=np.clip((v-.22)/.30,0,1); dark=np.clip((-v-.20)/.35,0,1)
col=col+(hexc("#62a98e")-col)*(lit*.34*fade)[...,None]; col=col*(1-(dark*.17*fade)[...,None])
over(img,col,m)
def hill(pts,top,bot,fall,trees,seed,rough=1.2):
    c=curve(pts)+rough*line_noise(seed+70,40,4); m,_=woods(c,trees,seed); over(img,mist(c-6,top,bot,fall),flat(m)); return c
hill([(-118,1420),(200,1310),(280,1271),(350,1251),(420,1229),(500,1206),(570,1200),(650,1206),(740,1226),(841,1252),(950,1262),(1065,1254)],"#1b6056","#58ab89",105,[(-118,3.6,3,7),(1065,3.8,4,8)],42)
hill([(-118,1192),(0,1210),(80,1221),(160,1240),(250,1256),(340,1276),(420,1299),(500,1321),(560,1338),(700,1372),(1065,1400)],"#1b5f55","#4fa182",100,[(-118,4.2,4,9),(1065,3.6,3,7)],41)
hill([(-118,1500),(300,1400),(420,1376),(500,1356),(600,1325),(680,1299),(760,1278),(841,1266),(950,1246),(1065,1228)],"#0d4843","#3f917a",150,[(-118,4,5,9),(841,4.6,6,13),(1065,5,8,15)],43)
hill([(-118,1620),(400,1530),(560,1486),(640,1471),(720,1441),(790,1416),(841,1402),(950,1370),(1065,1336)],"#0b3f3c","#2c7767",170,[(-118,5,6,12),(841,6,10,20),(1065,7,14,26)],44)
hill([(-118,1262),(0,1292),(130,1338),(200,1372),(280,1404),(360,1434),(450,1470),(520,1496),(600,1526),(700,1562),(841,1603),(950,1634),(1065,1662)],"#01292a","#011a19",260,[(-118,9,24,50),(300,10,22,44),(600,9,16,36),(1065,9,14,34)],45)
# the near slope with the tall firs of the old picture
c=curve([(-118,1330),(0,1420),(100,1490),(200,1545),(300,1592),(400,1628),(500,1662),(600,1692),(700,1720),(841,1754),(950,1778),(1065,1800)])
m,dr=woods(c,[(-118,17,40,120),(250,15,34,100),(450,13,28,70),(1065,12,22,56)],46)
for i,(x,t,h) in enumerate([(-78,1040,420),(28,1116,350),(100,1237,300),(190,1302,300),(-28,1215,280),(154,1375,190),(247,1464,150),(282,1474,150),(330,1464,170),(381,1522,140),(424,1560,120),(63,1300,230)]): fir(dr,x,t,h,900+i,.50)
over(img,mist(c-200,"#00100f","#021a18",560),flat(m))
# under Home's view: fog in the valley, and the tops of the nearest firs
band=np.exp(-((Y[:,None]-(1985+26*np.sin(X/210.)[None,:]))/92)**2)*(1+.30*fog); 
img+=(hexc("#1d6a5c")-img)*np.clip(band*.60,0,1)[...,None]
c=curve([(-118,2120),(100,2150),(300,2172),(500,2170),(700,2130),(880,2070),(1065,1996)])
m,_=woods(c,[(-118,10,26,66),(1065,10,30,78)],47); over(img,mist(c-40,"#04302d","#0d4440",150),flat(m))
c=curve([(-118,2170),(120,2230),(400,2290),(700,2290),(900,2230),(1065,2150)])
m,dr=woods(c,[(-118,20,70,190),(300,18,50,120),(650,18,50,120),(1065,20,70,200)],48)
for i,(x,t,h) in enumerate([(-70,1930,420),(6,1985,360),(92,2052,300),(980,1958,420),(1046,1915,440),(905,2040,320),(826,2096,260),(170,2110,240)]): fir(dr,x,t,h,950+i,.50)
over(img,mist(c-300,"#000d0c","#001211",400),flat(m))
grain(img,5,1.3); picture=finish(img)
