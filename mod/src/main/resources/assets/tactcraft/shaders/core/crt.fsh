#version 150

// A picture tube: bent glass, lines of the beam, stripes of phosphor and a little glow. With Tube 0 it only enlarges
// the picture so that all its pixels look equally large and sharp, whatever the size of the window.

uniform sampler2D Sampler0;
uniform vec2 SourceSize;
uniform vec2 OutputSize;
uniform float Tube;

in vec2 place;
out vec4 fragColor;

// Blends only at the edges of a pixel, over one pixel of the window divided by the softness.
vec3 enlarged(vec2 at, vec2 softness) {
    vec2 pixel = at * SourceSize;
    vec2 scale = max(OutputSize / SourceSize * softness, 1.0);
    vec2 inside = fract(pixel) - 0.5;
    vec2 flat_ = 0.5 - 0.5 / scale;
    return texture(Sampler0, (floor(pixel) + (inside - clamp(inside, -flat_, flat_)) * scale + 0.5) / SourceSize).rgb;
}

void main() {
    if (Tube < 0.5) {
        fragColor = vec4(enlarged(place, vec2(1.0)), 1.0);
        return;
    }
    vec2 bent = place * 2.0 - 1.0;
    bent *= 1.0 + bent.yx * bent.yx * vec2(0.016, 0.022);
    vec2 at = bent * 0.5 + 0.5;
    vec2 rim = min(at, 1.0 - at) * OutputSize;
    float glass = clamp(min(rim.x, rim.y), 0.0, 1.0);

    vec3 color = enlarged(at, vec2(0.45, 0.7));
    vec2 dot_ = 1.5 / SourceSize;
    vec3 glow = (texture(Sampler0, at + vec2(dot_.x, 0.0)).rgb + texture(Sampler0, at - vec2(dot_.x, 0.0)).rgb
            + texture(Sampler0, at + vec2(0.0, dot_.y)).rgb + texture(Sampler0, at - vec2(0.0, dot_.y)).rgb) * 0.25;
    color = mix(color, max(color, glow), 0.35);

    // Too small a window cannot show the lines; there they would only make waves. A bright beam is wider.
    float lines = smoothstep(2.0, 3.5, OutputSize.y / SourceSize.y);
    float light = dot(color, vec3(0.299, 0.587, 0.114));
    float gap = lines * mix(0.42, 0.2, light);
    color *= 1.0 - gap * (0.5 + 0.5 * cos(6.2831853 * at.y * SourceSize.y));

    float stripe = mod(floor(gl_FragCoord.x), 3.0);
    vec3 phosphor = stripe < 0.5 ? vec3(1.0, 0.9, 0.9) : stripe < 1.5 ? vec3(0.9, 1.0, 0.9) : vec3(0.9, 0.9, 1.0);
    color *= mix(vec3(1.0), phosphor, lines) * (1.0 + 0.24 * lines);

    color *= 1.0 - 0.16 * dot(bent * bent, bent * bent) * 0.5;
    fragColor = vec4(clamp(color, 0.0, 1.0) * glass, 1.0);
}
