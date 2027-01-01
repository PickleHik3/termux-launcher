from common import *
from PIL import ImageDraw
SS=2
def P(x,y): return ((x*S+X0)*SS,(y*S+Y0)*SS)
def mix(a,b,t): return tuple(int(round(u*(1-t)+v*t)) for u,v in zip(a,b))
def rgb(h): return tuple(int(h[i:i+2],16) for i in (1,3,5))
class Layer:
    """buildings at one distance: a wall colour, its lighter and darker parts, and the haze at their feet"""
    def __init__(s,wall,light,dark,seed): 
        s.im=Image.new("RGB",(W*SS,H*SS),rgb(wall)); s.m=Image.new("L",(W*SS,H*SS),0); s.d=ImageDraw.Draw(s.im); s.k=ImageDraw.Draw(s.m)
        s.w,s.l,s.b=rgb(wall),rgb(light),rgb(dark); s.r=np.random.default_rng(seed)
    def box(s,x0,y0,x1,y1,c=None): 
        q=[P(x0,y0),P(x1,y1)]; s.d.rectangle(q,fill=c or s.w); s.k.rectangle(q,fill=255)
    def line(s,x0,y0,x1,y1,w=1.2,c=None): 
        q=[P(x0,y0),P(x1,y1)]; n=max(1,int(round(w*S*SS))); s.d.line(q,fill=c or s.b,width=n); s.k.line(q,fill=255,width=n)
    def window(s,x,y,w,h,lit):
        if lit:
            a=rgb("#f6a878"); b=rgb("#e98f68"); s.box(x-1.5,y-1.5,x+w+1.5,y+h+1.5,s.b); s.box(x,y,x+w,y+h,a); s.box(x,y+h*.55,x+w,y+h,mix(a,b,.6)); s.box(x+w/2-1,y,x+w/2+1,y+h,mix(s.b,a,.25))
        else:
            s.box(x,y,x+w,y+h,mix(s.w,s.b,.75)); s.box(x+w/2-.6,y,x+w/2+.6,y+h,s.w)
    def aerial(s,x,y,h,yagi=True):
        s.line(x,y,x,y-h,1.5)
        if yagi:
            s.line(x-17,y-h+6,x+25,y-h+6,1.2); [s.line(x+k,y-h+2,x+k,y-h+10,1) for k in (-12,-5,3,11,19)]; s.line(x-13,y-h+34,x+20,y-h+34,1.1); [s.line(x+k,y-h+31,x+k,y-h+38,1) for k in (-9,-2,6,14)]
    def rail(s,x0,x1,y,h=10):
        s.line(x0,y-h,x1,y-h,1.1); s.line(x0,y-h*.5,x1,y-h*.5,.8)
        for x in np.arange(x0,x1+.1,8): s.line(x,y-h,x,y,.9)
    def tank(s,x,y,w=34,h=30):
        for k in (3,w/2,w-3): s.line(x+k,y,x+k,y-14,1.6)
        s.box(x,y-14-h,x+w,y-14); s.box(x,y-14-h,x+w*.35,y-14,mix(s.w,s.l,.55)); s.box(x-2,y-17-h,x+w+2,y-14-h,s.l); s.line(x,y-14-h*.5,x+w,y-14-h*.5,.8)
    def flats(s,x0,x1,top,base,floor=40,slab=12,out=9,lit=(),win=(26,16),side=None,gap=52,inset=14):
        """a block of flats with balconies: slab, shadow, windows behind it"""
        s.box(x0,top,x1,base); 
        if side: s.box(x1,top,x1+side,base,mix(s.w,s.b,.45))
        s.box(x0-3,top-5,x1+3+(side or 0),top,s.l)
        y=top+floor*.9; f=0
        while y<base:
            for i,x in enumerate(np.arange(x0+inset,x1-win[0]-4,gap)): s.window(x,y-slab-win[1]+4,win[0],win[1],(f,i) in lit)
            s.box(x0-out,y,x1+out*.2,y+slab*1.7,mix(s.w,s.l,.62)); s.box(x0-out,y,x1+out*.2,y+1.6,s.l); s.box(x0-out,y+slab*1.7,x1+out*.2,y+slab*1.7+3,s.b)
            y+=floor; f+=1
    def plain(s,x0,x1,top,base,wins=(),shaft=None):
        s.box(x0,top,x1,base); s.box(x0,top,x1,top+2,s.l)
        if shaft: s.box(shaft[0],top-22,shaft[1],base,mix(s.w,s.l,.35)); s.box(shaft[1],top,shaft[1]+5,base,s.b)
        for x,y,w,h,l in wins: s.window(x,y,w,h,l)
    def onto(s,img,haze,y0,y1,most=1.,sky=None):
        """haze rises from y1 up to y0"""
        m=np.asarray(s.m.resize((W,H),Image.BOX)).astype(np.float32)/255; c=np.asarray(s.im.resize((W,H),Image.BOX)).astype(np.float32)
        t=np.clip((Y-y0)/(y1-y0),0,1); t=(t*t*(3-2*t)*most)[:,None,None]; c=c*(1-t)+hexc(haze)*t; c*=(1+.022*tex)[...,None]; over(img,c,m)
tex=noise(6,60,5)
img=np.repeat(ramp([(-375,"#0b0626"),(0,"#0e082c"),(200,"#0f092d"),(400,"#140c33"),(600,"#1a113d"),(800,"#2e1c50"),(900,"#40265f"),(1000,"#57336d"),(1060,"#643b74"),(1130,"#784378"),(1200,"#934d7b"),(1250,"#ac587c"),(1300,"#c5637b"),(1345,"#cc6a7c"),(1400,"#7d4670"),(1470,"#573162"),(1560,"#3b2150"),(1680,"#27143f"),(1800,"#1b0e36"),(1900,"#2a1644"),(1990,"#2c1746"),(2100,"#1a0d33"),(2254,"#120829")])[:,None,:],W,1)
MX,MY,MR=310,978,78; d,_=disc(MX,MY,MR); img+=hexc("#ff9c86")*(.06*np.exp(-np.maximum(d-MR,0)/50)+.06*np.exp(-np.maximum(d-MR,0)/160))[...,None]
moon(img,HERE+"/moon-dusk.png",(90.5,90.5),78,MX,MY,MR)
# the skyline in the haze
L=Layer("#7d4570","#874b73","#6b3b68",1); x=-120
while x<1066:
    w=L.r.uniform(26,70); t=L.r.uniform(1302,1345); L.box(x,t,x+w,1500); 
    if L.r.random()<.35: L.box(x+w*.3,t-7,x+w*.6,t)
    if L.r.random()<.2: L.line(x+w*.5,t,x+w*.5,t-L.r.uniform(12,26),1)
    x+=w*L.r.uniform(.8,1.15)
L.onto(img,"#573162",1335,1480)
L=Layer("#673a69","#714170","#59325f",2)
for a,b,t,ex in ((-110,-50,1318,0),(-40,26,1296,0),(190,258,1302,1),(292,330,1271,0),(486,535,1318,1),(531,593,1293,1),(593,642,1312,0),(640,696,1306,0),(812,856,1322,0),(905,972,1288,1),(985,1030,1310,0),(1020,1066,1276,0)):
    L.box(a,t,b,1560); L.box(a,t,b,t+1.5,L.l)
    if ex: L.box(a+10,t-9,a+32,t)
    for yy in range(int(t)+18,1500,22): L.line(a+5,yy,b-5,yy,.8)
L.line(593,1293,593,1268,1); L.line(940,1280,940,1246,1); L.onto(img,"#4f2d5c",1370,1560)
# middle distance
L=Layer("#492a57","#563361","#38204a",3)
L.flats(-96,-22,1330,1700,38,9,5,{(1,0)},(18,11),None,34,10)
L.plain(197,322,1354,1700,((215,1380,18,11,0),(262,1420,18,11,0),(290,1380,18,11,0))); L.box(233,1336,300,1354); L.box(233,1336,300,1338,L.l)
L.flats(325,462,1247,1700,35,9,5,{(0,1),(2,2),(3,0)},(17,10),None,38,16); L.box(366,1238,386,1243); L.aerial(374,1240,30); L.line(401,1243,401,1183,1.2)
L.box(462,1356,498,1700); L.box(462,1356,498,1358,L.l)
L.flats(531,654,1370,1700,38,9,6,{(1,1)},(24,11),64,44,20); L.box(610,1329,654,1368); L.line(566,1356,610,1356,1); L.line(593,1368,593,1300,1)
L.flats(428,552,1424,1700,40,10,6,{(0,2)},(20,11),None,42,14); L.rail(470,540,1419,9)
# the tower
L.flats(738,784,1066,1700,23.4,6,6,{(1,0),(5,0),(9,0),(11,0),(12,0),(14,0)},(13,8),39,60,24); L.box(746,1056,784,1064); L.box(774,1045,819,1066,L.w); L.box(774,1045,819,1047,L.l); L.line(793,1045,793,1001,1.2)
L.plain(852,934,1352,1700,((866,1376,20,11,0),(902,1376,20,11,1),(866,1412,20,11,0))); L.box(872,1334,910,1352); L.tank(908,1352,22,20)
L.flats(962,1066,1306,1700,36,9,6,{(1,1),(3,0)},(18,11),None,36,12); L.box(990,1288,1030,1302); L.aerial(1010,1290,40)
L.onto(img,"#3b2150",1380,1640,.95)
# nearer
L=Layer("#2b163e","#39204a","#1d0e31",4)
L.box(-118,1262,164,1312); L.box(-118,1258,169,1263,L.l); [L.window(x,1276,28,17,0) for x in (-46,18,82)]; L.flats(-118,172,1306,2300,62,15,9,{(0,3),(3,3),(1,1)},(28,17),None,64,8); L.box(22,1226,56,1262); L.box(0,1240,72,1262,L.w); L.box(22,1226,56,1228,L.l); L.aerial(78,1258,98); L.rail(140,176,1301,10); L.box(-112,1222,-58,1262); L.box(-112,1222,-58,1224,L.l)
L.plain(172,347,1438,2300,((219,1469,32,14,1),(219,1530,32,14,0),(300,1469,26,14,0),(300,1530,26,14,0)),(264,290))
L.plain(346,445,1512,2300,((360,1540,26,13,1),(404,1540,26,13,0),(360,1586,26,13,0),(404,1586,26,13,0))); L.rail(352,392,1510,10)
L.plain(444,490,1541,2300); L.plain(476,600,1592,2300,((500,1624,26,13,0),(540,1624,26,13,0))); L.line(510,1592,510,1581,1); L.line(510,1581,556,1581,1)
L.box(740,1412,904,2300); L.box(740,1412,904,1414,L.l); L.flats(594,790,1480,2300,58,15,16,{(0,2),(2,2),(3,0)},(30,18),None,70,10); L.rail(604,742,1474,13)
L.box(690,1446,740,1474); L.window(812,1450,28,16,0); L.window(812,1506,28,16,1)
L.flats(900,1066,1424,2300,60,15,14,{(0,1),(3,0)},(28,17),None,62,16); L.tank(930,1420,40,34); L.rail(980,1066,1418,11); L.aerial(1044,1418,64)
L.onto(img,"#180b32",1500,1800,.93)
# haze between this row and the roofs in front of it
f=np.clip((Y-1740)/210,0,1); f=f*f*(3-2*f); band=(f*(1+.10*noise(12,260,3,stretch=(3,1)).T[:1].mean()))[:,None]
img+=(np.repeat(ramp([(1740,"#1a0d35"),(1880,"#27143f"),(1990,"#2f1949"),(2120,"#1d0f37"),(2254,"#120829")])[:,None,:],W,1)-img)*np.clip(band,0,1)[...,None]
# under Home's view: the roofs nearest to you
L=Layer("#1d0f35","#33204c","#120825",5)
L.plain(-118,90,1968,2300,((-96,2006,34,19,0),(-36,2006,34,19,1),(36,2006,34,19,0),(-96,2070,34,19,0),(-36,2070,34,19,0),(36,2070,34,19,1),(-96,2134,34,19,0),(36,2134,34,19,0))); L.tank(-84,1966,54,46); L.rail(-20,88,1966,14); L.aerial(20,1966,96)
L.plain(90,330,2044,2300,((112,2084,34,19,0),(172,2084,34,19,0),(232,2084,34,19,1),(112,2146,34,19,0),(232,2146,34,19,0))); L.box(140,2008,206,2044); L.box(140,2008,206,2010.5,L.l); L.window(160,2020,20,13,0); L.rail(214,328,2042,13)
L.flats(352,600,2086,2300,64,16,16,{(0,1),(1,3)},(32,19),None,62,14); L.rail(360,470,2080,13); L.tank(520,2080,46,38)
L.plain(600,760,2030,2300,((622,2066,34,19,1),(688,2066,34,19,0),(622,2130,34,19,0),(688,2130,34,19,0)),(724,748)); L.aerial(650,2030,84)
L.flats(790,1066,1948,2300,64,16,18,{(0,2),(1,0),(2,3)},(32,19),None,64,16); L.box(880,1908,950,1943); L.box(880,1908,950,1910.5,L.l); L.rail(962,1066,1942,14); L.aerial(908,1908,80); L.line(1012,1942,1012,1850,1.5)
L.onto(img,"#10072a",2080,2300,.8)
grain(img,6,1.3); picture=finish(img)
