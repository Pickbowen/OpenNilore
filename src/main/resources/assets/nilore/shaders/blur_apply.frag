#version 330 core

precision lowp float;

in vec2 uv;
out vec4 color;

uniform sampler2D uTexture;
uniform sampler2D uMaskTexture;
uniform float uAlpha;

void main() {
    vec4 blurred = texture(uTexture, uv);
    float maskA = clamp(texture(uMaskTexture, uv).a, 0.0, 1.0);
    // Blur masks contain coverage alpha, including their one-pixel antialiasing fringe.
    float a = clamp(maskA * uAlpha, 0.0, 1.0);
    color = vec4(blurred.rgb, a);
}
