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
    vec4 Misc;    // x 1 = draw markers (preview only)  y selected light  z, w spare
    vec4 L0Pos;   // xyz position in view space   w range in blocks (0 = light off)
    vec4 L0Col;   // rgb linear colour x power    w 1 = spot
    vec4 L0Dir;   // xyz aim in view space        w cos(outer half angle)
    vec4 L0Ext;   // x cos(inner half angle)      y 1 = shadows
    vec4 L1Pos; vec4 L1Col; vec4 L1Dir; vec4 L1Ext;
    vec4 L2Pos; vec4 L2Col; vec4 L2Dir; vec4 L2Ext;
    vec4 L3Pos; vec4 L3Col; vec4 L3Dir; vec4 L3Ext;
};

in vec2 texCoord;

out vec4 fragColor;

const int   LIGHTS = 4;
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

vec3 oneLight(vec4 pos, vec4 col, vec4 aim, vec4 ext, vec3 p, vec3 n, vec2 fragPx, float pixelBlocks) {
    if (pos.w <= 0.0) return vec3(0.0);
    vec3 toLight = pos.xyz - p;
    float d2 = dot(toLight, toLight);
    float range = pos.w;
    if (d2 >= range * range) return vec3(0.0);
    float d = sqrt(d2);
    vec3 dir = toLight / max(d, 1e-5);
    // Inverse-square falloff with a smooth end at the range (Karis 2013 windowing).
    float x = d2 / (range * range);
    float window = clamp(1.0 - x * x, 0.0, 1.0);
    float fall = window * window / (d2 + 1.0);
    // Facing, with a little wrap so block faces at a grazing angle are not pitch black.
    float facing = clamp((dot(n, dir) + 0.1) / 1.1, 0.0, 1.0);
    float cone = 1.0;
    if (col.w > 0.5) {
        cone = smoothstep(aim.w, ext.x, dot(-dir, aim.xyz));
    }
    float k = fall * facing * cone;
    if (k <= 1e-5) return vec3(0.0);
    if (ext.y > 0.5) {
        k *= shadow(p, n, pos.xyz, fragPx, pixelBlocks);
    }
    return col.rgb * k;
}

// Preview only: a small ring where each light is, dimmed when it is behind something.
vec3 marker(vec3 c, vec4 pos, vec4 col, float index, vec2 uv, float z, vec2 res) {
    if (pos.w <= 0.0 || pos.z < 0.1) return c;
    vec2 luv = toUv(pos.xyz);
    float rPx = max(0.12 / (pos.z * Cam.y) * 0.5 * res.y, 4.0);
    float dPx = length((uv - luv) * res);
    bool selected = abs(Misc.y - index) < 0.5;
    float ring = smoothstep(1.5, 0.5, abs(dPx - rPx));
    float dot0 = selected ? smoothstep(rPx * 0.45 + 1.0, rPx * 0.45, dPx) : 0.0;
    float a = max(ring, dot0);
    if (a <= 0.0) return c;
    vec3 tint = col.rgb / max(max(col.r, max(col.g, col.b)), 1e-4);
    tint = mix(vec3(1.0), toDisplay(tint), 0.7);
    float hidden = z < pos.z - 0.05 ? 0.35 : 1.0;
    // dark outline so the ring reads on a bright picture
    float edge = smoothstep(3.0, 1.5, abs(dPx - rPx)) * (1.0 - ring);
    c = mix(c, vec3(0.0), edge * 0.5 * hidden);
    return mix(c, tint, a * hidden);
}

void main() {
    vec4 src = texture(MainSampler, texCoord);
    bool any = L0Pos.w > 0.0 || L1Pos.w > 0.0 || L2Pos.w > 0.0 || L3Pos.w > 0.0;
    if (!any) {
        fragColor = src;
        return;
    }
    vec2 res = vec2(textureSize(MainSampler, 0));
    vec2 px = 1.0 / res;
    float z = viewZ(texCoord);
    vec3 outc = src.rgb;

    if (z < SKY_Z * 0.5) {
        vec3 p = viewPos(texCoord, z);
        vec3 n = surfaceNormal(texCoord, p, px);
        float pixelBlocks = 2.0 * Cam.y * z / res.y;   // size of one pixel at this distance
        vec2 fragPx = texCoord * res;

        vec3 add = oneLight(L0Pos, L0Col, L0Dir, L0Ext, p, n, fragPx, pixelBlocks)
                 + oneLight(L1Pos, L1Col, L1Dir, L1Ext, p, n, fragPx, pixelBlocks)
                 + oneLight(L2Pos, L2Col, L2Dir, L2Ext, p, n, fragPx, pixelBlocks)
                 + oneLight(L3Pos, L3Col, L3Dir, L3Ext, p, n, fragPx, pixelBlocks);

        if (add.r + add.g + add.b > 1e-5) {
            vec3 c = toLinear(src.rgb);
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

            vec3 lit = c + albedo * add;
            // Soft shoulder above 0.7 so a close light rolls off instead of clipping flat.
            float peak = max(lit.r, max(lit.g, lit.b));
            if (peak > 0.7) {
                float rolled = 0.7 + 0.3 * (1.0 - exp(-(peak - 0.7) / 0.3));
                lit *= rolled / peak;
            }
            outc = toDisplay(lit);
        }
    }

    if (Misc.x > 0.5) {
        outc = marker(outc, L0Pos, L0Col, 0.0, texCoord, z, res);
        outc = marker(outc, L1Pos, L1Col, 1.0, texCoord, z, res);
        outc = marker(outc, L2Pos, L2Col, 2.0, texCoord, z, res);
        outc = marker(outc, L3Pos, L3Col, 3.0, texCoord, z, res);
    }
    fragColor = vec4(outc, src.a);
}
