#version 330 core

in vec2 sprite;
flat in vec3 tint;
flat in float intensity;
out vec4 fragColor;

void main() {
    float r2 = dot(sprite, sprite);
    float edge = 1.0 - smoothstep(0.60, 1.0, r2);
    // Soft halo plus a small bright core, so motes read as light rather than dots.
    float halo = 0.48 * exp(-4.4 * r2);
    float core = 1.06 * exp(-24.0 * r2);
    vec3 emission = halo * tint + core * mix(tint, vec3(1.0), 0.70);
    // The falloff is already multiplied into RGB, which is what ONE,ONE addition needs.
    fragColor = vec4(emission * edge * intensity, 0.0);
}
