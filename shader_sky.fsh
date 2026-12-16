#version 330

// Vamp Shader Skies: animated skies drawn over every pixel where only sky is visible (depth = far plane).
// Skies: 0 nebula, 1 lines, 2 aurora, 3 galaxy, 4 synthwave, 5 twilight, 6 void rift.
// Nebula, aurora and galaxy come from the Shader Skies mod; lines is rebuilt; the last three are new.

uniform sampler2D DepthSampler;

layout(std140) uniform SkyConfig {
    mat4 InvProjMat;  // clip -> view
    mat4 InvViewMat;  // view -> world direction (rotation)
    vec4 Params;      // x = time, y = amount, z = glow, w = wiggle
    vec4 ColA;        // rgb = colour 1, a = opacity
    vec4 ColB;        // rgb = colour 2, a = sky id
    vec4 Extra;       // x = stars on, y = horizon softness, zw unused
};

in vec2 texCoord;

out vec4 fragColor;

#define T      (Params.x)
#define AMOUNT (Params.y)
#define GLOW   (Params.z)
#define WIG    (Params.w)
#define CA     (ColA.rgb)
#define CB     (ColB.rgb)

float hash(vec3 p) {
    p = fract(p * 0.3183099 + 0.1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float noise(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(mix(hash(i), hash(i + vec3(1.0, 0.0, 0.0)), f.x),
                   mix(hash(i + vec3(0.0, 1.0, 0.0)), hash(i + vec3(1.0, 1.0, 0.0)), f.x), f.y),
               mix(mix(hash(i + vec3(0.0, 0.0, 1.0)), hash(i + vec3(1.0, 0.0, 1.0)), f.x),
                   mix(hash(i + vec3(0.0, 1.0, 1.0)), hash(i + vec3(1.0, 1.0, 1.0)), f.x), f.y), f.z);
}

float fbm(vec3 p) {
    float a = 0.5;
    float s = 0.0;
    for (int i = 0; i < 5; i++) {
        s += a * noise(p);
        p = p * 2.02 + vec3(17.1, 3.7, 9.2);
        a *= 0.5;
    }
    return s;
}

float stars(vec3 d, float density, float size) {
    vec3 q = d * density;
    vec3 id = floor(q);
    vec3 f = fract(q) - 0.5;
    float h = hash(id);
    float s = step(0.97, h);
    return s * smoothstep(size, 0.0, length(f)) * (0.6 + 0.4 * sin(h * 80.0 + T * 3.0));
}

vec3 starLayer(vec3 d) {
    if (Extra.x < 0.5) {
        return vec3(0.0);
    }
    return vec3(1.0) * stars(d, 110.0, 0.32) + vec3(0.8, 0.9, 1.0) * stars(d, 230.0, 0.3) * 0.7;
}

// ------------------------------------------------------------------ the skies

vec3 nebula(vec3 d) {
    float t = T * 0.02;
    float dens = clamp(AMOUNT / 5.0, 0.2, 2.4);
    vec3 p = d * 2.2 + vec3(t, 0.0, -t);
    float w = fbm(p * 1.5 + t);
    float n1 = fbm(p + w * (0.6 + WIG * 2.0));
    float n2 = fbm(p * 2.0 - 3.0 + n1 * 1.2);
    vec3 col = vec3(0.004, 0.002, 0.015);
    col += mix(CA, CB, n1) * smoothstep(0.35, 0.85, n1) * 1.3 * dens * GLOW;
    col += (CA * 0.5 + vec3(0.5, 0.17, 0.27)) * pow(smoothstep(0.5, 0.95, n2), 2.0) * 0.8 * dens * GLOW;
    col += CB.zyx * pow(smoothstep(0.6, 1.0, fbm(p * 3.0 + 9.0)), 3.0) * 0.4 * dens;
    return col + starLayer(d);
}

// flowing ribbons of light across the sky, each a smooth wave around the horizon with pulses running along it
vec3 lines(vec3 d) {
    float t = T * 0.05;
    float az = atan(d.z, d.x);
    float el = asin(clamp(d.y, -1.0, 1.0));
    int n = int(AMOUNT + 0.5);
    vec3 col = mix(vec3(0.006, 0.006, 0.018), CA * 0.035, smoothstep(-0.2, 0.8, d.y));
    for (int i = 0; i < 12; i++) {
        if (i >= n) {
            break;
        }
        float fi = float(i);
        float k1 = 1.0 + mod(fi, 3.0);
        float k2 = 3.0 + mod(fi * 2.0, 4.0);
        float base = 0.04 + 1.05 * fract(fi * 0.618 + 0.13);
        float y = base
            + 0.2 * sin(az * k1 + t * (0.55 + 0.11 * fi) + fi * 2.1)
            + WIG * 0.09 * sin(az * k2 - t * (1.1 + 0.07 * fi) + fi * 4.7);
        float dist = el - y;
        float px = min(abs(dist) / max(fwidth(dist), 1e-5), 400.0);
        float core = exp(-px * px * 0.12);
        float mid = exp(-px * 0.16) * 0.55;
        float halo = exp(-abs(dist) * 22.0) * 0.3;
        float ph = fract(az / 6.2831853 * k1 - t * 0.35 - fi * 0.37);
        float pulse = smoothstep(0.86, 1.0, ph) * (1.0 - smoothstep(0.995, 1.0, ph));
        vec3 tint = mix(CA, CB, 0.5 + 0.5 * sin(az * 2.0 + fi * 1.3 + T * 0.08));
        col += tint * (mid + halo) * GLOW + mix(tint, vec3(1.0), 0.75) * core * (0.75 + 1.6 * pulse);
    }
    return col + starLayer(d) * 0.6;
}

vec3 aurora(vec3 d) {
    float t = T * 0.05;
    float dens = clamp(AMOUNT / 5.0, 0.2, 2.4);
    vec3 col = mix(vec3(0.0, 0.008, 0.02), vec3(0.01, 0.025, 0.08), smoothstep(-0.1, 0.9, d.y));
    col += starLayer(d) * smoothstep(0.0, 0.3, d.y);
    vec3 aur = vec3(0.0);
    float dy = max(d.y, 0.04);
    for (int i = 0; i < 36; i++) {
        float k = float(i) / 36.0;
        vec2 p = d.xz * ((0.3 + k * 1.0) / dy);
        float warp = noise(vec3(p * 0.18, t * 0.8)) * 2.0 - 1.0;
        float s = noise(vec3(p * 0.30 + warp * (1.0 + WIG * 3.0), t * 0.6 + k * 0.4));
        float x = (s - 0.5) * (26.0 + k * 10.0);
        float sheet = exp(-x * x);
        float rays = 0.35 + 1.3 * pow(noise(vec3(p * 2.2, t * 1.5)), 2.0);
        float fall = pow(1.0 - k, 1.6) * 0.9 + 0.1;
        // curtains only hang in a few bands across the sky
        float band = smoothstep(0.5, 0.75, noise(vec3(p * 0.09, t * 0.15 + 3.0)));
        vec3 c = mix(CA, CB, smoothstep(0.15, 1.0, k));
        aur += c * sheet * rays * fall * band;
    }
    aur *= 0.075 * dens * GLOW * (0.85 + 0.15 * sin(T * 1.1));
    // the curtains hang toward the north (-z) and thin out toward the zenith
    vec2 hz = normalize(d.xz + vec2(1e-4));
    float side = smoothstep(-0.35, 0.75, -hz.y) * (1.0 - smoothstep(0.55, 0.97, d.y));
    return col + aur * smoothstep(0.0, 0.22, d.y) * (0.15 + 0.85 * side);
}

vec3 galaxy(vec3 d) {
    float a = T * 0.01;
    d.xz = mat2(cos(a), -sin(a), sin(a), cos(a)) * d.xz;
    float dens = clamp(AMOUNT / 5.0, 0.2, 2.4);
    vec3 nrm = normalize(vec3(0.35, 1.0, 0.2));
    float h = dot(d, nrm);
    float band = exp(-h * h * 16.0);
    float dust = fbm(d * 5.0 + 3.0);
    float core = pow(max(dot(d, normalize(vec3(0.6, 0.15, 0.8))), 0.0), 8.0);
    vec3 col = vec3(0.005, 0.007, 0.02);
    col += CA * band * (0.25 + 0.6 * fbm(d * 7.0)) * smoothstep(0.7, 0.3, dust * 1.1 * band + 0.1) * dens * GLOW;
    col += CB * core * (0.5 + 0.5 * fbm(d * 4.0)) * GLOW;
    if (Extra.x > 0.5) {
        col += vec3(1.0) * stars(d, 80.0, 0.35) * (0.6 + band * 2.0) + vec3(1.0, 0.9, 0.8) * stars(d, 220.0, 0.3);
    }
    return col;
}

// retro sunset: banded sun over a glowing horizon, gradient sky and stars
vec3 synthwave(vec3 d) {
    float h = d.y;
    vec3 top = CA * 0.12 + vec3(0.01, 0.0, 0.03);
    vec3 horizon = mix(CB, CA, 0.25);
    vec3 col = mix(horizon * 0.85, top, smoothstep(-0.02, 0.55, h));
    col += horizon * exp(-abs(h) * 14.0) * 0.6 * GLOW;
    float sa = WIG * 6.2831853 + T * 0.003;
    vec3 sd = normalize(vec3(sin(sa), 0.16, -cos(sa)));
    float ang = acos(clamp(dot(d, sd), -1.0, 1.0));
    float r = 0.22 + 0.02 * clamp(AMOUNT / 5.0, 0.2, 2.4);
    vec3 up = vec3(0.0, 1.0, 0.0);
    vec3 side = normalize(cross(up, sd));
    float vy = dot(d - sd * dot(d, sd), cross(sd, side));
    float sunMask = 1.0 - smoothstep(r - 0.004, r + 0.004, ang);
    // horizontal gaps that grow toward the bottom of the sun and drift down
    float below = clamp(-vy / r, 0.0, 1.0);
    float stripe = fract(vy * 34.0 + T * 0.15);
    float gap = step(stripe, below * 0.55) * step(0.02, below);
    vec3 sunCol = mix(mix(CB, vec3(1.0, 0.85, 0.35), 0.55), CA * 1.2, smoothstep(-r, r, -vy));
    col = mix(col, sunCol * 1.25, sunMask * (1.0 - gap));
    col += mix(CB, CA, 0.4) * exp(-max(ang - r, 0.0) * 9.0) * 0.35 * GLOW;
    col += starLayer(d) * smoothstep(0.15, 0.6, h) * (1.0 - sunMask);
    return col;
}

// calm dusk: deep gradient, wispy clouds, lots of stars and the odd shooting star
vec3 twilight(vec3 d) {
    float h = d.y;
    vec3 top = vec3(0.01, 0.012, 0.04) + CA * 0.04;
    vec3 midc = CA * 0.32 + vec3(0.02, 0.01, 0.05);
    vec3 low = mix(vec3(1.0, 0.48, 0.26), CB, 0.3) * 0.85;
    vec3 col = mix(low, midc, smoothstep(-0.04, 0.22, h));
    col = mix(col, top, smoothstep(0.2, 0.75, h));
    col += low * exp(-abs(h) * 18.0) * 0.4 * GLOW;
    vec2 cp = d.xz / max(h + 0.25, 0.08) * 0.9 + vec2(T * 0.01, 0.0);
    float c = fbm(vec3(cp.x, T * 0.004, cp.y));
    float wisps = smoothstep(0.55, 0.85, c) * smoothstep(-0.02, 0.25, h) * (1.0 - smoothstep(0.5, 0.9, h));
    col = mix(col, mix(low * 1.1, CA * 0.6, smoothstep(0.0, 0.4, h)), wisps * 0.5);
    col += starLayer(d) * smoothstep(0.08, 0.5, h) * 1.2;
    // shooting stars
    float count = clamp(floor(AMOUNT / 3.0), 1.0, 4.0);
    for (int k = 0; k < 4; k++) {
        if (float(k) >= count) {
            break;
        }
        float slot = T * 0.12 + float(k) * 0.37;
        float id = floor(slot);
        float ph = fract(slot);
        if (ph > 0.3) {
            continue;
        }
        float u = ph / 0.3;
        float az = hash(vec3(id, float(k), 1.0)) * 6.2831853;
        float el = 0.35 + 0.5 * hash(vec3(id, float(k), 2.0));
        vec3 a = normalize(vec3(cos(az) * cos(el), sin(el), sin(az) * cos(el)));
        vec3 dirv = normalize(cross(a, vec3(0.0, 1.0, 0.0)) + vec3(0.0, -0.5, 0.0));
        vec3 head = normalize(a + dirv * (u * 0.5));
        vec3 tail = normalize(a + dirv * max(u * 0.5 - 0.12, 0.0));
        vec3 seg = head - tail;
        float along = clamp(dot(d - tail, seg) / max(dot(seg, seg), 1e-6), 0.0, 1.0);
        float dist = length(d - (tail + seg * along));
        float streak = exp(-dist * 900.0) * along * sin(3.1415 * u);
        col += vec3(1.0) * streak * 2.0 * GLOW;
    }
    return col;
}

// a dark void cracked open: glowing rifts across the sky, drifting mist between them
vec3 voidRift(vec3 d) {
    float t = T * 0.03;
    vec3 p = d * (2.0 + AMOUNT * 0.25) + vec3(t, 0.0, -t * 0.7);
    // 3D cells: distance to the border between the two nearest seeds
    vec3 c = floor(p);
    vec3 f = fract(p);
    float d1 = 8.0;
    float d2 = 8.0;
    for (int z = -1; z <= 1; z++) {
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                vec3 o = vec3(float(x), float(y), float(z));
                vec3 q = o + vec3(hash(c + o), hash(c + o + 17.0), hash(c + o + 31.0)) * 0.8 + 0.1;
                float dd = length(q - f);
                if (dd < d1) {
                    d2 = d1;
                    d1 = dd;
                } else if (dd < d2) {
                    d2 = dd;
                }
            }
        }
    }
    float edge = d2 - d1;
    float warp = fbm(p * 1.3 + t);
    float crack = exp(-edge * (40.0 - WIG * 20.0)) * smoothstep(0.35, 0.7, warp);
    float pulse = 0.75 + 0.25 * sin(T * 0.8 + warp * 9.0);
    vec3 col = vec3(0.004, 0.002, 0.01);
    float mist = fbm(d * 3.0 + vec3(0.0, t * 2.0, 0.0));
    col += CB * pow(smoothstep(0.4, 0.95, mist), 2.0) * 0.35 * GLOW;
    col += CA * crack * 1.6 * pulse * GLOW + mix(CA, vec3(1.0), 0.6) * pow(crack, 4.0) * 1.2;
    return col + starLayer(d) * 0.5;
}

void main() {
    float depth = texture(DepthSampler, texCoord).r;
    if (depth < 0.99999) {
        discard;
    }
    vec4 vp = InvProjMat * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0);
    vec3 viewDir = vp.xyz / vp.w;
    vec3 d = normalize((InvViewMat * vec4(viewDir, 0.0)).xyz);

    int sky = int(ColB.a + 0.5);
    vec3 col;
    if (sky == 0) {
        col = nebula(d);
    } else if (sky == 1) {
        col = lines(d);
    } else if (sky == 2) {
        col = aurora(d);
    } else if (sky == 3) {
        col = galaxy(d);
    } else if (sky == 4) {
        col = synthwave(d);
    } else if (sky == 5) {
        col = twilight(d);
    } else {
        col = voidRift(d);
    }
    col = 1.0 - exp(-col * 1.45);
    float a = ColA.a;
    fragColor = vec4(col * a, a);
}
