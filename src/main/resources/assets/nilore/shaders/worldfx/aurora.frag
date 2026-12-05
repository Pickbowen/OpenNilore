#version 330 core
#include "sky_environment.glsl"
uniform mat4 invVP;
uniform vec2 viewportSize;
out vec4 color;

void main() {
    vec2 ndc = 2.0 * gl_FragCoord.xy / viewportSize - 1.0;
    // A finite clip-space point works for both clip-depth conventions and infinite far planes.
    vec4 p = invVP * vec4(ndc, 0.5, 1.0);
    // Subtract another point along the sightline so projection bob/translation has no sky parallax.
    vec4 q = invVP * vec4(ndc, 0.0, 1.0);
    vec3 ray = normalize(p.xyz * q.w - q.xyz * p.w);
    color = vec4(auroraEmission(ray), 0.0);
}
