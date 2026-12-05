#version 330 core

in vec4 vRibbon;
uniform float uPhase;
out vec4 fragColor;

void main() {
    float edge = abs(vRibbon.x);
    float life = clamp(vRibbon.y, 0.0, 1.0);
    float arcLength = vRibbon.z;
    float softEdge = 1.0 - smoothstep(0.12, 1.0, edge);
    float pulse = 0.5 + 0.5 * cos(6.2831853 * (arcLength / 2.0 - uPhase));
    float hue = mix(0.73, 0.54, smoothstep(0.0, 1.0, life)) + vRibbon.w + 0.025 * pulse;
    vec3 wheel = clamp(abs(fract(hue + vec3(0.0, 2.0 / 3.0, 1.0 / 3.0)) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
    vec3 color = mix(vec3(0.18), vec3(1.0), wheel);
    color = mix(color, vec3(0.89, 0.97, 1.0), 0.4 * pulse * softEdge);
    float alpha = softEdge * smoothstep(0.0, 0.75, arcLength) * life * life * (0.45 + 0.22 * pulse);
    fragColor = vec4(color, alpha); // Caller uses SRC_ALPHA, ONE.
}
