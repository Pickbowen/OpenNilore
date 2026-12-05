#version 330 core

uniform sampler2D HandDepth;
out vec4 fragColor;

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    ivec2 size = textureSize(HandDepth, 0);
    // Separable Gaussian, with the same kernel in the vertical resolve. Extend the
    // edge texel so a wrist cut off by the viewport does not gain an artificial rim.
    int radius = clamp(int(round(float(size.y) / 180.0)), 3, 10);
    float sum = 0.0, total = 0.0;
    for (int i = -radius; i <= radius; ++i) {
        float x = float(i) / float(radius);
        float weight = exp(-2.5 * x * x);
        ivec2 q = ivec2(clamp(p.x + i, 0, size.x - 1), p.y);
        float depth = texelFetch(HandDepth, q, 0).r;
        sum += weight * float(depth < 1.0);
        total += weight;
    }
    fragColor = vec4(sum / total, 0.0, 0.0, 1.0);
}