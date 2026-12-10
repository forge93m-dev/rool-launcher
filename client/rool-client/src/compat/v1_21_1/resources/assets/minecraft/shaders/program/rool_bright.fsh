#version 150

// Rool Look glow, first step: keeps only the bright parts of the picture (lights, snow, sky, lava).

uniform sampler2D DiffuseSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    float luma = dot(c, vec3(0.299, 0.587, 0.114));
    fragColor = vec4(c * smoothstep(0.72, 1.0, luma), 1.0);
}
