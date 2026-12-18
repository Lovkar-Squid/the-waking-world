#version 150

// The Titan's Void Spear's screen ripple: one ring of displacement running out from Center (0..1, y up) to Radius (in screen
// heights), pushing the picture at most Amp (a share of the screen height) along the radius. Sampler0 is a copy of the frame.

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform vec2 Center;
uniform float Radius;
uniform float Amp;
uniform float Aspect;

in vec2 texCoord0;

out vec4 fragColor;

const float WIDTH = 0.08;
const float PI = 3.14159265;

void main() {
    vec2 p = (texCoord0 - Center) * vec2(Aspect, 1.0);
    float dist = length(p);
    float k = (dist - Radius) / WIDTH;
    float wave = exp(-k * k) * sin(k * PI);
    vec2 dir = dist > 1.0e-5 ? p / dist : vec2(0.0);
    vec2 offset = dir * wave * Amp / vec2(Aspect, 1.0);
    vec4 color = texture(Sampler0, texCoord0 - offset);
    fragColor = vec4(color.rgb, 1.0) * ColorModulator;
}
