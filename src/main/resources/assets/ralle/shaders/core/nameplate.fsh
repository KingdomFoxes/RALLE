#version 330
// Render once per visible style and density. UV (0,0) is the top left of the material.
uniform sampler2D LayerMap;
layout(std140) uniform Plate {
    vec4 Data; // elapsed seconds, effect index, padding
};
in vec2 texCoord;
out vec4 fragColor;

const float TAU = 6.28318530718;
float haze(float x) { return exp2(-x * x); }
mat2 turn(float a) { return mat2(cos(a), sin(a), -sin(a), cos(a)); }

vec3 hsv2rgb(vec3 c) {
    vec3 p = abs(fract(c.xxx + vec3(0.0, 2.0/3.0, 1.0/3.0)) * 6.0 - 3.0);
    return c.z * mix(vec3(1.0), clamp(p - 1.0, 0.0, 1.0), c.y);
}

// Single-channel, repeating random field packed in alpha of debris.png.
vec2 noiseAt(vec2 p) {
    vec2 f = fract(p);
    vec2 q = (floor(p) + f * f * (3.0 - 2.0 * f) + 0.5) / 256.0;
    return vec2(texture(LayerMap, q).a, texture(LayerMap, q + 0.375).a);
}

vec2 randomPair(vec2 cell) {
    vec3 n = fract(cell.xyx * vec3(0.1031, 0.1030, 0.0973));
    n += dot(n, n.yzx + 33.33);
    return fract((n.xx + n.yz) * n.zy);
}

vec3 despite(vec2 uv, float t) {
    // Pure black base (col 1000) with additive overlapping vertical glow pillars (Groups 745 & 764:
    // particle p_32 crisp-sided vertical glow strips + id=1888 stretched glows) and angled rainbow aurora (Group 1451).
    float x = uv.x, y = uv.y;
    vec3 c = vec3(0.001, 0.005, 0.011);

    // Layer 1: Group 745 (far vertical p_32 + 1888 wave pillars, col 57 rgb(0,51,56) blending + 40deg Area Tint).
    // Kept compact around the undulating center line so it hugs the username just like the level.
    float cols745 = 16.0;
    float gx745 = x * cols745 + t * (cols745 / 6.0);
    float base745 = floor(gx745);
    vec3 tint745 = mix(vec3(0.0, 0.34, 0.46), vec3(0.0, 0.54, 0.42), smoothstep(0.12, 0.92, x));
    for (int k = -1; k <= 1; k++) {
        float col = base745 + float(k);
        float dx = gx745 - (col + 0.5);
        float wave = 0.54 + 0.13 * sin(TAU * (col / cols745 * 1.15 - t / 2.0 + 0.18));
        float amp = 0.48 + 0.52 * sin(col * 2.17 - TAU * t / 4.0);
        float dy = y - wave;
        // Shorter crisp-sided p_32 vertical strip + 1888 bloom.
        float p32 = (1.0 - smoothstep(0.32, 0.58, abs(dx))) * exp(-dy * dy * 7.8);
        float g1888 = exp(-(dx * dx * 1.35 + dy * dy * 5.2));
        c += tint745 * amp * (0.28 * p32 + 0.12 * g1888);
    }

    // Layer 2: Group 764 (front brighter undulating glow wave, col 58 rgb(0,112,91) blending + 40deg Area Tint).
    // Parallax completes 4 full cycles per 12s loop.
    float cols764 = 20.0;
    float gx764 = x * cols764 + t * (cols764 / 3.0);
    float base764 = floor(gx764);
    vec3 tint764 = mix(vec3(0.0, 0.68, 0.80), vec3(0.04, 0.84, 0.50), smoothstep(0.08, 0.94, x));
    for (int k = -1; k <= 1; k++) {
        float col = base764 + float(k);
        float dx = gx764 - (col + 0.5);
        float wave = 0.59 + 0.13 * sin(TAU * (col / cols764 * 1.15 - t / 2.0));
        float amp = 0.52 + 0.48 * cos(col * 1.73 + TAU * t / 3.0);
        float dy = y - wave;
        float p32 = (1.0 - smoothstep(0.30, 0.54, abs(dx))) * exp(-dy * dy * 17.5);
        float g1888 = exp(-(dx * dx * 1.75 + dy * dy * 9.8));
        c += tint764 * amp * (0.44 * p32 + 0.20 * g1888);
    }

    // Group 2104 subtle drifting white dust specks (col 59 blending), periodic in 12s.
    vec2 dp = vec2(x * 24.0 + t * 2.0, y * 6.0);
    vec2 dcell = floor(dp);
    vec2 drnd = randomPair(vec2(mod(dcell.x, 24.0), dcell.y));
    vec2 doff = abs(fract(dp) - 0.2 - 0.6 * drnd);
    float dust = smoothstep(0.88, 1.0, drnd.x) * (1.0 - smoothstep(0.04, 0.09, max(doff.x, doff.y)));
    c += vec3(0.32, 0.45, 0.48) * dust * (0.5 + 0.5 * sin(TAU * (t / 4.0 + drnd.y)));

    // Group 1451: Angled rainbow aurora lights (rot 10.82deg / -107deg emission, p_158 + p_32 + 1888,
    // col 56 rainbow blending + Area Tint +/-180deg). Enters at 5s, stays 5s, lifts out cleanly by 12s.
    float show = smoothstep(5.0, 5.85, t) * (1.0 - smoothstep(10.85, 12.0, t));
    if (show > 0.001) {
        // Aspect-corrected ~15deg diagonal slant matching rot=10.82deg / -107deg on a 4:1 nameplate.
        float sx = x + y * 0.072;
        float ay = y + (1.0 - show) * 0.70;

        // Overlapping angled p_158 stretched glow curtains + fine tilted aurora rays.
        float waveA = 0.5 + 0.5 * sin(TAU * (sx * 2.0 - t / 3.0) + 1.1 * sin(TAU * (sx - t / 6.0)));
        float raysA = 0.35 + 0.65 * pow(0.5 + 0.5 * sin(TAU * (sx * 8.0 - t / 4.0 + 0.25 * sin(TAU * sx * 2.0))), 1.9);
        float raysB = 0.30 + 0.70 * pow(0.5 + 0.5 * cos(TAU * (sx * 13.0 - t / 3.0)), 2.4);

        float curtainH = 0.24 + 0.12 * sin(TAU * (sx * 2.0 - t / 4.0));
        float envLong = exp(-ay * ay * 3.1) * smoothstep(0.98, 0.02, ay);
        float envRibbon = haze((ay - curtainH) * 5.2) * (0.50 + 0.50 * waveA);
        float envTop = exp(-ay * ay * 9.5);

        // Full rainbow spectrum sweeping across angled curtains and shifting gently over time.
        float hueA = fract(sx * 0.95 - t / 6.0 + 0.07 * sin(TAU * (sx * 2.0 - t / 4.0)));
        float hueB = fract(sx * 1.22 - t / 4.0 + 0.28);
        vec3 colA = hsv2rgb(vec3(hueA, 0.80, 1.0));
        vec3 colB = hsv2rgb(vec3(hueB, 0.70, 1.0));

        vec3 aurora = colA * envLong * (0.48 * raysA + 0.28 * waveA)
                    + colB * envRibbon * (0.54 * raysB + 0.24)
                    + mix(colA, colB, 0.5) * envTop * 0.32;
        c += show * aurora;
    }

    // Soft side fade & gentle center balance while keeping the glowing beams and rainbow aurora vivid.
    c *= 0.46 + 0.54 * smoothstep(0.0, 0.14, min(x, 1.0 - x));
    c *= 1.0 - 0.26 * haze((y - 0.49) * 6.5);
    return clamp(c * (1.0 - 0.82 * smoothstep(0.80, 1.06, y)), 0.0, 1.0);
}

vec3 defeated(vec2 uv, float t) {
    // Centered vortex (0.5, 0.5), stretched horizontally so outer black fuzz frames both ends of any plate.
    // Two counter-rotating copies of Group 188/190 turning 20 times in 90 seconds.
    vec2 p = (uv - vec2(0.5, 0.5)) * vec2(2.0, 1.26);
    float r = max(length(p), 0.002);
    float angle = t * TAU * (20.0 / 90.0);

    vec2 uvA = 0.5 + 0.42 * turn(angle) * p;
    // Mirror the counter-rotating copy (opposite chirality + phase offset) so the two identical rings
    // never snap into pixel-for-pixel alignment every half turn (2.25s) and visually blink/skip.
    vec2 uvB = 0.5 + 0.42 * turn(angle + 1.37) * vec2(-p.x, p.y);
    float inDisc = 1.0 - smoothstep(1.02, 1.18, r);
    vec3 ringA = texture(LayerMap, clamp(uvA, 0.002, 0.998)).rgb * inDisc;
    vec3 ringB = texture(LayerMap, clamp(uvB, 0.002, 0.998)).rgb * inDisc;

    // Swirling inner vortex tunnel (Group 138/215: 1059/1060 spirals + 1888 core glow + 2065 particles).
    vec2 swirl = turn(-angle * 1.45 + 3.8 * log(0.20 + r)) * p;
    vec2 smoke = noiseAt(swirl * 5.8 + r * 3.0);
    vec2 grit = noiseAt(swirl * 16.0 + smoke * 0.85);
    float spiralArm = 0.5 + 0.5 * sin(atan(swirl.y, swirl.x) * 3.0 + r * 14.0 - angle * 2.0 + 2.5 * smoke.x);

    // Step 1 (deepest): Luminous white/lavender vortex hole in the center.
    float core = 0.28 + 0.16 * smoke.x + 0.10 * grit.y
               + 0.42 * haze(r * 2.2)
               + 0.46 * haze(r * 5.2)
               + 0.22 * spiralArm * haze((r - 0.26) * 4.0);
    vec3 col = mix(vec3(0.10, 0.12, 0.24), vec3(0.84, 0.88, 1.0), clamp(core, 0.0, 1.0));
    col += max(0.0, core - 0.85) * vec3(0.75, 0.78, 0.90);

    // Step 2: Inner fuzz ring (B channel, whiter icy lavender-white) with counter-rotating shard depth.
    float innerA = ringA.b, innerB = ringB.b;
    vec3 innerColA = mix(vec3(0.68, 0.74, 0.95), vec3(0.95, 0.97, 1.0), 0.35 + 0.45 * innerA + 0.20 * smoke.y);
    vec3 innerColB = mix(vec3(0.74, 0.79, 0.98), vec3(0.98, 0.99, 1.0), 0.40 + 0.45 * innerB + 0.15 * grit.x);
    col = mix(col, innerColA, smoothstep(0.08, 0.78, innerA) * 0.72);
    col = mix(col, innerColB, smoothstep(0.10, 0.80, innerB) * 0.68);

    // Step 3: Middle fuzz ring (G channel, darker cool slate-periwinkle) layered over the whiter inner fuzz.
    float midA = ringA.g, midB = ringB.g;
    vec3 midColA = mix(vec3(0.26, 0.29, 0.46), vec3(0.56, 0.61, 0.82), 0.25 + 0.55 * midA + 0.20 * smoke.x);
    vec3 midColB = mix(vec3(0.20, 0.23, 0.38), vec3(0.46, 0.50, 0.70), 0.25 + 0.55 * midB + 0.20 * grit.y);
    col = mix(col, midColA, smoothstep(0.08, 0.76, midA) * 0.78);
    col = mix(col, midColB, smoothstep(0.10, 0.78, midB) * 0.74);

    // Step 4 (frontmost): Outer black fuzz ring (R channel, col 6, zo=+2) framing the outer perimeter.
    // Preserves ragged dark-vs-darker fuzz shards instead of a solid flat border.
    float outA = ringA.r, outB = ringB.r;
    vec3 darkColA = mix(vec3(0.08, 0.09, 0.16), vec3(0.015, 0.017, 0.040), smoothstep(0.12, 0.72, outA));
    vec3 darkColB = mix(vec3(0.06, 0.07, 0.13), vec3(0.010, 0.012, 0.030), smoothstep(0.12, 0.72, outB));
    col = mix(col, darkColA, smoothstep(0.08, 0.72, outA) * 0.86);
    col = mix(col, darkColB, smoothstep(0.10, 0.74, outB) * 0.82);

    // Subtle dark outer vignette beyond the black fuzz rim.
    col = mix(col, vec3(0.014, 0.016, 0.038), smoothstep(0.92, 1.24, r) * 0.85);

    // Faint vertical shafts behind the lower rim (groups 409/410), keeping the centered eye clean.
    float stripe = floor(uv.x * 38.0);
    vec2 shaft = noiseAt(vec2(stripe, 13.0));
    float line = haze((fract(uv.x * 38.0) - 0.5) * 8.0) * smoothstep(0.58 + 0.22 * shaft.x, 0.98, uv.y);
    col += mix(vec3(0.45, 0.48, 0.08), vec3(0.05, 0.38, 0.46), shaft.y) * line
         * smoothstep(0.38, 0.82, shaft.x) * (0.55 + 0.35 * sin(t * 3.0 + stripe));

    // Gentle center balance so white username glyphs remain crisp over the bright eye.
    return clamp(col * (1.0 - 0.14 * haze((uv.y - 0.5) * 5.0) * haze((uv.x - 0.5) * 3.0)), 0.0, 1.0);
}

float windGrains(vec2 p, float speed, float t, float thresh, float sz) {
    // Directly right-to-left fast square sand particles matched with the wind clouds (Group 71 id=2065 p_0).
    p.x += speed * t;
    vec2 rnd = randomPair(floor(p));
    vec2 offset = abs(fract(p) - 0.18 - 0.64 * rnd);
    float box = 1.0 - smoothstep(sz * 0.55, sz, max(offset.x, offset.y));
    return smoothstep(thresh, 1.0, rnd.x) * box;
}

float boltPulse(float age) {
    // Matches Group 174 (0.028s sharp rise, ~0.08s hold, ~0.55s exponential decay) + quick restrike.
    if (age < 0.0 || age > 1.15) return 0.0;
    float main = smoothstep(0.0, 0.024, age) * exp(-max(0.0, age - 0.05) * 4.8);
    float restrike = smoothstep(0.14, 0.165, age) * exp(-max(0.0, age - 0.18) * 7.2) * 0.62;
    return clamp(main + restrike, 0.0, 1.0);
}

float lightningBolt(vec2 uv, float centerX, float seed) {
    // Jagged vertical bolt (Group 174 id=2903, rot=90deg) with soft corona and one fork branch.
    float seg = uv.y * 9.0;
    float i0 = floor(seg), f0 = fract(seg);
    float j0 = randomPair(vec2(i0, seed)).x - 0.5;
    float j1 = randomPair(vec2(i0 + 1.0, seed)).x - 0.5;
    float spineX = centerX + mix(j0, j1, f0) * 0.055 + (uv.y - 0.5) * 0.035 * (randomPair(vec2(seed, 3.1)).x - 0.5);
    float dMain = abs(uv.x - spineX);
    float core = exp(-dMain * dMain * 42000.0);
    float halo = exp(-dMain * dMain * 2200.0) * 0.42;

    // Fork branching off mid-bolt.
    float branchT = clamp((uv.y - 0.34) / 0.55, 0.0, 1.0);
    float bDir = randomPair(vec2(seed, 7.7)).x > 0.5 ? 1.0 : -1.0;
    float bx = spineX + bDir * branchT * 0.065 + (randomPair(vec2(floor(uv.y * 12.0), seed + 5.0)).x - 0.5) * 0.018;
    float dBranch = abs(uv.x - bx);
    float inBranch = smoothstep(0.32, 0.38, uv.y) * (1.0 - smoothstep(0.82, 0.94, uv.y));
    float branch = inBranch * (exp(-dBranch * dBranch * 58000.0) * 0.72 + exp(-dBranch * dBranch * 3400.0) * 0.22);
    return clamp(core + halo + branch, 0.0, 1.3);
}

vec3 heliopolis(vec2 uv, float t) {
    // Rebuilt from Heliopolis 29% foreground sandy wind (Groups 51, 52, 53: 284x id=130 clouds)
    // without the ruined city layers behind it. Directly right-to-left flow, softer blacks,
    // moderate atmospheric green contrast, and lightning strikes paced to Group 174 & tgt 293/16.
    float x = uv.x, y = uv.y;

    // Three Group 51/52/53 wind cloud sheets racing directly right-to-left at exact level speeds (period 600u):
    // Group 51: 1.574 loops/s (H=0deg), Group 52: 1.343 loops/s (H=+41deg), Group 53: 1.065 loops/s (H=-34deg).
    float w51 = texture(LayerMap, vec2(x * 1.10 + t * 1.574, y)).r;
    float w52 = texture(LayerMap, vec2(x * 1.15 + t * 1.343, y)).g;
    float w53 = texture(LayerMap, vec2(x * 1.20 + t * 1.065, y)).b;

    // Fast silky horizontal wind-stream wisps (alpha channel) racing right-to-left.
    float wispA = texture(LayerMap, vec2(x * 1.35 + t * 1.95, y * 1.15 + 0.04 * sin(x * TAU + t * 2.0))).a;
    float wispB = texture(LayerMap, vec2(x * 1.85 + t * 2.65, fract(y * 1.40 + 0.37))).a;
    float stream = 0.56 * wispA + 0.44 * wispB;

    // Soft smoky charcoal-olive base (softer blacks, no crushed void) + additive blended sandy-green wind layers.
    vec3 base = vec3(0.048, 0.072, 0.042);
    // Subtle hue-shifted tones matching col 16 rgb(125,201,91) with Group 51 (0deg), 52 (+41deg), 53 (-34deg).
    vec3 col51 = vec3(0.205, 0.320, 0.155); // olive-moss (0deg)
    vec3 col52 = vec3(0.135, 0.285, 0.195); // cool sage-green (+41deg)
    vec3 col53 = vec3(0.265, 0.315, 0.145); // warm sandy yellow-olive (-34deg)

    vec3 c = base;
    c += col53 * w53 * (0.48 + 0.42 * stream);
    c += col52 * w52 * (0.44 + 0.38 * wispA);
    c += col51 * w51 * (0.52 + 0.44 * wispB);
    // Gentle rushing horizontal dust veil tying all three layers together with smooth contrast.
    c += vec3(0.115, 0.175, 0.088) * smoothstep(0.28, 0.88, stream) * (0.65 + 0.35 * w51);

    // Subtle soft darkening pockets from dense rolling foreground wind (never pure black).
    float shade = smoothstep(0.45, 0.96, w51 * 0.55 + w52 * 0.45) * (1.0 - smoothstep(0.35, 0.85, wispB));
    c *= 1.0 - 0.32 * shade;

    // Lightning strikes with Heliopolis 29% pacing (tuned to 1.80x glow strength, 1.40x frequency):
    // Major forked strikes (Group 174 + tgt 16) at irregular ~5.8s / ~7.6s base intervals.
    const float lStrength = 1.80;
    const float lFreq = 1.40;
    float period = 13.4 / lFreq;
    float cycle = mod(t, period);
    float cycleIdx = floor(t / period);
    float strikeA = boltPulse(cycle - 1.55 / lFreq);
    float strikeB = boltPulse(cycle - 7.35 / lFreq);

    float bxA = 0.18 + 0.64 * randomPair(vec2(cycleIdx * 2.0 + 1.0, 4.2)).x;
    float bxB = 0.18 + 0.64 * randomPair(vec2(cycleIdx * 2.0 + 2.0, 9.1)).x;

    float boltGlow = 0.0;
    float boltCore = 0.0;
    if (strikeA > 0.004) {
        float b = lightningBolt(uv, bxA, cycleIdx * 17.0 + 3.0);
        boltCore += b * strikeA;
        boltGlow += strikeA * (0.48 + 0.52 * exp(-abs(x - bxA) * 3.2));
    }
    if (strikeB > 0.004) {
        float b = lightningBolt(uv, bxB, cycleIdx * 17.0 + 11.0);
        boltCore += b * strikeB;
        boltGlow += strikeB * (0.48 + 0.52 * exp(-abs(x - bxB) * 3.2));
    }

    // Distant sheet-lightning cloud pulses (tgt 293 / tgt 1000 ~0.96s base cadence).
    float beatStep = 0.96 / lFreq;
    float beatIdx = floor(t / beatStep);
    float beatAge = mod(t, beatStep);
    vec2 beatRnd = randomPair(vec2(beatIdx, 29.3));
    float sheetChance = smoothstep(0.42, 0.82, beatRnd.x);
    float sheetEnv = smoothstep(0.0, 0.03, beatAge) * exp(-max(0.0, beatAge - 0.04) * 5.6) * sheetChance;
    float sheetLoc = exp(-pow((x - (0.12 + 0.76 * beatRnd.y)) * 2.6, 2.0)) * exp(-y * y * 2.2);
    float sheetGlow = sheetEnv * (0.20 + 0.80 * sheetLoc);

    // Lightning illuminates the rushing wind clouds and draws the electric pale green-white bolt.
    float cloudDensity = clamp(0.32 + 0.45 * w51 + 0.35 * w53 + 0.30 * stream, 0.0, 1.0);
    float flashBoost = (boltGlow * 0.92 + sheetGlow * 0.28) * lStrength;
    c += vec3(0.36, 0.54, 0.28) * flashBoost * cloudDensity;
    c += vec3(0.24, 0.38, 0.19) * boltGlow * lStrength * 0.35;
    c += vec3(0.78, 0.96, 0.72) * boltCore * clamp(0.55 + 0.45 * lStrength, 0.0, 1.6);

    // Directly right-to-left fast tiny square sand/dust grains matched with the wind speeds.
    vec2 p = uv * vec2(4.0, 1.0);
    float gust = 0.60 + 0.40 * cloudDensity;
    float sand = 0.88 * windGrains(p * vec2(15.0, 15.0), 17.5, t, 0.80, 0.105)
               + 0.72 * windGrains(p * vec2(24.0, 24.0), 23.0, t, 0.76, 0.112)
               + 0.56 * windGrains(p * vec2(34.0, 34.0), 29.5, t, 0.74, 0.120);
    c += mix(vec3(0.56, 0.68, 0.45), vec3(0.84, 0.98, 0.76), clamp(boltGlow * lStrength, 0.0, 1.0)) * sand * gust;

    return clamp(c, 0.0, 1.0);
}

void main() {
    float t = Data.x;
    vec3 c;
    if (Data.y < 1.5) c = despite(texCoord, mod(t, 12.0));
    else if (Data.y < 2.5) c = defeated(texCoord, t);
    else c = heliopolis(texCoord, t);
    fragColor = vec4(c, 1.0);
}
