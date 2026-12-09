package com.raees.assistant

/**
 * Asal 3D reactor core: GLSL raymarched shader (Step 2, v0.1.9).
 *
 * Junaid ka order: design bilkul 3D style mein ho. Ye shader aik
 * asli 3D scene render karta hai: sunehra metallic torus, beech mein
 * cyan plasma core, bahar laal energy ring, glow aur halke particles.
 * Koi photo nahi, koi video nahi, har frame GPU par banta hai.
 *
 * Filament use nahi hua (bhaari hai, APK mein MBs jodta hai). Ye
 * shader halka hai: aik fullscreen quad, 48 march steps, koi texture
 * nahi, GLSL ES 1.00 (har Android GPU aur emulator SwiftShader par
 * chalta hai). Battery ke liye render sirf tab hota hai jab core
 * dikh raha ho (ReactorCoreView aur wallpaper engine dono mein wahi
 * rule hai: dikhe to 24 fps, na dikhe to band).
 *
 * Shader compile sirf device/emulator par hota hai, local verify
 * sirf text checks karta hai (braces balance, "void main", uniforms).
 * Is liye shader mein sirf standard ES 1.00 constructs hain: constant
 * loop bound, break allowed, koi dynamic loop bound nahi, koi texture
 * nahi, koi ES 3.00 function nahi.
 */
object ReactorCoreShader {

    /** Fullscreen quad ka vertex shader. */
    const val VERTEX = """
attribute vec2 aPos;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    /** Raymarched reactor: torus + plasma core + red ring + glow + stars. */
    const val FRAGMENT = """
precision mediump float;
uniform vec2 u_res;
uniform float u_time;
uniform vec3 u_gold;
uniform vec3 u_cyan;
uniform vec3 u_red;
uniform vec3 u_bg;
uniform float u_pulse;
uniform float u_listen;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float sdTorus(vec3 p, vec2 t) {
    vec2 q = vec2(length(p.xy) - t.x, p.z);
    return length(q) - t.y;
}

float sdSphere(vec3 p, float r) {
    return length(p) - r;
}

float scene(vec3 p) {
    float torus = sdTorus(p, vec2(0.62, 0.16));
    float core = sdSphere(p, 0.28 + 0.05 * u_pulse);
    float ring = sdTorus(p, vec2(0.98, 0.025));
    return min(min(torus, core), ring);
}

vec3 calcNormal(vec3 p) {
    float e = 0.002;
    vec2 k = vec2(1.0, -1.0);
    return normalize(
        k.xyy * scene(p + k.xyy * e) +
        k.yyx * scene(p + k.yyx * e) +
        k.yxy * scene(p + k.yxy * e) +
        k.xxx * scene(p + k.xxx * e)
    );
}

void main() {
    vec2 uv = (gl_FragCoord.xy * 2.0 - u_res) / u_res.y;
    vec3 ro = vec3(0.0, 0.0, 3.4);
    vec3 rd = normalize(vec3(uv, -1.6));
    vec3 bg = u_bg;
    float t = 0.0;
    float hit = -1.0;
    for (int i = 0; i < 48; i++) {
        vec3 p = ro + rd * t;
        float d = scene(p);
        if (d < 0.002) {
            hit = t;
            break;
        }
        t += d * 0.9;
        if (t > 7.0) {
            break;
        }
    }
    vec3 col = bg;
    float r2 = dot(uv, uv);
    float glow = 0.16 / (0.35 + r2 * 1.6);
    col += glow * mix(u_cyan, u_gold, 0.5) * (0.8 + 0.4 * u_pulse);
    vec2 cell = floor(gl_FragCoord.xy / 3.0);
    float star = step(0.997, hash21(cell));
    float twinkle = 0.5 + 0.5 * sin(u_time * 2.0 + hash21(cell + 7.0) * 6.28);
    col += star * twinkle * vec3(0.7, 0.9, 1.0) * 0.5;
    if (hit > 0.0) {
        vec3 p = ro + rd * hit;
        vec3 n = calcNormal(p);
        vec3 light = normalize(vec3(0.6, 0.8, 0.7));
        float diff = max(dot(n, light), 0.0);
        float spec = pow(max(dot(reflect(-light, n), -rd), 0.0), 32.0);
        float fres = pow(1.0 - abs(dot(rd, n)), 3.0);
        float dTorus = sdTorus(p, vec2(0.62, 0.16));
        float dCore = sdSphere(p, 0.28 + 0.05 * u_pulse);
        float dRing = sdTorus(p, vec2(0.98, 0.025));
        float ang = atan(p.y, p.x);
        float arc = pow(max(0.0, cos(ang - u_time * 0.8)), 8.0);
        float arc2 = pow(max(0.0, cos(ang + u_time * 0.6 + 3.14)), 8.0);
        if (dCore <= dTorus && dCore <= dRing) {
            float swirl = 0.5 + 0.5 * sin(dot(p.xy, vec2(9.0, 7.0)) + u_time * 2.0);
            float bright = 1.1 + 0.5 * swirl + 0.6 * u_pulse + 0.5 * u_listen;
            col = u_cyan * bright + fres * vec3(0.6, 0.9, 1.0);
        } else if (dRing <= dTorus) {
            col = u_red * (0.9 + 0.7 * arc + 0.5 * arc2) + fres * u_red * 0.5;
        } else {
            col = u_gold * (0.25 + 0.75 * diff) + spec * vec3(1.0, 0.95, 0.7);
            col += arc * vec3(1.0, 0.85, 0.4) * 0.8;
            col += fres * u_cyan * 0.4;
        }
        float fog = 1.0 / (1.0 + hit * hit * 0.08);
        col = mix(bg + glow * mix(u_cyan, u_gold, 0.5), col, fog);
    }
    float vig = 1.0 - 0.35 * r2;
    col *= vig;
    gl_FragColor = vec4(col, 1.0);
}
"""

    /** Uniforms ke naam, renderer aur port test dono yahi parhte hain. */
    val UNIFORMS = listOf(
        "u_res", "u_time", "u_gold", "u_cyan", "u_red", "u_bg", "u_pulse", "u_listen"
    )

    /**
     * Shader text ke static checks: braces balance, "void main" aur
     * har uniform maujood. Khali list matlab theek hai. Asal compile
     * device par hota hai (ReactorCoreEgl), ye sirf likhne ki ghalti
     * pakarta hai.
     */
    fun shaderProblems(): List<String> {
        val problems = mutableListOf<String>()
        for ((name, src) in listOf("VERTEX" to VERTEX, "FRAGMENT" to FRAGMENT)) {
            if ("void main" !in src) problems.add("$name: void main nahi hai")
            if (src.count { it == '{' } != src.count { it == '}' }) {
                problems.add("$name: braces balance nahi hai")
            }
            if (src.count { it == '(' } != src.count { it == ')' }) {
                problems.add("$name: parens balance nahi hai")
            }
            if ("texture(" in src || "texture2D" in src) {
                problems.add("$name: texture use karta hai, shader mein koi texture nahi honi chahiye")
            }
        }
        for (u in UNIFORMS) {
            if (u !in FRAGMENT) problems.add("FRAGMENT: uniform $u nahi hai")
        }
        if ("u_time" !in VERTEX && "u_time" in FRAGMENT) {
            // Vertex mein u_time nahi chahiye, sirf fragment mein.
        }
        return problems
    }
}
