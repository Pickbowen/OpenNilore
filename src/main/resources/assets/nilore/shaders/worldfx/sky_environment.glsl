// Shared between the sky pass and rays that leave the screen in a wet reflection.
// The clock completes one turn per 65536 ticks. Integer harmonics keep the wrap seamless.
uniform float auroraStrength, skyClock;
uniform vec3 sky, sunDirection;
uniform vec4 sunset;

vec3 auroraEmission(vec3 dir) {
    if (auroraStrength <= 0.0 || dir.y <= 0.008 || dir.y >= 0.98) return vec3(0.0);
    float az = atan(dir.x, dir.z);
    float el = asin(dir.y);
    vec3 light = vec3(0.0);
    for (int i = 0; i < 3; ++i) {
        float sheet = float(i);
        float a = az + sheet * 2.19;
        float fold = a + 0.30 * sin(3.0 * a + skyClock) + 0.09 * sin(8.0 * a - 2.0 * skyClock);
        float foot = 0.145 + 0.14 * sheet + 0.13 * sin(2.0 * fold - skyClock + sheet)
                   + 0.053 * sin(5.0 * fold + 3.0 * skyClock);
        float height = el - foot;
        float width = 0.14 + 0.06 * sin(a + skyClock) + 0.025 * sheet;
        float veil = smoothstep(-0.045, 0.038, height) * exp(-max(height, 0.0) / width);
        float strand = fold + 0.11 * height + 0.035 * sin(12.0 * fold + height + skyClock);
        float ribs = 0.62 + 0.23 * sin(25.0 * strand + 4.0 * skyClock) + 0.15 * sin(57.0 * strand - 3.0 * skyClock);
        float envelope = smoothstep(-0.88, 0.76, cos(a - 0.65) + 0.24 * sin(4.0 * fold));
        vec3 tint = mix(vec3(0.28, 0.84, 0.77), vec3(0.31, 0.46, 0.78), smoothstep(0.0, 0.30, height));
        light += tint * veil * ribs * envelope * (0.68 - 0.11 * sheet);
    }
    return light * auroraStrength * smoothstep(0.008, 0.11, dir.y) * (1.0 - smoothstep(0.78, 0.98, dir.y));
}

vec3 skyEnvironment(vec3 dir) {
    float horizon = 1.0 - smoothstep(0.0, 0.66, dir.y);
    vec3 ambient = sky * mix(vec3(0.81, 0.89, 1.0), vec3(1.04, 1.04, 1.03), horizon);
    float sunward = max(dot(dir, sunDirection), 0.0);
    ambient = mix(ambient, sunset.rgb, sunset.a * horizon * sunward * sunward);
    return ambient + auroraEmission(dir);
}
