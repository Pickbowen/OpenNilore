#version 330 core

layout(location = 0) in vec3 position;
layout(location = 1) in vec4 ribbon; // signed edge, freshness, distance from tail in blocks, hue offset
uniform mat4 uViewProjection;
out vec4 vRibbon;

void main() {
    gl_Position = uViewProjection * vec4(position, 1.0);
    vRibbon = ribbon;
}
