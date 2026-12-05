#version 330 core

layout(location = 0) in vec4 centerRadius;
layout(location = 1) in vec4 color;
uniform mat4 uViewProjection;
uniform vec2 uBillboardScale;
out vec2 uv;
out vec4 tint;

void main() {
    uv = vec2(gl_VertexID & 1, (gl_VertexID >> 1) & 1);
    tint = color;
    gl_Position = uViewProjection * vec4(centerRadius.xyz, 1.0);
    // Offset in clip space before perspective division for a camera-facing, world-sized quad.
    gl_Position.xy += (uv * 2.0 - 1.0) * centerRadius.w * uBillboardScale;
}
