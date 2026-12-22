// Shared elevation conventions: heightmap encoding, water level and biome LUT layout.
#ifndef GLSL_LIB_ELEVATION
#define GLSL_LIB_ELEVATION

// Heightmap encoding: elevation in [0,1] packed into two 8-bit channels,
// red = high byte, green = low byte.
float decodeElevation(vec2 rg) {
    return (rg.r * 256.0 + rg.g) / 257.0;
}

// Encodes an elevation in [0,1] into the high and low bytes.
vec2 encodeElevation(float elevation) {
    float v = floor(clamp(elevation, 0.0, 1.0) * 65535.0 + 0.5);
    float hi = floor(v / 256.0);
    return vec2(hi / 255.0, (v - hi * 256.0) / 255.0);
}

// Elevation above water, normalised so 1 is the top of the elevation range and
// everything at or below baseLevel is 0.
float elevationAboveWater(float elevation, float baseLevel) {
    return max(elevation - baseLevel, 0.0) / max(1.0 - baseLevel, 0.001);
}

// Fraction of the biome LUT that holds water (LUT elevation below this is water).
#define WATER_FRAC 0.25

// Maps an elevation in [0,1] to the LUT elevation: water occupies the bottom
// WATER_FRAC, land the rest, and the shoreline sits at exactly WATER_FRAC.
float lutElevation(float elevation, float baseLevel) {
    if (baseLevel <= 0.0) {
        return WATER_FRAC + (1.0 - WATER_FRAC) * clamp(elevation, 0.0, 1.0);
    }
    if (elevation <= baseLevel) {
        return WATER_FRAC * clamp(elevation / baseLevel, 0.0, 1.0);
    }
    return WATER_FRAC + (1.0 - WATER_FRAC) * clamp((elevation - baseLevel) / max(1.0 - baseLevel, 0.001), 0.0, 1.0);
}

#endif // GLSL_LIB_ELEVATION
