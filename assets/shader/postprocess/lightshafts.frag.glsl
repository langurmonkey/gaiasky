#version 330 core
// Light shafts (god rays), pass 2: marches each light mask towards its light and adds the result to
// the frame. Scattering by several lights is independent, so the contributions add up.

// Lights per pass, one per RGB channel. Must match LightShaftsMaskFilter.MAX_LIGHTS.
#define MAX_LIGHTS 3

// Scene color.
uniform sampler2D u_texture0;
// Light mask of the previous pass, one light per RGB channel.
uniform sampler2D u_texture1;
// Number of lights, up to MAX_LIGHTS.
uniform int u_nLights;
// Positions of the lights on screen, in [0,1].
uniform vec2 u_lightPositions[MAX_LIGHTS];
// Color of each light.
uniform vec3 u_lightColors[MAX_LIGHTS];
// Weight of each light in [0,1], from its apparent magnitude and its distance.
uniform float u_lightWeights[MAX_LIGHTS];
// Strength of the effect.
uniform float u_strength;
// Fraction of the ray to the light that is marched, in [0,1].
uniform float u_density;
// Attenuation of a sample against the previous one.
uniform float u_decay;
// Number of samples along the ray.
uniform int u_samples;
// Time, in seconds, to animate the dithering that hides the banding.
uniform float u_time;

in vec2 v_texCoords;
layout (location = 0) out vec4 fragColor;

float dither(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

// Channel of the mask that carries the given light.
vec3 channel(int i) {
    return i == 0 ? vec3(1.0, 0.0, 0.0) : (i == 1 ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0));
}

void main() {
    vec4 src = texture(u_texture0, v_texCoords);
    if (u_nLights <= 0 || u_strength <= 0.0) {
        fragColor = src;
        return;
    }

    // Samples marched per light: full for the strongest one, half for the rest.
    int secondarySamples = max(4, u_samples / 2);

    // Normalization of the accumulation, for the number of samples of each light.
    float wsumFull = 0.0;
    float wsumHalf = 0.0;
    float illum = 1.0;
    for (int i = 0; i < u_samples; i++) {
        wsumFull += illum;
        if (i < secondarySamples) {
            wsumHalf += illum;
        }
        illum *= u_decay;
    }
    wsumFull = max(wsumFull, 1.0e-5);
    wsumHalf = max(wsumHalf, 1.0e-5);

    // Offset the start of the march with noise, so the accumulation does not band.
    float noise = dither(v_texCoords + fract(u_time));

    vec3 acc = vec3(0.0);
    for (int l = 0; l < MAX_LIGHTS; l++) {
        if (l >= u_nLights) {
            break;
        }
        // The direction of the ray and its decay target differ per light, so each one is marched on its own.
        // Only the strongest light is marched at full resolution: the others are dimmer and cheaper to blur.
        int n = l == 0 ? u_samples : secondarySamples;
        float wsum = l == 0 ? wsumFull : wsumHalf;
        vec2 delta = (v_texCoords - u_lightPositions[l]) * (u_density / float(n));
        vec2 tc = v_texCoords + delta * noise;
        vec3 ch = channel(l);

        float ray = 0.0;
        float att = 1.0;
        for (int i = 0; i < n; i++) {
            tc -= delta;
            ray += dot(texture(u_texture1, clamp(tc, 0.0, 1.0)).rgb, ch) * att;
            att *= u_decay;
        }

        acc += u_lightColors[l] * (ray / wsum) * u_lightWeights[l];
    }

    fragColor = vec4(src.rgb + acc * u_strength, src.a);
}
