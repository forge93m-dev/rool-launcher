#version 150

// Rool Look: colour grading, a little sharpening and a soft dark edge, drawn over the finished world picture.

uniform sampler2D DiffuseSampler;
uniform sampler2D BloomSampler;

in vec2 texCoord;

uniform vec2 OutSize;
uniform vec2 InSize;

uniform vec4 Grade; // saturation, contrast, brightness, vignette
uniform vec4 Tint;  // colour multiplier (rgb), sharpen (a)
uniform vec4 Glow;  // glow amount (x)

out vec4 fragColor;

void main() {
    vec2 px = 1.0 / InSize;
    vec3 c = texture(DiffuseSampler, texCoord).rgb;

    // sharpen: push the centre away from the average of its four neighbours
    if (Tint.a > 0.0) {
        vec3 n = texture(DiffuseSampler, texCoord + vec2(px.x, 0.0)).rgb
               + texture(DiffuseSampler, texCoord - vec2(px.x, 0.0)).rgb
               + texture(DiffuseSampler, texCoord + vec2(0.0, px.y)).rgb
               + texture(DiffuseSampler, texCoord - vec2(0.0, px.y)).rgb;
        c = max(c + (c - n * 0.25) * Tint.a, 0.0);
    }

    c += texture(BloomSampler, texCoord).rgb * Glow.x;

    c *= Tint.rgb;
    c += Grade.z;
    c = (c - 0.5) * Grade.y + 0.5;
    float luma = dot(c, vec3(0.299, 0.587, 0.114));
    c = mix(vec3(luma), c, Grade.x);

    // vignette
    vec2 d = texCoord - 0.5;
    float v = smoothstep(0.85, 0.25, length(d * vec2(1.0, 0.9)));
    c *= mix(1.0, v, Grade.w);

    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
