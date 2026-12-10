#version 330
#extension GL_ARB_separate_shader_objects : require

// Rool Look: colour grading, a little sharpening and a soft dark edge, drawn over the finished world picture.

uniform sampler2D InSampler;
uniform sampler2D BloomSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform LookConfig {
    vec4 Grade; // saturation, contrast, brightness, vignette
    vec4 Tint;  // colour multiplier (rgb), sharpen (a)
    vec4 Glow;  // glow amount (x)
};

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 px = 1.0 / InSize;
    vec3 c = texture(InSampler, texCoord).rgb;

    // sharpen: push the centre away from the average of its four neighbours
    if (Tint.a > 0.0) {
        vec3 n = texture(InSampler, texCoord + vec2(px.x, 0.0)).rgb
               + texture(InSampler, texCoord - vec2(px.x, 0.0)).rgb
               + texture(InSampler, texCoord + vec2(0.0, px.y)).rgb
               + texture(InSampler, texCoord - vec2(0.0, px.y)).rgb;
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
