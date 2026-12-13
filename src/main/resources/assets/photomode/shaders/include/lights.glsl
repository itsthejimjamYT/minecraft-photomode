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

layout(std140) uniform LightsConfig {
    vec4 Cam;     // x tan(half horizontal view)  y tan(half vertical view)  z depth A  w depth B
    vec4 Misc;    // z scene darken (1 = untouched)   x, y, w spare
    vec4 L0Pos;   // xyz position in view space   w range: where it has fallen to half (0 = light off)
    vec4 L0Col;   // rgb linear colour x power    w 1 = spot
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
// z = B / (t + A), with t = depth (game) or 1 - depth (shader pack).
float viewZ(vec2 uv) {
    float raw = texture(MainDepthSampler, uv).r;
#ifdef PHOTOMODE_SHADERPACK_DEPTH
    if (raw > 0.999995) return SKY_Z;
    float t = 1.0 - raw;
#else
    if (raw < 1e-9) return SKY_Z;
    float t = raw;
#endif
    return Cam.w / max(t + Cam.z, 1e-9);
}

vec3 viewPos(vec2 uv, float z) {
    vec2 n = uv * 2.0 - 1.0;
    return vec3(n.x * Cam.x * z, n.y * Cam.y * z, z);
}

vec2 toUv(vec3 p) {
    return vec2(p.x / (p.z * Cam.x), p.y / (p.z * Cam.y)) * 0.5 + 0.5;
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

// One light's share: rgb = what it adds to the surface's own colour, a = highlight.
vec4 oneLight(vec4 pos, vec4 col, vec4 aim, vec4 ext, vec3 p, vec3 n, vec2 fragPx, float pixelBlocks) {
    if (pos.w <= 0.0) return vec4(0.0);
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
    return vec4(col.rgb * k, hl * lum(col.rgb));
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

void main() {
    vec4 src = texture(MainSampler, texCoord);
    bool any = L0Pos.w > 0.0 || L1Pos.w > 0.0 || L2Pos.w > 0.0 || L3Pos.w > 0.0 || L4Pos.w > 0.0 || L5Pos.w > 0.0;
    float darken = clamp(Misc.z, 0.05, 1.0);
    if (!any && darken > 0.999 && B0.w < 0.5) {
        fragColor = src;
        return;
    }
    vec2 res = vec2(textureSize(MainSampler, 0));
    vec2 px = 1.0 / res;
    float z = viewZ(texCoord);
    vec3 c = toLinear(src.rgb);
    vec3 lit = c * darken;      // Scene Darken: the game's own light, turned down
    vec2 fragPx = texCoord * res;

    vec3 wallAt;
    vec3 wallN;
    float wall = backdrop(texCoord, z, wallAt, wallN);

    if (any && z < SKY_Z * 0.5 && wall < 0.999) {
        vec3 p = viewPos(texCoord, z);
        vec3 n = surfaceNormal(texCoord, p, px);
        float pixelBlocks = 2.0 * Cam.y * z / res.y;   // size of one pixel at this distance
        vec4 add = allLights(p, n, fragPx, pixelBlocks);

        if (add.r + add.g + add.b > 1e-5) {
            // The surface's own colour is not known: the pixel is already lit by the
            // game. Guess it by lifting the pixel so its surroundings average mid grey
            // (never darkening, and by at most MAX_ALBEDO_GAIN).
            float around = lum(c);
            float ring = 0.03 * res.y;
            for (int i = 0; i < 8; i++) {
                float a = 0.78539816 * float(i);
                around += lum(toLinear(texture(MainSampler, texCoord + vec2(cos(a), sin(a)) * ring * px).rgb));
            }
            around /= 9.0;
            float gain = clamp(MID_GREY / max(around, 1e-4), 1.0, MAX_ALBEDO_GAIN);
            vec3 albedo = c * gain;
            albedo /= max(1.0, max(albedo.r, max(albedo.g, albedo.b)));

            lit = shoulder(lit + albedo * add.rgb + vec3(add.a));
        }
    }
    if (wall > 0.0) {
        // the wall's own colour is known; it shows as it is, plus what the lights add
        vec3 w = B4.rgb * darken;
        if (any) {
            float pixelBlocks = 2.0 * Cam.y * wallAt.z / res.y;
            vec4 add = allLights(wallAt, wallN, fragPx, pixelBlocks);
            w = shoulder(w + B4.rgb * add.rgb);
        }
        lit = mix(lit, w, wall);
    }
    fragColor = vec4(toDisplay(lit), src.a);
}
