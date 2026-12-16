#version 330

uniform sampler2D HandSampler;
uniform sampler2D BlurSampler;

layout(std140) uniform GlassConfig {
    vec4 Tint;    // rgb = tint colour, a = tint intensity
    vec4 Edge;    // rgb = edge glow colour, a = edge strength
    vec4 Params;  // x = saturation of what is seen through the glass, y = detail kept from the hand, z = edge reach in pixels, w = shimmer phase
    vec4 Flags;   // x = shimmer strength (0 = off)
};

in vec2 texCoord;

out vec4 fragColor;

const vec2 RAYS[8] = vec2[](
    vec2(1.0, 0.0), vec2(0.7071, 0.7071), vec2(0.0, 1.0), vec2(-0.7071, 0.7071),
    vec2(-1.0, 0.0), vec2(-0.7071, -0.7071), vec2(0.0, -1.0), vec2(0.7071, -0.7071)
);

void main() {
    vec4 hand = texture(HandSampler, texCoord);
    if (hand.a <= 0.001) {
        discard;
    }

    vec3 straight = hand.rgb / hand.a;
    float shade = dot(straight, vec3(0.299, 0.587, 0.114));

    // what is behind the hand, blurred, then frosted
    vec3 bg = texture(BlurSampler, texCoord).rgb;
    float luma = dot(bg, vec3(0.299, 0.587, 0.114));
    bg = mix(vec3(luma), bg, Params.x);
    vec3 glass = mix(bg, Tint.rgb, Tint.a);

    // keep some of the hand's own lighting so fingers and items still read as shapes
    glass = mix(glass, glass * (0.55 + 0.9 * shade), Params.y);

    // glowing silhouette edge
    vec2 reach = Params.z / vec2(textureSize(HandSampler, 0));
    float open = 0.0;
    for (int i = 0; i < 8; i++) {
        open += 1.0 - texture(HandSampler, texCoord + RAYS[i] * reach).a;
    }
    float edge = smoothstep(0.0, 0.45, open * 0.125) * Edge.a;

    // slow diagonal glint
    float glint = 0.0;
    if (Flags.x > 0.0) {
        float phase = fract(dot(texCoord, vec2(0.45, -0.55)) - Params.w);
        glint = (1.0 - smoothstep(0.0, 0.06, abs(phase - 0.5))) * Flags.x;
    }
    vec3 edgeColor = mix(Edge.rgb, vec3(1.0), glint * 0.6);
    glass = mix(glass, edgeColor, clamp(edge * 0.75, 0.0, 1.0)) + edgeColor * edge * 0.25;
    glass += vec3(glint * 0.12);

    fragColor = vec4(glass * hand.a, hand.a);
}
