// gbuffers_water: the sky this translucent reflects only where its reflected ray escapes (see emrRtReflSkyVisible)
if (skyLightFactor > 0.0) {
	vec3 emrR = mat3(gbufferModelViewInverse) * reflect(nViewPos, normalize(normalM)); // as the composite trace aims
	if (!any(isnan(emrR))) skyLightFactor *= emrRtReflSkyVisible(playerPos + 0.04 * worldGeoNormal, emrR); // NaN: no ray (undefined for ray queries)
}
