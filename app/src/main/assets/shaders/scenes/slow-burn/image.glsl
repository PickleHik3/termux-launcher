uniform float uHeat; // @param "Heat" 0.4 1.6 1
uniform float uNeck; // @param "Merging" 0.04 0.26 0.15

float sq(float x) { return x*x; }
float peak(float x) { return 1./(1.+x*x); }
float high(vec3 c) { return max(c.r,max(c.g,c.b)); }

vec4 batch(float n) {
    vec4 a = fract(n*vec4(.11317,.15831,.17319,.13787)+vec4(.31,.75,.19,.46));
    a += dot(a,a.wxyz+17.73);
    return fract((a.xzwy+a.yywx)*a.zwxy);
}

// Positive inside. Carry the local radius and temperature through the join.
// A paraboloid gives the squared half-thickness of a sphere in projection.
struct Wax {
    float d, radius, heat;
    vec2 slope;
};

Wax joinWax(Wax a, Wax b, float k) {
    float w = clamp(.5+.5*(b.d-a.d)/k,0.,1.);
    return Wax(mix(a.d,b.d,w)+k*w*(1.-w),
               mix(a.radius,b.radius,w),mix(a.heat,b.heat,w),
               mix(a.slope,b.slope,w));
}

// Carry analytic slopes so reflections stay smooth through a thin neck.
Wax drop(vec2 p, float r, float stretch, float heat) {
    p.y /= stretch;
    return Wax(.5*(r-dot(p,p)/r),r,heat,-vec2(p.x,p.y/stretch)/r);
}

// Overdamped motion: drag balances the density deficit. Approximate it
// by a ramp as the coil warms the wax, a terminal plateau, then a decay
// to neutral buoyancy. Integrate those three pieces for the position.
// On the way down read the curve backwards with a longer cold interval.
vec2 travel(float u, float warm, float cool) {
    float a = max(warm-u,0.), b = max(u+cool-1.,0.);
    float y = u-.5*warm+.5*(a*a/warm-b*b/cool);
    return vec2(y/(1.-.5*(warm+cool)),1.-a/warm-b/cool);
}

Wax parcel(Wax wax, vec2 p, float t, float ceiling, float id,
            float period, float age, float size) {
    // Only reseed when fully submerged, with the halo extinguished.
    float cycle = (t+age)/period;
    vec4 seed = batch(7.*id+37.*floor(cycle)+1.);
    float r = size*(.83+.32*seed.x);
    float turn = .43+.089*seed.z;

    // Vary the time spent reheating in the pool between batches.
    float soak = .098*seed.y;
    float settled = .046*(1.-seed.x);
    float f = clamp((fract(cycle)-soak)/(1.-soak-settled),0.,1.);
    bool up = f<turn;
    float u = up ? f/turn : (1.-f)/(1.-turn);
    vec2 motion = up ? travel(u,.30,.40) : travel(u,.18,.49);
    float h = motion.x;
    float speed = motion.y;
    float heat = up ? .49+.49*speed : .49-.42*speed;

    // Plumes draw in towards the hot core. The weak horizontal flow at
    // the crown carries neutrally buoyant wax out into the return current.
    float height = ceiling - r - .47*seed.y + .13;
    float y = mix(-1.6*r,height,h);
    float side = seed.w < .46 ? 1. : -1.;
    float root = side*(.025+.34*fract(2.61*seed.w+.07));
    float core = side*(.30*seed.y-.12);
    float wall = side*(.48-.55*r+.25*(seed.x-.5));
    float bend = smoothstep(turn-.15,turn+.19,f);
    float entrain = h*(1.48-.48*h);
    float x = mix(mix(root,core,entrain),wall,bend);
    x -= side*.10*(1.-h)*bend;

    vec2 q = p-vec2(x,y);
    float outside = max(q.y-2.5*r,-q.y-5.4*r);
    if (outside>.22 || y < -1.59*r) return wax;

    // Drag draws out the lee side. Narrow the parcel as it
    // stretches and let surface tension round it off when it stalls.
    float dir = up ? 1. : -1.;
    float strain = sq(speed)*(1.38-.38*speed)*r*(up ? 1.52 : .87);
    float elong = 1.+strain;
    float radius = r*inversesqrt(elong)*(1.+.075*(heat-.5));
    float shear = mix((core-root)*(1.48-.96*h),.10*side,bend)/(height+1.6*r);
    q.x -= q.y*shear;
    float a = clamp((.35-dir*q.y/r)/1.85,0.,1.);
    float taper = 1.+strain*(.48+a*a*(3.-2.*a));
    Wax body = drop(q,radius,elong*taper,heat);
    body.slope.y *= 1.+q.y*dir*strain*6.*a*(1.-a)/(1.85*r*taper);
    body.slope.y -= shear*body.slope.x;

    if (up && size>.08 && y<6.45*r) {
        // The surface stays pinned at the heater while the hot cap pulls
        // a ligament out of the pool. Drain, pinch, then retract into it.
        float lift = y/r;
        float drain = smoothstep(.65,3.46,lift);
        float release = smoothstep(3.65,6.45,lift);
        float reach = clamp(lift,0.,3.55)*(1.-release);
        float width = r*mix(.73,.285,drain)+.20*r*release;
        vec2 stem = q+vec2(0.,r*reach*.52);
        float lengthY = (.48*reach+.43)*r;
        float bow = .074*side*reach*r;
        float curve = max(0.,1.-sq(stem.y/lengthY));
        stem.x += bow*curve*curve;
        Wax neck = drop(stem,width,lengthY/width,heat);
        neck.slope.y -= neck.slope.x*(shear+4.*bow*stem.y*curve/sq(lengthY));
        // The ligament ends inside the cap. Keep its shallow axial
        // gradient from pulling the opposite pole of the cap into a point.
        float tip = max(q.y/r,0.);
        neck.d -= r*tip*tip;
        neck.slope.y -= 2.*tip;
        float pinned = smoothstep(-1.5,.4,lift)*(1.-smoothstep(3.3,5.3,lift));
        Wax foot = drop(vec2(p.x-root,p.y+r*(1.96-1.7*pinned)),r*.91,1.,.98);
        // As the thread recoils its free end rounds and thickens.
        neck.d -= .68*sq(smoothstep(.44,1.,release));
        foot.d -= .68*release*release;
        body = joinWax(body,neck,.56*r);
        body = joinWax(body,foot,.72*r);
    }
    // Extinguish the halo inside the pool and before the vertical cut.
    body.d -= 15.*sq(max(0.,outside));
    body.d -= .8*(1.-smoothstep(-1.59,-1.01,y/r));
    return joinWax(wax,body,min(uNeck,1.04*r));
}

void mainImage(out vec4 fragColor, in vec2 fragCoord) {
    float px = 1./iResolution.x;
    vec2 p = vec2(fragCoord.x*px-.5,fragCoord.y*px-.13);
    // Workspaces further down look lower into the lamp.
    p.y -= .5*tlViewOffset.y*iResolution.y*px;
    float above = max(p.y,-.13);
    float ceiling = iResolution.y*px-.13;
    float t = iTime*.83*sqrt(uHeat);
    float page = atan(tlViewOffset.x);
    float level = above/ceiling;
    float power = .66+.68*tlIntensity;

    // Put both Material looks on the same dark-to-light scale.
    vec3 ink = mix(tlColor2,tlColor1,tlDark);
    vec3 white = mix(tlColor1,tlColor2,tlDark);
    // Extract the accent independently of its Material tone. Fade
    // gently to silver when there's too little chroma to define a hue.
    vec3 hue = tlColor0-vec3(min(tlColor0.r,min(tlColor0.g,tlColor0.b)));
    float chroma = high(hue);
    hue /= max(chroma,.001);
    hue = mix(vec3(1.),hue,smoothstep(.0,.12,chroma));
    vec3 shift = (hue.brg-hue.gbr)*(.42-.77*hue.r);
    vec3 cold = clamp(hue+shift,0.,1.);
    vec3 hot  = clamp(hue-shift,0.,1.);
    vec3 ice = mix(white/max(.01,high(white)),hot,.09);
    vec3 tint = mix(hue,tlColor0/max(.001,high(tlColor0)),.34);

    float coil = exp(-2.6*above)*(.65+.35*uHeat);
    float axis = 1.-sq(1.78*p.x);
    vec3 liquid = .23*ink+mix(cold,tint,.35)*(.052+.135*axis)*(.98-.56*level);
    liquid += power*coil*(.07+.4*axis)*mix(tint,hot,.55);

    // Grazing reflections in the glass and the broad cone above the heater.
    float glass = abs(p.x+.014*page);
    float shine = .036*peak((glass-.458)*58.)+.067*peak((glass-.49)*193.);
    liquid += tint*power*(shine+.067*peak(6.*p.x/(.52+above))*coil);

    // The other side of the vessel, seen through a thickness of fluid.
    vec2 farP = p+vec2(.046*page,0.);
    Wax farWax = Wax(-2.,.1,0.,vec2(0.));
    farWax = parcel(farWax,farP,t,ceiling,8.,67.6,22.,.135);
    farWax = parcel(farWax,farP,t,ceiling,9.,58.1,27.,.174);
    farWax = parcel(farWax,farP,t,ceiling,10.,74.3,1.,.077);
    float blur = smoothstep(-.048,.06,farWax.d);
    liquid += power*(.23*tint+.125*hot*farWax.heat)*(blur+.26*exp(10.*min(0.,farWax.d)));

    vec2 front = p+vec2(.16*page,0.);
    float dome = peak(5.*(front.x-.12));
    float pool = .14*sq(front.x)-.055+.081*dome;
    float slope = .28*front.x-4.05*(front.x-.12)*dome*dome;
    Wax wax = Wax(pool-p.y,.23,1.,vec2(slope,-1.));

    // Four portions of the heater pool. Each batch has its own soak,
    // mass, cooling rate and time of return. Smaller offshoots take longer.
    wax = parcel(wax,front,t,ceiling,0.,52.,12.12,.214);
    wax = parcel(wax,front,t,ceiling,1.,52.,23.65,.178);
    wax = parcel(wax,front,t,ceiling,2.,52.,35.95,.166);
    wax = parcel(wax,front,t,ceiling,3.,52.,50.1,.185);
    wax = parcel(wax,front,t,ceiling,4.,66.9,22.8,.080);
    wax = parcel(wax,front,t,ceiling,5.,78.6,56.35,.051);
    wax = parcel(wax,front,t,ceiling,6.,82.1,53.2,.034);
    wax = parcel(wax,front,t,ceiling,7.,60.2,39.3,.128);

    float d = wax.d;
    float z = sqrt(max(0.,2.*d/wax.radius));
    vec3 n = normalize(vec3(-wax.slope,max(z,.001)));
    float glow = exp(10.*min(d,0.));
    liquid += power*glow*(.15+.22*wax.heat)*mix(cold,tint,wax.heat);

    // The lamp is lit from below. Light travels furthest through the
    // thin rim, and scatters back out of the milky centre of hot wax.
    float heat = wax.heat;
    float down = clamp(.5-.5*n.y,0.,1.);
    float edge = 1.-n.z;
    float flux = .30*coil+.33*heat+.77*down+.25*edge;
    flux += .11*coil*axis+.07*n.x;
    vec3 shade = .36*cold+.14*ink;
    vec3 mid = mix(.93*mix(tint,cold,.25),white,.08);
    vec3 lit = mix(hot,ice,.51);
    vec3 body = mix(shade,mid,smoothstep(-.04,.83,flux));
    body = mix(body,lit,smoothstep(.54,1.23,flux));
    body = mix(body,ice,smoothstep(1.13,1.58,flux));
    body += (tint*.3+.34*ice)*sq(edge)*(.45+down);

    // Reflections of the bright sides of the cylinder.
    float left = peak((n.x+.71)*19.)*peak((n.y-.34)*3.3);
    float right = peak((n.x-.82)*22.)*peak((n.y-.08)*2.1);
    vec2 glint = (n.xy-vec2(-.53,.66))*vec2(7.,9.);
    glint.y -= glint.x*.69;
    body += ice*(.32*exp(-dot(glint,glint))+.21*left+.16*right)*smoothstep(.06,.55,n.z);
    body *= .77+.23*power;
    float feather = px*max(.44,length(wax.slope));
    vec3 color = mix(liquid,body,smoothstep(-feather,feather,d));
    color += ice*.14*peak(d*450.);
    color += power*ice*(.045*glow*(1.-level)+.119*coil*axis*coil);

    // Minute gas bubbles cling to the inside of the glass.
    vec2 cell = (p+vec2(.18*page,0.))*6.;
    vec4 b = batch(dot(floor(cell),vec2(27.,1.)));
    vec2 offset = fract(cell)-.2-.6*b.xy;
    float scale = .015+.035*b.z*b.z;
    float rr = length(offset)/scale;
    float fleck = exp(-sq(3.3*(rr-.8)))*(.7*offset.y/scale+.2);
    color += (.27*power*ice+.13*color)*fleck*step(.71,b.w);

    // Static grain keeps the dark gradients continuous on an 8-bit panel.
    vec3 noise = fract(fragCoord.xyx*vec3(.1381,.1719,.1161));
    noise += dot(noise,noise.yzx+19.37);
    float grain = fract((noise.x+noise.z)*noise.y);
    fragColor = vec4(color+(grain-.5)*.009,1.);
}
