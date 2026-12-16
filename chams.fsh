#version 330

// Vamp Chams: turns a captured player body / first-person hands into a solid coloured silhouette with a
// pattern, an outline (inside and outside the edge) and a soft outer glow.
// Body mode: the body was drawn with a pattern texture: red = pattern line, green = per-cell value,
// blue = 1 (so after lighting, blue tells how lit the surface is). Hands mode: the hands are drawn as usual
// and the pattern is made here in screen space.

uniform sampler2D MaskSampler;

layout(std140) uniform ChamsConfig {
    vec4 Fill;     // rgb = fill colour, a = fill opacity
    vec4 Line;     // rgb = pattern colour, a = pattern opacity
    vec4 Outline;  // rgb = outline colour, a = outline opacity (0 = off)
    vec4 Params;   // x = outline width (px), y = glow size (px), z = shading kept from the model, w = time (s)
    vec4 Mode;     // x = 0 body / 1 hands, y = pattern, z = pattern cell size (px), w = pulse
};

in vec2 texCoord;

out vec4 fragColor;

// patterns: 0 none, 1 shattered, 2 scales, 3 hex shield, 4 circuit, 5 galaxy, 6 hologram, 7 molten

const vec2 DIRS[12] = vec2[](
    vec2(1.0, 0.0), vec2(0.866, 0.5), vec2(0.5, 0.866), vec2(0.0, 1.0),
    vec2(-0.5, 0.866), vec2(-0.866, 0.5), vec2(-1.0, 0.0), vec2(-0.866, -0.5),
    vec2(-0.5, -0.866), vec2(0.0, -1.0), vec2(0.5, -0.866), vec2(0.866, -0.5)
);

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
    f = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float s = 0.0;
    float a = 0.5;
    for (int i = 0; i < 5; i++) {
        s += a * vnoise(p);
        p = p * 2.03 + vec2(13.7, 5.1);
        a *= 0.5;
    }
    return s;
}

// x = distance to the nearest seed, y = distance to the border, z = random value of the cell
vec3 voronoi(vec2 p) {
    vec2 c = floor(p);
    vec2 f = fract(p);
    float d1 = 8.0;
    float d2 = 8.0;
    vec2 best = c;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 o = vec2(float(x), float(y));
            vec2 q = o + 0.15 + 0.7 * hash22(c + o);
            float d = length(q - f);
            if (d < d1) {
                d2 = d1;
                d1 = d;
                best = c + o;
            } else if (d < d2) {
                d2 = d;
            }
        }
    }
    return vec3(d1, d2 - d1, hash12(best));
}

// x = line (1 on a line, soft glow falling off around it), y = per-cell value 0..1
vec2 pattern(vec2 p, float id) {
    if (id < 0.5 || id > 4.5 && id < 6.5) {
        return vec2(0.0, 0.5);
    }
    if (id < 1.5) {
        // shattered crystal: shards lit brighter toward their centre, cracks between them
        vec3 v = voronoi(p);
        float facet = 1.0 - clamp(v.x / 0.75, 0.0, 1.0);
        return vec2(exp(-v.y * 14.0), 0.55 * v.z + 0.45 * facet);
    }
    if (id < 2.5) {
        // overlapping scales, lower rows on top, rims at the bottom of each scale
        float R = 0.62;
        float bestJ = -10000.0;
        float dist = R;
        float h = 0.5;
        float jy = floor(p.y / 0.7);
        for (int dj = -1; dj <= 2; dj++) {
            float j = jy + float(dj);
            float off = mod(j, 2.0) * 0.5;
            float ix = floor(p.x - off + 0.5);
            for (int di = -1; di <= 1; di++) {
                vec2 ce = vec2(ix + float(di) + off, j * 0.7);
                float d = length(p - ce);
                if (d < R && j > bestJ) {
                    bestJ = j;
                    dist = d;
                    h = hash12(vec2(ix + float(di), j));
                }
            }
        }
        return vec2(exp(-(R - dist) * 20.0), (1.0 - dist / R) * 0.6 + h * 0.4);
    }
    if (id < 3.5) {
        // hexagon cells
        vec2 r = vec2(1.0, 1.7320508);
        vec2 hh = r * 0.5;
        vec2 a = mod(p, r) - hh;
        vec2 b = mod(p - hh, r) - hh;
        vec2 g = dot(a, a) < dot(b, b) ? a : b;
        vec2 cid = floor((p - g) * 4.0 + 0.5);
        float edge = 0.5 - max(abs(g.x) * 0.5 + abs(g.y) * 0.8660254, abs(g.x));
        return vec2(exp(-edge * 22.0), hash12(cid));
    }
    if (id < 4.5) {
        // circuit: horizontal / vertical traces on a fine grid; y = phase along the trace for travelling pulses
        vec2 q = p * 2.0;
        vec2 c = floor(q);
        vec2 f = fract(q);
        float h = hash12(c);
        float on = step(0.15, hash12(c + 7.1));
        float line;
        float phase;
        if (h < 0.5) {
            line = exp(-pow(abs(f.y - 0.5) * 14.0, 2.0)) * on;
            phase = fract((c.x + f.x) * 0.125 + hash12(vec2(3.0, c.y)));
        } else {
            line = exp(-pow(abs(f.x - 0.5) * 14.0, 2.0)) * on;
            phase = fract((c.y + f.y) * 0.125 + hash12(vec2(c.x, 5.0)));
        }
        float pad = exp(-pow(max(length(f - 0.5) - 0.12, 0.0) * 18.0, 2.0)) * step(0.62, hash12(c + 3.3));
        return vec2(max(line, pad), phase);
    }
    // molten: big cells, wide hot cracks
    vec3 v = voronoi(p * 0.8);
    return vec2(exp(-v.y * 9.0), v.z);
}

vec3 shadePattern(float id, float line, float cell, float lit, float t) {
    vec3 base = Fill.rgb * lit;
    vec3 ink = Line.rgb;
    float k = Line.a;
    if (id < 0.5) {
        return base;
    }
    if (id < 1.5) {
        vec3 c = base * (0.5 + 0.8 * cell);
        float core = smoothstep(0.55, 0.92, line);
        c = mix(c, ink * 1.25, core * k);
        return c + ink * line * 0.35 * k;
    }
    if (id < 2.5) {
        vec3 c = base * (0.45 + 0.75 * smoothstep(0.0, 0.85, cell));
        // a soft shimmer rolling down the body
        float sheen = exp(-pow(fract(gl_FragCoord.y / max(Mode.z * 16.0, 1.0) - t * 0.25) - 0.5, 2.0) * 40.0);
        c += mix(base, ink, 0.5) * sheen * 0.25 * k;
        return mix(c, ink, smoothstep(0.35, 0.9, line) * 0.85 * k);
    }
    if (id < 3.5) {
        float wave = 0.5 + 0.5 * sin(t * 2.4 + cell * 6.2831 - gl_FragCoord.y * 0.02);
        vec3 c = base * (0.72 + 0.28 * cell);
        float flash = step(0.94, fract(cell * 13.0 + floor(t * 1.5) * 0.37));
        c += ink * flash * 0.3 * k;
        c = mix(c, ink, line * k * (0.45 + 0.55 * wave));
        return c + ink * line * wave * 0.35 * k;
    }
    if (id < 4.5) {
        vec3 c = base * 0.85;
        float pulse = smoothstep(0.9, 1.0, fract(cell - t * 0.45)) + smoothstep(0.92, 1.0, fract(cell * 1.7 - t * 0.3)) * 0.6;
        c = mix(c, ink * 0.7, line * 0.75 * k);
        return c + ink * line * pulse * 1.3 * k;
    }
    if (id < 5.5) {
        // galaxy: a slowly drifting nebula and stars, fixed to the screen
        vec2 p = gl_FragCoord.xy / max(Mode.z * 7.0, 1.0) + vec2(t * 0.03, t * 0.015);
        float n1 = fbm(p);
        float n2 = fbm(p * 1.8 + n1 * 2.0 + 4.0);
        vec3 c = mix(Fill.rgb * 0.08, Fill.rgb * 0.9, smoothstep(0.3, 0.8, n1));
        c += ink * pow(smoothstep(0.45, 0.95, n2), 2.0) * 0.8 * k;
        return c * mix(1.0, 0.6 + 0.6 * lit, 0.5);
    }
    if (id < 6.5) {
        // hologram: rising scanlines, a sweeping bright band and a little flicker
        float y = gl_FragCoord.y;
        float scan = 0.65 + 0.35 * sin(y * 1.2 - t * 18.0);
        float band = exp(-pow(fract(y / max(Mode.z * 14.0, 1.0) - t * 0.35) - 0.5, 2.0) * 60.0);
        float flicker = 0.92 + 0.08 * sin(t * 37.0) * sin(t * 13.0);
        vec3 c = Fill.rgb * (0.45 + 0.5 * lit) * scan * flicker;
        return c + ink * band * 0.6 * k;
    }
    // molten
    float flick = 0.8 + 0.2 * sin(t * 3.0 + cell * 20.0);
    vec3 rock = base * 0.22 * (0.6 + 0.4 * cell);
    float heat = smoothstep(0.3, 1.0, line);
    return rock + ink * (heat * 1.4 + line * 0.4) * flick * k;
}

void main() {
    vec4 m = texture(MaskSampler, texCoord);
    vec2 px = 1.0 / vec2(textureSize(MaskSampler, 0));
    float t = Params.w;
    float pulse = 1.0 + Mode.w * 0.25 * sin(t * 3.0);
    float id = Mode.y;

    vec3 color = vec3(0.0);
    float alpha = 0.0;

    if (m.a > 0.02) {
        vec3 straight = m.rgb / max(m.a, 0.001);
        float light;
        float line;
        float cell;
        if (Mode.x < 0.5) {
            light = max(straight.b, 0.001);
            line = clamp(straight.r / light, 0.0, 1.0);
            cell = clamp(straight.g / light, 0.0, 1.0);
        } else {
            light = clamp(dot(straight, vec3(0.299, 0.587, 0.114)) * 1.4, 0.0, 1.0);
            vec2 pc = pattern(gl_FragCoord.xy / max(Mode.z, 1.0), id);
            line = pc.x;
            cell = pc.y;
        }
        float lit = mix(1.0, 0.35 + 0.85 * clamp(light, 0.0, 1.0), Params.z);
        vec3 c = shadePattern(id, line, cell, lit, t) * pulse;
        float a = max(Fill.a, clamp(line, 0.0, 1.0) * Line.a);

        // outline just inside the silhouette edge
        if (Outline.a > 0.0) {
            float inner = 0.0;
            for (int i = 0; i < 12; i++) {
                inner = max(inner, 1.0 - texture(MaskSampler, texCoord + DIRS[i] * px * Params.x * 0.5).a);
            }
            c = mix(c, Outline.rgb * pulse, inner * Outline.a);
            a = max(a, inner * Outline.a);
        }
        alpha = a * m.a;
        color = c * alpha;
    } else if (Outline.a > 0.0) {
        // outline ring just outside the edge, then a soft glow further out
        float hit = 0.0;
        for (int i = 0; i < 12; i++) {
            hit = max(hit, texture(MaskSampler, texCoord + DIRS[i] * px * Params.x).a);
            hit = max(hit, texture(MaskSampler, texCoord + DIRS[i] * px * Params.x * 0.5).a);
        }
        float glow = 0.0;
        if (Params.y > 0.0) {
            for (int k = 1; k <= 3; k++) {
                float r = Params.x + Params.y * float(k) / 3.0;
                float g = 0.0;
                for (int i = 0; i < 12; i++) {
                    g = max(g, texture(MaskSampler, texCoord + DIRS[i] * px * r).a);
                }
                glow = max(glow, g * (1.0 - float(k) / 4.0) * 0.55);
            }
        }
        alpha = max(hit, glow) * Outline.a;
        color = Outline.rgb * pulse * alpha;
    }

    if (alpha <= 0.002) {
        discard;
    }
    fragColor = vec4(color, alpha);
}
