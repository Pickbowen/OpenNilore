#version 150

in vec4 Mote; // camera-relative center and opacity
in vec2 Shape; // size and angle
uniform mat4 ViewProjection;
uniform vec3 CameraRight, CameraUp;
out vec2 uv;
out float opacity;

void main() {
    uv = vec2(gl_VertexID & 1, (gl_VertexID >> 1) & 1);
    vec2 corner = uv * 2.0 - 1.0;
    float a = cos(Shape.y), b = sin(Shape.y);
    vec2 rotated = mat2(a, b, -b, a) * (corner * vec2(1.0, 0.60));
    vec3 offset = (CameraRight * rotated.x + CameraUp * rotated.y) * Shape.x;
    gl_Position = ViewProjection * vec4(Mote.xyz + offset, 1.0);
    opacity = Mote.w;
}
