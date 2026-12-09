#version 330 core

/*
 * This shader contains levels for brightness, contrast, saturation, hue.
 * Additionally, it provides gamma correction and HDR tone mapping
 */

uniform sampler2D u_texture0;

uniform float u_brightness = 0.0;
uniform float u_contrast = 1.0;
uniform float u_saturation = 1.0;
uniform float u_hue = 1.0;
uniform float u_gamma = 1.0;


#ifdef toneMappingExposure
uniform float u_exposure = 2.5;
#endif//toneMappingExposure

#ifdef toneMappingAuto
// Gain that maps the mean luminance of the scene onto the key, and the luminance of its brightest
// part. Both are measured on a previous frame, adapted over time and clamped on the CPU.
uniform float u_exposure, u_whiteLuma;

#include <shader/lib/luma.glsl>

/*
 * Automatic exposure and roll-off.
 *
 * The gain is applied linearly, so the mean of the scene lands on the key whatever the scene is. The
 * roll-off then only has to keep what is above the white point from clipping: the extended Reinhard
 * curve of the luminance, which is the identity below the white point and maps the white point itself
 * to one. Dividing by the (guarded) luminance keeps the hue and gives, at every level, a gain in
 * (0,1], so no value can grow and nothing can become NaN or negative.
 */
vec3 autoExposureToneMapping(vec3 pixelColor){
    const float eps = 1e-5;
    vec3 c = max(pixelColor, 0.0) * u_exposure;
    float l = max(luma(c), eps);
    float white = max(u_whiteLuma * u_exposure, 1.0);
    float gain = (1.0 + l / (white * white)) / (1.0 + l);
    return clamp(c * gain, 0.0, 1.0);
}
#endif//toneMappingAuto

#ifdef toneMappingACES
vec3 ACESToneMapping(vec3 pixelColor){
    const float a = 2.51f;
    const float b = 0.03f;
    const float c = 2.43f;
    const float d = 0.59f;
    const float e = 0.14f;
    return clamp((pixelColor * (a * pixelColor + b))/(pixelColor * (c * pixelColor + d) + e), 0.0, 1.0);
}
#endif//toneMappingACES

#ifdef toneMappingFilmic
vec3 filmicToneMapping(vec3 pixelColor){
    pixelColor = max(vec3(0.0), pixelColor - vec3(0.004));
    return (pixelColor * (6.2 * pixelColor + 0.5)) / (pixelColor * (6.2 * pixelColor + 1.7) + 0.06);
}
#endif//toneMappingFilmic

#ifdef toneMappingUncharted
vec3 unchartedToneMapping(vec3 pixelColor){
    const float A = 0.15;
    const float B = 0.50;
    const float C = 0.10;
    const float D = 0.20;
    const float E = 0.02;
    const float F = 0.30;
    const float W = 11.2;
    float exposure = 2.0;
    pixelColor *= exposure;
    pixelColor = ((pixelColor * (A * pixelColor + C * B) + D * E) / (pixelColor * (A * pixelColor + B) + D * F)) - E / F;
    float white = ((W * (A * W + C * B) + D * E) / (W * (A * W + B) + D * F)) - E / F;
    pixelColor /= white;
    return pixelColor;
}
#endif//toneMappingUncharted

in vec2 v_texCoords;
layout (location = 0) out vec4 fragColor;


vec3 rgb2hsv(vec3 c) {
    vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
    vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
    vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));

    float d = q.x - min(q.w, q.y);
    float e = 1.0e-10;
    return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
}

vec3 hsv2rgb(vec3 c) {
    vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
    vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
    return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
}


void main() {
    vec3 pixelColor = texture(u_texture0, v_texCoords).rgb;

    // Apply brightness and contrast
    pixelColor = ((pixelColor + u_brightness - 0.5) * max(u_contrast, 0.0)) + 0.5;

    if (u_saturation != 1.0 || u_hue != 1.0) {
        // Convert to HSV (hue, saturation, brightness).
        vec3 hsv = rgb2hsv(pixelColor);

        // Apply saturation
        hsv.y *= u_saturation;
        // Apply hue
        hsv.x *= u_hue;

        // Back to RGB
        pixelColor = hsv2rgb(hsv);
    }

    // HDR tone mapping
    #ifdef toneMappingAuto
    pixelColor = autoExposureToneMapping(pixelColor);
    #endif//toneMappingAuto

    #ifdef toneMappingExposure
    pixelColor = 1.0 - exp2(-pixelColor * u_exposure);
    #endif//toneMappingExposure

    #ifdef toneMappingACES
    pixelColor = ACESToneMapping(pixelColor);
    #endif//toneMappingACES

    #ifdef toneMappingFilmic
    pixelColor = filmicToneMapping(pixelColor);
    #endif//toneMappingFilmic

    #ifdef toneMappingUncharted
    pixelColor = unchartedToneMapping(pixelColor);
    #endif//toneMappingUncharted

    // Gamma correction.
    if (u_gamma != 1.0) {
        // Brightness and contrast can take the color below zero, and a negative base is a NaN here.
        pixelColor = pow(max(pixelColor, 0.0), vec3(1.0 / u_gamma));
    }

    // Final color
    fragColor = vec4(pixelColor, 1.0);

    // Mark edges of screen in yellow
    //if(v_texCoords.x > 0.999 || v_texCoords.x < 0.001 || v_texCoords.y > 0.999 || v_texCoords.y < 0.001) {
    //    fragColor = vec4(1.0, 1.0, 0.0, 1.0);
    //}

    // Saturation in red
    //if(brightness(fragColor) > 1.0){
    //    fragColor = vec4(1, 0, 0, 1);
    //}
}