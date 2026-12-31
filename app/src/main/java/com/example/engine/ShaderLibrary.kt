package com.example.engine

/**
 * OpenGL ES 3.0 GLSL shader library for Velocity Simulator.
 * Includes: Cook-Torrance PBR, procedural normal/roughness/AO maps, 3x3 PCF shadow mapping,
 * planar water reflection, screen-space reflection (SSR), GPU instancing (boids + bollards),
 * volumetric god-ray light cones, particle sprites, procedural sky clouds, and twinkling stars.
 */
object ShaderLibrary {

    const val DEPTH_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        uniform mat4 uLightMvp;
        void main() {
            gl_Position = uLightMvp * vec4(aPos, 1.0);
        }
    """

    const val DEPTH_FRAG = """#version 300 es
        precision mediump float;
        void main() {
        }
    """

    const val PBR_VERT = """#version 300 es
        precision highp float;
        precision highp int;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNorm;
        layout(location = 2) in vec2 aUv;

        uniform mat4 uMvp;
        uniform mat4 uModel;
        uniform mat4 uLightVp;
        uniform mat4 uReflVp;
        uniform int uIsFoliage;
        uniform float uTime;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vUv;
        out vec4 vShadowCoord;
        out vec4 vReflCoord;
        out vec4 vClipPos;

        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vec4 localPos = vec4(aPos, 1.0);
            if (uIsFoliage == 1) {
                float swayAmt = clamp((wp.y - 1.6) * 0.16, 0.0, 1.0) * 0.16;
                float swayX = sin(uTime * 1.45 + wp.x * 0.22 + wp.z * 0.18) * swayAmt;
                float swayZ = cos(uTime * 1.25 + wp.z * 0.25 - wp.x * 0.15) * swayAmt * 0.7;
                wp.x += swayX;
                wp.z += swayZ;
                localPos.x += swayX;
                localPos.z += swayZ;
            }
            vWorldPos = wp.xyz;
            vNormal = normalize(mat3(uModel) * aNorm);
            vUv = aUv;
            vShadowCoord = uLightVp * wp;
            vReflCoord = uReflVp * wp;
            vec4 cp = uMvp * localPos;
            vClipPos = cp;
            gl_Position = cp;
        }
    """

    const val PBR_FRAG = """#version 300 es
        precision highp float;
        precision highp int;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vUv;
        in vec4 vShadowCoord;
        in vec4 vReflCoord;
        in vec4 vClipPos;

        uniform vec3 uCamPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform float uSunIntensity;
        uniform vec3 uAmbientSky;
        uniform vec3 uAmbientGround;
        uniform vec3 uFogColor;
        uniform float uFogDensity;

        uniform vec4 uBaseColor;
        uniform vec3 uEmissive;
        uniform float uMetallic;
        uniform float uRoughness;
        uniform int uUseTex;
        uniform sampler2D uTex;

        uniform int uHasShadow;
        uniform sampler2D uShadowMap;
        uniform int uHasPlanarRefl;
        uniform sampler2D uPlanarReflMap;
        uniform int uHasSsr;
        uniform sampler2D uSsrColorMap;

        uniform int uWaterMode; // 0=solid, 1=river/fountain, 2=endless ocean
        uniform int uIsFoliage;
        uniform int uIsSand;
        uniform int uIsSunset;
        uniform float uTime;
        uniform float uClipY;
        uniform int uUseClip;
        uniform float uAlphaCutoff;

        out vec4 fragColor;

        const float PI = 3.14159265359;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float valueNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + vec2(1.0, 0.0));
            float c = hash21(i + vec2(0.0, 1.0));
            float d = hash21(i + vec2(1.0, 1.0));
            return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
        }

        // Matches WorldData.beachDistance(x, z): 0 at inner beach, 54 at ocean waterline (-1.20m)
        float islandBeachDist(vec2 xz) {
            float inner = 176.0;
            float cornerR = 56.0;
            vec2 d = abs(xz) - vec2(inner);
            float outside = length(max(d, vec2(0.0)));
            float inside = min(max(d.x, d.y), 0.0);
            return outside + inside - cornerR;
        }

        float distributionGGX(vec3 N, vec3 H, float roughness) {
            float a = roughness * roughness;
            float a2 = a * a;
            float NdotH = max(dot(N, H), 0.0);
            float NdotH2 = NdotH * NdotH;
            float denom = (NdotH2 * (a2 - 1.0) + 1.0);
            return a2 / max(PI * denom * denom, 0.0001);
        }

        float geometrySchlickGGX(float NdotV, float roughness) {
            float r = (roughness + 1.0);
            float k = (r * r) / 8.0;
            return NdotV / max(NdotV * (1.0 - k) + k, 0.0001);
        }

        vec3 fresnelSchlick(float cosTheta, vec3 F0) {
            return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
        }

        float computeShadow(vec4 sc, float ndl) {
            if (uHasShadow == 0) return 1.0;
            vec3 proj = sc.xyz / max(sc.w, 0.0001);
            proj = proj * 0.5 + 0.5;
            if (proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0 || proj.z > 1.0) return 1.0;
            float bias = max(0.0032 * (1.0 - ndl), 0.0012);
            float shadow = 0.0;
            vec2 texel = vec2(1.0 / 1024.0);
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    float pcfDepth = texture(uShadowMap, proj.xy + vec2(float(x), float(y)) * texel).r;
                    shadow += (proj.z - bias > pcfDepth) ? 0.38 : 1.0;
                }
            }
            return shadow / 9.0;
        }

        void main() {
            if (uUseClip == 1 && vWorldPos.y < uClipY) discard;

            vec3 albedo = uBaseColor.rgb;
            float alpha = uBaseColor.a;
            if (uUseTex == 1) {
                vec4 tex = texture(uTex, vUv);
                albedo *= tex.rgb;
                alpha *= tex.a;
            }
            if (uAlphaCutoff > 0.0 && alpha < uAlphaCutoff) discard;

            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCamPos - vWorldPos);
            if (uIsFoliage == 0 && uWaterMode == 0 && dot(N, V) < 0.0) {
                N = -N;
            }

            float rough = clamp(uRoughness, 0.06, 0.98);
            float metal = clamp(uMetallic, 0.0, 1.0);
            vec3 L = normalize(uSunDir);

            // ── Special Mode: Surrounding Endless Ocean (Waves + Depth Tint + White Surf Foam + Sun Path) ──
            if (uWaterMode == 2) {
                float d = islandBeachDist(vWorldPos.xz);
                // Fade out inside dry inner island except river mouth channel X ∈ [41.5, 82.5]
                bool inRiverMouth = (vWorldPos.x > 41.5 && vWorldPos.x < 82.5 && abs(vWorldPos.z) > 158.5 && abs(vWorldPos.z) < 292.0);
                float riverBlend = inRiverMouth ? (1.0 - smoothstep(160.0, 248.0, abs(vWorldPos.z))) : 0.0;
                float shoreMask = inRiverMouth ? 1.0 : smoothstep(49.0, 56.0, d);
                if (shoreMask <= 0.01) discard;

                // Multi-frequency animated rolling ocean waves (soften inside river channel to match river flow)
                vec2 p = vWorldPos.xz;
                float waveAmp = mix(1.0, 0.35, riverBlend);
                float w1 = sin(p.x * 0.14 + uTime * 1.15 + p.y * 0.06) * 0.075 * waveAmp;
                float w2 = cos(p.y * 0.17 - uTime * 1.05 - p.x * 0.05) * 0.065 * waveAmp;
                float w3 = sin((p.x + p.y) * 0.34 + uTime * 2.1) * 0.032 * waveAmp;
                float w4 = cos((p.x - p.y) * 0.42 - uTime * 1.8) * 0.026 * waveAmp;
                N = normalize(vec3(w1 + w3, 1.0, w2 + w4));
                vec3 H = normalize(V + L);
                float NdotV = max(dot(N, V), 0.001);

                // Turquoise shallow water -> rich deep ocean sapphire gradient, seamlessly matching GLB river color
                float depthT = inRiverMouth ? (0.20 * (1.0 - riverBlend)) : smoothstep(52.0, 138.0, d);
                vec3 shallowCol = mix(vec3(0.08, 0.62, 0.68), vec3(0.18, 0.46, 0.56), float(uIsSunset) * 0.65);
                vec3 deepCol = (uIsSunset == 1) ? vec3(0.04, 0.13, 0.28) : vec3(0.02, 0.14, 0.36);
                vec3 riverCol = vec3(0.11, 0.42, 0.66);
                vec3 oceanCol = mix(mix(shallowCol, deepCol, depthT), riverCol, riverBlend);

                // Scale brightness by sky ambiance for Night mode
                float lightScale = clamp(uSunIntensity * 0.55 + length(uAmbientSky) * 0.48, 0.22, 1.35);
                oceanCol *= lightScale;

                // Animated planar reflection from city/sky + crisp horizon fresnel
                vec3 reflCol = mix(uFogColor, uAmbientSky * 1.25, 0.45);
                if (uHasPlanarRefl == 1) {
                    vec2 ruv = (vReflCoord.xy / max(vReflCoord.w, 0.0001)) * 0.5 + 0.5;
                    ruv += vec2(w1 + w3, w2 + w4) * 0.22;
                    ruv = clamp(ruv, 0.01, 0.99);
                    reflCol = mix(reflCol, texture(uPlanarReflMap, ruv).rgb, 0.65);
                }
                float fOcean = fresnelSchlick(NdotV, vec3(0.05)).r;
                oceanCol = mix(oceanCol, reflCol, clamp(fOcean * 0.88 + 0.14, 0.14, 0.86));

                // Shimmering sunset / sunlight path across ocean ripples
                float specBroad = pow(max(dot(N, H), 0.0), 48.0) * 0.85;
                float specTight = pow(max(dot(N, H), 0.0), 320.0) * 2.4;
                oceanCol += uSunColor * (specBroad + specTight) * uSunIntensity;

                // Rolling white shoreline surf foam lapping onto all 4 beaches!
                if (!inRiverMouth && d < 72.0) {
                    float waveBeat = sin(d * 0.62 - uTime * 2.15 + valueNoise(p * 0.14) * 3.8);
                    float surf1 = smoothstep(0.60, 0.94, waveBeat) * (1.0 - smoothstep(53.0, 72.0, d));
                    float shoreEdge = (1.0 - smoothstep(51.0, 57.5, d)) * 0.95;
                    float foam = clamp(max(surf1 * 0.72, shoreEdge), 0.0, 1.0);
                    vec3 foamCol = mix(vec3(0.95, 0.97, 1.0), uSunColor, float(uIsSunset) * 0.28) * clamp(lightScale + 0.15, 0.35, 1.15);
                    oceanCol = mix(oceanCol, foamCol, foam * 0.82);
                }

                // Distance horizon fog + gentle shore transparency
                float dist = length(uCamPos - vWorldPos);
                float fArg = dist * (uFogDensity * 0.78);
                float fogFactor = clamp(exp(-(fArg * fArg)), 0.0, 1.0);
                oceanCol = mix(uFogColor, oceanCol, fogFactor);
                oceanCol = (oceanCol * (2.51 * oceanCol + 0.03)) / (oceanCol * (2.43 * oceanCol + 0.59) + 0.14);
                fragColor = vec4(clamp(oceanCol, 0.0, 1.0), clamp(shoreMask * 0.94, 0.0, 0.96));
                return;
            }

            // Procedural PBR micro-surface detail (tangent-aligned bump fix!)
            vec2 detailCoord = (abs(N.y) > 0.65) ? vWorldPos.xz * 0.65 : (vWorldPos.xy + vWorldPos.zy) * 0.55;
            float n0 = valueNoise(detailCoord * 2.2);
            float n1 = valueNoise(detailCoord * 2.2 + vec2(0.18, 0.0));
            float n2 = valueNoise(detailCoord * 2.2 + vec2(0.0, 0.18));

            if (uWaterMode == 1) {
                float w1 = sin(vWorldPos.x * 0.52 + uTime * 2.2) * 0.08 + sin(vWorldPos.z * 0.78 - uTime * 1.9) * 0.05;
                float w2 = cos(vWorldPos.z * 0.62 - uTime * 1.8) * 0.08 + cos(vWorldPos.x * 0.88 + uTime * 2.4) * 0.04;
                N = normalize(vec3(w1, 1.0, w2));
                rough = 0.09;
                metal = 0.35;
            } else if (uIsSand == 1) {
                // Warm grainy golden sand with glossy darker wet-sand shoreline near Y = -1.25m
                float sandGrain = valueNoise(vWorldPos.xz * 1.45) * 0.10 - 0.05;
                albedo = clamp(albedo + vec3(sandGrain, sandGrain * 0.85, sandGrain * 0.5), 0.0, 1.0);
                float wet = 1.0 - smoothstep(-1.42, -0.38, vWorldPos.y);
                albedo = mix(albedo, albedo * vec3(0.56, 0.52, 0.48), wet);
                rough = mix(0.88, 0.22, wet);
                N = normalize(N + vec3((n1 - n0) * 0.08, 0.0, (n2 - n0) * 0.08));
            } else if (uIsFoliage == 0 && metal < 0.5) {
                float bumpStr = mix(0.14, 0.03, 1.0 - rough);
                if (abs(N.y) > 0.65) {
                    N = normalize(N + vec3((n1 - n0) * bumpStr, 0.0, (n2 - n0) * bumpStr));
                } else {
                    N = normalize(N + vec3((n1 - n0) * bumpStr * N.z, (n2 - n0) * bumpStr, -(n1 - n0) * bumpStr * N.x));
                }
                rough = clamp(rough + (n0 - 0.5) * 0.16, 0.08, 0.98);
            }

            // Soft ground-contact Ambient Occlusion
            float ao = (uWaterMode == 1 || uIsFoliage == 1) ? 1.0 : clamp(mix(0.76, 1.0, smoothstep(-1.2, 2.4, vWorldPos.y)) * (0.88 + 0.12 * n0), 0.60, 1.0);

            vec3 H = normalize(V + L);
            float rawNdotL = dot(N, L);
            float NdotL = (uIsFoliage == 1) ? clamp(rawNdotL * 0.65 + 0.42, 0.18, 1.0) : max(rawNdotL, 0.0);
            float NdotV = max(abs(dot(N, V)), 0.001);

            // Cook-Torrance BRDF
            vec3 F0 = mix(vec3(0.04), albedo, metal);
            float D = distributionGGX(N, H, rough);
            float G = geometrySchlickGGX(NdotV, rough) * geometrySchlickGGX(NdotL, rough);
            vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);
            vec3 specBrdf = (D * G * F) / max(4.0 * NdotV * NdotL, 0.001);
            vec3 kD = (vec3(1.0) - F) * (1.0 - metal);

            float shadow = computeShadow(vShadowCoord, NdotL);
            vec3 radiance = uSunColor * uSunIntensity;
            vec3 direct = (kD * albedo / PI + specBrdf * (uIsFoliage == 1 ? 0.18 : 1.0)) * radiance * NdotL * shadow;

            // Warm sunlit translucency for tree canopies & palm fronds
            vec3 sss = vec3(0.0);
            if (uIsFoliage == 1) {
                float backLit = pow(clamp(dot(V, -L), 0.0, 1.0), 2.5);
                sss = albedo * uSunColor * backLit * 0.34 * uSunIntensity;
            }

            // Hemisphere IBL ambient
            float hemi = clamp(N.y * 0.5 + 0.5, 0.0, 1.0);
            vec3 ambient = mix(uAmbientGround, uAmbientSky, hemi) * albedo * ao * (1.0 - metal * 0.45);

            // Planar Water Reflection (River & Fountain mirror pass)
            vec3 reflColor = vec3(0.0);
            float reflWeight = 0.0;
            if (uWaterMode == 1 && uHasPlanarRefl == 1) {
                vec2 ruv = (vReflCoord.xy / max(vReflCoord.w, 0.0001)) * 0.5 + 0.5;
                ruv.x += sin(vWorldPos.z * 0.7 + uTime * 2.1) * 0.014;
                ruv.y += cos(vWorldPos.x * 0.6 - uTime * 1.9) * 0.014;
                ruv = clamp(ruv, 0.01, 0.99);
                reflColor = texture(uPlanarReflMap, ruv).rgb;
                float fWater = fresnelSchlick(NdotV, vec3(0.08)).r;
                reflWeight = clamp(fWater * 0.92 + 0.28, 0.28, 0.92);
            } else if (uHasSsr == 1 && (metal > 0.45 || rough < 0.30)) {
                vec2 suv = (vClipPos.xy / max(vClipPos.w, 0.0001)) * 0.5 + 0.5;
                vec3 R = reflect(-V, N);
                vec2 stepUv = vec2(R.x * 0.05, abs(R.y) * 0.06 + 0.015);
                vec2 sampleUv = clamp(suv + stepUv * (1.0 - rough), 0.01, 0.99);
                vec3 ssrTex = texture(uSsrColorMap, sampleUv).rgb;
                vec3 fGlass = fresnelSchlick(NdotV, F0);
                reflColor = mix(uAmbientSky * 1.15, ssrTex, 0.65);
                reflWeight = clamp(max(fGlass.r, fGlass.g) * (1.0 - rough) * 0.72, 0.0, 0.58);
            } else if (metal > 0.3) {
                vec3 fEnv = fresnelSchlick(NdotV, F0);
                reflColor = mix(uAmbientSky, uFogColor, 0.35);
                reflWeight = fEnv.r * 0.42;
            }

            float sunsetWet = (uIsSunset == 1 && abs(N.y) > 0.75 && uIsFoliage == 0) ? (0.14 * pow(1.0 - NdotV, 2.0)) : 0.0;
            vec3 color = ambient + direct + sss + uEmissive;
            color = mix(color, reflColor, reflWeight) + uSunColor * sunsetWet * (0.4 + 0.6 * n0);

            float dist = length(uCamPos - vWorldPos);
            float fArg = dist * uFogDensity;
            float fogFactor = clamp(exp(-(fArg * fArg)), 0.0, 1.0);
            color = mix(uFogColor, color, fogFactor);

            color = (color * (2.51 * color + 0.03)) / (color * (2.43 * color + 0.59) + 0.14);
            fragColor = vec4(clamp(color, 0.0, 1.0), alpha);
        }
    """

    // ── HARDWARE INSTANCING (Boids flocking birds + roadside bollards!) ──
    const val INSTANCED_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNorm;
        // Per-instance attributes (divisor = 1)
        layout(location = 2) in vec4 aInstPosScale; // xyz = pos, w = scale
        layout(location = 3) in vec2 aInstYawPhase; // x = yawRad, y = flapPhase
        layout(location = 4) in vec3 aInstColor;

        uniform mat4 uVp;
        uniform float uFlapAmp;
        uniform float uTime;

        out vec3 vNormal;
        out vec3 vWorldPos;
        out vec3 vColor;

        void main() {
            vec3 p = aPos;
            // Real-time GPU vertex shader wing flapping for Boids birds
            if (uFlapAmp > 0.001 && abs(p.x) > 0.09) {
                p.y += sin(aInstYawPhase.y) * uFlapAmp * abs(p.x);
            }
            p *= aInstPosScale.w;

            float cy = cos(aInstYawPhase.x);
            float sy = sin(aInstYawPhase.x);
            vec3 rotP = vec3(p.x * cy + p.z * sy, p.y, -p.x * sy + p.z * cy);
            vec3 rotN = normalize(vec3(aNorm.x * cy + aNorm.z * sy, aNorm.y, -aNorm.x * sy + aNorm.z * cy));

            vec3 wp = rotP + aInstPosScale.xyz;
            vWorldPos = wp;
            vNormal = rotN;
            vColor = aInstColor;
            gl_Position = uVp * vec4(wp, 1.0);
        }
    """

    const val INSTANCED_FRAG = """#version 300 es
        precision mediump float;
        in vec3 vNormal;
        in vec3 vWorldPos;
        in vec3 vColor;
        uniform vec3 uCamPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uAmbientSky;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        uniform vec3 uEmissiveAdd;
        out vec4 fragColor;

        void main() {
            vec3 N = normalize(vNormal);
            float ndl = max(dot(N, normalize(uSunDir)), 0.0);
            vec3 col = vColor * (uAmbientSky * 0.72 + uSunColor * ndl * 0.95) + uEmissiveAdd;
            float dist = length(uCamPos - vWorldPos);
            float fArg = dist * uFogDensity;
            float fog = clamp(exp(-(fArg * fArg)), 0.0, 1.0);
            fragColor = vec4(mix(uFogColor, col, fog), 1.0);
        }
    """

    // ── VOLUMETRIC LIGHT SHAFTS & LAMP CONES (Additive!) ─────────────────
    const val VOLUMETRIC_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNorm; // norm.y encodes apex=1 vs base=0 falloff
        uniform mat4 uMvp;
        uniform mat4 uModel;
        out float vFalloff;
        out vec3 vNormal;
        out vec3 vWorldPos;
        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vNormal = normalize(mat3(uModel) * aNorm);
            vFalloff = aNorm.y;
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """

    const val VOLUMETRIC_FRAG = """#version 300 es
        precision mediump float;
        in float vFalloff;
        in vec3 vNormal;
        in vec3 vWorldPos;
        uniform vec3 uCamPos;
        uniform vec3 uRayColor;
        uniform float uRayAlpha;
        out vec4 fragColor;
        void main() {
            vec3 V = normalize(uCamPos - vWorldPos);
            float edge = pow(abs(dot(normalize(vNormal), V)), 0.75);
            float a = vFalloff * vFalloff * edge * uRayAlpha;
            fragColor = vec4(uRayColor * a, a);
        }
    """

    // ── PARTICLE SYSTEM (Soft glowing radial billboards) ─────────────────
    const val PARTICLE_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec4 aColor;
        layout(location = 2) in float aSize;
        uniform mat4 uVp;
        uniform vec3 uCamPos;
        out vec4 vColor;
        void main() {
            float d = max(length(uCamPos - aPos), 1.0);
            gl_PointSize = clamp(aSize * (26.0 / d), 2.0, 48.0);
            vColor = aColor;
            gl_Position = uVp * vec4(aPos, 1.0);
        }
    """

    const val PARTICLE_FRAG = """#version 300 es
        precision mediump float;
        in vec4 vColor;
        out vec4 fragColor;
        void main() {
            vec2 c = gl_PointCoord - vec2(0.5);
            float r = length(c) * 2.0;
            if (r > 1.0) discard;
            float glow = pow(1.0 - r, 2.0);
            fragColor = vec4(vColor.rgb, vColor.a * glow);
        }
    """

    // ── SKY DOME + VOLUMETRIC SUN HALO + DRIFTING CLOUDS ─────────────────
    const val SKY_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        uniform mat4 uMvp;
        out vec3 vDir;
        void main() {
            vDir = normalize(aPos);
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """

    const val SKY_FRAG = """#version 300 es
        precision mediump float;
        in vec3 vDir;
        uniform vec3 uZenith;
        uniform vec3 uHorizon;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform float uTime;
        uniform int uIsSunset;
        out vec4 fragColor;

        float h21(vec2 p) {
            return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
        }
        float vnoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            return mix(mix(h21(i), h21(i + vec2(1.0, 0.0)), f.x),
                       mix(h21(i + vec2(0.0, 1.0)), h21(i + vec2(1.0, 1.0)), f.x), f.y);
        }

        void main() {
            vec3 d = normalize(vDir);
            float h = clamp(d.y, 0.0, 1.0);
            vec3 col = mix(uHorizon, uZenith, pow(h, 0.52));

            // Soft volumetric drifting cloud strata
            if (d.y > 0.03) {
                vec2 cuv = d.xz / (d.y + 0.18) * 1.45 + vec2(uTime * 0.012, uTime * 0.005);
                float c = vnoise(cuv) * 0.6 + vnoise(cuv * 2.3) * 0.4;
                float cloudMask = smoothstep(0.52, 0.80, c) * smoothstep(0.03, 0.25, d.y);
                vec3 cloudLit = (uIsSunset == 1) ? mix(vec3(0.98, 0.46, 0.26), vec3(1.0, 0.82, 0.50), cloudMask) : mix(uHorizon, vec3(1.0), 0.7);
                col = mix(col, cloudLit, cloudMask * 0.48);
            }

            // Dramatic sun disc + volumetric atmospheric scattering aura
            float sunDot = max(dot(d, normalize(uSunDir)), 0.0);
            float haze = pow(sunDot, 5.0) * (uIsSunset == 1 ? 0.45 : 0.18);
            float glow = pow(sunDot, 22.0) * 0.45 + pow(sunDot, 260.0) * 1.5;
            col += uSunColor * (haze + glow);
            fragColor = vec4(col, 1.0);
        }
    """

    const val STAR_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        uniform mat4 uMvp;
        void main() {
            gl_Position = uMvp * vec4(aPos, 1.0);
            gl_PointSize = 2.6;
        }
    """

    const val STAR_FRAG = """#version 300 es
        precision mediump float;
        uniform float uAlpha;
        out vec4 fragColor;
        void main() {
            fragColor = vec4(0.94, 0.96, 1.0, uAlpha);
        }
    """
}
