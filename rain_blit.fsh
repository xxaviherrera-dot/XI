#version 330

// Puts the finished rain layer (premultiplied colour + coverage) onto the world.

uniform sampler2D RainSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    fragColor = texture(RainSampler, texCoord);
}
