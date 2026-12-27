package com.example.engine

import android.opengl.GLES20
import android.util.Log

class ShaderProgram(vertSrc: String, fragSrc: String, name: String) {
    val id: Int

    init {
        val vs = compile(GLES20.GL_VERTEX_SHADER, vertSrc, "$name.vs")
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, fragSrc, "$name.fs")
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("ApexShader", "Link failed for $name: ${GLES20.glGetProgramInfoLog(prog)}")
        }
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        id = prog
    }

    private fun compile(type: Int, src: String, label: String): Int {
        val sh = GLES20.glCreateShader(type)
        GLES20.glShaderSource(sh, src)
        GLES20.glCompileShader(sh)
        val status = IntArray(1)
        GLES20.glGetShaderiv(sh, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("ApexShader", "Compile failed for $label: ${GLES20.glGetShaderInfoLog(sh)}")
        }
        return sh
    }

    fun use() = GLES20.glUseProgram(id)
    fun loc(name: String): Int = GLES20.glGetUniformLocation(id, name)
    fun attrib(name: String): Int = GLES20.glGetAttribLocation(id, name)
    fun delete() = GLES20.glDeleteProgram(id)
}

/**
 * High-quality GLSL ES 1.0 shader suite implementing ALL 7 requested rendering features:
 * 1. PBR Materials (Cook-Torrance GGX + Clearcoat automotive paint + micro-roughness roads + Fresnel glass)
 * 2. Soft Shadows (RGBA8 depth-packed PCF 5-tap / 9-tap directional shadow mapping)
 * 3. HDRI Lighting (equirectangular environment IBL reflections with HDR boost headroom)
 * 4. Planar Reflections (screen-space mirrored FBO blended via Fresnel & puddle mask on roads/water)
 * 5. Volumetric Fog (exponential height + distance fog with Mie sun in-scattering shafts)
 * 6. Particle System (soft billboarded smoke, dust, sparks, nitro exhaust flames & headlight cones)
 * 7. Cinematic Color Grading (ACES Filmic tone mapping + warm/cool split grading + contrast + vignette)
 */
object Shaders {

    // -------- 1. PBR + HDRI + Soft Shadow + Planar Reflection + Volumetric Fog + Color Grading --------
    const val PBR_VERT = """
        attribute vec3 aPos;
        attribute vec3 aNorm;
        attribute vec2 aUv;

        uniform mat4 uModel;
        uniform mat3 uNormalMat;
        uniform mat4 uVP;
        uniform mat4 uLightVP;
        uniform float uClipPlaneY;
        uniform float uClipSign; // 0 = disabled, +1 keep above, -1 keep below

        varying vec3 vWorldPos;
        varying vec3 vNormal;
        varying vec2 vUv;
        varying vec4 vLightPos;
        varying vec4 vClipPos;

        void main() {
            vec4 world = uModel * vec4(aPos, 1.0);
            vWorldPos = world.xyz;
            vNormal = normalize(uNormalMat * aNorm);
            vUv = aUv;
            vLightPos = uLightVP * world;
            vec4 cp = uVP * world;
            vClipPos = cp;
            gl_Position = cp;
        }
    """

    const val PBR_FRAG = """
        precision highp float;

        varying vec3 vWorldPos;
        varying vec3 vNormal;
        varying vec2 vUv;
        varying vec4 vLightPos;
        varying vec4 vClipPos;

        uniform vec3 uCamPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uSkyAmbient;
        uniform vec3 uGroundAmbient;
        uniform vec3 uFogColor;
        uniform vec3 uFogSunColor;
        uniform float uFogDensity;
        uniform float uFogHeightFalloff;

        uniform vec3 uBaseColor;
        uniform float uMetallic;
        uniform float uRoughness;
        uniform float uClearcoat;
        uniform float uEmissive;
        uniform vec3 uEmissiveColor;
        uniform float uNightFactor;

        // Material mode flags:
        // 0 = solid/car, 1 = asphalt road, 2 = glass building, 3 = water, 4 = terrain
        uniform int uMatMode;
        uniform float uTime;

        // Player headlight world-space spotlight
        uniform vec3 uHeadlightPos;
        uniform vec3 uHeadlightDir;
        uniform float uHeadlightPower;

        // Planar clip for reflection pass
        uniform float uClipPlaneY;
        uniform float uClipEnabled;

        // Feature toggles driven by Low / Medium / High settings
        uniform int uShadowTaps;           // 0 = off/baked, 5 = med, 9 = high
        uniform float uReflectionStrength; // 0 = off (low), 0.55 med, 0.90 high
        uniform int uUseVolumetricFog;
        uniform int uUseColorGrading;
        uniform vec2 uViewportInv;

        uniform sampler2D uAlbedoTex;
        uniform sampler2D uDetailTex;      // Roughness/puddle OR building emissive
        uniform sampler2D uEnvTex;         // HDRI equirectangular map
        uniform sampler2D uShadowTex;      // Packed RGBA8 depth map
        uniform sampler2D uPlanarTex;      // Mirrored planar reflection FBO

        const float PI = 3.14159265;

        float unpackDepth(vec4 c) {
            return c.r + c.g / 255.0 + c.b / 65025.0;
        }

        // HDRI equirectangular lookup with soft HDR headroom decode
        vec3 sampleEnv(vec3 dir, float rough) {
            vec3 d = normalize(dir);
            float u = atan(d.x, d.z) / (2.0 * PI) + 0.5;
            float v = acos(clamp(d.y, -1.0, 1.0)) / PI;
            vec4 s = texture2D(uEnvTex, vec2(u, v));
            vec3 hdr = s.rgb * (1.0 + s.a * 2.2);
            // Smooth fake mip blur blend for rougher surfaces
            if (rough > 0.12) {
                vec3 h1 = texture2D(uEnvTex, vec2(u + 0.04 * rough, v)).rgb;
                vec3 h2 = texture2D(uEnvTex, vec2(u - 0.04 * rough, v)).rgb;
                vec3 h3 = texture2D(uEnvTex, vec2(u, clamp(v + 0.05 * rough, 0.02, 0.98))).rgb;
                vec3 avg = (hdr + h1 + h2 + h3) * 0.25;
                hdr = mix(hdr, avg, clamp(rough * 1.15, 0.0, 0.85));
            }
            return hdr;
        }

        float computeShadow(vec4 lightPos, float ndotl) {
            if (uShadowTaps <= 0) return 1.0;
            vec3 proj = lightPos.xyz / max(lightPos.w, 0.0001);
            proj = proj * 0.5 + 0.5;
            if (proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0 || proj.z > 1.0) {
                return 1.0;
            }
            float bias = max(0.0042 * (1.0 - ndotl), 0.0018);
            float texel = (uShadowTaps >= 9) ? (1.0 / 1024.0) : (1.0 / 512.0);
            float cur = proj.z - bias;
            float sum = 0.0;
            if (uShadowTaps >= 9) {
                for (int y = -1; y <= 1; y++) {
                    for (int x = -1; x <= 1; x++) {
                        float d = unpackDepth(texture2D(uShadowTex, proj.xy + vec2(float(x), float(y)) * texel * 1.6));
                        sum += (cur <= d) ? 1.0 : 0.0;
                    }
                }
                return mix(0.32, 1.0, sum / 9.0);
            } else {
                float d0 = unpackDepth(texture2D(uShadowTex, proj.xy));
                float d1 = unpackDepth(texture2D(uShadowTex, proj.xy + vec2(texel, texel) * 1.5));
                float d2 = unpackDepth(texture2D(uShadowTex, proj.xy + vec2(-texel, texel) * 1.5));
                float d3 = unpackDepth(texture2D(uShadowTex, proj.xy + vec2(texel, -texel) * 1.5));
                float d4 = unpackDepth(texture2D(uShadowTex, proj.xy + vec2(-texel, -texel) * 1.5));
                sum += (cur <= d0) ? 1.0 : 0.0;
                sum += (cur <= d1) ? 1.0 : 0.0;
                sum += (cur <= d2) ? 1.0 : 0.0;
                sum += (cur <= d3) ? 1.0 : 0.0;
                sum += (cur <= d4) ? 1.0 : 0.0;
                return mix(0.38, 1.0, sum / 5.0);
            }
        }

        // GGX / Trowbridge-Reitz Normal Distribution
        float distributionGGX(float ndoth, float rough) {
            float a = rough * rough;
            float a2 = a * a;
            float d = (ndoth * ndoth * (a2 - 1.0) + 1.0);
            return a2 / max(PI * d * d, 0.0001);
        }

        float geometrySmith(float ndotv, float ndotl, float rough) {
            float k = (rough + 1.0) * (rough + 1.0) / 8.0;
            float gv = ndotv / (ndotv * (1.0 - k) + k + 0.0001);
            float gl = ndotl / (ndotl * (1.0 - k) + k + 0.0001);
            return gv * gl;
        }

        vec3 fresnelSchlick(float cosTheta, vec3 f0) {
            return f0 + (1.0 - f0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
        }

        // ACES Filmic Tone Mapping
        vec3 acesFilm(vec3 x) {
            float a = 2.51;
            float b = 0.03;
            float c = 2.43;
            float d = 0.59;
            float e = 0.14;
            return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
        }

        void main() {
            if (uClipEnabled > 0.5 && vWorldPos.y < uClipPlaneY) {
                discard;
            }

            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCamPos - vWorldPos);
            vec3 L = normalize(uSunDir);

            vec3 albedo = uBaseColor;
            float rough = uRoughness;
            float metal = uMetallic;
            float puddleMask = 0.0;
            vec3 emissiveTerm = uEmissiveColor * uEmissive;

            if (uMatMode == 1) {
                // Asphalt Road: slightly rough dry aggregate + smooth damp puddles
                vec3 tex = texture2D(uAlbedoTex, vUv).rgb;
                vec3 rp = texture2D(uDetailTex, vUv * vec2(1.0, 1.6)).rgb;
                albedo = tex * uBaseColor;
                rough = mix(0.68, 0.09, rp.g);
                puddleMask = rp.g;
                // Slightly dampen albedo inside wet streaks for realism
                albedo *= mix(1.0, 0.62, puddleMask);
            } else if (uMatMode == 2) {
                // Skyscraper glass curtain wall + lit emissive windows at night/sunset
                vec4 bTex = texture2D(uAlbedoTex, vUv);
                vec3 winEm = texture2D(uDetailTex, vUv).rgb;
                albedo = bTex.rgb * uBaseColor;
                float glassMask = bTex.a;
                rough = mix(0.58, 0.09, glassMask);
                metal = mix(0.08, 0.65, glassMask);
                emissiveTerm += winEm * mix(0.10, 1.55, uNightFactor);
            } else if (uMatMode == 3) {
                // Animated Bay Water with subtle ripples
                float w1 = sin(vWorldPos.x * 0.21 + uTime * 1.4) * 0.04;
                float w2 = cos(vWorldPos.z * 0.19 - uTime * 1.1) * 0.04;
                N = normalize(vec3(w1, 1.0, w2));
                albedo = mix(vec3(0.03, 0.11, 0.19), vec3(0.01, 0.03, 0.07), uNightFactor);
                rough = 0.07;
                metal = 0.15;
                puddleMask = 1.0;
            } else if (uMatMode == 4) {
                // Mountain Terrain: blend green alpine meadow with grey rocky cliffs by slope & altitude
                vec3 tex = texture2D(uAlbedoTex, vUv).rgb;
                float slope = 1.0 - clamp(N.y, 0.0, 1.0);
                float rockMask = clamp(smoothstep(0.18, 0.45, slope) + smoothstep(26.0, 48.0, vWorldPos.y) * 0.65, 0.0, 1.0);
                vec3 rockCol = vec3(0.28, 0.29, 0.31) * (0.7 + tex.g);
                albedo = mix(tex * vec3(0.95, 1.05, 0.90), rockCol, rockMask);
                rough = mix(0.86, 0.78, rockMask);
                metal = 0.0;
            }

            float ndotv = max(dot(N, V), 0.001);
            float ndotl = max(dot(N, L), 0.0);
            vec3 H = normalize(L + V);
            float ndoth = max(dot(N, H), 0.0);
            float hdoth = max(dot(H, V), 0.0);

            vec3 f0 = mix(vec3(0.04), albedo, metal);
            vec3 F = fresnelSchlick(hdoth, f0);
            float D = distributionGGX(ndoth, max(rough, 0.04));
            float G = geometrySmith(ndotv, ndotl, rough);
            vec3 spec = (D * G * F) / max(4.0 * ndotv * ndotl, 0.001);
            vec3 kD = (vec3(1.0) - F) * (1.0 - metal);

            float shadow = (uMatMode == 2 || uMatMode == 3) ? 1.0 : computeShadow(vLightPos, ndotl);
            vec3 directLight = (kD * albedo / PI + spec) * uSunColor * ndotl * shadow;

            // Clearcoat automotive lacquer highlight layer (car bodies & glass!)
            if (uClearcoat > 0.01) {
                float Dc = distributionGGX(ndoth, 0.065);
                float Fc = fresnelSchlick(ndotv, vec3(0.05)).r;
                directLight += uSunColor * Dc * Fc * 0.22 * uClearcoat * ndotl * shadow;
            }

            // HDRI Image-Based Lighting (hemisphere diffuse + sharp specular reflection!)
            vec3 R = reflect(-V, N);
            vec3 envIrr = mix(uGroundAmbient, uSkyAmbient, clamp(N.y * 0.5 + 0.5, 0.0, 1.0));
            vec3 envSpec = sampleEnv(R, rough);
            vec3 envFresnel = fresnelSchlick(ndotv, f0);
            vec3 ambient = kD * albedo * envIrr + envSpec * envFresnel * (1.0 - rough * 0.65);

            // Automotive clearcoat mirror reflection boost so cars look ultra-glossy!
            if (uClearcoat > 0.01) {
                vec3 ccRefl = sampleEnv(R, 0.05);
                float ccF = fresnelSchlick(ndotv, vec3(0.055)).r;
                ambient += ccRefl * ccF * 0.92 * uClearcoat;
            }

            // Planar Reflection FBO blended smoothly across wet road puddles & bay water!
            if ((uMatMode == 1 || uMatMode == 3) && uReflectionStrength > 0.01 && puddleMask > 0.02) {
                vec2 ndc = (vClipPos.xy / max(vClipPos.w, 0.0001)) * 0.5 + 0.5;
                // Flip Y for planar mirrored camera
                vec2 reflUv = vec2(clamp(ndc.x, 0.01, 0.99), clamp(1.0 - ndc.y, 0.01, 0.99));
                // Subtle normal ripple distortion
                reflUv += N.xz * ((uMatMode == 3) ? 0.035 : 0.014);
                vec3 planarCol = texture2D(uPlanarTex, clamp(reflUv, 0.01, 0.99)).rgb;
                float fRefl = mix(0.18, 0.95, pow(1.0 - ndotv, 3.0));
                float mixAmt = puddleMask * fRefl * uReflectionStrength;
                ambient = mix(ambient, planarCol * 1.12, clamp(mixAmt, 0.0, (uMatMode == 3) ? 0.85 : 0.62));
            }

            // Dynamic Dual Car Headlight Spotlight Illumination on road, traffic & walls!
            vec3 headlightLight = vec3(0.0);
            if (uHeadlightPower > 0.02) {
                vec3 toFrag = vWorldPos - uHeadlightPos;
                float dist = length(toFrag);
                if (dist < 62.0 && dist > 0.4) {
                    vec3 lDir = toFrag / dist;
                    float spot = dot(lDir, normalize(uHeadlightDir));
                    float cone = smoothstep(0.76, 0.94, spot);
                    float atten = 1.0 / (1.0 + 0.018 * dist + 0.0022 * dist * dist);
                    float hNdotL = max(dot(N, -lDir), 0.12);
                    vec3 hCol = vec3(0.95, 0.97, 1.0) * uHeadlightPower * cone * atten * hNdotL;
                    headlightLight = hCol * (albedo * 1.4 + vec3(0.18) * (1.0 - rough));
                }
            }

            vec3 color = directLight + ambient + headlightLight + emissiveTerm;

            // 5. Volumetric Distance + Height Fog with Mie Sun In-Scattering
            float viewDist = length(uCamPos - vWorldPos);
            float heightFactor = exp(-max(vWorldPos.y - 2.0, 0.0) * uFogHeightFalloff);
            float fogAmt = 1.0 - exp(-viewDist * uFogDensity * mix(0.45, 1.0, heightFactor));
            fogAmt = clamp(fogAmt, 0.0, 0.96);
            vec3 fogCol = uFogColor;
            if (uUseVolumetricFog > 0) {
                float mie = pow(max(dot(-V, L), 0.0), 6.0);
                fogCol = mix(uFogColor, uFogSunColor, mie * 0.65);
                // Add subtle atmospheric golden/cool glow haze band near distance
                color += uFogSunColor * mie * fogAmt * 0.22;
            }
            color = mix(color, fogCol, fogAmt);

            // 7. Cinematic Color Grading & ACES Filmic Tone Mapping
            if (uUseColorGrading > 0) {
                color = acesFilm(color * 1.08);
                // Subtle teal-shadow / warm-highlight cinematic split tone
                float lum = dot(color, vec3(0.299, 0.587, 0.114));
                vec3 shadowTint = mix(vec3(0.94, 0.98, 1.06), vec3(0.92, 0.95, 1.08), uNightFactor);
                vec3 highlightTint = mix(vec3(1.05, 1.01, 0.94), vec3(1.04, 0.99, 0.96), uNightFactor);
                color *= mix(shadowTint, highlightTint, smoothstep(0.15, 0.85, lum));
                // Gentle filmic saturation + contrast polish
                color = mix(vec3(lum), color, 1.12);
                color = clamp((color - 0.5) * 1.06 + 0.5, 0.0, 1.0);
                // Very soft edge vignette
                vec2 screenUv = gl_FragCoord.xy * uViewportInv;
                vec2 q = screenUv - 0.5;
                float vig = 1.0 - dot(q, q) * 0.34;
                color *= clamp(vig, 0.72, 1.0);
            } else {
                // Lightweight Reinhard tone map for Low setting
                color = color / (color + vec3(1.0));
            }

            gl_FragColor = vec4(color, 1.0);
        }
    """

    // -------- 2. Soft Shadow Depth Pass (RGBA8 packed normalized depth) --------
    const val SHADOW_VERT = """
        attribute vec3 aPos;
        uniform mat4 uModel;
        uniform mat4 uLightVP;
        void main() {
            gl_Position = uLightVP * uModel * vec4(aPos, 1.0);
        }
    """

    const val SHADOW_FRAG = """
        precision highp float;
        void main() {
            float d = clamp(gl_FragCoord.z, 0.0, 1.0);
            float r = floor(d * 255.0) / 255.0;
            float rem = (d - r) * 255.0;
            float g = floor(rem * 255.0) / 255.0;
            float b = (rem - g) * 255.0;
            gl_FragColor = vec4(r, g, b, 1.0);
        }
    """

    // -------- 3. Atmospheric Sky Dome with Sun/Moon, Clouds & Stars --------
    const val SKY_VERT = """
        attribute vec3 aPos;
        uniform mat4 uVP;
        uniform vec3 uCamPos;
        varying vec3 vDir;
        void main() {
            vDir = normalize(aPos);
            vec4 pos = uVP * vec4(aPos + uCamPos, 1.0);
            gl_Position = pos.xyww;
        }
    """

    const val SKY_FRAG = """
        precision mediump float;
        varying vec3 vDir;
        uniform vec3 uSunDir;
        uniform vec3 uZenithColor;
        uniform vec3 uHorizonColor;
        uniform vec3 uSunColor;
        uniform float uNightFactor;
        uniform float uTime;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float noise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + vec2(1.0, 0.0));
            float c = hash21(i + vec2(0.0, 1.0));
            float d = hash21(i + vec2(1.0, 1.0));
            return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
        }

        void main() {
            vec3 d = normalize(vDir);
            float h = clamp(d.y, 0.0, 1.0);
            vec3 sky = mix(uHorizonColor, uZenithColor, pow(h, 0.52));

            // Mie glow around sun/moon
            float sunDot = max(dot(d, normalize(uSunDir)), 0.0);
            sky += uSunColor * (pow(sunDot, 10.0) * 0.38 + pow(sunDot, 220.0) * 1.45);

            // Drifting cloud layer
            if (d.y > 0.04) {
                vec2 cuv = d.xz / (d.y + 0.16) * 2.2 + vec2(uTime * 0.012, uTime * 0.005);
                float c1 = noise(cuv);
                float c2 = noise(cuv * 2.3 + vec2(3.1, 1.7));
                float cloud = smoothstep(0.48, 0.80, c1 * 0.68 + c2 * 0.32);
                vec3 cCol = mix(uHorizonColor * 1.15, vec3(1.0, 0.96, 0.92), 0.55 - uNightFactor * 0.35);
                cCol += uSunColor * pow(sunDot, 4.0) * 0.35;
                sky = mix(sky, cCol, cloud * smoothstep(0.04, 0.25, d.y) * (0.48 - uNightFactor * 0.22));
            }

            // Twinkling stars at night
            if (uNightFactor > 0.25 && d.y > 0.08) {
                vec2 sv = floor(vec2(atan(d.x, d.z) * 65.0, d.y * 95.0));
                float st = hash21(sv);
                if (st > 0.992) {
                    float twinkle = 0.65 + 0.35 * sin(uTime * 3.0 + st * 400.0);
                    sky += vec3(0.85, 0.92, 1.0) * twinkle * uNightFactor * smoothstep(0.08, 0.30, d.y);
                }
            }

            gl_FragColor = vec4(sky, 1.0);
        }
    """

    // -------- 4. Particle & Volumetric Headlight Cone Shader --------
    const val PARTICLE_VERT = """
        attribute vec3 aPos;
        attribute vec4 aColor;
        attribute vec2 aUv;
        uniform mat4 uVP;
        varying vec4 vColor;
        varying vec2 vUv;
        void main() {
            vColor = aColor;
            vUv = aUv;
            gl_Position = uVP * vec4(aPos, 1.0);
        }
    """

    const val PARTICLE_FRAG = """
        precision mediump float;
        varying vec4 vColor;
        varying vec2 vUv;
        uniform sampler2D uTex;
        void main() {
            vec4 s = texture2D(uTex, vUv);
            gl_FragColor = vec4(vColor.rgb * s.rgb, vColor.a * s.a);
        }
    """

    // -------- 5. Soft Ground Contact Shadow Blob (Low quality & traffic AO) --------
    const val BLOB_VERT = """
        attribute vec3 aPos;
        attribute vec2 aUv;
        uniform mat4 uModel;
        uniform mat4 uVP;
        varying vec2 vUv;
        void main() {
            vUv = aUv;
            gl_Position = uVP * uModel * vec4(aPos, 1.0);
        }
    """

    const val BLOB_FRAG = """
        precision mediump float;
        varying vec2 vUv;
        uniform float uOpacity;
        void main() {
            vec2 q = (vUv - 0.5) * 2.0;
            float d = length(q * vec2(1.05, 0.95));
            float a = (1.0 - smoothstep(0.18, 0.98, d)) * uOpacity;
            gl_FragColor = vec4(0.0, 0.0, 0.0, a);
        }
    """
}
