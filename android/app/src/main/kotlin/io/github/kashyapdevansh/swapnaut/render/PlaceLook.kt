package io.github.kashyapdevansh.swapnaut.render

/* How a place looks (docs: places/). A real 360 picture and how far everything in it is (dist: 0.8 to 200 m, logarithmic), so each
   eye sees it from its own side and animals walk between the trees. By night and in a storm, whatever the weather was. */
internal object PlaceLook {
    const val COMMON = """const float PI = 3.14159265; uniform sampler2D pano; uniform sampler2D dist; uniform float time; uniform float flash; uniform vec3 bolt;
        vec2 spot(vec3 d) { return vec2(atan(d.x, -d.z) / (2. * PI) + .5, .5 - asin(clamp(d.y, -1., 1.)) / PI); }
        float away(vec2 u) { return .8 * exp(textureLod(dist, u, 0.).r * 5.5215); }
        float some(vec2 p) { vec3 q = fract(vec3(p.xyx) * .1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
        float soft(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3. - 2. * f); return mix(mix(some(i), some(i + vec2(1., 0.)), f.x), mix(some(i + vec2(0., 1.)), some(i + 1.), f.x), f.y); }
        // The picture's light as the night has it. The fog in it was white: now it's what the moon and the lightning shine through
        vec3 night(vec3 c, vec3 d, float r) { c = pow(c, vec3(2.2)); float l = dot(c, vec3(.3, .6, .1)); vec3 n = mix(vec3(l), c, .30) * vec3(.58, .82, 1.12); float f = 1. - exp(-r / 34.);
          float to = pow(max(dot(normalize(d.xz + 1e-4), bolt.xz), 0.), 4.); n *= mix(.030, .062, f) * (.35 + .65 * smoothstep(0., .5, l)); return n * (1. + flash * mix(2.2, 3.2 + 7.5 * to, f)); }
        vec3 shine(vec3 c) { c = c * (1. + c * .35) / (1. + c); return pow(c, vec3(1. / 2.2)); }"""

    /** Far off: the picture. eye: where this eye is, from the middle (m). */
    const val PLACE = """#version 300 es
        precision highp float; in vec2 v; $COMMON
        uniform mat3 to; uniform vec2 reach; uniform vec3 eye; uniform float fine; uniform float show; out vec4 o;
        void main() { vec3 d = normalize(to * vec3((v * 2. - 1.) * reach, -1.)); float r = away(spot(d)); vec3 p = eye + d * r; r = away(spot(normalize(p))); p = eye + d * r; vec3 e = normalize(p); vec2 u = spot(e);
          vec3 c = night(textureLod(pano, u, fine).rgb, e, r); o = vec4(shine(c * 2.3), 1.) * show; }"""

    /** What light there is, on everything that stands here. dark: how far the light gets, seen from where it comes (sun: into that picture);
     *  feet: x, height over the ground, z, how large, for the T. rex's two; haze: the same air before everything. */
    const val FIELD = """uniform vec3 eye; const vec3 L = vec3(-.5497, .6996, .4567);
        vec3 around(vec3 n, float dull) { vec2 u = spot(n); u.y = clamp(u.y, .02, .80); return night(textureLod(pano, u, dull).rgb, n, n.y > -.05 ? 90. : 6.); }
        // The branches' shadows, as they move
        float leaves(vec3 p) { vec2 q = p.xz - L.xz * (p.y / L.y); return .35 + .65 * smoothstep(.30, .62, soft(q * .33 + vec2(sin(time * .31), cos(time * .23)) * .22) * .65 + .35 * soft(q * 1.3 + time * .10)); }
        float haze(float r) { return 1. - exp(-pow(r / 40., 1.5)); }
        vec3 air(vec3 e) { vec2 u = spot(e); return night(textureLod(pano, vec2(u.x, clamp(u.y, .40, .485)), 6.5).rgb, e, 90.); }"""
    const val LIGHT = """$FIELD
        uniform mediump sampler2DShadow dark; uniform mat4 sun; uniform float show; uniform vec4 feet[2]; const vec3 MOON = vec3(.62, .84, 1.08) * .105; in vec4 mist; in vec3 amb; in vec4 way;
        // How much of the moon comes through, past the animals
        float past(vec3 p, float lift) { vec4 q = sun * vec4(p + L * lift, 1.); vec3 s = q.xyz; if (any(lessThan(s, vec3(0.))) || any(greaterThan(s, vec3(1.)))) return 1.; float a = some(floor(gl_FragCoord.xy)) * 6.283; vec2 k = vec2(cos(a), sin(a)) * .0042; vec2 h = vec2(-k.y, k.x) * .6; return (texture(dark, vec3(s.xy + k, s.z)) + texture(dark, vec3(s.xy - k, s.z)) + texture(dark, vec3(s.xy + h, s.z)) + texture(dark, vec3(s.xy - h, s.z))) * .25; }
        float shadow(vec3 p, float lift) { vec3 s = (sun * vec4(p + L * lift, 1.)).xyz; if (any(lessThan(s, vec3(0.))) || any(greaterThan(s, vec3(1.)))) return 1.; return texture(dark, s) * .5 + texture(dark, s + vec3(.0022, .0014, 0.)) * .5; }
        vec3 bolts() { return normalize(vec3(bolt.x * .8 - .25, .62, bolt.z * .8 + .35)); } vec3 white() { return vec3(.82, .93, 1.1) * flash * 1.0; }
        // Shine (GGX): a2: how dull, to the fourth; what light: how bright
        float glint(vec3 N, vec3 V, vec3 D, float a2, float nv) { vec3 H = normalize(D + V); float nh = max(dot(N, H), 0.); float g = nh * nh * (a2 - 1.) + 1.; float nl = max(dot(N, D), 0.); return min(a2 / (PI * g * g) * .25 / (max(nl, .05) + nv), 9.) * nl; }
        // A height, as the way a surface leans by it
        vec3 dented(vec3 N, vec3 p, float h) { vec3 a = dFdx(p); vec3 b = dFdy(p); vec3 r1 = cross(b, N); vec3 r2 = cross(N, a); float d = dot(a, r1); vec3 g = sign(d) * (dFdx(h) * r1 + dFdy(h) * r2); return normalize(abs(d) * N - g + N * 1e-9); }"""
    /** The ground, the trunks: a: where; n; u: the picture's place; t: ground: trail, how much of the great picture, how wet, how open. */
    const val SOLID_V = """#version 300 es
        layout(location = 0) in vec3 a; layout(location = 1) in vec3 n; layout(location = 2) in vec2 c; layout(location = 3) in vec4 t; uniform mat4 m; out vec3 at; out vec3 up; out vec2 uv; out vec4 own; out vec4 mist; out vec3 amb; out vec4 way; $COMMON
        $FIELD
        uniform vec4 prints[8]; uniform vec2 deep[8];
        // mist: the air before it, how much; amb: the forest's light; way: branches' shadow, creeping fog, is a print near
        void main() { at = a; up = n; uv = c / 1024.; own = t; float r = length(eye - a); mist = vec4(air(normalize(a)), haze(r)); amb = around(normalize(normalize(n) + vec3(0., .4, 0.)), 7.6); float near = 0.; for (int i = 0; i < 8; i++) if (deep[i].x > .01 && distance(a.xz, prints[i].xy) < 2.6 * deep[i].y) near = 1.;
          way = vec4(leaves(a), soft(a.xz * .23 + vec2(time * .10, 0.)) * soft(a.xz * .61 - time * .13), near, 0.); gl_Position = m * vec4(a, 1.); gl_Position.z = gl_Position.w - .4; }"""
    /** The ground: mud on the trail, wet needles beside it, further off the real forest's own floor. prints: x, z, which way, how long ago; deep: how
     *  hard, how large; waves: x, z, how long ago, how strong. Water stands in the hollows, and in the prints. */
    const val GROUND = """#version 300 es
        precision highp float; in vec3 at; in vec3 up; in vec2 uv; in vec4 own; $COMMON
        $LIGHT
        uniform sampler2D mud; uniform sampler2D mudN; uniform sampler2D floor_; uniform sampler2D floorN; uniform vec4 prints[8]; uniform vec2 deep[8]; uniform vec4 waves[4]; out vec4 o;
        // Three toes and the ball behind them, pressed in; a rim of mud round it
        float toe(vec2 q, vec2 a, vec2 b, float r) { vec2 d = b - a; float k = clamp(dot(q - a, d) / dot(d, d), 0., 1.); return length(q - a - d * k) - r * (1. - .45 * k); }
        float foot(vec2 q) { float d = min(toe(q, vec2(0., .02), vec2(0., .95), .23), min(toe(q, vec2(-.06, 0.), vec2(-.52, .70), .20), toe(q, vec2(.06, 0.), vec2(.52, .70), .20))); return min(d, length(q - vec2(0., -.12)) - .30); }
        void main() { vec3 view = eye - at; float r = length(view); vec3 V = view / r; vec3 e = normalize(at); vec2 g = at.xz * .42; vec2 g2 = mat2(.8, -.6, .6, .8) * at.xz * .30;
          vec4 a = texture(mud, g); vec4 an = texture(mudN, g); vec4 b = texture(floor_, g2); vec4 bn = texture(floorN, g2); float trail = smoothstep(.30, .70, own.r * 1.25 - .12 + (a.a - b.a) * .55); vec4 c4 = mix(b, a, trail); vec4 n4 = mix(bn, an, trail); vec3 c = pow(c4.rgb, vec3(2.2)); float h = c4.a; float dull = mix(.80, .62, trail) * mix(.7, 1.1, n4.b); float ao = n4.a * own.a;
          // The feet: where one stood
          float dent = 0.; float full = 0.; if (way.z > .001) for (int i = 0; i < 8; i++) { vec2 q = at.xz - prints[i].xy; float big = deep[i].y; if (deep[i].x < .01 || dot(q, q) > 3.2 * big * big) continue; float s = sin(prints[i].z); float k = cos(prints[i].z); q = vec2(q.x * k - q.y * s, q.x * s + q.y * k) / big; float d = foot(q) + (h - .5) * .10; float w = deep[i].x * smoothstep(0., .10, prints[i].w); dent -= w * (.075 * smoothstep(.05, -.10, d) - .035 * smoothstep(.0, .06, d) * smoothstep(.24, .07, d)) * big; full = max(full, w * smoothstep(-.02, -.12, d) * smoothstep(.5, 7., prints[i].w)); }
          vec3 N = normalize(up); vec2 lean = n4.rg * 2. - 1.; N = normalize(N + vec3(lean.x, 0., -lean.y) * mix(1.0, 1.35, trail) * smoothstep(34., 9., r)); if (dent != 0.) N = dented(N, at, dent * .9 + h * .010);
          c *= mix(.62, .50, trail) * (1. + dent * 2.2); float low = own.b + (.5 - h) * .40; float water = max(smoothstep(.50, .60, low) * step(.05, own.b), full * .85);
          float damp = max(smoothstep(.12, .5, low) * step(.02, own.b), trail * .7); c *= mix(1., .62, damp); dull = mix(dull, .33, damp * .8);
          // Rings: of the rain, and of the steps, wherever they came down
          vec2 rip = vec2(0.); if (water > .02 && r < 16.) { for (int i = 0; i < 2; i++) { vec2 q = at.xz * (3.1 + 1.7 * float(i)) + float(i) * 7.3; vec2 id = floor(q); float w = some(id); float t = fract(time * (.9 + .5 * w) + w * 9.); vec2 p = fract(q) - .5 - (vec2(some(id + 3.), some(id + 5.)) - .5) * .4; float l = length(p); float ring = sin((l - t * .5) * 46.) * smoothstep(.09, .0, abs(l - t * .5)) * (1. - t); rip += p / (l + .01) * ring * .22; }
            for (int i = 0; i < 4; i++) { if (waves[i].w < .004) continue; vec2 p = at.xz - waves[i].xy; float l = length(p); float t = waves[i].z; float ring = sin(l * 21. - t * 19.) * exp(-t * 1.5) * waves[i].w * exp(-abs(l - t * 1.6) * .20); rip += p / (l + .01) * ring * .5; rip += vec2(sin(at.x * 34. + t * 40.), cos(at.z * 31. - t * 37.)) * waves[i].w * exp(-t * 2.6) * .30; } }
          vec3 W = normalize(vec3(rip.x, 1., rip.y)); N = normalize(mix(N, W, water)); dull = mix(dull, .06, water); c = mix(c, c * .28, water);
          // Under a foot it's dark, the darker the nearer it is
          float under = 1.; for (int i = 0; i < 2; i++) { vec2 q = at.xz - feet[i].xz; under *= 1. - .80 * exp(-dot(q, q) / (.42 * feet[i].w * feet[i].w)) * exp(-max(feet[i].y, 0.) * 2.4); }
          float past_ = past(at, .02); float open = past_ * way.x; float sky = ao * under * (.60 + .40 * past_); vec3 light = amb * (.45 + .55 * max(dot(N, normalize(up)), 0.)) * 1.35 * sky + MOON * max(dot(N, L), 0.) * open * under; vec3 F = bolts(); light += white() * max(dot(N, F), 0.) * .55 * under;
          float nv = max(dot(N, V), .03); float a2 = pow(dull, 4.) + .0004; vec3 gloss = MOON * glint(N, V, L, a2, nv) * open * under + white() * glint(N, V, F, a2, nv) * .5 * under; vec3 R = reflect(-V, N); R.y = abs(R.y); float edge = pow(1. - nv, 5.); gloss += (water > .02 ? around(R, mix(6.5, 2.5, water)) : amb) * (mix(.02, .035, water) + mix(.16, .85, water) * edge * (1. - dull)) * (under * .8 + .2) * (.35 + .65 * past_);
          c = mix(vec3(dot(c, vec3(.3, .6, .1))), c, .55) * light * 1.5 + gloss;
          // Beside the trail and further off: the real floor, as it lay there (the shadows fall on it too)
          float w_ = smoothstep(.25, .75, own.g + (h - .5) * .5) * (1. - water); if (w_ > .01) { vec3 real = night(textureLod(pano, spot(e), .3).rgb, e, r) * (.42 + .58 * past_) * under * mix(.75, 1., own.a) * (.75 + .5 * h); c = mix(c, real, w_); }
          // Fog creeps over the ground
          c += vec3(.0075, .011, .015) * way.y * smoothstep(5., 22., r) * (1. + 9. * flash);
          if (r > 12.) c *= 1. - .35 * smoothstep(12., 30., r) * soft(at.xz * 1.1 + at.y); o = vec4(shine(mix(c, mist.rgb * mix(1., .62, smoothstep(-.06, .10, e.y)), mist.a) * 2.3), 1.) * show; }"""
    /** Bark, wet from the rain. High up a trunk goes over into the great picture's own. */
    const val BARK = """#version 300 es
        precision highp float; in vec3 at; in vec3 up; in vec2 uv; in vec4 own; $COMMON
        $LIGHT
        uniform sampler2D mud; uniform sampler2D mudN; out vec4 o;
        void main() { vec3 view = eye - at; float r = length(view); vec3 V = view / r; vec3 e = normalize(at); vec3 G = normalize(up); vec4 c4 = texture(mud, uv); vec4 n4 = texture(mudN, uv); vec3 T = normalize(cross(vec3(0., 1., 0.), G)); vec2 lean = n4.rg * 2. - 1.; vec3 N = normalize(G + (T * lean.x + vec3(0., lean.y, 0.)) * 1.2 * smoothstep(40., 10., r));
          float run = smoothstep(.45, .70, soft(vec2(atan(G.x, G.z) * 5., at.y * .5 - time * .05)) * .7 + .3 * c4.a); vec3 c = pow(c4.rgb, vec3(2.2)) * mix(.55, .32, run) * mix(1., .55, own.g); float dull = mix(.72, .34, run); float ao = n4.a * own.a; float open = past(at, .06) * way.x;
          vec3 light = amb * (.5 + .5 * max(dot(N, G), 0.)) * 1.2 * ao + MOON * max(dot(N, L), 0.) * open * ao; vec3 F = bolts(); light += white() * max(dot(N, F), 0.) * .6; float nv = max(dot(N, V), .03); float a2 = pow(dull, 4.) + .0006; vec3 gloss = MOON * glint(N, V, L, a2, nv) * open * ao + white() * glint(N, V, F, a2, nv) * .5; gloss += around(reflect(-V, N), 5.5) * (.02 + .35 * pow(1. - nv, 5.) * (1. - dull)) * ao;
          c = mix(vec3(dot(c, vec3(.3, .6, .1))), c, .5) * light * 1.5 + gloss; c = mix(c, mist.rgb, mist.a); if (own.r > 0.) c = mix(c, night(textureLod(pano, spot(e), .5).rgb, e, 60.), own.r); o = vec4(shine(c * 2.3), 1.) * show; }"""
    /** Ferns: put: where, turned; size: how large. They give way to a leg and come back slowly; the wind and each step shake them. */
    const val FERN_V = """#version 300 es
        layout(location = 0) in vec3 a; layout(location = 1) in vec3 n; layout(location = 2) in vec2 c; layout(location = 3) in vec4 t; layout(location = 4) in vec4 put; layout(location = 5) in vec2 size; uniform mat4 m; uniform vec4 press[6]; uniform vec4 waves[4]; out vec3 at; out vec3 up; out vec2 uv; out vec4 own; out vec4 mist; out vec3 amb; out vec4 way; $COMMON
        $FIELD
        void main() { float s = sin(put.w); float k = cos(put.w); vec3 p = a * size.x; p = vec3(p.x * k + p.z * s, p.y, -p.x * s + p.z * k); up = vec3(n.x * k + n.z * s, n.y, -n.x * s + n.z * k); float h = t.x * t.x * size.x; p.xz += vec2(sin(time * 1.3 + put.x * 3.), cos(time * 1.1 + put.z * 2.)) * .022 * h; p.y -= abs(sin(time * 5.3 + put.x * 17. + a.x * 9.)) * .012 * h;
          for (int i = 0; i < 4; i++) { float l = length(put.xz - waves[i].xy); p.xz += sin(waves[i].z * 38. + a.xz * 20.) * waves[i].w * exp(-waves[i].z * 4.) * exp(-l * .25) * .05 * h; }
          for (int i = 0; i < 6; i++) { vec2 d = put.xz + p.xz * .5 - press[i].xy; float l = length(d); float w = press[i].w * smoothstep(press[i].z, press[i].z * .25, l) * smoothstep(0., .35, t.x + .1); p.xz += d / (l + .05) * w * .55 * size.x * t.x; p.y *= 1. - .80 * w; }
          at = put.xyz + p; uv = c / 1024.; own = t; vec3 e = normalize(put.xyz); mist = vec4(air(e), haze(length(eye - at))); amb = around(normalize(up * (dot(up, eye - at) < 0. ? -1. : 1.) + vec3(0., .5, 0.)), 7.6); way = vec4(leaves(put.xyz), 0., 0., 0.); gl_Position = m * vec4(at, 1.); gl_Position.z = gl_Position.w - .4; }"""
    const val FERN = """#version 300 es
        precision highp float; in vec3 at; in vec3 up; in vec2 uv; in vec4 own; $COMMON
        $LIGHT
        uniform sampler2D mud; uniform sampler2D mudN; out vec4 o;
        void main() { vec4 c4 = texture(mud, uv); if (c4.a < .42) discard; vec3 view = eye - at; float r = length(view); vec3 V = view / r; vec3 e = normalize(at); vec3 N = normalize(up); if (dot(N, V) < 0.) N = -N; vec4 n4 = texture(mudN, uv); N = dented(N, at, (n4.r + n4.g) * .004); vec3 c = pow(c4.rgb, vec3(2.2)) * .55; float open = past(at, .05) * way.x; float ao = own.a;
          vec3 light = amb * 1.35 * ao + MOON * (max(dot(N, L), 0.) + .35 * max(dot(-N, L), 0.)) * open * ao; vec3 F = bolts(); light += white() * abs(dot(N, F)) * .6 * ao; float nv = max(dot(N, V), .03); float a2 = .055; vec3 gloss = (MOON * glint(N, V, L, a2, nv) * open + white() * glint(N, V, F, a2, nv) * .5) * ao + amb * (.02 + .3 * pow(1. - nv, 5.)) * ao;
          c = mix(vec3(dot(c, vec3(.3, .6, .1))), c, .5) * light * 1.5 + gloss; o = vec4(shine(mix(c, mist.rgb, mist.a) * 2.3), 1.) * show; }"""
    /** Rain: each drop a streak in the air, before and behind everything as it falls. */
    const val RAIN_V = """#version 300 es
        uniform mat4 m; uniform vec3 eye; uniform float time; uniform float flash; out float k; out vec2 q;
        float some(float n) { return fract(sin(n * 12.9898) * 43758.5453); }
        void main() { float id = float(gl_InstanceID); float a = some(id) * 6.2832; float r = .9 + 15. * pow(some(id + .37), .75); float v = 7.5 + 2.5 * some(id + .71); float y = 7. - mod(some(id + .13) * 9. + time * v, 9.); vec3 p = vec3(sin(a) * r, y, -cos(a) * r); p.x += (y - 2.) * .06; q = vec2(float(gl_VertexID & 1) * 2. - 1., float(gl_VertexID >> 1)); vec3 d = vec3(.06, 1., 0.); vec3 s = normalize(cross(d, eye - p)); float wide = .0011 + .00055 * r; vec3 w = p + s * q.x * wide + d * q.y * (.20 + .012 * r); k = (.27 + .5 * flash) * smoothstep(.9, 1.8, r) * (1. - .55 * r / 16.); gl_Position = m * vec4(w, 1.); gl_Position.z = gl_Position.w - .4; }"""
    const val RAIN = """#version 300 es
        precision highp float; in float k; in vec2 q; uniform float show; out vec4 o; void main() { float a = k * (1. - q.x * q.x) * smoothstep(0., .4, q.y) * smoothstep(1., .5, q.y); o = vec4(vec3(.42, .52, .62) * a, a * .30) * show; }"""
    /** What a foot throws up (kind 0), its breath in the cold air (1), and what hangs from its teeth (2). */
    const val BITS_V = """#version 300 es
        uniform mat4 m; uniform vec3 eye; uniform float time; uniform int kind; uniform vec4 prints[8]; uniform vec2 deep[8]; uniform float ys[8]; uniform float wet[8]; uniform vec3 mouth; uniform vec3 blow; uniform vec2 puff; uniform vec4 drool[3]; out float k; out vec2 q; out float w; out float far;
        float some(float n) { return fract(sin(n * 12.9898) * 43758.5453); }
        void main() { q = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2. - 1.; float id = float(gl_InstanceID); vec3 p; float s; k = 0.; w = 0.; vec3 tall = vec3(0., 1., 0.);
          if (kind == 0) { int i = gl_InstanceID / 22; float t = prints[i].w; float a = some(id) * 6.2832; float v = (.7 + 2.2 * some(id + .3)) * deep[i].x * mix(.8, 1.25, wet[i]); vec3 u = vec3(sin(a) * v * .8, 1.1 + 1.9 * some(id + .6) * deep[i].x, cos(a) * v * .8); p = vec3(prints[i].x, ys[i] + .05, prints[i].y) + vec3(sin(a), 0., cos(a)) * .34 * deep[i].y + u * t - vec3(0., 4.9 * t * t, 0.); s = (.008 + .022 * some(id + .9)) * deep[i].y; w = wet[i]; k = t < .9 && deep[i].y > 1.1 && p.y > ys[i] - .03 ? .9 : 0.; tall = normalize(u - vec3(0., 9.8 * t, 0.) + 1e-3); }
          else if (kind == 1) { float t = puff.x - id * .07; float l = some(id); p = mouth + blow * (.25 + 1.5 * (1. - exp(-max(t, 0.) * 1.8))) * (.5 + .7 * l) + vec3(some(id + .2) - .5, some(id + .4) * .5 - .1 + .25 * t, some(id + .6) - .5) * (.25 + .5 * t); s = .16 + .55 * max(t, 0.); k = t > 0. ? puff.y * .075 * smoothstep(0., .15, t) * exp(-t * 1.5) : 0.; }
          else { vec4 d = drool[gl_InstanceID]; p = d.xyz - vec3(0., d.w * .5, 0.); s = .0022; k = d.w > .01 ? .5 : 0.; }
          vec3 V = eye - p; far = length(V); V /= max(far, .001); vec3 side = normalize(cross(tall, V)); vec3 high = kind == 2 ? vec3(0., drool[min(gl_InstanceID, 2)].w * .5, 0.) : kind == 0 ? tall * s * 1.9 : cross(V, side) * s; vec3 at = p + side * q.x * s + high * q.y; k *= smoothstep(.35, .9, far); gl_Position = k > 0. ? m * vec4(at, 1.) : vec4(2., 2., 2., 1.); gl_Position.z = k > 0. ? gl_Position.w - .4 : 2.; }"""
    const val BITS = """#version 300 es
        precision highp float; in float k; in vec2 q; in float w; in float far; uniform highp int kind; uniform float show; uniform float flash; out vec4 o;
        void main() { float d = dot(q, q); if (kind == 0) { if (d > 1.) discard; vec3 c = mix(vec3(.050, .044, .040), vec3(.20, .25, .30), w); float a = k * mix(1., .55, w) * exp(-far * .03); o = vec4(c * (1. + 2. * flash) * a, a) * show; } else if (kind == 1) { float a = k * exp(-d * 2.6) * (1. - smoothstep(.6, 1., d)); o = vec4(vec3(.36, .43, .50) * (1. + 2. * flash) * a, a) * show; } else { float a = k * (1. - q.x * q.x); o = vec4(vec3(.45, .52, .58) * a, a * .5) * show; } }"""
    /** For looking into it: the way, where the feet are to go, where they stand. */
    const val LINE_V = """#version 300 es
        layout(location = 0) in vec3 a; layout(location = 1) in vec3 c; uniform mat4 m; out vec3 k; void main() { k = c; gl_Position = m * vec4(a, 1.); gl_Position.z = gl_Position.w - .4; gl_PointSize = 9.; }"""
    const val LINE = """#version 300 es
        precision mediump float; in vec3 k; out vec4 o; void main() { o = vec4(k, 1.); }"""

    /** An animal: bone: each one's three rows; put: where it stands and which way it looks; lo, size: how its points were packed. */
    const val BEAST_V = """#version 300 es
        layout(location = 0) in vec3 a; layout(location = 1) in vec3 n; layout(location = 2) in vec2 c; layout(location = 3) in uvec4 j; layout(location = 4) in vec4 w; layout(location = 5) in vec4 t;
        invariant gl_Position; uniform vec4 bone[72]; uniform mat4 m; uniform mat4 put; uniform vec3 lo; uniform vec3 size; out vec3 at; out vec3 up; out vec2 uv; out vec4 own; out vec3 raw; out vec3 bare; out mat3 spin; uniform vec4 life; uniform float sunny; out vec4 mist; out vec3 amb; out vec4 way; $COMMON
        $FIELD
        void main() { vec4 p = vec4(lo + a * size, 1.); raw = p.xyz; bare = n;
          // life: its lungs, nostrils, throat (0 to 1), and whether it's the T. rex
          if (life.w > .5) { vec3 b = p.xyz; float rib = smoothstep(-.6, .8, b.z) * smoothstep(3.3, 1.9, b.z) * smoothstep(2.2, 3.0, b.y); p.xyz += n * rib * life.x * .060; float neck = smoothstep(2.7, 3.4, b.z) * smoothstep(4.7, 4.1, b.z) * smoothstep(4.9, 4.2, b.y); p.xyz += n * neck * (life.z * .085 + life.x * .020); vec3 d = vec3(abs(b.x) - .20, b.y - 5.33, b.z - 5.72); p.xyz += vec3(sign(b.x), .5, 0.) * life.y * .030 * exp(-dot(d, d) * 90.); } vec4 x = vec4(0.); vec4 y = vec4(0.); vec4 z = vec4(0.); for (int i = 0; i < 4; i++) { int k = int(j[i]) * 3; x += bone[k] * w[i]; y += bone[k + 1] * w[i]; z += bone[k + 2] * w[i]; }
          vec4 q = put * vec4(dot(x, p), dot(y, p), dot(z, p), 1.); at = q.xyz; spin = mat3(put) * transpose(mat3(x.xyz, y.xyz, z.xyz)); up = spin * n; uv = c; own = t; mist = vec4(air(normalize(at)), haze(length(eye - at))); amb = around(normalize(normalize(up) + vec3(0., .18, 0.)), 7.6); way = vec4(leaves(at), 0., 0., 0.); gl_Position = m * q; if (sunny < .5) gl_Position.z = gl_Position.w - .4; }"""
    /** First only how near each part is, so of all the skin that lies one behind the other just the foremost is worked out. */
    const val BEAST_FIRST = """#version 300 es
        precision mediump float; out vec4 o; void main() { o = vec4(0.); }"""
    /** Wet skin in the storm. scales: the skin close by, laid on from three sides (see docs: places/scales.py). own: how much of the sky
     *  each point sees; in the mouth (alpha 1) its colour. It takes its light from the forest's own picture. Behind a nearer tree it isn't there. */
    const val BEAST = """#version 300 es
        precision highp float; in vec3 at; in vec3 up; in vec2 uv; in vec4 own; in vec3 raw; in vec3 bare; in mat3 spin; $COMMON
        $LIGHT
        uniform sampler2D skin; uniform sampler2D bump; uniform sampler2D scales; uniform vec4 eyes; uniform vec3 look; uniform float grain; uniform float wide; out vec4 o;
        vec3 lean; vec2 deep;
        // What the tile says here: lean: which way the skin leans (in the animal's own directions), deep: height, dullness
        void close(float k) { vec3 w = pow(abs(normalize(bare)), vec3(5.)); w /= w.x + w.y + w.z; vec3 p = raw * k * grain; float fine = log2(max(length(dFdx(p)), length(dFdy(p))) * 1024.) - .4; vec4 x = vec4(.5); vec4 y = x; vec4 z = x;
          // (mostly one side says it all)
          if (w.x > .06) x = textureLod(scales, p.zy, fine); if (w.y > .06) y = textureLod(scales, p.xz + .37, fine); if (w.z > .06) z = textureLod(scales, p.xy + .71, fine);
          vec3 a = vec3(0., x.g - .5, x.r - .5) * w.x; vec3 b = vec3(y.r - .5, 0., y.g - .5) * w.y; vec3 c = vec3(z.r - .5, z.g - .5, 0.) * w.z; lean = (a + b + c) * 2.; deep = x.ba * w.x + y.ba * w.y + z.ba * w.z; }
        void main() { vec3 view = eye - at; float r = length(view); vec3 V = view / r; vec3 e = normalize(at); vec2 u = spot(e);
          bool mouth = own.a > .5; float near = smoothstep(16., 3., r); vec3 G = normalize(up); if (mouth && dot(G, V) < 0.) G = -G; vec3 N = G; vec3 c; float ao; float dull; float wet;
          if (mouth) { bool tooth = own.g > own.r * .72; close(tooth ? 2.2 : 1.7); vec3 folds = lean; float pit = deep.x; close(8.); N = normalize(N + spin * (folds * (tooth ? .05 : .75) + lean * (tooth ? .06 : .38) * near)); c = pow(own.rgb, vec3(2.2)); float in_ = smoothstep(4.1, 5.75, raw.z); ao = mix(.14, tooth ? .95 : .72, in_) * (tooth ? 1. : .45 + .8 * pit);
            // (teeth: brown at the root and in streaks; flesh: blotched, with veins)
            float spots = soft(raw.xz * 34.) * .6 + soft(raw.yz * 90.) * .4; c *= tooth ? mix(vec3(.42, .27, .13), vec3(1.10, 1., .80), smoothstep(.30, .85, spots * .55 + own.g * .75)) : mix(vec3(.34, .22, .28), vec3(1., .72, .66), spots) * (.35 + .75 * deep.x) * (.4 + .7 * pit); dull = tooth ? .30 : mix(.10, .42, spots); wet = 1.; }
          else { vec3 px = dFdx(at); vec3 py = dFdy(at); vec2 tx = dFdx(uv); vec2 ty = dFdy(uv); vec3 b = texture(bump, uv).rgb * 2. - 1.; vec3 A = cross(py, N); vec3 B = cross(N, px); vec3 T = A * tx.x + B * ty.x; vec3 S = A * tx.y + B * ty.y; float k = inversesqrt(max(dot(T, T), dot(S, S)) + 1e-12); if (dot(cross(px, py), N) < 0.) k = -k;
            N = normalize(mat3(T * k, S * k, N) * vec3(b.xy * 1.2, b.z)); c = pow(texture(skin, uv).rgb, vec3(2.2)); ao = own.r;
            // Close by the scales: finer about the face
            float face = smoothstep(3.2, 4.4, raw.z); if (near < .01) { lean = vec3(0.); deep = vec2(.6, .6); } else close(mix(2.1, 3.6, face)); vec3 far_lean = lean; vec2 far_deep = deep; if (r < 6. && near >= .01) close(9.5); vec3 l = mix(vec3(0.), far_lean + (r < 6. ? lean * .45 * smoothstep(6., 1.5, r) : vec3(0.)), near); N = normalize(N + spin * l * .62);
            float cut = mix(.6, far_deep.x * (.75 + .5 * deep.x), near); c *= .42 + .95 * cut; ao *= mix(1., .45 + .75 * cut, near);
            // Rain runs down it: where it's wet it's darker and shines
            wet = smoothstep(.30, .75, soft(vec2(raw.x * 5. + raw.z * 7., raw.y * 1.7 + time * .11)) * .7 + .3 * soft(raw.xz * 21.)) * smoothstep(-.55, .5, G.y + .25); c *= mix(1., .58, wet); dull = mix(mix(.62, far_deep.y, near), .20, wet * .85); }
          // (its skin from within is the inside of its mouth)
          if (!mouth && !gl_FrontFacing) { c = vec3(.050, .014, .012); ao = .25; dull = .3; N = -G; G = -G; }
          c = mix(vec3(dot(c, vec3(.3, .6, .1))), c, mouth ? .9 : .66); float nv = max(dot(N, V), .02); ao = clamp(ao, .03, 1.);
          // Mud from the way, caked on its legs, thinner further up; dry above, wet below
          if (!mouth && wide > 1.) { float high = smoothstep(2.3, .15, raw.y + (soft(raw.xz * 5. + raw.y * 3.) - .5) * 1.5); float cake = smoothstep(.45, .75, high * .9 + (deep.x - .5) * .5 * near + (soft(raw.zy * 13.) - .5) * .3); c = mix(c, vec3(.052, .043, .034) * (.7 + .6 * soft(raw.xz * 40.)), cake * .85); dull = mix(dull, mix(.75, .38, smoothstep(.8, .2, raw.y)), cake); }
          // Its eye: a wet ball: dark round the edge, the iris with its threads, a slit that looks where it looks; the lid comes over it (look: aside, up, shut)
          float ball = 0.; if (!mouth && eyes.w > 0.) { vec3 q = vec3(abs(raw.x), raw.yz) - eyes.xyz; float d = length(q); if (d < eyes.w * 1.5) { float s = sign(raw.x); vec2 p = vec2(q.z, q.y) / eyes.w; float edge = 1.05 - look.z * 2.2; float open = smoothstep(edge + .05, edge - .05, p.y + p.x * .25) * smoothstep(-1.02, -.90, p.y + .15 * look.z); ball = smoothstep(1.02, .92, length(p)) * open; vec2 g = p - vec2(-s * look.x * .9, look.y * .5); float a = atan(g.y, g.x); float l = length(g); float iris = smoothstep(.80, .70, l); float slit = smoothstep(.10, .04, abs(g.x) - .03 + .26 * g.y * g.y) * smoothstep(.62, .50, abs(g.y)); vec3 i = mix(vec3(.30, .10, .018), vec3(.62, .33, .06), smoothstep(.7, .2, l)) * (.55 + .75 * soft(vec2(a * 9., l * 3.))); i *= 1. - .75 * smoothstep(.55, .80, l); i = mix(vec3(.030, .018, .014), i, iris) * (1. - .97 * slit); c = mix(c * (1. - .55 * smoothstep(1.35, 1.0, length(p)) * (1. - ball)), i * 1.6, ball); dull = mix(dull, .07, ball); N = normalize(mix(N, G, ball)); ao = mix(ao, .85, ball); } }
          // The light of the whole forest, and the moon through clouds and branches, past its own head and neck; what's in a fold gets less of both
          float open = smoothstep(.12, .62, ao) * shadow(at + G * .10, .16) * way.x; vec3 light = amb * (.62 + .38 * max(dot(N, G), 0.)) * (1. + .45 * (N.y - G.y)) * 1.35 * ao * (at.y < -.4 ? 1. - .35 * smoothstep(.2, -.8, G.y) : 1.) + MOON * max(dot(N, L), 0.) * open; vec3 F = bolts(); float lit = smoothstep(.12, .62, ao); light += white() * max(dot(N, F), 0.) * lit * .70;
          float a2 = dull * dull * dull * dull + .0006; vec3 gloss = MOON * glint(N, V, L, a2, nv) * open + white() * glint(N, V, F, a2, nv) * .5 * lit; float rim = pow(1. - nv, 5.); float mirror = (.035 + .50 * rim * (1. - dull)) * ao * ao; vec3 R = reflect(-V, N); gloss += around(R, 3.5 + 5. * dull) * mirror * (mouth ? 1.6 : 1. + 1.4 * ball) * smoothstep(-.6, .3, R.y + .4);
          c = c * light * 1.5 + gloss;
          // The mist behind it is brighter than it is: a dark shape, with light along its edge
          float f = mist.a; c = mix(c, mist.rgb * mix(1., .55, smoothstep(6., 14., r) * smoothstep(52., 26., r) * (1. - .5 * flash)), f); o = vec4(shine(c * 2.3), 1.) * show; }"""
}
