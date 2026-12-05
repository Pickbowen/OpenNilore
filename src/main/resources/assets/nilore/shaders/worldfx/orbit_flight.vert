#version 330 core
uniform mat4 ViewProjection;
uniform vec3 Right, Up;
uniform vec4 Motes[3];
out vec2 sprite;
flat out float indexTint;
const vec2 corners[6] = vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),vec2(-1,-1),vec2(1,1),vec2(-1,1));
void main() {
    int id = gl_VertexID / 6;
    sprite = corners[gl_VertexID % 6];
    vec4 mote = Motes[id];
    gl_Position = ViewProjection * vec4(mote.xyz + (Right*sprite.x + Up*sprite.y)*mote.w,1);
    indexTint = float(id)*0.5;
}
