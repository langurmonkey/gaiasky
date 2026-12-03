// Geometry warping and blending post-processor effect for slaves
// This implements part of the MPCDI specification to support multi-projector setups
#version 330 core

// Scene
uniform sampler2D u_texture0;
// Blend texture
uniform sampler2D u_texture1;

uniform int u_blend;

in vec2 v_texCoords;
in vec2 v_destUV;
layout (location = 0) out vec4 fragColor;

void main() {
    // Warp is done by vertex mesh
    vec4 col = texture(u_texture0, v_texCoords);

    if (u_blend == 1){
        // Blend masks are in display space, not in source space: sample the destination pixel.
        // y is flipped because texture row 0 is the top of the image.
        vec4 blend = texture(u_texture1, vec2(v_destUV.x, 1.0 - v_destUV.y));
        col *= vec4(blend.rgb, 1.0) * blend.a;
    }

    fragColor = col;
}
