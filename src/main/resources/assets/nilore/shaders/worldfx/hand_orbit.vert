#version 330 core

uniform mat4 uProjection;
uniform vec4 uMotes[3]; // eye-space xyz, sprite radius
uniform float uBrightness;

out vec2 sprite;
flat out vec3 tint;
flat out float intensity;

const vec2 corners[6] = vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),
                               vec2(-1,-1),vec2(1,1),vec2(-1,1));

void main() {
    int id = gl_VertexID / 6;
    vec4 mote = uMotes[id];
    sprite = corners[gl_VertexID % 6];
    vec3 point = mote.xyz;
    point.xy += sprite * mote.w;
    gl_Position = uProjection * vec4(point, 1.0);
    tint = mix(vec3(0.62, 0.48, 1.0), vec3(1.0, 0.65, 0.85), float(id) * 0.5);
    // Fade in close to the camera so a mote passing the eye does not pop.
    intensity = uBrightness * smoothstep(0.055, 0.16, -point.z);
}
