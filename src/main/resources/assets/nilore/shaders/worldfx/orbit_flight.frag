#version 330 core
in vec2 sprite;
flat in float indexTint;
out vec4 color;
void main() {
    float r = dot(sprite,sprite);
    float core = exp(-15.0*r);
    vec3 tint = mix(vec3(0.62,0.48,1.0), vec3(1.0,0.65,0.85), indexTint);
    color = vec4(mix(tint,vec3(1.0),core*0.82), exp(-3.6*r)*(1.0-smoothstep(0.60,1.0,r)));
}
