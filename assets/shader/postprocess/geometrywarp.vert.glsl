#version 330 core

// a_position holds the destination of the warp (clip space), a_texCoord0 the source UV.
in vec4 a_position;
in vec2 a_texCoord0;

out vec2 v_texCoords;
out vec2 v_destUV;

void main()
{
	v_texCoords = a_texCoord0;
	// Blend maps live in display space, so the fragment shader needs the destination UV.
	v_destUV = a_position.xy * 0.5 + 0.5;
	gl_Position = vec4(a_position.xy, 0.0, 1.0);
}
