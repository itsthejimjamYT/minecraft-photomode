// Photo lights: point / spot lights added to the finished picture from the depth buffer.
// Written for this mod (MIT). Works in "view space": x right, y up, z = distance in front
// of the camera, all in blocks. The Java side (LightParams) places each light in that space
// every frame, so the shader needs no matrices.
//
// Per pixel: rebuild the surface point from depth, take the surface direction from the
// depth of its neighbours, add each light (distance falloff, facing, spot cone, a short
// screen-space shadow march), and use the pixel's own colour as the surface colour.
//
// #define PHOTOMODE_SHADERPACK_DEPTH before importing for a shader pack's depth
// (0 at the camera, 1 far); otherwise the game's own reversed depth (0 = sky).

uniform sampler2D MainSampler;
uniform sampler2D MainDepthSampler;
uniform sampler2D MaskSampler;   // the characters' depth (Lights > LIGHTS), when Misc.y = 1

layout(std140) uniform LightsConfig {
    vec4 Cam;     // x tan(half horizontal view)  y tan(half vertical view)  z depth A  w depth B
    vec4 Misc;    // z scene darken (1 = untouched)   y 1 = MaskSampler holds the characters   x, w the picture's centre off the axis (shift lens, NDC)
    vec4 L0Pos;   // xyz position in view space   w range: where it has fallen to half (0 = light off)
    vec4 L0Col;   // rgb linear colour x power    w 1 = spot, + 2 x LIGHTS (0 all, 1 characters only, 2 scene only)
    vec4 L0Dir;   // xyz aim in view space        w cos(outer half angle)
    vec4 L0Ext;   // x cos(inner half angle)      y 1 = shadows   z softness 0..1   w 1 = highlights
    vec4 L1Pos; vec4 L1Col; vec4 L1Dir; vec4 L1Ext;
    vec4 L2Pos; vec4 L2Col; vec4 L2Dir; vec4 L2Ext;
    vec4 L3Pos; vec4 L3Col; vec4 L3Dir; vec4 L3Ext;
    vec4 L4Pos; vec4 L4Col; vec4 L4Dir; vec4 L4Ext;
    vec4 L5Pos; vec4 L5Col; vec4 L5Dir; vec4 L5Ext;
    vec4 B0;      // backdrop wall: xyz its base point in view space        w 1 = there is a wall
    vec4 B1;      // xyz the wall's facing direction (view space)           w half width in blocks
    vec4 B2;      // xyz along the wall (view space)                        w 1 = sweep (a floor in front of it)
    vec4 B3;      // xyz world up in view space                             w height in blocks
    vec4 B4;      // rgb the wall's colour, linear                          w blocks the edge fades over
    // Weather (Time / Weather window, spec 3.11)
    vec4 W0;      // x atmos fog 0..1   y fog brightness 0..1   z fog saturation 0..1   w fog distance (blocks)
    vec4 W1;      // rgb the tint's pure hue (display 0..1)                 w weather seed
    vec4 W2;      // x rain 0..1   y snow 0..1   z wind -1..1   w lightning 0..1
    vec4 W3;      // x storm clouds 0..1   y clock (s, stands still while frozen)   z bolt's world direction (rad)   w 1 = any weather
    vec4 W4;      // xyz world up in view space
    vec4 W5;      // xyz world +X in view space                             w 1 = soften the lights' edges (a shader pack)
};

in vec2 texCoord;

out vec4 fragColor;

const int   LIGHTS = 6;
const float SKY_Z = 1.0e6;
// Assumed mean surface reflectance: photographic mid grey (18 %).
const float MID_GREY = 0.18;
// How far a dark surround may be brightened when guessing a surface's own colour
// (3 stops). Design value of this mod, not a measurement.
const float MAX_ALBEDO_GAIN = 8.0;
const int   SHADOW_STEPS = 24;
// Longest shadow march, in blocks, and how thick a caster is taken to be. Design values.
const float SHADOW_REACH = 8.0;
const float SHADOW_THICKNESS = 1.2;
// Highlights: a small glossy lobe. Design values of this mod (ESTIMATE), not measured.
const float SPEC_POWER = 24.0;
const float SPEC_AMOUNT = 0.12;

vec3 toLinear(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(vec3(0.04045), c));
}

vec3 toDisplay(vec3 c) {
    c = max(c, 0.0);
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(vec3(0.0031308), c));
}

float lum(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

// Distance in front of the camera, in blocks. Both depth kinds follow
// z = B / (t + A), with t = depth (game) or 1 - depth (shader pack, and the game before 26.2:
// gradle/resources.gradle.kts defines PHOTOMODE_SHADERPACK_DEPTH there).
float depthToZ(float raw) {
#ifdef PHOTOMODE_SHADERPACK_DEPTH
    if (raw > 0.999995) return SKY_Z;
    float t = 1.0 - raw;
#else
    if (raw < 1e-9) return SKY_Z;
    float t = raw;
#endif
    return Cam.w / max(t + Cam.z, 1e-9);
}

float viewZ(vec2 uv) {
    return depthToZ(texture(MainDepthSampler, uv).r);
}

vec3 viewPos(vec2 uv, float z) {
    vec2 n = uv * 2.0 - 1.0 + Misc.xw;
    return vec3(n.x * Cam.x * z, n.y * Cam.y * z, z);
}

vec2 toUv(vec3 p) {
    return (vec2(p.x / (p.z * Cam.x), p.y / (p.z * Cam.y)) - Misc.xw) * 0.5 + 0.5;
}

// Interleaved gradient noise (Jimenez 2014): a different start per pixel for the march.
float ign(vec2 px) {
    return fract(52.9829189 * fract(dot(px, vec2(0.06711056, 0.00583715))));
}

// Surface direction from the neighbours' depth. Of each pair (left / right, down / up)
// the neighbour nearer in depth is used, so an edge does not bend the direction.
vec3 surfaceNormal(vec2 uv, vec3 p, vec2 px) {
    vec3 r = viewPos(uv + vec2(px.x, 0.0), viewZ(uv + vec2(px.x, 0.0))) - p;
    vec3 l = p - viewPos(uv - vec2(px.x, 0.0), viewZ(uv - vec2(px.x, 0.0)));
    vec3 u = viewPos(uv + vec2(0.0, px.y), viewZ(uv + vec2(0.0, px.y))) - p;
    vec3 d = p - viewPos(uv - vec2(0.0, px.y), viewZ(uv - vec2(0.0, px.y)));
    vec3 dx = abs(r.z) < abs(l.z) ? r : l;
    vec3 dy = abs(u.z) < abs(d.z) ? u : d;
    vec3 n = cross(dx, dy);
    float len = length(n);
    if (len < 1e-12) return vec3(0.0, 0.0, -1.0);
    n /= len;
    return dot(n, p) > 0.0 ? -n : n;   // face the camera
}

// 1 = lit, 0 = in shadow. Walks from the surface toward the light and asks the depth
// buffer whether something stands in the way. Only what the picture shows can cast.
float shadow(vec3 p, vec3 n, vec3 lightPos, vec2 fragPx, float pixelBlocks) {
    vec3 toLight = lightPos - p;
    float dist = length(toLight);
    vec3 dir = toLight / max(dist, 1e-5);
    float reach = min(dist, SHADOW_REACH);
    vec3 start = p + n * (0.03 + 2.0 * pixelBlocks);
    float jitter = ign(fragPx);
    float lit = 1.0;
    for (int i = 0; i < SHADOW_STEPS; i++) {
        float t = (float(i) + jitter) / float(SHADOW_STEPS);
        vec3 q = start + dir * (reach * t * t + 0.02);   // denser near the surface
        if (q.z < 0.06) break;
        vec2 quv = toUv(q);
        if (quv.x < 0.0 || quv.y < 0.0 || quv.x > 1.0 || quv.y > 1.0) break;
        float behind = q.z - viewZ(quv);
        float tol = 0.04 + 2.5 * pixelBlocks * (q.z / max(p.z, 0.05));
        if (behind > tol && behind < SHADOW_THICKNESS) {
            lit = 0.0;
            break;
        }
    }
    return lit;
}

// 1 where a character is the surface seen in this pixel (Lights > LIGHTS), set in main()
float gChar = 0.0;
vec3 gNormal = vec3(0.0, 0.0, -1.0);   // the surface direction lightsAt last found

// One light's share: rgb = what it adds to the surface's own colour, a = highlight.
vec4 oneLight(vec4 pos, vec4 col, vec4 aim, vec4 ext, vec3 p, vec3 n, vec2 fragPx, float pixelBlocks) {
    if (pos.w <= 0.0) return vec4(0.0);
    float affect = floor(col.w * 0.5 + 0.01);
    float only = affect > 1.5 ? 1.0 - gChar : (affect > 0.5 ? gChar : 1.0);
    if (only <= 0.0) return vec4(0.0);
    vec3 toLight = pos.xyz - p;
    float d2 = dot(toLight, toLight);
    float range = pos.w;
    // Half strength at the range, gone (smoothly) at four times it.
    float far = range * 4.0;
    if (d2 >= far * far) return vec4(0.0);
    float d = sqrt(d2);
    vec3 dir = toLight / max(d, 1e-5);
    float x = d2 / (far * far);
    float window = clamp(1.0 - x * x, 0.0, 1.0);
    float fall = window * window / (1.0 + d2 / (range * range));
    // Softness wraps the light round the surface (0 = hard edge at 90 degrees).
    float wrap = 0.5 * ext.z;
    float facing = clamp((dot(n, dir) + wrap) / (1.0 + wrap), 0.0, 1.0);
    float cone = 1.0;
    if (col.w > 0.5) {
        cone = smoothstep(aim.w, max(ext.x, aim.w + 1e-4), dot(-dir, aim.xyz));
    }
    float k = fall * facing * cone;
    if (k <= 1e-5) return vec4(0.0);
    if (ext.y > 0.5) {
        k *= shadow(p, n, pos.xyz, fragPx, pixelBlocks);
    }
    float hl = 0.0;
    if (ext.w > 0.5 && k > 0.0) {
        vec3 h = normalize(dir - normalize(p));
        hl = pow(max(dot(n, h), 0.0), SPEC_POWER) * SPEC_AMOUNT * fall * cone * step(1e-5, k);
    }
    return vec4(col.rgb * k, hl * lum(col.rgb)) * only;
}

// ------------------------------------------------------------------ weather
// Written for this mod (MIT) after the Zelda build's behaviour (docs/zelda-ui-spec.md 3.11, 7.4): fog thickening with
// distance, rain and snow as drops in the world round the camera (they stay put when the camera turns and hide behind
// whatever is nearer), one held lightning bolt, a storm-cloud sheet over the sky. Every look number below (fall speeds
// aside) is a design value of this mod: ESTIMATE, nothing is read from the game's own weather.

float hashU(uvec2 q) {
    q *= uvec2(1597334673u, 3812015801u);
    uint n = (q.x ^ q.y) * 1597334673u;
    return float(n) * (1.0 / 4294967295.0);
}

float hash2(vec2 p) {
    return hashU(uvec2(ivec2(floor(p)) + ivec2(1 << 20)));
}

float vnoise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash2(i), hash2(i + vec2(1.0, 0.0)), u.x), mix(hash2(i + vec2(0.0, 1.0)), hash2(i + vec2(1.0, 1.0)), u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 5; i++) {
        v += a * vnoise(p);
        p = p * 2.07 + vec2(5.1, 1.7);
        a *= 0.5;
    }
    return v;
}

// How much light is left under storm clouds: 3.5 stops at 100 %. ESTIMATE.
float stormDim(float amt) {
    return exp2(-3.5 * clamp(amt, 0.0, 1.0));
}

vec3 fogColour() {
    vec3 c = mix(vec3(1.0), W1.rgb, clamp(W0.z, 0.0, 1.0)) * max(W0.y, 0.02);
    return toLinear(c) * stormDim(W3.x);
}

// The fog's share of a pixel z blocks away: clear up to the fog distance, then thicker with distance; how fast grows with
// the amount (100 %: half gone 2.7 blocks past the start; 10 %: after about 55). ESTIMATE.
float fogShare(float z) {
    float f = clamp(W0.x, 0.0, 1.0);
    if (f <= 0.001) return 0.0;
    float k = 0.0125 + 0.25 * f * f;
    float m = 1.0 - exp(-max(min(z, 2000.0) - max(W0.w, 0.3), 0.0) * k);
    return clamp(m * f, 0.0, 1.0);
}

// Ray of this pixel in view space (z = 1), and in world axes: x = world +X, y = the third axis, z = up.
vec3 worldRay(vec2 uv) {
    vec3 r = vec3((uv.x * 2.0 - 1.0 + Misc.x) * Cam.x, (uv.y * 2.0 - 1.0 + Misc.w) * Cam.y, 1.0);
    vec3 up = W4.xyz, nx = W5.xyz;
    if (dot(up, up) < 0.5 || dot(nx, nx) < 0.5) { up = vec3(0.0, 1.0, 0.0); nx = vec3(1.0, 0.0, 0.0); }
    vec3 ny = cross(up, nx);
    return vec3(dot(r, nx), dot(r, ny), dot(r, up));
}

vec3 stormClouds(vec3 lit, float z, vec2 uv, float amt, float seed, float clock) {
    float l = lum(lit);
    vec3 under = mix(lit, vec3(l) * vec3(0.90, 0.97, 1.08), 0.55 * amt) * stormDim(amt);
    if (z < SKY_Z * 0.5) return under;
    vec3 w = worldRay(uv);
    float elev = w.z / length(w);
    // below the horizon (no ground drawn there) the sheet is mirrored, so the noise never stretches into streaks
    vec2 q = w.xy / length(w) / (abs(elev) + 0.12) * 1.4 + vec2(seed * 3.7, -seed * 2.3) + vec2(0.010, 0.004) * clock;
    q += 0.8 * vec2(fbm(q * 0.6 + 3.1), fbm(q * 0.6 - 5.2));
    float n = fbm(q);
    float cover = smoothstep(0.62 - 0.55 * amt, 0.82 - 0.45 * amt, n + 0.25 * (1.0 - smoothstep(0.0, 0.35, abs(elev))));
    float body = smoothstep(0.40, 0.68, n);
    vec3 cloud = vec3(0.82, 0.86, 0.95) * (0.02 + mix(0.55, 0.22, amt) * l) * mix(1.0, 0.45, body * (0.5 + 0.5 * amt));
    return mix(under, cloud, cover);
}

// Rain (streaks falling 9 m/s, a large drop's speed) and snow (about 1 m/s) on upright rings 0.9 .. 25 blocks round the
// camera; a ring is skipped where the scene is nearer than it along this pixel's ray.
vec3 precipitation(vec3 lit, float z, vec2 uv, vec2 res, float rain, float snow, float wind, float seed, float clock) {
    vec3 w = worldRay(uv);
    float horiz = max(length(w.xy), 1e-4);
    float steep = smoothstep(0.08, 0.30, horiz / length(w));
    float phi = atan(w.y, w.x);
    float l = lum(lit);
    vec3 dropCol = vec3(l) * 1.5 + vec3(0.025, 0.03, 0.04);
    vec3 flakeCol = mix(vec3(l), vec3(1.0), 0.35) * 1.4 + vec3(0.05);
    float pxAt1 = 2.0 * Cam.y / res.y;   // one pixel, in blocks, 1 block away
    for (int k = 0; k < 10; k++) {
        float d = 0.9 * pow(1.45, float(k));
        float depthAt = d / horiz;
        if (z < depthAt) break;
        float h = d * w.z / horiz;
        float pxM = depthAt * pxAt1;
        float fade = (1.0 - 0.06 * float(k)) * steep;
        if (rain > 0.001) {
            float cw = (0.20 + 0.025 * d) * mix(1.0, 0.5, rain);   // heavier rain = more streaks side by side
            float a = (phi * d + wind * 0.55 * h) / cw + seed * 3.7 + float(k) * 19.3;
            float col = floor(a);
            float r1 = hash2(vec2(col, float(k) * 7.0 + seed));
            float r2 = hash2(vec2(col + 17.0, float(k) * 3.0 - seed));
            // a streak is 0.35 long: the shortest period (1.1 * 0.6 = 0.66) always leaves a gap after it, so even at 100 % the
            // drops stay separate streaks and do not join into one long line (James 2026-12-18)
            float period = mix(1.6, 1.1, rain) * (0.6 + 0.8 * r1);
            float v = (h + clock * 9.0 + r1 * 41.0) / period;
            float cell = floor(v);
            if (hash2(vec2(col * 1.3 + cell, float(k) + seed * 2.0)) < 0.45 + 0.40 * rain) {
                float xm = (fract(a) - 0.5 - (r2 - 0.5) * 0.6) * cw;
                float ym = fract(v) * period;
                float len = 0.35;
                float wm = max(0.004, pxM * 0.8);
                float across = smoothstep(wm, 0.0, abs(xm));
                float along = smoothstep(0.0, 0.05, ym) * smoothstep(len, len * 0.6, ym);
                float thin = clamp(0.004 / pxM, 0.65, 1.0);
                float al = across * along * thin * mix(0.55, 0.7, rain) * fade;
                lit = mix(lit, dropCol, al);
            }
        }
        if (snow > 0.001) {
            float cw = 0.28 + 0.03 * d;
            float sway = sin(clock * 1.3 + float(k) * 2.1 + h * 0.7) * 0.15;
            float a = (phi * d + wind * 1.6 * h + sway) / cw + seed * 5.1 + float(k) * 7.9;
            float col = floor(a);
            float r1 = hash2(vec2(col, float(k) * 5.0 + seed + 91.0));
            float r2 = hash2(vec2(col + 3.0, float(k) * 11.0 - seed));
            float period = mix(0.9, 0.26, snow) * (0.7 + 0.6 * r1);
            float v = (h + clock * 1.1 + r1 * 23.0) / period;
            float cell = floor(v);
            if (hash2(vec2(col * 2.1 + cell, float(k) * 3.0 + seed)) < 0.40 + 0.60 * snow) {
                vec2 dm = vec2((fract(a) - 0.5 - (r2 - 0.5) * 0.6) * cw, (fract(v) - 0.5) * period);
                float rad = max(0.012, pxM * 0.9);
                float thin = clamp(0.012 / pxM, 0.6, 1.0);
                float al = smoothstep(rad, rad * 0.35, length(dm)) * thin * 0.85 * fade;
                lit = mix(lit, flakeCol, al);
            }
        }
    }
    // far away the drops merge into a mist (darker than what it hides: rain never lightens the sky)
    float mist = 1.0 - exp(-min(z, 300.0) * (0.008 * rain * rain + 0.012 * snow * snow));
    vec3 mistCol = mix(vec3(l), lit, 0.35) * 0.85 + vec3(0.004, 0.005, 0.006);
    return mix(lit, mistCol, mist);
}

// One held bolt (a photo of the strike, not a flicker) on a ring 400 blocks round the camera, in the world direction the
// camera faced when Lightning went up; its bends come from the weather seed. The scene takes a cool flash.
vec3 lightning(vec3 lit, float z, vec2 uv, vec2 res, float amt, float seed) {
    vec3 w = worldRay(uv);
    float horiz = max(length(w.xy), 1e-4);
    float R = 400.0;
    vec3 flash = vec3(0.80, 0.88, 1.0);
    if (z < SKY_Z * 0.5) lit += lit * 0.55 * amt * flash;   // the scene takes the flash; a bright sky would only clip
    if (z < R / horiz * 0.9) return lit;
    float h = R * w.z / horiz;
    float top = 320.0;
    if (h > top || h < -20.0) return lit;
    float dphi = atan(w.y, w.x) - W3.z;
    dphi -= 6.2831853 * floor(dphi / 6.2831853 + 0.5);
    float sway = (fbm(vec2(h * 0.010, seed * 3.1)) - 0.5) * 170.0 + (fbm(vec2(h * 0.07, seed * 7.7)) - 0.5) * 30.0;
    float dx = dphi * R - sway;
    float pxM = R / horiz * 2.0 * Cam.y / res.y;
    float cq = dx / (0.9 * pxM + 0.6);   // (a square, not pow: pow of a negative base is undefined in GLSL)
    float core = exp(-cq * cq);
    float glow = exp(-abs(dx) / 28.0) * 0.30 + exp(-abs(dx) / 120.0) * 0.12;
    float ends = smoothstep(top, top - 30.0, h);
    // one fork, down one side from part-way along
    float hb = top * (0.45 + 0.30 * hash2(vec2(seed * 13.0, 4.0)));
    float side = hash2(vec2(seed * 17.0, 9.0)) < 0.5 ? -1.0 : 1.0;
    float below = hb - h;
    float fork = 0.0;
    if (below > 0.0 && below < 110.0) {
        float swayB = (fbm(vec2(hb * 0.010, seed * 3.1)) - 0.5) * 170.0 + (fbm(vec2(hb * 0.07, seed * 7.7)) - 0.5) * 30.0;
        float bx = swayB + side * below * 0.55 + (fbm(vec2(h * 0.05, seed * 11.3)) - 0.5) * 30.0 * smoothstep(0.0, 40.0, below);
        float fdx = dphi * R - bx;
        float fq = fdx / (0.7 * pxM + 0.4);
        fork = exp(-fq * fq) * smoothstep(110.0, 50.0, below);
    }
    // the bolt is as bright as the picture can be; its glow shows against a dark sky and fades against a bright one
    float k = ends * amt;
    lit = mix(lit, vec3(1.0), clamp(core + fork * 0.85, 0.0, 1.0) * k);
    return lit + flash * glow * 1.2 * k * clamp(1.0 - lum(lit) * 1.4, 0.0, 1.0);
}

vec3 weather(vec3 lit, float z, vec2 uv, vec2 res) {
    float seed = W1.w, clock = W3.y;
    if (W3.x > 0.001) lit = stormClouds(lit, z, uv, W3.x, seed, clock);
    float fog = fogShare(z);
    if (fog > 0.0) lit = mix(lit, fogColour(), fog);
    if (W2.x > 0.001 || W2.y > 0.001) lit = precipitation(lit, z, uv, res, W2.x, W2.y, W2.z, seed, clock);
    if (W2.w > 0.001) lit = lightning(lit, z, uv, res, W2.w, seed);
    return lit;
}

vec4 allLights(vec3 p, vec3 n, vec2 fragPx, float pixelBlocks) {
    return oneLight(L0Pos, L0Col, L0Dir, L0Ext, p, n, fragPx, pixelBlocks)
         + oneLight(L1Pos, L1Col, L1Dir, L1Ext, p, n, fragPx, pixelBlocks)
         + oneLight(L2Pos, L2Col, L2Dir, L2Ext, p, n, fragPx, pixelBlocks)
         + oneLight(L3Pos, L3Col, L3Dir, L3Ext, p, n, fragPx, pixelBlocks)
         + oneLight(L4Pos, L4Col, L4Dir, L4Ext, p, n, fragPx, pixelBlocks)
         + oneLight(L5Pos, L5Col, L5Dir, L5Ext, p, n, fragPx, pixelBlocks);
}

vec3 shoulder(vec3 lit) {
    // Soft shoulder above 0.7 so a close light rolls off instead of clipping flat.
    float peak = max(lit.r, max(lit.g, lit.b));
    if (peak > 0.7) {
        float rolled = 0.7 + 0.3 * (1.0 - exp(-(peak - 0.7) / 0.3));
        lit *= rolled / peak;
    }
    return lit;
}

float fadeIn(float inside, float edge) {
    return edge > 1e-4 ? smoothstep(0.0, edge, inside) : step(0.0, inside);
}

// The backdrop wall (and, as a sweep, a floor in front of it) where this pixel's ray meets it nearer than the
// scene. Returns how much of the pixel it covers; hit = the point, nrm = its facing.
float backdrop(vec2 uv, float z, out vec3 hit, out vec3 nrm) {
    hit = vec3(0.0);
    nrm = vec3(0.0, 0.0, -1.0);
    if (B0.w < 0.5) return 0.0;
    vec3 d = viewPos(uv, 1.0);
    vec3 n = dot(B1.xyz, B0.xyz) > 0.0 ? -B1.xyz : B1.xyz;   // the side that faces the camera
    float cover = 0.0;
    float nearest = z;
    float dn = dot(d, n);
    if (abs(dn) > 1e-5) {
        float t = dot(B0.xyz, n) / dn;
        if (t > 0.05 && t < nearest) {
            vec3 q = d * t - B0.xyz;
            float a = fadeIn(B1.w - abs(dot(q, B2.xyz)), B4.w) * fadeIn(B3.w - dot(q, B3.xyz), B4.w)
                    * step(0.0, dot(q, B3.xyz));
            if (a > 0.0) {
                cover = a;
                nearest = t;
                hit = d * t;
                nrm = n;
            }
        }
    }
    if (B2.w > 0.5) {
        vec3 up = dot(B3.xyz, B0.xyz) > 0.0 ? -B3.xyz : B3.xyz;
        float du = dot(d, up);
        if (abs(du) > 1e-5) {
            float t = dot(B0.xyz, up) / du;
            // The floor lies where the ground is, so it also takes the place of ground within 8 cm of it; what
            // stands on the ground (grass, blocks, characters) stays in front.
            float above = abs(dot(d * z - B0.xyz, B3.xyz));
            if (t > 0.05 && (t < z || above < 0.08)) {
                vec3 q = d * t - B0.xyz;
                float f = dot(q, n);   // how far in front of the wall
                float a = fadeIn(B1.w - abs(dot(q, B2.xyz)), B4.w) * step(0.0, f) * fadeIn(B2.w - f, max(B4.w, 0.02));
                if (a > 0.0 && (cover <= 0.0 || t < nearest)) {
                    cover = a;
                    hit = d * t;
                    nrm = up;
                }
            }
        }
    }
    return cover;
}

// 1 where the characters' mask (Lights > LIGHTS) says a character is the surface seen at uv, at distance zz.
float charAt(vec2 uv, float zz) {
    if (Misc.y < 0.5) return 0.0;
    // The mask's depth is the same kind as the scene's. (Before 26.2 the game's is 0 near .. 1 far; it was read as
    // 26.2's kind, which put every character at the camera, so none was ever found: Characters Only lit nothing and
    // Scene Only lit everyone, James 2026-12-18.)
    float mz = depthToZ(texture(MaskSampler, uv).r);
    return mz < SKY_Z * 0.5 && abs(mz - zz) < 0.01 * zz + 0.02 ? 1.0 : 0.0;
}

// What the lights add to the surface seen at uv if it lies at distance zz; its direction and whether it is a
// character are taken at sUv, the pixel that surface was measured at.
vec4 lightsAt(vec2 uv, float zz, vec2 sUv, vec2 px, vec2 fragPx, float resY) {
    if (zz >= SKY_Z * 0.5) return vec4(0.0);
    gChar = charAt(sUv, zz);
    vec3 n = surfaceNormal(sUv, viewPos(sUv, zz), px);
    gNormal = n;
    float pixelBlocks = 2.0 * Cam.y * zz / resY;   // size of one pixel at this distance
    return allLights(viewPos(uv, zz), n, fragPx, pixelBlocks);
}

// Average brightness of the surface the pixel lies on, for guessing its own colour. Only what lies on the same face counts
// in full; what is just beside it in depth (the next face, leaves, grass) a little; the sky and things further off not at
// all. (A plain ring took in the bright sky round a block: its rim was hardly lit and the highlight lay over it like haze,
// so lit blocks and mobs looked see-through towards their edges, James 2026-12-23.)
float surroundings(vec2 uv, vec3 own, vec2 sUv, float zz, vec3 n, vec2 px, float resY) {
    vec3 p = viewPos(sUv, zz);
    float pixelBlocks = 2.0 * Cam.y * zz / resY;
    float sum = lum(own), weight = 1.0;
    // eight looks, alternately far and near (sixteen gave the same picture for twice the cost, measured at 4K)
    for (int i = 0; i < 8; i++) {
        float a = 0.78539816 * float(i);
        float ring = (i % 2 == 0 ? 0.026 : 0.012) * resY;
        vec2 at = uv + vec2(cos(a), sin(a)) * ring * px;
        float zs = viewZ(at);
        if (abs(zs - zz) > 0.5 + ring * pixelBlocks * 4.0) continue;
        float off = abs(dot(viewPos(at, zs) - p, n));
        float w = off < 0.02 + 1.5 * pixelBlocks ? 1.0 : (off < 0.5 ? 0.1 : 0.0);
        if (w <= 0.0) continue;
        sum += w * lum(toLinear(texture(MainSampler, at).rgb));
        weight += w;
    }
    return sum / weight;
}

void main() {
    vec4 src = texture(MainSampler, texCoord);
    bool any = L0Pos.w > 0.0 || L1Pos.w > 0.0 || L2Pos.w > 0.0 || L3Pos.w > 0.0 || L4Pos.w > 0.0 || L5Pos.w > 0.0;
    float darken = clamp(Misc.z, 0.05, 1.0);
    bool wx = W3.w > 0.5;
    if (!any && darken > 0.999 && B0.w < 0.5 && !wx) {
        fragColor = src;
        return;
    }
    vec2 res = vec2(textureSize(MainSampler, 0));
    vec2 px = 1.0 / res;
    float z = viewZ(texCoord);
    vec3 c = toLinear(src.rgb);
    vec3 lit = c * darken;      // Scene Darken: the game's own light, turned down
    if (W5.w > 1.5) {   // lab PM_LIGHTDBG: depth within 10 blocks tinted red over the picture
        fragColor = vec4(mix(src.rgb, vec3(1.0, 0.0, 0.0), z < 10.0 ? 0.45 : 0.0), src.a);
        return;
    }
    vec2 fragPx = texCoord * res;

    vec3 wallAt;
    vec3 wallN;
    float wall = backdrop(texCoord, z, wallAt, wallN);

    // Under a shader pack the picture's outlines and the depth's do not quite agree (its temporal anti-aliasing
    // blends each frame with the ones before; the depth is this frame's, drawn a fraction of a pixel off): along a
    // character's outline pixels showed the background's light (in front of leaves: the leaves "through" him,
    // James 2026-12-18). There, at a jump in depth, the nearer and the farther surface are both lit and mixed by how
    // close the pixel's colour is to each side's.
    // (the farther side is the nearest surface behind the jump: a gap in leaves further back is not it)
    float zf = z, zb = SKY_Z * 2.0;
    vec2 uf = texCoord, ub = texCoord;
    if (W5.w > 0.5) {
        float zs[9];
        for (int j = 0; j < 9; j++) {
            vec2 uv = texCoord + vec2(float(j % 3 - 1), float(j / 3 - 1)) * px;
            zs[j] = viewZ(uv);
            if (zs[j] < zf) { zf = zs[j]; uf = uv; }
        }
        for (int j = 0; j < 9; j++) {
            if (zs[j] > zf * 1.15 + 0.05 && zs[j] < zb) {
                zb = zs[j];
                ub = texCoord + vec2(float(j % 3 - 1), float(j / 3 - 1)) * px;
            }
        }
    }
    bool edge = zf < SKY_Z * 0.5 && zb < SKY_Z * 1.5;

    if (any && (z < SKY_Z * 0.5 || edge) && wall < 0.999) {
        vec4 add;
        vec2 ownUv = texCoord;   // the pixel the lit surface was measured at, and its distance
        float ownZ = z;
        vec3 ownN;
        if (edge) {
            vec3 cf = vec3(0.0), cb = vec3(0.0);
            float nf = 0.0, nb = 0.0;
            for (int j = 0; j < 9; j++) {
                vec2 uv = texCoord + vec2(float(j % 3 - 1), float(j / 3 - 1)) * px;
                float zj = viewZ(uv);
                vec3 cj = toLinear(texture(MainSampler, uv).rgb);
                if (zj < zf * 1.05 + 0.02) { cf += cj; nf += 1.0; }
                else if (abs(zj - zb) < zb * 0.05 + 0.02) { cb += cj; nb += 1.0; }
            }
            cf /= max(nf, 1.0);
            cb = nb > 0.0 ? cb / nb : c;
            vec3 d = cf - cb;
            float dd = dot(d, d);
            // share of the nearer surface in this pixel (by colour; by its own depth where both sides look alike)
            float near = dd > 1e-4 ? clamp(dot(c - cb, d) / dd, 0.0, 1.0) : (z < zf * 1.05 + 0.02 ? 1.0 : 0.0);
            // The outline pixel itself is the pack's blend of both sides (its anti-aliasing): lit as it is, the
            // background's colour showed through the lit character, most with Scene Darken high (James 2026-12-19).
            // It is rebuilt from the two sides' own colours, the share pushed towards one side.
            near = smoothstep(0.2, 0.8, near);
            c = mix(cb, cf, near);
            lit = c * darken;
            vec4 addB = lightsAt(texCoord, zb, ub, px, fragPx, res.y);
            vec3 nB = gNormal;
            vec4 addF = lightsAt(texCoord, zf, uf, px, fragPx, res.y);
            add = mix(addB, addF, near);
            bool front = near >= 0.5 || zb >= SKY_Z * 0.5;
            ownUv = front ? uf : ub;
            ownZ = front ? zf : zb;
            ownN = front ? gNormal : nB;
        } else {
            add = lightsAt(texCoord, z, texCoord, px, fragPx, res.y);
            ownN = gNormal;
        }

        if (add.r + add.g + add.b > 1e-5) {
            // The surface's own colour is not known: the pixel is already lit by the
            // game. Guess it by lifting the pixel so the surface round it averages mid grey
            // (never darkening, and by at most MAX_ALBEDO_GAIN).
            float around = surroundings(texCoord, c, ownUv, ownZ, ownN, px, res.y);
            float gain = clamp(MID_GREY / max(around, 1e-4), 1.0, MAX_ALBEDO_GAIN);
            // (an outline pixel holds some of the bright background: lifted as it is, it drew a pale line round the block)
            vec3 albedo = c * gain * (edge ? min(1.0, 1.3 * around / max(lum(c), 1e-4)) : 1.0);
            albedo /= max(1.0, max(albedo.r, max(albedo.g, albedo.b)));

            lit = shoulder(lit + albedo * add.rgb + vec3(add.a));
        }
    }
    if (wall > 0.0) {
        gChar = 0.0;   // the backdrop is scene
        // the wall's own colour is known; it shows as it is, plus what the lights add
        vec3 w = B4.rgb * darken;
        if (any) {
            float pixelBlocks = 2.0 * Cam.y * wallAt.z / res.y;
            vec4 add = allLights(wallAt, wallN, fragPx, pixelBlocks);
            w = shoulder(w + B4.rgb * add.rgb);
        }
        lit = mix(lit, w, wall);
    }
    if (wx) {
        lit = weather(lit, wall > 0.5 ? min(z, wallAt.z) : z, texCoord, res);
    }
    fragColor = vec4(toDisplay(lit), src.a);
}
