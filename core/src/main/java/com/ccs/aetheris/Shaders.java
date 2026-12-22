package com.ccs.aetheris;

import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.GdxRuntimeException;

/** Усі власні GLSL ES 2.0 шейдери гри. */
public final class Shaders {
    private Shaders() {
    }

    private static final String FRAG_PRECISION =
        "#ifdef GL_ES\n"
            + "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
            + "precision highp float;\n"
            + "#else\n"
            + "precision mediump float;\n"
            + "#endif\n"
            + "#endif\n";

    /** Value-noise + fBm для неба та моря хмар. */
    private static final String NOISE =
        "float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }\n"
            + "float vnoise(vec2 p) {\n"
            + "  vec2 i = floor(p); vec2 f = fract(p);\n"
            + "  f = f * f * (3.0 - 2.0 * f);\n"
            + "  return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x),\n"
            + "             mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);\n"
            + "}\n"
            + "float fbm(vec2 p) {\n"
            + "  float s = 0.0; float a = 0.5;\n"
            + "  for (int i = 0; i < 4; i++) { s += a * vnoise(p); p = p * 2.03 + vec2(17.0, 9.0); a *= 0.5; }\n"
            + "  return s;\n"
            + "}\n";

    // ------------------------------------------------------------------ НЕБО
    public static final String SKY_VERT =
        "attribute vec3 a_position;\n"
            + "uniform mat4 u_projView;\n"
            + "uniform vec3 u_camPos;\n"
            + "varying vec3 v_dir;\n"
            + "void main() {\n"
            + "  v_dir = a_position;\n"
            + "  gl_Position = u_projView * vec4(a_position * 60.0 + u_camPos, 1.0);\n"
            + "}\n";

    public static final String SKY_FRAG = FRAG_PRECISION + NOISE
        + "varying vec3 v_dir;\n"
        + "uniform vec3 u_sunDir;\n"
        + "uniform vec3 u_horizon;\n"
        + "uniform vec3 u_mid;\n"
        + "uniform vec3 u_zenith;\n"
        + "uniform vec3 u_halo;\n"
        + "uniform float u_skyTime;\n"
        + "uniform float u_stars;\n"
        + "uniform float u_aurora;\n"
        + "uniform float u_sunDisc;\n"
        + "void main() {\n"
        + "  vec3 d = normalize(v_dir);\n"
        + "  float h = max(d.y, 0.0);\n"
        + "  vec3 col = mix(u_horizon, u_mid, smoothstep(0.0, 0.22, h));\n"
        + "  col = mix(col, u_zenith, smoothstep(0.14, 0.8, h));\n"
        + "  float s = max(dot(d, u_sunDir), 0.0);\n"
        // зорі: випадкові клітинки тонкої сферичної оболонки, з мерехтінням
        + "  if (u_stars > 0.01) {\n"
        + "    vec3 p = d * 70.0;\n"
        + "    vec3 ip = floor(p);\n"
        + "    vec3 fp = fract(p) - 0.5;\n"
        + "    float hs = hash(ip.xy + ip.z * 37.0);\n"
        + "    float tw = 0.6 + 0.4 * sin(u_skyTime * 2.0 + hs * 60.0);\n"
        + "    float star = step(0.93, hs) * (1.0 - smoothstep(0.0, 0.22, length(fp))) * tw;\n"
        + "    col += vec3(0.9, 0.95, 1.0) * star * u_stars * smoothstep(0.0, 0.25, d.y);\n"
        + "  }\n"
        // полярне сяйво: зелено-фіолетові завіси
        + "  if (u_aurora > 0.01) {\n"
        + "    vec2 q = vec2(d.x / (d.y + 0.25) * 2.8 + u_skyTime * 0.02, d.z / (d.y + 0.25) * 0.3);\n"
        + "    float band = smoothstep(0.52, 0.8, fbm(q)) * smoothstep(0.08, 0.35, d.y) * (1.0 - smoothstep(0.55, 0.95, d.y));\n"
        + "    col += mix(vec3(0.2, 1.0, 0.7), vec3(0.6, 0.4, 1.0), smoothstep(0.2, 0.7, d.y)) * band * 0.55 * u_aurora;\n"
        + "  }\n"
        // пір'ясті хмари високо в небі (уночі майже не видно)
        + "  vec2 uv = d.xz / (d.y + 0.35);\n"
        + "  float n = fbm(uv * vec2(1.3, 3.4) + vec2(u_skyTime * 0.01, 0.0));\n"
        + "  float cirrus = smoothstep(0.48, 0.78, n) * smoothstep(0.03, 0.35, d.y);\n"
        + "  vec3 cirrusCol = mix(mix(u_mid, vec3(1.0), 0.6), u_halo, pow(s, 3.0));\n"
        + "  col = mix(col, cirrusCol, cirrus * 0.5 * (1.0 - u_stars * 0.75));\n"
        // сонце (або місяць) та його ореоли
        + "  col += u_halo * pow(s, 4.0) * 0.16 * u_sunDisc;\n"
        + "  col += u_halo * pow(s, 60.0) * 0.35 * u_sunDisc;\n"
        + "  col += vec3(1.0, 0.97, 0.90) * smoothstep(0.9982, 0.9992, s) * 1.5 * min(u_sunDisc, 1.0);\n"
        + "  gl_FragColor = vec4(col, 1.0);\n"
        + "}\n";

    // ------------------------------------------------------------------ МОРЕ ХМАР
    public static final String SEA_VERT =
        "attribute vec3 a_position;\n"
            + "uniform mat4 u_projView;\n"
            + "uniform vec3 u_center;\n"
            + "uniform float u_radius;\n"
            + "varying vec3 v_world;\n"
            + "void main() {\n"
            + "  v_world = vec3(a_position.x * u_radius + u_center.x, u_center.y, a_position.y * u_radius + u_center.z);\n"
            + "  gl_Position = u_projView * vec4(v_world, 1.0);\n"
            + "}\n";

    public static final String SEA_FRAG = FRAG_PRECISION + NOISE
        + "varying vec3 v_world;\n"
        + "uniform vec3 u_eye;\n"
        + "uniform vec3 u_sunDir;\n"
        + "uniform vec3 u_fogColor;\n"
        + "uniform vec3 u_fogSun;\n"
        + "uniform vec3 u_seaLight;\n"
        + "uniform vec3 u_seaShadow;\n"
        + "uniform float u_seaTime;\n"
        + "uniform float u_seaFog;\n"
        + "void main() {\n"
        + "  vec2 p = v_world.xz * 0.011 + vec2(u_seaTime * 0.012, u_seaTime * 0.005);\n"
        + "  float n = fbm(p);\n"
        + "  float n2 = fbm(p * 2.7 - vec2(u_seaTime * 0.02, 0.0));\n"
        + "  float c = smoothstep(0.28, 0.72, n * 0.72 + n2 * 0.28);\n"
        + "  vec3 col = mix(u_seaShadow, u_seaLight, c);\n"
        + "  vec3 tv = v_world - u_eye;\n"
        + "  float d = length(tv);\n"
        + "  vec3 vd = tv / d;\n"
        + "  float s = pow(max(dot(vd, u_sunDir), 0.0), 5.0);\n"
        + "  col += vec3(1.0, 0.70, 0.45) * s * 0.16 * c;\n"
        + "  float f = 1.0 - exp(-d * u_seaFog);\n"
        + "  col = mix(col, mix(u_fogColor, u_fogSun, s), f);\n"
        + "  gl_FragColor = vec4(col, 1.0);\n"
        + "}\n";

    // ------------------------------------------------------------------ СВІТ (острови, дерева, руїни)
    public static final String WORLD_VERT =
        "attribute vec3 a_position;\n"
            + "attribute vec3 a_normal;\n"
            + "attribute vec4 a_color;\n"
            + "attribute vec2 a_fx;\n"
            + "uniform mat4 u_projView;\n"
            + "uniform vec3 u_camPos;\n"
            + "uniform float u_time;\n"
            + "uniform float u_wind;\n"
            + "uniform float u_grow;\n"
            + "uniform float u_fogDensity;\n"
            + "varying vec3 v_normal;\n"
            + "varying vec3 v_color;\n"
            + "varying vec3 v_view;\n"
            + "varying float v_fog;\n"
            + "varying float v_glow;\n"
            + "void main() {\n"
            + "  vec3 p = a_position;\n"
            // шар цвіту пробудження виростає із землі: a_fx.x у нього — висота вершини над основою
            + "  p.y -= (1.0 - u_grow) * a_fx.x;\n"
            + "  float sw = a_fx.x * (0.5 + u_wind);\n"
            + "  p.x += sin(u_time * 1.6 + p.x * 0.35 + p.z * 0.27) * 0.16 * sw;\n"
            + "  p.z += cos(u_time * 1.3 + p.x * 0.22 - p.z * 0.31) * 0.13 * sw;\n"
            + "  v_normal = a_normal;\n"
            + "  v_color = a_color.rgb;\n"
            + "  v_glow = a_fx.y;\n"
            + "  v_view = u_camPos - p;\n"
            + "  float d = length(v_view);\n"
            // туман густішає внизу, біля моря хмар
            + "  float low = 1.0 + clamp((10.0 - p.y) * 0.012, 0.0, 1.2);\n"
            + "  v_fog = 1.0 - exp(-d * u_fogDensity * low);\n"
            + "  gl_Position = u_projView * vec4(p, 1.0);\n"
            + "}\n";

    public static final String WORLD_FRAG = FRAG_PRECISION
        + "varying vec3 v_normal;\n"
        + "varying vec3 v_color;\n"
        + "varying vec3 v_view;\n"
        + "varying float v_fog;\n"
        + "varying float v_glow;\n"
        + "uniform vec3 u_sunDir;\n"
        + "uniform vec3 u_sunColor;\n"
        + "uniform vec3 u_skyAmb;\n"
        + "uniform vec3 u_groundAmb;\n"
        + "uniform vec3 u_fogColor;\n"
        + "uniform vec3 u_fogSun;\n"
        + "void main() {\n"
        + "  vec3 n = normalize(v_normal);\n"
        + "  vec3 v = normalize(v_view);\n"
        + "  float ndl = max(dot(n, u_sunDir), 0.0);\n"
        + "  vec3 light = mix(u_groundAmb, u_skyAmb, n.y * 0.5 + 0.5) + u_sunColor * ndl;\n"
        + "  vec3 col = v_color * light;\n"
        + "  float rim = pow(1.0 - max(dot(n, v), 0.0), 3.0);\n"
        + "  col += rim * u_sunColor * 0.14 * (0.3 + ndl);\n"
        + "  col = mix(col, v_color * 1.7 + vec3(0.15), v_glow);\n"
        + "  float s = pow(max(dot(-v, u_sunDir), 0.0), 6.0);\n"
        + "  col = mix(col, mix(u_fogColor, u_fogSun, s), v_fog);\n"
        + "  gl_FragColor = vec4(col, 1.0);\n"
        + "}\n";

    // ------------------------------------------------------------------ ХМАРИ
    public static final String CLOUD_VERT =
        "attribute vec3 a_position;\n"
            + "uniform mat4 u_projView;\n"
            + "uniform mat4 u_world;\n"
            + "uniform vec3 u_invScale;\n"
            + "uniform vec3 u_camPos;\n"
            + "uniform float u_fogDensity;\n"
            + "varying vec3 v_normal;\n"
            + "varying vec3 v_view;\n"
            + "varying float v_fog;\n"
            + "varying float v_dist;\n"
            + "void main() {\n"
            + "  vec4 wp = u_world * vec4(a_position, 1.0);\n"
            + "  v_normal = a_position * u_invScale;\n"
            + "  v_view = u_camPos - wp.xyz;\n"
            + "  v_dist = length(v_view);\n"
            + "  v_fog = 1.0 - exp(-v_dist * u_fogDensity);\n"
            + "  gl_Position = u_projView * wp;\n"
            + "}\n";

    /** М'яка хмара: прозорість спадає до країв сфери, тож контурів-"бульбашок" не видно. */
    public static final String CLOUD_FRAG = FRAG_PRECISION
        + "varying vec3 v_normal;\n"
        + "varying vec3 v_view;\n"
        + "varying float v_fog;\n"
        + "varying float v_dist;\n"
        + "uniform vec3 u_sunDir;\n"
        + "uniform vec3 u_light;\n"
        + "uniform vec3 u_shadow;\n"
        + "uniform vec3 u_fogColor;\n"
        + "uniform float u_alpha;\n"
        + "uniform float u_flash;\n"
        + "void main() {\n"
        + "  vec3 n = normalize(v_normal);\n"
        + "  vec3 v = normalize(v_view);\n"
        + "  float ndv = abs(dot(n, v));\n"
        + "  float a = u_alpha * smoothstep(0.05, 0.85, ndv) * smoothstep(0.6, 5.0, v_dist);\n"
        + "  float l = clamp(dot(n, u_sunDir) * 0.55 + 0.5 + n.y * 0.25, 0.0, 1.0);\n"
        + "  vec3 col = mix(u_shadow, u_light, l) + vec3(u_flash);\n"
        + "  float back = pow(max(dot(-v, u_sunDir), 0.0), 3.0);\n"
        + "  col += (1.0 - ndv) * back * vec3(1.0, 0.80, 0.60) * 0.7;\n"
        + "  col = mix(col, u_fogColor, v_fog * 0.85);\n"
        + "  gl_FragColor = vec4(col, a * (1.0 - v_fog * 0.6));\n"
        + "}\n";

    // ----------------------------------------------------------------- ПЛАЩ
    public static final String CAPE_VERT =
        "attribute vec3 a_position;\n"
            + "attribute vec3 a_normal;\n"
            + "attribute vec2 a_texCoord0;\n"
            + "uniform mat4 u_projView;\n"
            + "uniform mat4 u_world;\n"
            + "uniform vec3 u_camPos;\n"
            + "varying vec2 v_uv;\n"
            + "varying vec3 v_normal;\n"
            + "varying vec3 v_view;\n"
            + "void main() {\n"
            + "  vec4 wp = u_world * vec4(a_position, 1.0);\n"
            + "  v_normal = (u_world * vec4(a_normal, 0.0)).xyz;\n"
            + "  v_view = u_camPos - wp.xyz;\n"
            + "  v_uv = a_texCoord0;\n"
            + "  gl_Position = u_projView * wp;\n"
            + "}\n";

    public static final String CAPE_FRAG = FRAG_PRECISION
        + "varying vec2 v_uv;\n"
        + "varying vec3 v_normal;\n"
        + "varying vec3 v_view;\n"
        + "uniform vec3 u_sunDir;\n"
        + "uniform vec3 u_sunColor;\n"
        + "uniform vec3 u_skyAmb;\n"
        + "uniform vec3 u_capeColor;\n"
        + "uniform vec3 u_hemColor;\n"
        + "uniform float u_charge;\n"
        + "uniform float u_capeTime;\n"
        + "uniform float u_flash;\n"
        + "void main() {\n"
        + "  vec3 n = normalize(v_normal);\n"
        + "  vec3 v = normalize(v_view);\n"
        + "  if (dot(n, v) < 0.0) n = -n;\n"
        + "  float ndl = max(dot(n, u_sunDir), 0.0);\n"
        + "  vec3 base = mix(u_capeColor, u_hemColor, smoothstep(0.66, 1.0, v_uv.y));\n"
        + "  vec3 col = base * (u_skyAmb + u_sunColor * ndl);\n"
        + "  float rim = pow(1.0 - max(dot(n, v), 0.0), 3.0);\n"
        + "  col += rim * vec3(1.0, 0.62, 0.50) * 0.35;\n"
        // Світні ромби заряду: 5 штук уздовж хребта плаща, загоряються знизу догори.
        + "  float glow = 0.0;\n"
        + "  float outline = 0.0;\n"
        + "  for (int i = 0; i < 5; i++) {\n"
        + "    float fi = float(i);\n"
        + "    float cy = 0.82 - fi * 0.16;\n"
        + "    float d = abs(v_uv.x - 0.5) / 0.085 + abs(v_uv.y - cy) / 0.062;\n"
        + "    float lit = clamp(u_charge * 5.0 - fi, 0.0, 1.0);\n"
        + "    float shape = 1.0 - smoothstep(0.78, 1.0, d);\n"
        + "    float halo = (1.0 - smoothstep(0.8, 2.4, d)) * 0.30;\n"
        + "    float ring = (1.0 - smoothstep(0.9, 1.08, d)) * smoothstep(0.66, 0.84, d);\n"
        + "    glow += (shape + halo) * lit;\n"
        + "    outline += ring * (1.0 - lit);\n"
        + "  }\n"
        + "  vec3 glowColor = mix(vec3(0.30, 0.72, 1.0), vec3(1.0, 0.86, 0.45), u_charge);\n"
        + "  float pulse = 0.82 + 0.18 * sin(u_capeTime * 4.0);\n"
        + "  col += glowColor * glow * pulse * (1.5 + u_flash * 1.5);\n"
        + "  col += vec3(0.42, 0.44, 0.66) * outline * 0.45;\n"
        + "  col += glowColor * u_flash * 0.25;\n"
        + "  gl_FragColor = vec4(col, 1.0);\n"
        + "}\n";

    // ------------------------------------------------- ПЛОСКІ FX (хвиля, портал, кільця)
    public static final String FX_VERT =
        "attribute vec3 a_position;\n"
            + "attribute vec2 a_texCoord0;\n"
            + "uniform mat4 u_projView;\n"
            + "uniform mat4 u_world;\n"
            + "varying vec2 v_uv;\n"
            + "void main() {\n"
            + "  v_uv = a_texCoord0;\n"
            + "  gl_Position = u_projView * u_world * vec4(a_position, 1.0);\n"
            + "}\n";

    /** Розширювана світлова хвиля "Крику": кільце + шлейф, що згасає. */
    public static final String PULSE_FRAG = FRAG_PRECISION
        + "varying vec2 v_uv;\n"
        + "uniform float u_progress;\n"
        + "uniform vec4 u_color;\n"
        + "void main() {\n"
        + "  vec2 p = v_uv * 2.0 - 1.0;\n"
        + "  float r = length(p);\n"
        + "  float w = 0.006 + 0.03 * u_progress;\n"
        + "  float ring = 1.0 - smoothstep(0.0, w, abs(r - u_progress));\n"
        + "  float trail = smoothstep(u_progress - 0.22, u_progress, r) * step(r, u_progress) * 0.22;\n"
        + "  float fade = 1.0 - u_progress;\n"
        + "  float a = (ring + trail) * fade * fade;\n"
        + "  gl_FragColor = vec4(u_color.rgb, a * u_color.a);\n"
        + "}\n";

    /** Кільце вітру: обід із рухомими штрихами та легка плівка всередині. */
    public static final String RING_FRAG = FRAG_PRECISION
        + "varying vec2 v_uv;\n"
        + "uniform float u_fxTime;\n"
        + "uniform float u_flash;\n"
        + "uniform vec4 u_color;\n"
        + "void main() {\n"
        + "  vec2 p = v_uv * 2.0 - 1.0;\n"
        + "  float r = length(p);\n"
        + "  float a = atan(p.y, p.x);\n"
        + "  float band = 1.0 - smoothstep(0.0, 0.07, abs(r - 0.86));\n"
        + "  float halo = (1.0 - smoothstep(0.0, 0.14, abs(r - 0.86))) * 0.35;\n"
        + "  float dash = 0.6 + 0.4 * sin(a * 8.0 + u_fxTime * 3.0);\n"
        + "  float film = smoothstep(0.35, 0.86, r) * step(r, 0.86) * 0.12;\n"
        + "  float burst = u_flash * (1.0 - smoothstep(0.0, 1.0, r));\n"
        + "  float alpha = (band * dash + halo + film) * u_color.a + burst;\n"
        + "  gl_FragColor = vec4(u_color.rgb * (1.0 + u_flash), alpha);\n"
        + "}\n";

    /** Світловий портал: закручений вир усередині сяючого обода. */
    public static final String PORTAL_FRAG = FRAG_PRECISION
        + "varying vec2 v_uv;\n"
        + "uniform float u_fxTime;\n"
        + "uniform float u_open;\n"
        + "uniform vec3 u_tint;\n"
        + "void main() {\n"
        + "  vec2 p = v_uv * 2.0 - 1.0;\n"
        + "  float r = length(p);\n"
        + "  float a = atan(p.y, p.x);\n"
        + "  float swirl = sin(a * 5.0 + r * 9.0 - u_fxTime * 3.0) * 0.5 + 0.5;\n"
        + "  float swirl2 = sin(-a * 3.0 + r * 14.0 - u_fxTime * 2.0) * 0.5 + 0.5;\n"
        + "  float disc = 1.0 - smoothstep(0.62, 0.72, r);\n"
        + "  float rim = 1.0 - smoothstep(0.0, 0.09, abs(r - 0.72));\n"
        + "  float halo = (1.0 - smoothstep(0.72, 1.0, r)) * 0.35;\n"
        + "  vec3 core = mix(vec3(0.40, 0.72, 1.0), vec3(1.0, 0.95, 0.82), swirl * (1.0 - r));\n"
        + "  vec3 col = core * (0.30 + 0.70 * swirl * swirl2 + (1.0 - r) * 0.6) * disc;\n"
        + "  col += vec3(1.0, 0.88, 0.60) * rim * 1.5;\n"
        + "  col += vec3(1.0, 0.78, 0.62) * halo;\n"
        + "  float alpha = clamp(disc * 0.85 + rim + halo, 0.0, 1.0) * u_open;\n"
        + "  col *= u_tint;\n"
        + "  gl_FragColor = vec4(col, alpha);\n"
        + "}\n";

    // -------------------------------------------------- СВІТНІ БІЛБОРДИ (частинки)
    public static final String GLOW_VERT =
        "attribute vec3 a_position;\n"
            + "attribute vec4 a_color;\n"
            + "attribute vec2 a_texCoord0;\n"
            + "uniform mat4 u_projView;\n"
            + "varying vec4 v_color;\n"
            + "varying vec2 v_uv;\n"
            + "void main() {\n"
            + "  v_color = a_color;\n"
            + "  v_uv = a_texCoord0;\n"
            + "  gl_Position = u_projView * vec4(a_position, 1.0);\n"
            + "}\n";

    public static final String GLOW_FRAG = FRAG_PRECISION
        + "varying vec4 v_color;\n"
        + "varying vec2 v_uv;\n"
        + "void main() {\n"
        + "  float d = length(v_uv - 0.5) * 2.0;\n"
        + "  float a = max(1.0 - d, 0.0);\n"
        + "  a = a * a;\n"
        + "  vec3 col = v_color.rgb + vec3(a * a * 0.5);\n"
        + "  gl_FragColor = vec4(col, v_color.a * a);\n"
        + "}\n";

    // -------------------------------------------------- ПОСТ-ОБРОБКА
    public static final String POST_VERT =
        "attribute vec3 a_position;\n"
            + "attribute vec2 a_texCoord0;\n"
            + "varying vec2 v_uv;\n"
            + "void main() {\n"
            + "  v_uv = a_texCoord0;\n"
            + "  gl_Position = vec4(a_position.xy, 0.0, 1.0);\n"
            + "}\n";

    /** Виділення яскравих ділянок зі зменшенням роздільності. */
    public static final String BRIGHT_FRAG = FRAG_PRECISION
        + "varying vec2 v_uv;\n"
        + "uniform sampler2D u_texture;\n"
        + "uniform vec2 u_texel;\n"
        + "void main() {\n"
        + "  vec3 c = texture2D(u_texture, v_uv + u_texel * vec2(-1.0, -1.0)).rgb\n"
        + "         + texture2D(u_texture, v_uv + u_texel * vec2(1.0, -1.0)).rgb\n"
        + "         + texture2D(u_texture, v_uv + u_texel * vec2(-1.0, 1.0)).rgb\n"
        + "         + texture2D(u_texture, v_uv + u_texel * vec2(1.0, 1.0)).rgb;\n"
        + "  c *= 0.25;\n"
        + "  float l = dot(c, vec3(0.299, 0.587, 0.114));\n"
        + "  gl_FragColor = vec4(c * smoothstep(0.88, 1.0, l), 1.0);\n"
        + "}\n";

    public static final String BLUR_FRAG = FRAG_PRECISION
        + "varying vec2 v_uv;\n"
        + "uniform sampler2D u_texture;\n"
        + "uniform vec2 u_dir;\n"
        + "void main() {\n"
        + "  vec3 c = texture2D(u_texture, v_uv).rgb * 0.227027;\n"
        + "  c += texture2D(u_texture, v_uv + u_dir * 1.384615).rgb * 0.316216;\n"
        + "  c += texture2D(u_texture, v_uv - u_dir * 1.384615).rgb * 0.316216;\n"
        + "  c += texture2D(u_texture, v_uv + u_dir * 3.230769).rgb * 0.070270;\n"
        + "  c += texture2D(u_texture, v_uv - u_dir * 3.230769).rgb * 0.070270;\n"
        + "  gl_FragColor = vec4(c, 1.0);\n"
        + "}\n";

    /** Фінальний кадр: сцена + bloom, насиченість, контраст, віньєтка. */
    public static final String COMPOSITE_FRAG = FRAG_PRECISION
        + "varying vec2 v_uv;\n"
        + "uniform sampler2D u_texture;\n"
        + "uniform sampler2D u_bloom;\n"
        + "uniform float u_bloomStrength;\n"
        + "void main() {\n"
        + "  vec3 c = texture2D(u_texture, v_uv).rgb;\n"
        + "  c += texture2D(u_bloom, v_uv).rgb * u_bloomStrength;\n"
        + "  float l = dot(c, vec3(0.299, 0.587, 0.114));\n"
        + "  c = mix(vec3(l), c, 1.14);\n"
        + "  c = (c - 0.5) * 1.07 + 0.5;\n"
        + "  vec2 q = v_uv - 0.5;\n"
        + "  c *= 1.0 - dot(q, q) * 0.55;\n"
        + "  gl_FragColor = vec4(c, 1.0);\n"
        + "}\n";

    // -------------------------------------------------- ІСТОТИ (птахи, небесні скати)
    public static final String CREATURE_VERT =
        "attribute vec3 a_position;\n"
            + "attribute vec4 a_color;\n"
            + "uniform mat4 u_projView;\n"
            + "uniform vec3 u_camPos;\n"
            + "uniform float u_fogDensity;\n"
            + "varying vec4 v_color;\n"
            + "varying float v_fog;\n"
            + "void main() {\n"
            + "  v_color = a_color;\n"
            + "  v_fog = 1.0 - exp(-length(u_camPos - a_position) * u_fogDensity);\n"
            + "  gl_Position = u_projView * vec4(a_position, 1.0);\n"
            + "}\n";

    /** Альфа кольору вершини — частка власного світіння: 0 у птаха (його фарбує світло краю), ~0.75 у ската. */
    public static final String CREATURE_FRAG = FRAG_PRECISION
        + "varying vec4 v_color;\n"
        + "varying float v_fog;\n"
        + "uniform vec3 u_tint;\n"
        + "uniform vec3 u_fogColor;\n"
        + "void main() {\n"
        + "  vec3 col = mix(v_color.rgb * u_tint, v_color.rgb * 1.5, v_color.a);\n"
        + "  gl_FragColor = vec4(mix(col, u_fogColor, v_fog * (1.0 - 0.5 * v_color.a)), 1.0);\n"
        + "}\n";

    /**
     * Вода озер і річок. Брижі рахуються від u_origin — точки біля камери, кратної періоду хвиль (40 м):
     * так координати лишаються малими й не втрачають точність на телефонах.
     */
    public static final String WATER_VERT =
        "attribute vec3 a_position;\n"
            + "attribute vec4 a_color;\n"
            + "uniform mat4 u_projView;\n"
            + "uniform vec3 u_camPos;\n"
            + "uniform vec2 u_origin;\n"
            + "uniform float u_fogDensity;\n"
            + "varying vec4 v_color;\n"
            + "varying vec3 v_view;\n"
            + "varying vec2 v_uv;\n"
            + "varying float v_fog;\n"
            + "void main() {\n"
            + "  v_color = a_color;\n"
            + "  v_view = u_camPos - a_position;\n"
            + "  v_uv = a_position.xz - u_origin;\n"
            + "  v_fog = 1.0 - exp(-length(v_view) * u_fogDensity);\n"
            + "  gl_Position = u_projView * vec4(a_position, 1.0);\n"
            + "}\n";

    public static final String WATER_FRAG = FRAG_PRECISION
        + "varying vec4 v_color;\n"
        + "varying vec3 v_view;\n"
        + "varying vec2 v_uv;\n"
        + "varying float v_fog;\n"
        + "uniform vec3 u_fogColor;\n"
        + "uniform vec3 u_skyColor;\n"
        + "uniform vec3 u_sunColor;\n"
        + "uniform float u_time;\n"
        + "void main() {\n"
        + "  float up = clamp(normalize(v_view).y, 0.0, 1.0);\n"
        + "  float fres = pow(1.0 - up, 3.0);\n"
        // три хвилі з частотами, кратними 2*pi/40
        + "  float w = sin(v_uv.x * 0.47124 + v_uv.y * 0.15708 + u_time * 1.3)\n"
        + "    + sin(v_uv.y * 0.62832 - v_uv.x * 0.31416 - u_time * 1.1)\n"
        + "    + sin(v_uv.x * 0.78540 - v_uv.y * 1.09956 + u_time * 1.9);\n"
        // повільна велика хвиля вирішує, де брижі взагалі помітні: відблиски лягають плямами, а не рівною сіткою
        + "  float calm = 0.5 + 0.5 * sin(v_uv.x * 0.15708 - v_uv.y * 0.31416 + u_time * 0.35);\n"
        + "  vec3 col = mix(v_color.rgb * (0.94 + 0.05 * w), u_skyColor, 0.22 + 0.58 * fres);\n"
        + "  col += u_sunColor * smoothstep(2.1, 2.75, w) * calm * 0.45;\n"
        + "  col = mix(col, u_fogColor, v_fog);\n"
        + "  gl_FragColor = vec4(col, mix(0.80, 0.97, fres) * v_color.a);\n"
        + "}\n";

    /** Компілює шейдерну програму; кидає зрозумілий виняток із логом компіляції. */
    public static ShaderProgram compile(String name, String vertex, String fragment) {
        ShaderProgram program = new ShaderProgram(vertex, fragment);
        if (!program.isCompiled()) {
            String log = program.getLog();
            program.dispose();
            throw new GdxRuntimeException("Shader '" + name + "' failed to compile:\n" + log);
        }
        return program;
    }
}
