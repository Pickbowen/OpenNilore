#version 330 core

uniform sampler2D HandDepth;
uniform sampler2D SoftMask;
out vec4 fragColor;

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    ivec2 size = textureSize(HandDepth, 0);
    float depth = texelFetch(HandDepth, p, 0).r;
    int radius = clamp(int(round(float(size.y) / 180.0)), 3, 10);
    float sum = 0.0, total = 0.0;
    for (int i = -radius; i <= radius; ++i) {
        float y = float(i) / float(radius);
        float weight = exp(-2.5 * y * y);
        ivec2 q = ivec2(p.x, clamp(p.y + i, 0, size.y - 1));
        sum += weight * texelFetch(SoftMask, q, 0).r;
        total += weight;
    }
    float coverage = sum / total;
    vec3 violet = vec3(0.56, 0.30, 0.93);
    if (depth == 1.0) {
        if (coverage == 0.0) discard;
        fragColor = vec4(violet * (0.30 * coverage), 0.0);
        return;
    }

    // Window depth is 0..1 under both clip conventions. Vanilla's first-person
    // perspective uses near 0.05 and far 100. Equal eye-space steps trace the surface.
    float eyeDepth = 5.0 / mix(100.0, 0.05, depth);
    float phase = eyeDepth * 28.0;
    float ridge = 0.5 + 0.5 * cos(phase);
    ridge *= ridge;
    vec3 ice = vec3(0.30, 0.80, 1.0);
    vec3 pearl = vec3(0.95, 0.62, 0.92);
    vec3 tint = mix(violet, ice, 0.5 + 0.5 * sin(phase * 0.44));
    tint = mix(tint, pearl, 0.38 * (0.5 + 0.5 * cos(phase * 0.71)));
    float rim = clamp(2.0 * (1.0 - coverage), 0.0, 1.0);
    fragColor = vec4(tint * (0.044 + 0.15 * ridge + 0.14 * rim), 0.0);
}