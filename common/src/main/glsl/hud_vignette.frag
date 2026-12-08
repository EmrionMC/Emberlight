#version 450
// MC's vignette (Hud.extractVignette: vignette.png stretched over the screen, tinted, blend ZERO / ONE_MINUS_SRC_COLOR), drawn
// into the scene before the HUD-less copy instead of with the GUI (HudlessVignette).
layout(set = 0, binding = 0) uniform sampler2D vignette;
layout(push_constant) uniform Params {
	vec4 color;
	vec2 size; // target size in pixels
} p;
layout(location = 0) out vec4 outColor;

void main() {
	outColor = vec4(texture(vignette, gl_FragCoord.xy / p.size).rgb * p.color.rgb, 1.0);
}
