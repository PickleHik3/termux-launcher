uniform float uStorm; // @param "Lightning" 0 1.5 0.75
uniform float uRain; // @param "Downpour" 0 1.6 0.85
// One repeatable random value per lattice site.
float H(vec2 p){
    vec2 a=fract(p*vec2(.31831,.367879)+vec2(.237,.651));
    a+=dot(a,a.yx+14.17);
    return fract((a.x+3.73)*a.y*(a.x+a.y));
}
float N(vec2 p){
    vec2 i=floor(p), f=smoothstep(vec2(0),vec2(1),fract(p));
    vec2 lo=vec2(H(i),H(i+vec2(1,0)));
    vec2 hi=vec2(H(i+vec2(0,1)),H(i+1.));
    return dot(mix(lo,hi,f.y),vec2(1.-f.x,f.x));
}
float sq(float a){return a*a;}
float disk(float d,float w){return 1.-smoothstep(-w,w,d);}

float storm(vec2 q){
    return .52*N(q)+.27*N(q*2.18)+.142*N(q*4.7)+.068*N(q*9.6);
}
float channel(float h,float s){
    return .47*N(vec2(h*3.2,s))+.133*N(vec2(h*11.,s))+
        .053*N(vec2(h*41.,s))+.019*N(vec2(h*136.,s))-.324;
}
vec3 skyline(vec3 c,vec2 p,float page,float px){
    vec3 cyan=vec3(.057,.861,.99);
    vec3 pink=vec3(.965,.126,.409);
    for(int i=0;i<4;i++){
        float k=float(i);
        float pitch=.092+.047*k;
        vec2 q=vec2(p.x+page*(.053+.049*k),p.y);
        float j=floor(q.x/pitch+.237*k);
        float x=(fract(q.x/pitch+.237*k)-.5)*pitch;
        float seed=H(vec2(j,k+.73));
        float roof=.422+.517*seed-.109*k+.06*H(vec2(j,k));
        float w=pitch*(.29+.177*H(vec2(j,k+5.)));
        float tower=max(abs(x)-w,q.y-roof);
        float mast=max(abs(x)-.0022,q.y-roof-.105*seed);
        float stepTop=max(abs(x)-.63*w,q.y-roof-.041);
        if(seed>.49)tower=min(tower,min(mast,stepTop));
        if(tower>.093)continue;
        vec3 tint=mix(cyan,pink,step(.56,H(vec2(j,k*31.))));
        vec3 steel=mix(vec3(.119,.159,.369),vec3(.028,.029,.088),.33*k);
        steel=mix(steel,vec3(.214,.339,.424),1.-tlDark);
        steel*=.73+.33*smoothstep(.0,.006,x+.33*w);
        vec2 uv=vec2(x+.96*w,q.y-roof)*vec2(92.,70.)/(1.+.319*k);
        vec2 cell=floor(uv);
        float room=H(cell+seed*151.);
        float grid=disk(abs(fract(uv.x)-.5)-.257,.17)*disk(abs(fract(uv.y)-.5)-.193,.13);
        float lit=smoothstep(.509,.62,room)*step(.0,-uv.y)*step(abs(x),.928*w);
        steel+=mix(vec3(1.,.583,.301),vec3(.53,.86,1.),step(.83,room))*lit*grid*(.24+.511*tlDark);
        c=mix(c,steel,disk(tower,px));
        float stripe=length(vec2(x-.811*w,max(0.,abs(q.y-roof*.69)-roof*.276)));
        if(seed>.49)stripe=length(vec2(max(abs(x)-w,0.),q.y-roof+.034));
        c+=tint*(.36+.64*tlDark)*(.93*disk(stripe-.003,px)+.49/(1.+sq(stripe/.012)));
        c+=pink*step(.5,seed)/(1.+sq(length(vec2(x,q.y-roof-.104*seed))/.006));
    }
    return c;
}
void mainImage(out vec4 fragColor,in vec2 fragCoord){
    vec2 p=(fragCoord-.5*iResolution.xy)/iResolution.x;
    float t=iTime, px=1./iResolution.x, page=atan(tlViewOffset.x);
    p.y-=tlViewOffset.y*iResolution.y*px;                // Workspaces further down look lower: more water
    float cycle=floor((t+3.9)/6.7);
    float seed=H(vec2(cycle,34.));
    float age=mod(t+3.9,6.7)-.18-2.86*seed;
    float flash=age<0.?0.:uStorm*(.84*exp(-8.*age)+.55*exp(-sq((age-.21)/.063)));
    float strike=.79*(H(vec2(cycle,7.))-.5)-.046*page;
    float cloud=storm(vec2(2.94*p.x-.163*t+page*.113,4.36*p.y+.043*t));
    vec3 dark=mix(vec3(.328,.476,.596),vec3(.045,.032,.138),tlDark);
    vec3 light=mix(vec3(.79,.786,.746),vec3(.483,.236,.614),tlDark);
    vec3 c=mix(dark,light,clamp(.916-.59*p.y+1.36*(cloud-.63),0.,1.));
    if(flash>.001){
        float x=p.x-strike-channel(p.y,seed*47.);
        float path=abs(x);
        if(p.y<.741){
            float fork=channel(.741,seed*47.)+.37*(p.y-.741)+.64*(channel(p.y,27.)-channel(.741,27.));
            path=min(path,abs(p.x-strike-fork)+.001);
        }
        float glow=exp(-2.1*length(p-vec2(strike,.76)));
        c+=vec3(.62,.771,1.)*flash*(glow*(1.13-cloud)+
            (1.-smoothstep(.67,.91,p.y))*(1.72*disk(path-.002,px)+.67/(1.+sq(path/.028))));
    }
    float h=p.y+.51;
    vec2 q=vec2(p.x,abs(h));
    float glint=0.;
    if(h<0.){
        c=mix(dark,light,.39+.42*cloud)+flash*vec3(.092,.126,.284);
        vec2 sea=vec2(p.x*11.,p.y*109.-t*3.7);
        float ripple=N(sea)+.47*N(sea*2.36)-.73;
        q.x+=ripple*(.05-.162*h);
        q.y*=1.213+.33*ripple;
        q.y+=.12*N(sea*1.39);
        glint=smoothstep(.29,.67,ripple);
    }
    if(q.y<1.38){
        c=skyline(c,q,page,px);
    }
    if(h<0.)c=c*vec3(.41,.47,.579)+glint*vec3(.074,.131,.21);
    c+=vec3(.07,.196,.318)*exp(-abs(h)*16.);
    // Rain is already near terminal velocity. The low gust front tilts the close streaks.
    for(int i=0;i<3;i++){
        float k=float(i), scale=1.+k*.78;
        float wind=.21+.15*N(vec2(p.y*.74,t*.39));
        vec2 rain=vec2(p.x+wind*p.y+.313*k+.138*page*scale-.076*t,p.y+t*(1.43+.938*k));
        rain*=vec2(33.,6.)/scale;
        rain.y+=H(vec2(floor(rain.x),37.+k));
        vec2 id=floor(rain);
        vec2 drop=fract(rain)-.5;
        float seedDrop=H(id);
        drop.y+=.61*(H(id+7.)-.5);
        drop.x+=.81*(H(id+3.)-.5);
        float streak=disk(abs(drop.x)-.015,.046)*disk(abs(drop.y)-.113*seedDrop,.043);
        c+=vec3(.43,.68,.88)*streak*uRain*(.29+tlIntensity)*smoothstep(.48,.89,seedDrop);
    }
    fragColor=vec4(c,1.);
}
