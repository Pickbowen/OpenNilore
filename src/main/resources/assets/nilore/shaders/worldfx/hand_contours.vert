#version 330 core

// One oversized triangle covers the viewport without a diagonal interpolation seam.
// Both hand-contour passes are full-screen and address the attachments with gl_FragCoord.
void main() {
    vec2 corner = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    gl_Position = vec4(corner * 2.0 - 1.0, 0.0, 1.0);
}