#version 330
#extension GL_ARB_separate_shader_objects : require

// Rool Look glow, first step: keeps only the bright parts of the picture (lights, snow, sky, lava).

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec3 c = texture(InSampler, texCoord).rgb;
    float luma = dot(c, vec3(0.299, 0.587, 0.114));
    fragColor = vec4(c * smoothstep(0.72, 1.0, luma), 1.0);
}
