#version 330 core
uniform sampler2D scene, depthMap;
uniform mat4 vp, invVP;
uniform bool zeroToOne;
uniform int lightCount;
uniform vec4 lightPos[16], lightColor[16]; // camera-relative position + radius, color premultiplied by intensity
out vec4 color;

vec3 positionAt(vec2 uv, float depth) {
    vec4 p = invVP * vec4(uv * 2.0 - 1.0, zeroToOne ? depth : depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

// Contact shadow: walk the segment surface -> light in screen space and compare with the depth buffer.
// Samples stop short of the light so the carrier's own body does not shade it.
float visibility(vec3 p, vec3 light) {
    float lit = 1.0;
    for (int i = 1; i <= 5; i++) {
        vec3 q = mix(p, light, float(i) / 9.0);
        vec4 clip = vp * vec4(q, 1.0);
        if (clip.w <= 0.0) break;
        vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
        if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) break;
        float d = textureLod(depthMap, uv, 0.0).r;
        if (d >= 1.0) continue;
        float behind = length(q) - length(positionAt(uv, d)); // > 0: the sample sits behind visible geometry
        lit *= 1.0 - smoothstep(0.12 + 0.012 * length(q), 0.5 + 0.02 * length(q), behind);
    }
    return lit;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec2 uv = gl_FragCoord.xy / vec2(textureSize(scene, 0));
    color = texelFetch(scene, pixel, 0);
    float d = texelFetch(depthMap, pixel, 0).r;
    vec3 p = positionAt(uv, min(d, 0.99999994));
    vec3 n = cross(dFdx(p), dFdy(p)); // derivatives before any divergent return
    n *= inversesqrt(max(dot(n, n), 1e-16));
    if (dot(n, -p) < 0.0) n = -n;
    if (d >= 1.0) return;
    vec3 add = vec3(0.0);
    for (int i = 0; i < lightCount; i++) {
        vec3 toLight = lightPos[i].xyz - p;
        float dist = length(toLight);
        float radius = lightPos[i].w;
        if (dist >= radius) continue;
        float fall = 1.0 - dist / radius;
        fall *= fall;
        float wrap = clamp(dot(n, toLight / max(dist, 1e-3)) * 0.65 + 0.35, 0.0, 1.0);
        float v = fall * wrap;
        if (v < 0.003) continue;
        add += lightColor[i].rgb * v * visibility(p, lightPos[i].xyz);
    }
    // The light tints what is already there: a little ambient lift plus a term that follows the surface color.
    color.rgb += add * (0.10 + color.rgb * 1.5);
}
