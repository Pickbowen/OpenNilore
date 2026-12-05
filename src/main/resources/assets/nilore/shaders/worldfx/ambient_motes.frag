#version 330 core

uniform sampler2D uSprite;
in vec2 uv;
in vec4 tint;
out vec4 fragColor;

void main() {
    // Straight alpha: the caller's SRC_ALPHA, ONE blend applies opacity exactly once.
    fragColor = vec4(tint.rgb, tint.a * texture(uSprite, uv).a);
}
