#version 330

// Vamp Rain: realistic rain drawn over the finished world in one screen pass.
//  - falling streaks in layers at increasing distance, hidden behind closer geometry and under roofs
//  - wet, darker ground on surfaces open to the sky
//  - puddles (noise shaped) and water with screen-space reflections of blocks, players and mobs
//  - ripples bending the puddle surface, small splash rings, rainy haze and an overcast sky
// The output is premultiplied: rgb is added, alpha is how much of the original picture is replaced.

uniform sampler2D SceneSampler;
uniform sampler2D DepthSampler;

layout(std140) uniform RainConfig {
    mat4 ProjMat;     // view -> clip
    mat4 InvProjMat;  // clip -> view
    mat4 ViewMat;     // camera-relative world -> view (rotation)
    mat4 InvViewMat;  // view -> camera-relative world
    vec4 Camera;      // x, z = camera x / z wrapped to 0..2048 (for stable patterns), y = camera y, w = time (s)
    vec4 Grid;        // xy = camera x / z minus the height grid origin, z = grid size, w = rain intensity 0..1
    vec4 Tint;        // rgb = tint colour, a = tint amount
    vec4 Sky;         // rgb = sky colour (reflections that find nothing), a = sky darkening
    vec4 Drops;       // x = drop opacity, y = fall speed, z = streak length, w = wind
    vec4 Ground;      // x = wetness, y = puddle amount, z = puddle size, w = reflection strength
    vec4 Effects;     // x = ripples, y = splashes, z = haze, w = reflection steps
    vec4 Extra;       // x = drop density, y = nearBoost plane, z = far plane, w = reflections on (0 / 1)
    vec4 Far;         // xy = camera x / z minus the far grid origin (blocks), z = far cell size (blocks), w = far grid on
};

// 80 x 80 columns around the camera, 16 bits each:
// bits 0-14 = (surface y + 64) * 16, bit 15 = the surface is water; 0 = unknown
layout(std140) uniform RainHeights {
    uvec4 Heights[800];
};

// the same 80 x 80 layout, but one column sampled every Far.z blocks, so puddles reach much further
layout(std140) uniform RainFar {
    uvec4 FarHeights[800];
};

in vec2 texCoord;

out vec4 fragColor;

const int GRID = 80;

// ------------------------------------------------------------------ helpers

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash12(mod(i, 4096.0));
    float b = hash12(mod(i + vec2(1.0, 0.0), 4096.0));
    float c = hash12(mod(i + vec2(0.0, 1.0), 4096.0));
    float d = hash12(mod(i + vec2(1.0, 1.0), 4096.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * vnoise(p);
        p = p * 2.03 + vec2(17.1, 9.2);
        a *= 0.5;
    }
    return v / 0.9375;
}

// composite `src` with coverage `a` over what we have so far
void over(inout vec3 color, inout float keep, vec3 src, float a) {
    a = clamp(a, 0.0, 1.0);
    color = color * (1.0 - a) + src * a;
    keep *= 1.0 - a;
}

// surface height (absolute y) and water flag of the column under a camera-relative x / z
vec2 column(vec2 relXZ) {
    vec2 g = floor(relXZ + Grid.xy);
    uint h;
    if (g.x < 0.0 || g.y < 0.0 || g.x >= Grid.z || g.y >= Grid.z) {
        if (Far.w < 0.5) {
            return vec2(-10000.0, 0.0);
        }
        vec2 f = floor((relXZ + Far.xy) / Far.z);
        if (f.x < 0.0 || f.y < 0.0 || f.x >= float(GRID) || f.y >= float(GRID)) {
            return vec2(-10000.0, 0.0);
        }
        int j = int(f.y) * GRID + int(f.x);
        uvec4 fv = FarHeights[j / 8];
        uint fword = fv[(j / 2) % 4];
        h = (j % 2 == 0) ? (fword & 0xFFFFu) : (fword >> 16u);
    } else {
        int i = int(g.y) * GRID + int(g.x);
        uvec4 v = Heights[i / 8];
        uint word = v[(i / 2) % 4];
        h = (i % 2 == 0) ? (word & 0xFFFFu) : (word >> 16u);
    }
    if (h == 0u) {
        return vec2(-10000.0, 0.0);
    }
    float water = float((h >> 15u) & 1u);
    float y = float(h & 0x7FFFu) / 16.0 - 64.0;
    return vec2(y, water);
}

// distance along the view axis (negative, view space) for a depth-buffer value
float viewZ(float depth) {
    float z = depth * 2.0 - 1.0;
    return -ProjMat[3][2] / (z + ProjMat[2][2]);
}

vec2 toScreen(vec3 viewPos) {
    vec4 c = ProjMat * vec4(viewPos, 1.0);
    return c.xy / c.w * 0.5 + 0.5;
}

// ------------------------------------------------------------------ ground effects

// expanding rings from drops hitting a puddle: returns a slope to bend the surface normal
vec2 ripples(vec2 p, float t) {
    vec2 g = vec2(0.0);
    const float SIZE = 0.55;
    vec2 cell = floor(p / SIZE);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 c = cell + vec2(float(x), float(y));
            vec2 h = hash22(mod(c, 4096.0));
            vec2 center = (c + 0.2 + 0.6 * h) * SIZE;
            float life = fract(t * (0.7 + 0.6 * h.x) + h.y);
            float radius = life * 0.45;
            vec2 d = p - center;
            float len = length(d);
            float ring = len - radius;
            float w = 0.05;
            float fade = (1.0 - life) * (1.0 - life);
            float amp = fade * (1.0 - smoothstep(0.0, w * 2.0, abs(ring)));
            if (len > 0.0001) {
                g += d / len * amp * sin(ring / w * 3.14159);
            }
        }
    }
    return g;
}

// tiny splash rings and dots where drops land
float splashes(vec2 p, float t) {
    float s = 0.0;
    const float SIZE = 0.35;
    vec2 cell = floor(p / SIZE);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 c = cell + vec2(float(x), float(y));
            vec2 h = hash22(mod(c, 4096.0) + 17.0);
            float life = fract(t * (1.2 + h.x) + h.y * 7.0);
            if (life > 0.2) {
                continue;
            }
            float k = life / 0.2;
            vec2 center = (c + 0.25 + 0.5 * h.yx) * SIZE;
            float len = length(p - center);
            float ring = abs(len - (0.015 + 0.06 * k));
            s += (1.0 - k) * (1.0 - smoothstep(0.0, 0.008, ring));
            s += (1.0 - k) * (1.0 - smoothstep(0.0, 0.02, len)) * 0.5;
        }
    }
    return s;
}

// screen-space reflection: march the mirrored ray through the depth buffer
vec3 reflection(vec3 viewPos, vec3 nWorld, vec3 vWorld) {
    vec3 rWorld = reflect(vWorld, nWorld);
    vec3 skyRefl = Sky.rgb * (0.7 + 0.3 * clamp(rWorld.y, 0.0, 1.0));
    if (Extra.w < 0.5) {
        return skyRefl;
    }
    vec3 nView = (ViewMat * vec4(nWorld, 0.0)).xyz;
    vec3 rView = normalize((ViewMat * vec4(rWorld, 0.0)).xyz);
    int steps = int(Effects.w);
    float maxDist = 48.0;
    vec3 origin = viewPos + nView * 0.04;
    float prevT = 0.0;
    for (int i = 1; i <= 64; i++) {
        if (i > steps) {
            break;
        }
        float t = maxDist * pow(float(i) / float(steps), 1.8);
        vec3 q = origin + rView * t;
        if (q.z > -Extra.y) {
            break; // went behind the camera
        }
        vec2 uv = toScreen(q);
        if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
            break; // left the screen: nothing to reflect
        }
        float d = textureLod(DepthSampler, uv, 0.0).r;
        if (d < 0.99999) {
            float diff = viewZ(d) - q.z; // > 0: the ray passed behind a surface
            if (diff > 0.0 && diff < 0.5 + t * 0.12) {
                float a = prevT;
                float b = t;
                for (int k = 0; k < 6; k++) {
                    float m = 0.5 * (a + b);
                    vec3 qm = origin + rView * m;
                    float dm = textureLod(DepthSampler, toScreen(qm), 0.0).r;
                    if (viewZ(dm) - qm.z > 0.0) {
                        b = m;
                    } else {
                        a = m;
                    }
                }
                vec2 uh = toScreen(origin + rView * b);
                vec2 e = smoothstep(vec2(0.0), vec2(0.07), uh) * (1.0 - smoothstep(vec2(0.93), vec2(1.0), uh));
                float fade = e.x * e.y * (1.0 - smoothstep(0.55, 1.0, b / maxDist));
                return mix(skyRefl, textureLod(SceneSampler, uh, 0.0).rgb, fade);
            }
        }
        prevT = t;
    }
    return skyRefl;
}

// ------------------------------------------------------------------ falling rain

// One grid of rain columns fixed in the world (cell size cs), walked front to back along the view ray from
// distance t0 to t1. Each cell holds one falling streak at a random spot; it is drawn where the ray passes it.
void dropGrid(inout vec3 acc, inout float trans, vec3 dir, float sceneDist, float intensity, float cs, float t0, float t1, float seed, int steps) {
    vec2 rd = dir.xz;
    float hor = length(rd);
    vec2 rdn = rd / hor;
    vec2 org = Camera.xz;                    // world x / z of the camera (wrapped)
    vec2 pos = (org + rdn * t0) / cs;
    vec2 cell = floor(pos);
    vec2 stepv = sign(rdn);
    vec2 inv = 1.0 / max(abs(rdn), vec2(1e-5));
    vec2 tMax = (stepv * (cell - pos) + max(stepv, 0.0)) * inv;
    vec2 tDelta = inv;
    float len = 0.55 * Drops.z;
    float cellH = len * 2.6;
    for (int i = 0; i < 64; i++) {
        if (i >= steps) {
            break;
        }
        vec2 h = hash22(mod(cell, 4096.0) + seed);
        if (h.x <= Extra.x) {
            vec2 c = (cell + 0.15 + 0.7 * hash22(mod(cell, 4096.0) + seed + 7.7)) * cs;   // column x / z in the world
            vec2 off = c - org;
            float th = dot(off, rdn);                          // horizontal distance along the ray
            float perp = abs(off.x * rdn.y - off.y * rdn.x);  // how far the ray passes beside the column
            float tray = th / hor;                             // distance along the full 3D ray
            if (th > t0 && tray < sceneDist) {
                float y = dir.y * tray + Camera.y;
                // wind leans the streaks: shift the column with height
                perp = abs(perp + (y - Camera.y) * Drops.w * 0.12);
                float width = max(0.006, th * 0.0016);
                float across = 1.0 - smoothstep(0.0, width, perp);
                if (across > 0.0 && y > column(off).x) {
                    float v = y + Camera.w * 9.0 * Drops.y + h.y * 37.0;
                    float y0 = hash12(mod(cell, 4096.0) + seed + 3.1) * (cellH - len);
                    float along = (mod(v, cellH) - y0) / len;
                    if (along >= 0.0 && along <= 1.0) {
                        float profile = pow(sin(3.14159 * along), 0.7);
                        float fade = 1.0 - smoothstep(t1 * 0.8, t1, th);
                        float a = clamp(across * profile * fade * Drops.x * intensity, 0.0, 1.0);
                        vec3 behind = textureLod(SceneSampler, texCoord + vec2(0.0025, 0.0), 0.0).rgb;
                        vec3 dropColor = mix(behind * 1.3 + 0.07, Sky.rgb + 0.1, 0.35);
                        dropColor = mix(dropColor, Tint.rgb, Tint.a * 0.6);
                        acc += trans * a * dropColor;
                        trans *= 1.0 - a;
                    }
                }
            }
        }
        // next cell
        if (tMax.x < tMax.y) {
            if (tMax.x * cs + t0 > t1) {
                break;
            }
            tMax.x += tDelta.x;
            cell.x += stepv.x;
        } else {
            if (tMax.y * cs + t0 > t1) {
                break;
            }
            tMax.y += tDelta.y;
            cell.y += stepv.y;
        }
    }
}

// falling rain: streaks fixed in the world, so walking through the rain moves you past the drops
void drops(inout vec3 color, inout float keep, vec3 dir, float sceneDist, float intensity) {
    float hor = length(dir.xz);
    if (Drops.x <= 0.0 || hor < 0.02) {
        return;
    }
    vec3 acc = vec3(0.0);
    float trans = 1.0;
    dropGrid(acc, trans, dir, sceneDist, intensity, 0.42, 0.25, 9.0, 0.0, 48);    // near: fine grid
    dropGrid(acc, trans, dir, sceneDist, intensity, 1.4, 9.0, 34.0, 31.0, 40);    // far: coarser grid
    color = color * trans + acc;
    keep *= trans;
}

// splash crowns where drops hit standing water: a bright bounce in the middle and a quick ring
float puddleSplashes(vec2 p, float t) {
    float s = 0.0;
    const float SIZE = 0.5;
    vec2 cell = floor(p / SIZE);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 c = cell + vec2(float(x), float(y));
            vec2 h = hash22(mod(c, 4096.0) + 41.0);
            float life = fract(t * (1.6 + h.x) + h.y * 5.0);
            if (life > 0.25) {
                continue;
            }
            float k = life / 0.25;
            vec2 center = (c + 0.2 + 0.6 * h.yx) * SIZE;
            float len = length(p - center);
            float crown = (1.0 - smoothstep(0.0, 0.025 + 0.02 * k, len)) * (1.0 - k) * 1.2;
            float ring = (1.0 - smoothstep(0.0, 0.01, abs(len - (0.03 + 0.09 * k)))) * (1.0 - k);
            s += crown + ring * 0.7;
        }
    }
    return s;
}

// ------------------------------------------------------------------ main

void main() {
    vec3 scene = texture(SceneSampler, texCoord).rgb;
    float depth = texture(DepthSampler, texCoord).r;
    float time = Camera.w;
    float intensity = Grid.w;

    vec4 vp = InvProjMat * vec4(texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec3 viewPos = vp.xyz / vp.w;
    vec3 rel = (InvViewMat * vec4(viewPos, 0.0)).xyz; // camera-relative world position
    // surface normal from screen derivatives (computed before any branching)
    vec3 dx = dFdx(rel);
    vec3 dy = dFdy(rel);

    bool sky = depth >= 0.99999;
    float dist = sky ? 100000.0 : length(rel);
    vec3 dir = normalize(rel);

    vec3 color = vec3(0.0);
    float keep = 1.0;

    if (sky) {
        // overcast: greyer and darker sky
        float l = dot(scene, vec3(0.299, 0.587, 0.114));
        vec3 overcast = mix(scene, vec3(l) * 0.72, 0.65);
        over(color, keep, overcast, Sky.a * intensity);
    } else {
        vec3 n = normalize(cross(dx, dy));
        if (dot(n, rel) > 0.0) {
            n = -n;
        }
        vec2 col = column(rel.xz);
        float absY = rel.y + Camera.y;
        bool nearCol = max(abs(rel.x + Grid.x - Grid.z * 0.5), abs(rel.z + Grid.y - Grid.z * 0.5)) < Grid.z * 0.5 - 1.0;
        // far cells hold one sampled column; neighbouring blocks at the same height count as open too
        float tol = nearCol ? 0.12 : 0.6;
        bool openExact = col.x > -9000.0 && abs(absY - col.x) < tol;
        // wavy roof edge: test the sky at a point nudged by smooth noise, so the line between dry (under a roof)
        // and wet ground wanders in and out instead of following the block grid. Only an overhang at least
        // 1.5 blocks above counts as cover, so steps and slabs keep straight edges.
        vec2 wq = rel.xz + Camera.xz;
        vec2 jit = vec2(fbm(wq * 0.9 + 3.1), fbm(wq * 0.9 + 41.7)) - 0.5;
        jit += (vec2(fbm(wq * 3.2 + 9.3), fbm(wq * 3.2 + 77.2)) - 0.5) * 0.35;
        vec2 colJ = column(rel.xz + jit * 1.9);
        bool coveredJ = colJ.x > absY + 1.5;
        bool openJ = colJ.x > -9000.0 && abs(absY - colJ.x) < tol;
        bool open = (openExact ? !coveredJ : openJ) && n.y > 0.75;
        float edge = Far.w > 0.5 ? Far.z * float(GRID) * 0.5 - Far.z : 39.0;
        float reach = 1.0 - smoothstep(edge * 0.8, edge, max(abs(rel.x), abs(rel.z)));
        // every block open to the sky is fully wet, puddles reach right to its edge (no fade under roofs)
        float puddleOpen = open ? 1.0 : 0.0;
        vec2 wp = rel.xz + Camera.xz;
        if (open && reach > 0.0) {
            bool water = col.y > 0.5;
            float wet = Ground.x * intensity * reach;
            float puddle = 0.0;
            float depth = 0.0;
            if (water) {
                puddle = 1.0;
                depth = 1.0;
            } else if (Ground.y > 0.0 && n.y > 0.96) {
                float shape = fbm(wp / max(Ground.z, 0.1));
                float th = 1.0 - Ground.y;
                // a crisp water line, a darker damp halo around it, and deeper water toward the middle
                puddle = smoothstep(th - 0.012, th + 0.012, shape);
                float halo = smoothstep(th - 0.11, th, shape) * (1.0 - puddle);
                wet = min(1.0, wet * (0.8 + 0.55 * halo));
                depth = smoothstep(th, th + 0.16, shape);
            }
            puddle *= intensity * reach * puddleOpen;

            // ripples bend the water surface
            vec3 flatN = vec3(0.0, 1.0, 0.0);
            if (Effects.x > 0.0) {
                vec2 g = ripples(wp, time) * Effects.x * 0.35;
                flatN = normalize(vec3(-g.x, 1.0, -g.y));
            }
            vec3 N = normalize(mix(n, flatN, clamp(puddle, 0.0, 1.0)));

            // wet surfaces are a little darker, standing water slightly more
            float dark = 1.0 - wet * (0.26 + 0.12 * puddle);
            color *= dark;
            keep *= dark;

            vec3 V = normalize(rel);
            float fres = 0.02 + 0.98 * pow(1.0 - max(dot(N, -V), 0.0), 5.0);
            float refl = Ground.w * (puddle * (0.22 + 0.12 * depth + 0.66 * fres) + wet * (1.0 - puddle) * 0.3 * fres);
            if (refl > 0.003) {
                over(color, keep, reflection(viewPos, N, V), refl);
            }

            if (Effects.y > 0.0 && dist < 28.0) {
                vec3 splashColor = mix(vec3(0.88, 0.92, 1.0), Tint.rgb, Tint.a * 0.5);
                float fadeS = (1.0 - dist / 28.0) * Effects.y * intensity * reach;
                float s = splashes(wp, time) * 0.32 * (1.0 - puddle);
                s += puddleSplashes(wp, time) * 0.55 * clamp(puddle * 1.4, 0.0, 1.0);
                over(color, keep, splashColor, s * fadeS);
            }
        }
    }

    // rainy haze, stronger with distance
    float haze = Effects.z * intensity * (sky ? 0.3 : 1.0 - exp(-dist / 30.0));
    vec3 hazeColor = mix(Sky.rgb, vec3(dot(Sky.rgb, vec3(0.333))), 0.4) * 0.92;
    over(color, keep, mix(hazeColor, Tint.rgb, Tint.a * 0.25), haze);

    drops(color, keep, dir, dist, intensity);

    fragColor = vec4(color, 1.0 - keep);
}
