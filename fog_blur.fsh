#version 330

uniform sampler2D BlurSampler;
uniform sampler2D DepthSampler;

layout(std140) uniform FogBlurConfig {
    vec4 Tint;   // rgb = tint colour, a = tint amount
    vec4 Range;  // x = blur start (blocks), y = transition length (blocks), z = near plane, w = far plane
    vec4 Misc;   // x = blur the sky (0/1), y = maximum opacity
};

in vec2 texCoord;

out vec4 fragColor;

// distance along the view axis from a standard (0..1) perspective depth value
float linearDistance(float depth) {
    float n = Range.z;
    float f = Range.w;
    float z = depth * 2.0 - 1.0;
    return 2.0 * n * f / (f + n - z * (f - n));
}

void main() {
    float depth = texture(DepthSampler, texCoord).r;
    float mask;
    if (depth >= 0.99999) {
        mask = Misc.x;
    } else {
        float d = linearDistance(depth);
        mask = smoothstep(Range.x, Range.x + max(Range.y, 0.001), d);
    }
    mask *= Misc.y;
    if (mask <= 0.002) {
        discard;
    }

    vec3 rgb = texture(BlurSampler, texCoord).rgb;
    rgb = mix(rgb, Tint.rgb, Tint.a);
    // premultiplied, so the blend gives: blurred * mask + sharp * (1 - mask)
    fragColor = vec4(rgb * mask, mask);
}
