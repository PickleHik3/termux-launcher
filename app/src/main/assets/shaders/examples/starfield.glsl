// Uses iResolution, tlViewOffset.
// Stars at three depths on a night sky. Still at rest: sliding the pages moves the near stars
// more than the far ones (0.35, 0.15 and 0.05 of a screen per page). A few near stars glint.

// Dave Hoskins' hash without sine (MIT): no grid patterns at fine cell sizes.
float hash21(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

// One layer: a star in some cells of a square grid. q is in screen heights (origin bottom-left);
// cells is cells per screen height. A star sits within 0.2 of its cell's middle and its light
// within 0.3, so no star is cut at a cell edge.
vec3 layer(vec2 q, float cells, float density, float size, float bright, float glint) {
    vec2 g = q * cells;
    vec2 cell = floor(g);
    vec2 f = fract(g) - 0.5;
    float h = hash21(cell);
    if (h < 1.0 - density) return vec3(0.0);
    vec2 off = (vec2(hash21(cell + 3.1), hash21(cell + 7.7)) - 0.5) * 0.4;
    float r = length(f - off);
    float core = smoothstep(size, 0.0, r);
    float halo = exp(-r * r / (size * size * 2.5)) * 0.30;
    float s = (core + halo) * bright * (0.55 + 0.45 * hash21(cell + 1.3));
    if (glint > 0.0 && h > 1.0 - density * 0.12) {
        vec2 a = abs(f - off);
        float spikes = (exp(-a.x * 120.0) * exp(-a.y * 16.0) + exp(-a.y * 120.0) * exp(-a.x * 16.0))
            * smoothstep(0.3, 0.1, r);
        s += spikes * glint;
    }
    vec3 tint = mix(vec3(0.75, 0.85, 1.0), vec3(1.0, 0.85, 0.65), step(0.7, hash21(cell + 9.4)));
    return tint * s;
}

void mainImage(out vec4 fragColor, in vec2 fragCoord) {
    vec2 uv = fragCoord / iResolution.xy;
    vec2 q = fragCoord / iResolution.y;
    // The pan in screen heights: x from screen widths, y downward through the stack.
    vec2 view = tlViewOffset * vec2(iResolution.x / iResolution.y, -1.0);
    vec3 col = mix(vec3(0.020, 0.024, 0.055), vec3(0.045, 0.035, 0.080), uv.y);
    col += layer(q + view * 0.05, 90.0, 0.20, 0.10, 0.40, 0.0);          // far: fine dust
    col += layer(q + view * 0.15 + 7.0, 38.0, 0.16, 0.08, 0.80, 0.0);    // mid
    col += layer(q + view * 0.35 + 13.0, 14.0, 0.20, 0.05, 1.00, 1.0);   // near: few, bright, glints
    fragColor = vec4(col, 1.0);
}
