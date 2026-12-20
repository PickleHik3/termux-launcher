// Glass Ring: your photo, still at rest. Touch it and a lens of glass follows your finger; lift
// and a ring of glass travels out from where you let go, bending the photo as it passes.
// Uses iChannel0 (the photo), tlPhotoHome, iMouse, tlTouchAge, iResolution, tlIntensity.
// The ring's bevel refraction and colour split are adapted from LiquidGlassRingEffect in
// mejdi14/Android-AGSL-Shader-Playground (MIT, Copyright (c) 2025 Mejdi Hafiene), ported from
// AGSL to GLSL ES 3.00; the finger lens and the launch on lift are new.

vec3 photo(vec2 frag) {
    vec2 s = clamp(frag / iResolution.xy, 0.0, 1.0);
    return texture(iChannel0, mix(tlPhotoHome.xy, tlPhotoHome.zw, s)).rgb;
}

// One bevel of glass: n is the edge's outward normal, t runs 0 at the edge to 1 inside.
vec3 bevel(vec2 p, vec2 n, float t, float refract, float disp) {
    float amount = refract * pow(1.0 - t, 1.3) * smoothstep(0.0, 0.3, t);
    vec2 base = -n * amount;
    float d = disp * (1.0 - t);
    return vec3(photo(p + base * (1.0 + d)).r, photo(p + base).g, photo(p + base * (1.0 - d)).b);
}

void mainImage(out vec4 fragColor, in vec2 fragCoord) {
    float k = 0.5 + tlIntensity;                 // 1.0 at the design's 0.5
    float h = iResolution.y;
    vec3 col = photo(fragCoord);

    // A lens under the finger while it is down.
    if (iMouse.z > 0.0) {
        vec2 v = fragCoord - iMouse.xy;
        float r = 0.075 * h, d = length(v);
        if (d < r) {
            float t = 1.0 - d / r;
            vec2 n = d > 0.001 ? v / d : vec2(1.0, 0.0);
            col = bevel(fragCoord, n, t, 0.05 * h * k, 0.25 * k);
            float rim = smoothstep(0.80, 1.0, 1.0 - t);
            float lit = 0.5 + 0.5 * dot(n, normalize(vec2(-0.6, 0.8)));
            col += vec3(0.20 * rim * (0.4 + 0.6 * lit) * k);              // rim light, lit from top left
        }
    }

    // A ring launched on lift, for 1.6 s.
    float age = tlTouchAge;
    if (age > 0.0 && age < 1.6) {
        vec2 o = iMouse.xy;                    // where the finger lifted
        float life = age / 1.6;
        float radius = (1.0 - pow(1.0 - life, 2.2)) * 1.25 * length(iResolution.xy);
        float band = 0.055 * h * (1.0 - 0.6 * life);
        vec2 v = fragCoord - o;
        float d = length(v);
        float s = (d - radius) / band;
        if (abs(s) < 1.0) {
            vec2 dir = d > 0.001 ? v / d : vec2(1.0, 0.0);
            vec2 n = s < 0.0 ? -dir : dir;
            float fade = 1.0 - smoothstep(0.55, 1.0, life);
            vec3 g = bevel(fragCoord, n, 1.0 - abs(s), 0.9 * band * k, 0.45 * k);
            float edge = 1.0 - abs(s);
            float lit = 0.5 + 0.5 * dot(n, normalize(vec2(-0.6, 0.8)));
            g += vec3(0.16 * pow(1.0 - edge, 3.0) * smoothstep(0.0, 0.25, edge) * (0.3 + 0.7 * lit) * k);
            g += vec3(0.035 * k) * edge;                                  // the glass's own faint body
            col = mix(col, g, fade);
        }
    }
    fragColor = vec4(col, 1.0);
}
