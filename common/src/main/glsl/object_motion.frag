#version 450
layout(location = 0) in vec4 cur;
layout(location = 1) in vec4 prev;
layout(location = 0) out vec2 motion;
layout(set = 0, binding = 0) uniform sampler2D depthTex;
layout(set = 0, binding = 1) uniform sampler2D behindTex; // depth behind translucents (depthtex1), or depthTex
layout(set = 0, binding = 2) uniform sampler2D compositionTex; // upscaler composition mask (0.45: glass), or depthTex
layout(push_constant) uniform Pc {
	vec2 jitter;
	int hand;
} pc;

void main() {
	float scene = texelFetch(depthTex, ivec2(gl_FragCoord.xy), 0).r;
	// visible surface = this triangle: same depth within ~2% of the distance (the pack may still jitter by a fraction of a pixel)
	float z = gl_FragCoord.z;
	if (pc.hand != 0) {
		// Iris hand depth: NDC z scaled by 1/8 (IrisMath.HAND_DEPTH); no depth attachment, so without this the hidden back
		// and side faces of the held item would overwrite its front; + one pixel of slope for edge-on faces under jitter
		if (scene >= 0.56 || abs(z - scene) > 0.0025 * (0.5 - (z - 0.5) * 8.0) + fwidth(z) + 1e-6) discard;
	} else {
		// or the surface seen through glass, which upscale_motion.comp moves with what lies behind (a fish or a bubble in an
		// aquarium); not through water: that shows the refracted image, elsewhere on screen
		ivec2 q = ivec2(gl_FragCoord.xy);
		float behind = texelFetch(behindTex, q, 0).r, c = texelFetch(compositionTex, q, 0).r, tol = 0.02 * (1.0 - z) + 1e-7;
		bool glass = c > 0.4 && c <= 0.6;
		if (scene < 0.56 || abs(z - scene) > tol && !(glass && abs(z - behind) <= tol)) discard;
	}
	if (prev.w <= 1e-6 || cur.w <= 1e-6) discard;
	motion = (prev.xy / prev.w - cur.xy / cur.w) * 0.5;
}
