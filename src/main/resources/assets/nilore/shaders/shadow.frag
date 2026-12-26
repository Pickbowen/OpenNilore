#version 330 core

out vec4 color;

in vec2 v_TexCoord;
in vec2 v_OneTexel;

uniform sampler2D u_Texture;
uniform sampler2D u_MaskTexture;
uniform vec2 u_Direction;
uniform float u_Apply;
uniform float u_Strength;

const int u_Radius = 3;
const float u_Weights[7] = float[](0.05199096, 0.054712396, 0.056413162, 0.056991756, 0.056413162, 0.054712396, 0.05199096);

void main() {
    vec4 finalColor = vec4(0.0);
    float totalWeight = 0.0;

    for (int i = -u_Radius; i <= u_Radius; ++i) {
        float weight = u_Weights[i + u_Radius];
        finalColor += texture(u_Texture, v_TexCoord + v_OneTexel * float(i) * u_Direction) * weight;
        totalWeight += weight;
    }

    vec4 blurredColor = finalColor / max(totalWeight, 0.0001);
    float blurredAlpha = clamp(blurredColor.a, 0.0, 1.0);

    // Keep the mask's RGB so the halo uses the same source colors as NeoNaven.
    if (u_Apply < 0.5) {
        color = vec4(blurredColor.rgb, blurredAlpha);
        return;
    }

    // Only the part of the halo that spills outside the panel is a shadow.
    // Painting the silhouette itself is what turned every panel background solid black.
    float inner = clamp(texture(u_MaskTexture, v_TexCoord).a, 0.0, 1.0);
    float a = max(blurredAlpha - inner, 0.0) * max(u_Strength, 0.0);
    color = vec4(blurredColor.rgb, clamp(a, 0.0, 0.6));
}
