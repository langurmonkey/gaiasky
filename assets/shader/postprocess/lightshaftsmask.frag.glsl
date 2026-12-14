#version 330 core
// Light shafts (god rays), pass 1: builds the mask of the frame, one light per RGB channel.

// Lights per pass, one per RGB channel. Must match LightShaftsMaskFilter.MAX_LIGHTS.
#define MAX_LIGHTS 3

// Scene depth buffer, logarithmic.
uniform sampler2D u_texture0;
// Z-far and K of the logarithmic depth buffer, to recover a distance from a depth value.
uniform vec2 u_zFarK;
// Number of lights, up to MAX_LIGHTS.
uniform int u_nLights;
// Positions of the lights on screen, in [0,1].
uniform vec2 u_lightPositions[MAX_LIGHTS];
// Distance from the camera to each light, along the view direction.
uniform float u_lightDepths[MAX_LIGHTS];
// Radius, in uv, of the lit halo around the lights.
uniform float u_lightRadius;

in vec2 v_texCoords;
layout (location = 0) out vec4 fragColor;

#include <shader/lib/logdepthbuff.glsl>

// Channel of the mask that carries the given light.
vec3 channel(int i) {
    return i == 0 ? vec3(1.0, 0.0, 0.0) : (i == 1 ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0));
}

void main() {
    // Distance along the view direction of the geometry at this pixel.
    float depth = 1.0 / recoverWValue(texture(u_texture0, v_texCoords).r, u_zFarK.x, u_zFarK.y);

    vec3 mask = vec3(0.0);
    for (int i = 0; i < MAX_LIGHTS; i++) {
        if (i >= u_nLights) {
            break;
        }
        float lightDepth = u_lightDepths[i];

        // Geometry in front of the light blocks it. The tolerance is relative, so it holds at any scale.
        float edge = lightDepth * 1.0e-2;
        float visible = smoothstep(lightDepth - 2.0 * edge, lightDepth - edge, depth);

        // Lit halo around the light: a Gaussian, so the radial blur of the next pass has something to spread.
        vec2 d = v_texCoords - u_lightPositions[i];
        float r2 = dot(d, d) / (u_lightRadius * u_lightRadius);
        float halo = exp(-r2);

        mask += channel(i) * (visible * halo);
    }

    fragColor = vec4(mask, 1.0);
}
