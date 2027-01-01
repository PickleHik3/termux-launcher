uniform float uBloom; // @param "Bioluminescence" 0.25 1.5 1
uniform float uCurrent; // @param "Current" 0 1.5 0.85

float cellHash(vec2 cell) {
    vec3 a=fract(cell.xyx*vec3(.1739,.1371,.1617));
    a+=dot(a,a.yzx+19.19);
    return fract(a.x*a.y+a.z);
}
float seaNoise(vec2 p) {
    vec2 i=floor(p), f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(cellHash(i),cellHash(i+vec2(1,0)),f.x),
               mix(cellHash(i+vec2(0,1)),cellHash(i+1.),f.x),f.y);
}

float sq(float v){return v*v;}
float glow(float d,float width){return 1./(1.+sq(d/width));}

vec3 jelly(vec2 p,float t,float px,float tilt){
    float pulse=sin(2.7*t);
    p.y-=.16*pulse;
    p=mat2(cos(tilt),sin(tilt),-sin(tilt),cos(tilt))*p;
    p.x/=1.+.093*cos(2.7*t);
    p.y/=1.+.095*pulse;
    if(p.y>1.5||p.y< -5.2||abs(p.x)>1.65) return vec3(0.);
    vec3 blue=vec3(.14,.6,1.);
    vec3 pink=vec3(.95,.32,.85);
    vec3 c=vec3(0.);
    float h=max(-p.y,0.);
    float w=p.x+uCurrent*(.24*h*sin(1.65*h-1.6*t)+.055*sin(5.*h-t*2.))*smoothstep(0.,1.,h);
    // Lace-like oral arms and finer trailing filaments.
    if(p.y<.28){
        for(int i=0;i<12;i++){
            float j=float(i);
            float root=(j-5.5)*.138;
            float y=h*(1.9+.15*j)-2.3*t+j*8.1;
            float d=w-root*(1.-.15*h)-(.05+.12*h)*sin(y)-.048*cos(y*2.3);
            float end=(2.+2.6*cellHash(vec2(j,23.)));
            float alpha=(1.-smoothstep(.35*end,end,h))*smoothstep(-.27,.01,-p.y);
            c+=mix(blue,pink,.46+.44*sin(j*3.))*glow(d,.007+px*.53)*alpha*.59;
            if(i>3 && i<8){
                float flounce=.06+.049*cos(y*3.6+sin(17.*h+j));
                float sdf=abs(d)-flounce;
                c+=alpha*(blue*glow(sdf,.033)*.38+pink*glow(d,.101)*.2);
            }
        }
    }
    if(p.y>-.56){
        float xx=p.x*p.x;
        float z=sqrt(max(0.,1.-xx));
        float phi=asin(clamp(p.x,-1.,1.));
        float hem=.037*cos(phi*18.+.72*sin(t*2.));
        float edge=p.y+.172*z+hem;
        float dome=length(vec2(p.x,max(p.y,0.)*1.18))-1.;
        float mask=1.-smoothstep(-px,px,max(dome,-edge));
        float rib=asin(clamp(p.x/sqrt(max(.0001,1.-sq(max(0.,p.y)*1.18))),-1.,1.));
        float ray=.5+.5*cos(18.*rib+.8*sin(p.y*5.+t));
        float band=glow(dome+.12,.09);
        float center=glow(length(vec2(p.x,p.y*1.4))-.38,.105);
        c+=mask*(blue*(.105+.245*band+.15*ray+.24*pow(ray,9.))+
                  pink*(.37*center+.39*glow(edge,.14)+.16*band));
        c+=vec3(.43,.83,1.)*(.56*glow(max(dome,-edge),.016+px)+.19*glow(max(dome,-edge),.075));
        c+=pink*.5*glow(p.y-.16*z-hem,.026)*(1.-smoothstep(.83,1.,abs(p.x)));
        vec2 dots=p*vec2(21.,22.);
        dots.y+=.35*sin(p.x*15.);
        float seed=cellHash(floor(dots));
        c+=vec3(.65,.9,1.)*mask*step(.73,seed)*glow(length(fract(dots)-.3-.4*vec2(seed,cellHash(floor(dots)+4.))),.157);
    }
    return c*(1.-smoothstep(1.25,1.65,abs(p.x)));
}
void mainImage(out vec4 fragColor,in vec2 fragCoord){
    vec2 p=(fragCoord-.5*iResolution.xy)/iResolution.x;
    float t=iTime;
    float page=sin(tlViewOffset.x);
    float px=1./iResolution.x;
    float dive=tlViewOffset.y*iResolution.y*px;         // Workspaces further down lie deeper
    float up=p.y-dive;
    vec3 c=mix(vec3(.009,.023,.1),vec3(.013,.236,.354),smoothstep(-1.,1.43,up));
    float ray=(p.x+.5)/max(.12,1.92-up);
    c+=vec3(.04,.16,.18)*seaNoise(vec2(ray*21.,.36*t))*max(0.,.7+.5*up);
    vec3 life=vec3(0.);
    // A window into the sea: each slot holds one jelly at a depth. It rises
    // through the frame, leaves the top, and the slot returns from below as a
    // new jelly (lane, size, tilt from the crossing's seed). Off-screen jellies
    // fail the box test in jelly() and cost almost nothing.
    float top=.5*iResolution.y/iResolution.x;           // half the screen height
    for(int i=0;i<4;i++){
        float j=float(i);
        float depth=i==0?1.:(i==3?.3:.55);              // 1 near, .3 far
        float size=(i==0?.24:(i==3?.07:.12));
        float span=2.*top+6.9*size+.3;                  // fully below to fully above
        // Bells surge on each contraction: speed follows the pulse.
        float ph=t+j*4.;
        float travel=(.045*depth+.012)*(ph-.35*cos(2.7*ph)/2.7)+j*.37*span+dive*depth;
        float n=floor(travel/span);
        float y=fract(travel/span)*span-top-1.5*size-.15;
        float s=cellHash(vec2(n,j*7.3+1.));
        size*=.8+.4*cellHash(vec2(n+3.,j));
        float lane=(s-.5)*(.86-size);
        vec2 at=vec2(lane+.05*sin(t*.31+j*3.+n),-(-y));
        at.y=y+5.2*size*.4;                             // keep the bell, not the tips, on the path
        at.x-=page*.34*depth;                           // nearer jellies slide further: parallax
        vec2 q=(p-at)/size;
        float tilt=.25*cos(.64*t+j*2.6+n)-.1+.3*(cellHash(vec2(n,j+9.))-.5);
        float fade=mix(.35,1.,depth);                   // far ones sink into the water colour
        life+=jelly(q,ph,px/size,tilt)*fade;
        life+=vec3(.046,.109,.27)*exp(-dot(q,q)*.7)*fade;
    }
    for(int i=0;i<2;i++){
        vec2 g=p*(11.+11.*float(i))+vec2(.23*sin(t*.64+p.y*4.)+page,-.55*t-dive*7.);
        float s=cellHash(floor(g));
        vec2 f=fract(g)-.28-.44*vec2(s,cellHash(floor(g)+3.));
        life+=vec3(.33,.7,.9)*smoothstep(.63,.99,s)*glow(length(f),.031+.019*cos(s*567.+t));
    }
    life*=uBloom*(.58+.61*tlIntensity);
    vec3 hot=max(life-.59,0.);
    life=min(life,.59)+hot/(1.+hot*1.57);
    // The deep sea has no daytime: both Looks see the same water.
    c+=life;
    fragColor=vec4(c,1.);
}
