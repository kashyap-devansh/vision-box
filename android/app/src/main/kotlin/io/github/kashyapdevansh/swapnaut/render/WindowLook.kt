package io.github.kashyapdevansh.swapnaut.render

/* How a window looks (chosen by the user from drawings, 29 December 2026): the page in a rim of frosted glass; light in the
   page's own colours that rests at the corners and runs all the way round while you point at the window; separate pieces of
   glass below with the buttons and the page's name, plus and minus at the side, and a bar to grab.
   Everything is drawn on one curved sheet, measured in the page's pixels from the page's middle (q: x to the right, y down), so
   shapes stay round, sharp and smooth-edged however near they are. No depth buffer: from back to front. Colours come out
   multiplied by their opacity. A browser draws the same: that's how to try a change without a phone. */
object WindowLook {
    /** box: middle and half size, in pixels; scale: metres a pixel; bend: the sheet's radius; grow: 1, less while it appears. */
    const val SHEET = """#version 300 es
        layout(location = 0) in vec2 a; uniform mat4 m; uniform vec4 box; uniform float scale; uniform float bend; uniform float grow; out vec2 q;
        void main() { q = box.xy + a * box.zw; vec2 p = q * scale * grow; float t = p.x / bend;
          gl_Position = m * vec4(sin(t) * bend, -p.y, -cos(t) * bend, 1.); }"""

    /** How far outside a rectangle with round corners (inside: less than 0), and how much of a pixel is covered. */
    const val ROUND = """float away(vec2 p, vec2 r, float c) { vec2 d = abs(p) - r + c; return length(max(d, 0.)) + min(max(d.x, d.y), 0.) - c; }
        float cover(float d) { return clamp(.5 - d / max(fwidth(d), .0001), 0., 1.); }"""

    /** Behind the window (edge: how strong its light is, 1 as usual): its shadow, and a little of the page's light on the wall. */
    const val GLOW = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform vec2 area; uniform float corner; uniform float edge; uniform float show; out vec4 o;
        $ROUND
        void main() { float inside = away(q, area, corner); if (inside < -60.) { o = vec4(0.); return; }
          float d = max(inside, 0.); vec2 at = clamp(q / area * .5 + .5, .08, .92); at.y = 1. - at.y;
          vec3 c = vec3(0.); for (int i = 0; i < 9; i++) c += textureLod(t, at + (vec2(float(i % 3), float(i / 3)) - 1.) * .1, 7.).rgb / 9.;
          float l = exp(-d / 70.) * smoothstep(260., 60., d); float s = smoothstep(160., 0., max(away(q - vec2(0., 30.), area, corner), 0.)) * .5; c *= edge;
          o = vec4(c * l * .5, s) * show; }"""

    /** The glass and the light. t: the page; room: what's behind, tiny; ink: what's written on the pieces below. area: half the
     *  page. finger: the cursor, and how much it's there. awake: pointed at. spot: the button lit (middle, hot, push). grip: the
     *  grab bar lit. busy: loading, 0 to 1 once around. thick: how much the glass hides, and how much of the blurred room is on it. */
    const val GLASS = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform sampler2D ink; uniform sampler2D room; uniform vec2 size; uniform vec2 area; uniform vec3 finger;
        uniform float awake; uniform vec4 spot; uniform float grip; uniform float busy; uniform float edge; uniform vec2 thick; uniform float show; out vec4 o;
        $ROUND
        vec3 around(vec2 p) { vec2 at = clamp(p / area * .5 + .5, .08, .92); at.y = 1. - at.y; vec3 c = vec3(0.);
          for (int i = 0; i < 9; i++) c += textureLod(t, at + (vec2(float(i % 3), float(i / 3)) - 1.) * .16, 7.5).rgb / 9.;
          float m = max(max(c.r, c.g), max(c.b, .02)); return mix(vec3(1.), mix(vec3(m), c, 1.35) / m, .82); }
        vec3 frost(vec2 s) { vec3 c = vec3(0.); for (int i = 0; i < 9; i++) c += textureLod(room, s + (vec2(float(i % 3), float(i / 3)) - 1.) * vec2(.022, .045), 1.).rgb / 9.;
          return max(mix(vec3(dot(c, vec3(.3, .6, .1))), c, 1.5), 0.); }
        void main() {
          float d = away(q, area + 24., 60.); float page = away(q, area, 36.); float y = area.y + 84.;
          float name = away(q - vec2(48., y), vec2(262., 42.), 42.); float left = min(min(away(q - vec2(-318., y), vec2(90., 42.), 42.), length(q - vec2(366., y)) - 42.), length(vec2(abs(q.x) - 464., q.y - y)) - 42.);
          vec2 r = vec2(q.x - area.x - 92., abs(q.y) - 50.); float side = length(r) - 40.; float piece = min(min(name, left), side); float grab = away(q - vec2(0., area.y + 152.), vec2(120. + 12. * grip, 6.5 + 2. * grip), 6.5 + 2. * grip);
          float a = cover(d); float rim = cover(abs(d + 1.2) - 1.); float light = cover(abs(d + 2.2) - 2.); float b = cover(piece); float brim = cover(abs(piece + 1.3) - 1.1); float g = cover(grab) * (.8 + .2 * grip);
          float sign_ = max(cover(abs(r.y) - 2.8) * cover(abs(r.x) - 14.), q.y < 0. ? cover(abs(r.x) - 2.8) * cover(abs(r.y) - 14.) : 0.); float disc = cover(length(q - spot.xy) - 35.) * spot.z;
          vec4 w = texture(ink, vec2(q.x / 1020. + .5, (q.y - y) / 84. + .5));
          o = vec4(0.); if (page < -8. || (d > 80. && piece > 4. && grab > 4.)) return;
          float near = exp(-dot(q - finger.xy, q - finger.xy) / 26000.) * finger.z; vec3 s = around(q); vec3 f = a + b > 0. && thick.y > 0. ? frost(gl_FragCoord.xy / size) * thick.y : vec3(0.);
          vec2 e = abs(q) - area; float ends = smoothstep(-330., -30., e.x) * smoothstep(-250., -30., e.y); float lit = mix(.10 + .90 * ends, 1., awake);
          if (busy > 0.) lit = mix(lit * .5, 1.5, exp(-5. * fract(busy - atan(q.y / area.y, q.x / area.x) / 6.2832)));
          float high = clamp(.5 - q.y / area.y * .5, 0., 1.);
          vec3 c = f * .50 + vec3(.045, .045, .06) + .045 * high + s * exp(d / 13.) * .30 * lit * edge; c = mix(c, vec3(.42 + .30 * high), rim * .75); c = mix(c, s * 1.05 + .06, light * min(lit * edge, 1.)); c *= 1. - .35 * smoothstep(16., 0., page);
          float up = side < 6. ? clamp(.5 - r.y * sign(q.y) / 80., 0., 1.) : clamp(.5 - (q.y - y) / 84., 0., 1.);
          vec3 k = f * .46 + vec3(.055, .055, .072) + .06 * up + (vec3(.12) + s * .16) * near; k = mix(k, mix(k + .16, s * .85, spot.w), disc); k = mix(k, mix(vec3(.40 + .35 * up), s * 1.05, near), brim * .8);
          if (side < 1.) k = mix(k, vec3(1.), sign_); else if (max(abs(q.x) - 510., abs(q.y - y) - 42.) < 0.) k = k * (1. - w.a) + w.rgb;
          o = vec4(c, thick.x) * a; o += vec4(s * exp(-max(d, 0.) / 17.) * .40 * lit * lit * edge, 0.) * (1. - a) * smoothstep(80., 50., d); o = o * (1. - b) + vec4(k, max(thick.x, w.a)) * b; o = o * (1. - g) + vec4(vec3(.95), 1.) * g; o *= show; }"""

    /** The cinema's hall, all round you. Its light was worked out beforehand (docs: cinema/bake2.cpp): lamps: by its own lamps; upper, lower:
     *  by a white picture, red, green and blue for the left, middle and right third of its upper and lower half; tint: what colour things
     *  are; dist: how far (0.4 to 40 m, logarithmic). Here it takes on the colours the film has now (page: its smallest copies). wave: how far ahead each wave of light is, and how
     *  strong; reach: so far from the screen the film's light has come. */
    const val HALL_V = """#version 300 es
        layout(location = 0) in vec3 a; layout(location = 1) in vec2 c; uniform mat4 m; uniform sampler2D page; uniform float bright;
        out vec2 at; out vec3 where; flat out vec3 f0; flat out vec3 f1; flat out vec3 f2; flat out vec3 f3; flat out vec3 f4; flat out vec3 f5;
        vec3 part(float x, float y) { return pow(textureLod(page, vec2(x, y), 9.).rgb, vec3(2.2)) * bright; }
        void main() { at = c; where = a; f0 = part(1. / 6., .75); f1 = part(.5, .75); f2 = part(5. / 6., .75); f3 = part(1. / 6., .25); f4 = part(.5, .25); f5 = part(5. / 6., .25); gl_Position = m * vec4(a, 1.); }"""
    const val HALL = """#version 300 es
        precision highp float; in vec2 at; in vec3 where; flat in vec3 f0; flat in vec3 f1; flat in vec3 f2; flat in vec3 f3; flat in vec3 f4; flat in vec3 f5;
        uniform sampler2D page; uniform sampler2D lamps; uniform sampler2D upper; uniform sampler2D lower; uniform sampler2D tint; uniform sampler2D dist;
        uniform float lit; uniform vec2 wave[5]; uniform float reach; uniform float bright; uniform float time; uniform float show; out vec4 o;
        float some(vec3 p) { p = fract(p * vec3(.1031, .1030, .0973)); p += dot(p, p.yxz + 33.33); return fract((p.x + p.y) * p.z); }
        void main() { vec3 spot = normalize(where) * .4 * exp(texture(dist, at).r * 4.60517); float ahead = -spot.z; vec3 l = pow(texture(lamps, at).rgb, vec3(2.2)); vec3 u = pow(texture(upper, at).rgb, vec3(2.2)); vec3 d = pow(texture(lower, at).rgb, vec3(2.2));
          float w = lit; for (int i = 0; i < 5; i++) { float x = ahead - wave[i].x; w += wave[i].y * (x > 0. ? exp(-x * x * 1.1) : exp(x * .34)); }
          // (it comes from the screen: first it's there, last behind you)
          float far = length(spot - vec3(0., 0., -13.)); float come = smoothstep(reach, reach - 5., far);
          vec3 c = l * w + (u.r * f0 + u.g * f1 + u.b * f2 + d.r * f3 + d.g * f4 + d.b * f5) * texture(tint, at).rgb * 2.5 * come;
          // The projector's beam, from high behind you to the screen: a breath of it, and dust that drifts through
          if (bright > .01) { vec3 dir = normalize(where); float end = min(length(where), 13.); vec3 sum = vec3(0.);
            for (int i = 0; i < 9; i++) { float s = .7 + (float(i) + .5) * 1.3; if (s > end) break; vec3 p = dir * s; float k = (6. - p.z) / 19.; if (k < .06) continue;
              vec2 q = vec2(p.x, p.y - mix(5.2, 0., k)) / (k * vec2(8., 4.5)); float inside = smoothstep(1., .8, abs(q.x)) * smoothstep(1., .75, abs(q.y)); if (inside <= 0.) continue;
              vec3 light = pow(textureLod(page, q * .5 + .5, 6.).rgb, vec3(2.2));
              vec3 g = p * 7. + vec3(.05, .11, .03) * time * (1. + .3 * float(i)); vec3 id = floor(g); float n = some(id); vec3 mid = vec3(.3) + .4 * vec3(some(id + 7.), some(id + 19.), n);
              float speck = n > .955 ? smoothstep(.10, .0, length(fract(g) - mid)) * (.5 + .5 * sin(time * (1. + n * 2.) + n * 90.)) : 0.;
              sum += light * inside * (.0035 + .30 * speck) / (k * k + .12); }
            c += sum * bright * come; }
          // Bright places roll off softly instead of breaking off
          c = 1. - exp(-c * 1.15); c = pow(c, vec3(1. / 2.2));
          // (dark walls in 256 steps would show rings: a trace of noise hides them)
          c += (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(.06711056, .00583715)))) - .5) / 255.; o = vec4(max(c, 0.) * show, show); }"""
    /** The film's glow in the air around the screen: only added light. */
    const val HALO = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform vec2 area; uniform float show; out vec4 o;
        $ROUND
        void main() { float d = max(away(q, area, 4.), 0.); vec2 k = clamp(q / area, -1., 1.) * .5 + .5; vec3 c = textureLod(t, vec2(k.x, 1. - k.y), 7.).rgb;
          vec2 e = smoothstep(vec2(620., 520.), vec2(0.), max(abs(q) - area, 0.)); o = vec4(c * c * (.16 * exp(-d / 60.) + .07 * exp(-d / 240.)) * e.x * e.y * show, 0.); }"""

    /** The page itself, with round corners. lamp: 1, less for a window you don't use. ready: 0 until there's something to show. touched: where (x, y), how wide (z) and
     *  strong (w) the ripple is. */
    const val PAGE = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform vec2 area; uniform float corner; uniform float ready; uniform float show; uniform float lamp; uniform vec4 touched; out vec4 o;
        $ROUND
        void main() { float d = away(q, area, corner); vec2 at = q / area * .5 + .5; vec2 k = vec2(at.x, 1. - at.y);
          // Shown smaller than it was drawn it would be soft: four looks a dot at a finer copy (sharp, and still without flicker), and its edges a little stronger
          vec2 x = dFdx(k); vec2 y = dFdy(k);
          vec3 fine = (texture(t, k + x * .125 + y * .375, -1.3).rgb + texture(t, k - x * .125 - y * .375, -1.3).rgb + texture(t, k + x * .375 - y * .125, -1.3).rgb + texture(t, k - x * .375 + y * .125, -1.3).rgb) * .25; vec3 soft = texture(t, k, .9).rgb; vec3 c = mix(vec3(.05, .052, .07), clamp(fine + (fine - soft) * .3, 0., 1.), ready) * lamp;
          float r = length(q - touched.xy); c = mix(c, vec3(1.), smoothstep(16., 0., abs(r - touched.z)) * touched.w * .6);
          o = vec4(c, 1.) * cover(d) * show; }"""

    /** A card of the menu. card: middle and half size; tint: its colour; hot: pointed at; push: pressed; pic: how much of the
     *  picture t shows, and how dark its lower edge gets; fill: how much of it is painted with its colour (a card that's on). */
    const val CARD = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform sampler2D room; uniform vec2 size; uniform vec4 card; uniform float corner; uniform vec3 tint; uniform float hot; uniform float push; uniform float fill; uniform vec2 thick; uniform vec2 pic; uniform float show; out vec4 o;
        $ROUND
        void main() { vec2 p = q - card.xy; float d = away(p, card.zw, corner); float a = cover(d); vec2 n = p / card.zw * .5 + .5;
          vec4 back = vec4(tint * exp(-max(d, 0.) / 15.) * .75 * hot, smoothstep(44., 0., max(away(p - vec2(0., 14.), card.zw, corner), 0.)) * .42 * smoothstep(.15, 0., fill)) * smoothstep(60., 40., d);
          if (a <= 0.) { o = back * show; return; }
          vec3 f = vec3(0.); if (pic.x < 1. && thick.y > 0.) { for (int i = 0; i < 9; i++) f += textureLod(room, gl_FragCoord.xy / size + (vec2(float(i % 3), float(i / 3)) - 1.) * vec2(.022, .045), 1.).rgb / 9.; f = max(mix(vec3(dot(f, vec3(.3, .6, .1))), f, 1.5), 0.); }
          float up = 1. - n.y; vec3 c = f * .46 * thick.y + vec3(.055, .055, .072) + .06 * up + tint * .24 * clamp(1. - (n.x + n.y * .35) / .75, 0., 1.);
          c = mix(c, texture(t, vec2(n.x, 1. - n.y)).rgb * (1. - pic.y * .85 * smoothstep(.42, .95, n.y)), pic.x);
          c = mix(c, tint, fill);
          c = c + tint * .10 * hot + .12 * push; float rim = cover(abs(d + 1.3) - 1.1); float ring = cover(abs(d + 3.) - 2.6) * hot; c = mix(c, vec3(.36 + .38 * up), rim * .8); c = mix(c, tint * 1.05 + .05, ring);
          o = (vec4(c, mix(thick.x, 1., max(pic.x, fill))) * a + back * (1. - a)) * show; }"""

    /** The keyboard's board: dark, a little lighter above, a bright upper edge; the keys (t) light up softly round the finger. grip: the bar below, to take hold of it. */
    const val BOARD = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform vec2 area; uniform vec3 tint; uniform vec3 finger; uniform float grip; uniform float show; out vec4 o;
        $ROUND
        void main() { float d = away(q, area, 120.); float g = cover(away(q - vec2(0., area.y + 40.), vec2(150. + 20. * grip, 8. + 3. * grip), 8. + 3. * grip)) * (.75 + .25 * grip); float a = cover(d); float s = smoothstep(56., 0., max(d, 0.)) * .38; if (a <= 0.) { o = mix(vec4(0., 0., 0., s), vec4(vec3(.95), 1.), g) * show; return; }
          float n = q.y / area.y * .5 + .5; vec2 f = q - finger.xy; float r = dot(f, f); vec3 c = mix(vec3(.165, .176, .22), vec3(.085, .09, .115), smoothstep(0., .5, n)) + tint * .13 * exp(-r / 220000.) * finger.z;
          vec4 k = texture(t, q / area * .5 + .5); c = c * (1. - k.a) + k.rgb + tint * .42 * k.a * exp(-r / 42000.) * finger.z;
          float rim = cover(abs(d + 1.6) - 1.4); c = mix(c, vec3(.27 + .36 * smoothstep(.5, 0., n)), rim * .85); o = vec4(c, 1.) * a; o.a = max(o.a, s); o *= show; }"""

    /** What's written on the menu. card: the middle and half size of the drawing. */
    const val INK = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform vec4 card; uniform float show; out vec4 o;
        void main() { o = texture(t, (q - card.xy) / card.zw * .5 + .5, -.5) * show; }"""

    /** The name, written by light: from left to right each part comes out of a blur, rising a little; later a shine runs over it.
     *  time: seconds since the first letter; gone: how far it has dissolved again. */
    const val LOGO = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform vec4 card; uniform float show; uniform float time; uniform float gone; out vec4 o;
        vec4 soft(vec2 u, float l) { vec4 s = textureLod(t, u, l) * 2.; vec2 r = exp2(l) * .8 / vec2(textureSize(t, 0)); for (int i = 0; i < 8; i++) { float a = float(i) * .7854; s += textureLod(t, u + vec2(cos(a), sin(a)) * r, l); } return s / 10.; }
        void main() { vec2 u = (q - card.xy) / card.zw * .5 + .5; float x = (u.x - .14) / .72; float mine = time - x * 1.0;
          float k = clamp(mine / 1.0, 0., 1.); k = 1. - (1. - k) * (1. - k) * (1. - k); float blur = max((1. - k) * 5., gone * 4.5);
          vec4 ink = blur < .05 ? texture(t, u) : soft(u - vec2(0., (1. - k) * .07), blur); ink *= smoothstep(0., .45, mine);
          vec3 tint = mix(mix(vec3(.25, .55, 1.), vec3(.68, .42, 1.), smoothstep(0., .5, x)), vec3(1., .62, .34), smoothstep(.5, 1., x));
          float front = exp(-pow((mine - .38) / .30, 2.)); float run = (time - 2.5) * .9 - .1; float shine = exp(-pow((x + (u.y - .5) * .25 - run) / .075, 2.));
          float halo = soft(u, 4.6).r * (front * 1.5 + shine * 1.5 + .10 * smoothstep(0., 1., mine)) + soft(u, 3.).r * front * .8;
          vec3 c = ink.rgb * mix(vec3(.90, .92, .96), tint * 1.25, (1. - k) * .8) * (1. + shine * .25) + tint * halo;
          o = vec4(c, ink.a) * show; }"""

    /** The cursor: a ring that closes with your fingers and fills when they meet. near: 0 open to 1 together; down: 0 to 1. */
    const val RING = """#version 300 es
        precision highp float; in vec2 q; uniform vec2 at; uniform float near; uniform float down; uniform vec3 tint; uniform float big; uniform float show; out vec4 o;
        float cover(float d) { return clamp(.5 - d / max(fwidth(d), .0001), 0., 1.); }
        void main() { float r = length(q - at) / big; float w = mix(24., 13., near); float line = cover(abs(r - w) - 2.4); float seed = cover(r - mix(6., 13., down)); vec3 c = mix(vec3(1.), tint, seed); float k = max(line, seed);
          o = (vec4(c * k, k) + vec4(tint * exp(-max(r - w, 0.) / 9.) * (.2 * near + .4 * down), smoothstep(w + 14., w, r) * .4) * (1. - k)) * show; }"""
}
