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
          // (under the page: nothing of it is seen)
          float page = away(q, area, 36.); o = vec4(0.); if (page < -12.) return;
          float d = away(q, area + 24., 60.); float y = area.y + 84.;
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

    /* The thin style (31 December 2026): as the user's terminal under Hyprland: no border; what's behind shows through, really blurred, letters and pictures solid. */
    /** The room's tiny picture, blurred: once along x, once along y (way: a step). */
    const val SOFTEN = """#version 300 es
        precision highp float; in vec2 v; uniform sampler2D t; uniform vec2 way; out vec4 o;
        void main() { vec3 c = texture(t, v).rgb * .1974; c += (texture(t, v + way * 1.4584).rgb + texture(t, v - way * 1.4584).rgb) * .2969; c += (texture(t, v + way * 3.4039).rgb + texture(t, v - way * 3.4039).rgb) * .0884; c += (texture(t, v + way * 5.3518).rgb + texture(t, v - way * 5.3518).rgb) * .0160; o = vec4(c, 1.); }"""
    /** A website into its texture. Its plain backgrounds were painted by WebPage.GLASS in their own colour with a share of magenta: that share, exactly as much red as blue,
     *  is taken out and is where one can see through; letters on it keep their smooth edges. Only next to other such points: a pink photo stays as it is. */
    const val KEYED = """#version 300 es
        #extension GL_OES_EGL_image_external_essl3 : require
        precision highp float; in vec2 v; uniform samplerExternalOES t; uniform mat4 uv; uniform vec2 dot_; out vec4 o;
        vec3 at(vec2 d) { return texture(t, (uv * vec4(v + d * dot_, 0., 1.)).xy).rgb; }
        float marked(vec2 d) { vec3 c = at(d); return step(abs(c.r - c.b), .0165) * step(.055, min(c.r, c.b) - c.g); }
        void main() { vec3 c = at(vec2(0.)); float k = min(c.r, c.b) - c.g; if (k < .012) { o = vec4(c, 1.); return; }
          float n = marked(vec2(1., 0.)) + marked(vec2(-1., 0.)) + marked(vec2(0., 1.)) + marked(vec2(0., -1.)) + marked(vec2(2., 2.)) + marked(vec2(-2., 2.)) + marked(vec2(2., -2.)) + marked(vec2(-2., -2.)) + marked(vec2(3., 0.)) + marked(vec2(-3., 0.));
          if (n < 2.5) { o = vec4(c, 1.); return; } k = min(k, .66); o = vec4(max(c - vec3(k, 0., k), 0.), 1. - k); }"""
    /** behind: what's there, blurred, as Hyprland does it (brightness .9, contrast .95, livelier colours, a little grain). pane: dark glass over it; thick.y: how much shows through.
     *  glow: the faint light on a shape's edge, at n (-1 to 1 across it, y down). */
    const val THIN = """float glow(vec2 n) { return mix(.15, .05, smoothstep(-1., .2, n.y)); }
        vec3 behind(sampler2D soft, vec2 s) { vec2 e = .5 / vec2(textureSize(soft, 0)); vec3 c = (textureLod(soft, s + e, 0.).rgb + textureLod(soft, s - e, 0.).rgb + textureLod(soft, s + vec2(e.x, -e.y), 0.).rgb + textureLod(soft, s + vec2(-e.x, e.y), 0.).rgb) * .25;
          c = max(mix(vec3(dot(c, vec3(.3, .59, .11))), c, 1.35), 0.) * .9; return clamp((c - .5) * .95 + .5 + (fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - .5) * .022, 0., 1.); }
        vec3 pane(sampler2D soft, vec2 s, vec2 thick, float up) { return mix(vec3(.094, .094, .118), behind(soft, s), min(thick.y + .06, 1.)) + .02 * up; }"""
    /** Below the page (which has no border): the bar to grab with its dot, and the seven round buttons, as far as they're out (tools): they come from the dot. pill: half as wide as
     *  a warning above the window, 0: none. While it loads a light runs round the page. Other uniforms as in GLASS. */
    const val SLIM = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D ink; uniform sampler2D room; uniform vec2 size; uniform vec2 area; uniform float tools; uniform float pill;
        uniform vec4 spot; uniform float grip; uniform float busy; uniform vec2 thick; uniform float show; out vec4 o;
        $ROUND
        $THIN
        void main() { float page = away(q, area, 48.); o = vec4(0.); if (page < -12.) return; float low = area.y + 50. + 130. * tools; vec2 at = vec2(-160., low); float on_ = spot.z * step(length(spot.xy - at), 8.);
          float grab = away(q - vec2(60., low), vec2(134. + 10. * grip, 6. + 2. * grip), 6. + 2. * grip); float bead = length(q - at) - 11. - 6. * on_; if (grip < -1.) bead = 100.;
          float x = clamp(floor(q.x / 123. + .5), -3., 3.) * 123.; float t = clamp(tools * 1.6 - .6 * abs(x + 160.) / 529., 0., 1.); float z = mix(.55, 1., t); float hot = spot.z * step(length(spot.xy - vec2(x, area.y + 96.)), 3.);
          vec2 p = (q - vec2(x, area.y + 96. - 34. * (1. - t))) / z / (1. + .06 * hot - .07 * hot * spot.w); float d = length(p) - 50.; vec2 n = vec2(q.x, q.y + area.y + 72.); float name = pill > 0. ? away(n, vec2(pill, 38.), 38.) : 1000.;
          float b = cover(d) * t; float rim = cover(abs(d + 1.) - .9); float c = cover(name); float g = max(cover(grab) * (.72 + .28 * clamp(grip, 0., 1.)), cover(bead) * (.72 + .28 * max(on_, tools))); float run = busy > 0. ? cover(abs(page - 1.5) - 1.6) : 0.;
          vec4 w = texture(ink, vec2((x + clamp(p.x, -58., 58.)) / 900. + .5, (clamp(p.y, -51., 51.) + 52.) / 180.)); vec4 w2 = texture(ink, vec2(q.x / 900. + .5, (clamp(n.y, -37., 37.) + 142.) / 180.));
          o = vec4(0.); if (page < -8. || (page > 6. && d > 30. && name > 4. && min(grab, bead) > 14.)) return; vec2 look = gl_FragCoord.xy / size;
          o.a = max(smoothstep(24., 0., max(length(p - vec2(0., 6.)) - 50., 0.)) * .20 * t, smoothstep(13., 0., max(min(grab, bead) - 1., 0.)) * .30 * step(-1., grip)) * step(0., page);
          if (run > 0.) { float l = run * exp(-5. * fract(busy - atan(q.y / area.y, q.x / area.x) / 6.2832)); o = o * (1. - l) + l; }
          if (c > 0.) { vec3 k = pane(room, look, thick, 0.) * (1. - w2.a) + w2.rgb; o = o * (1. - c) + vec4(k, 1.) * c; }
          if (b > 0.) { vec3 k = mix(pane(room, look, thick, .5 - p.y / 100.), vec3(.95), hot * .96); k = mix(k, vec3(1.), rim * glow(p / 50.)); k = k * (1. - w.a) + mix(w.rgb, vec3(.11, .11, .13) * w.a, hot); o = o * (1. - b) + vec4(k, 1.) * b; }
          o = o * (1. - g) + vec4(vec3(.97), 1.) * g; o *= show; }"""
    /** A card. Uniforms as in CARD; pointed at, the glass gets lighter; tint is only seen where it's filled. */
    const val SLAB = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform sampler2D room; uniform vec2 size; uniform vec4 card; uniform float corner; uniform vec3 tint; uniform float hot; uniform float push; uniform float fill; uniform vec2 thick; uniform vec2 pic; uniform float show; out vec4 o;
        $ROUND
        $THIN
        void main() { vec2 p = q - card.xy; float d = away(p, card.zw, corner); float a = cover(d); vec2 n = p / card.zw;
          vec4 back = vec4(0., 0., 0., smoothstep(44., 0., max(away(p - vec2(0., 14.), card.zw, corner), 0.)) * .26 * (1. - .6 * fill) * smoothstep(60., 40., d)); if (a <= 0.) { o = back * show; return; }
          float solid = max(pic.x, fill); vec3 c = solid < 1. ? pane(room, gl_FragCoord.xy / size, thick, .5 - .5 * n.y) : vec3(0.);
          if (pic.x > 0.) { vec4 seen = texture(t, vec2(n.x * .5 + .5, .5 - n.y * .5)); c = mix(c, seen.rgb / max(seen.a, .3) * (1. - pic.y * .80 * smoothstep(.42, .95, n.y * .5 + .5)), pic.x); }
          float on = (.24 * hot + .18 * push) * (1. - .65 * pic.x); c = mix(mix(c, tint, fill), vec3(1.), on); float rim = cover(abs(d + 1.2) - 1.1) * max(glow(n), .30 * hot) * (1. - .7 * fill); c = mix(c, vec3(1.), rim);
          o = (vec4(c, max(max(thick.x, solid), max(on, rim))) * a + back * (1. - a)) * show; }"""
    /** The keyboard's board. Uniforms as in BOARD. */
    const val SLATE = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform sampler2D room; uniform vec2 size; uniform vec2 thick; uniform vec2 area; uniform vec3 finger; uniform float grip; uniform float show; out vec4 o;
        $ROUND
        $THIN
        void main() { float d = away(q, area, 120.); float g = cover(away(q - vec2(0., area.y + 40.), vec2(150. + 20. * grip, 6.5 + 3. * grip), 6.5 + 3. * grip)) * (.82 + .18 * grip); float a = cover(d); float s = smoothstep(56., 0., max(d, 0.)) * .26; if (a <= 0.) { o = mix(vec4(0., 0., 0., s), vec4(vec3(.97), 1.), g) * show; return; }
          vec2 f = q - finger.xy; float r = dot(f, f); vec3 c = pane(room, gl_FragCoord.xy / size, thick, .5 - .5 * q.y / area.y) + .05 * exp(-r / 160000.) * finger.z;
          vec4 k = texture(t, q / area * .5 + .5); c = c * (1. - k.a) + k.rgb + .22 * k.a * exp(-r / 36000.) * finger.z; float rim = cover(abs(d + 1.4) - 1.2) * glow(q / area); c = mix(c, vec3(1.), rim);
          o = vec4(c, max(max(thick.x, k.a), rim)) * a; o.a = max(o.a, s); o *= show; }"""

    /** The cinema's hall, all round you. Its light was worked out beforehand (docs: cinema/bake2.cpp): lamps: by its own lamps; upper, lower:
     *  by a white picture, red, green and blue for the left, middle and right third of its upper and lower half; tint: what colour things
     *  are; dist: how far (0.4 to 40 m, logarithmic). Here it takes on the colours the film has now (page: its smallest copies). wave: how far ahead each wave of light is, and how
     *  strong; reach: so far from the screen the film's light has come. seat: where you sit, from the usual place; flip: 1 for the hall mirrored. */
    const val HALL_V = """#version 300 es
        layout(location = 0) in vec3 a; layout(location = 1) in vec2 c; uniform mat4 m; uniform sampler2D page; uniform float bright; uniform float warm;
        out vec2 at; out vec3 where; flat out vec3 f0; flat out vec3 f1; flat out vec3 f2; flat out vec3 f3; flat out vec3 f4; flat out vec3 f5;
        vec3 part(float x, float y) { vec3 p = pow(textureLod(page, vec2(x, y), 9.).rgb, vec3(2.2)); return mix(p, vec3(.75, .60, .41), warm) * bright; }
        void main() { at = c; where = a; f0 = part(1. / 6., .75); f1 = part(.5, .75); f2 = part(5. / 6., .75); f3 = part(1. / 6., .25); f4 = part(.5, .25); f5 = part(5. / 6., .25); gl_Position = m * vec4(a, 1.); }"""
    const val HALL = """#version 300 es
        precision highp float; in vec2 at; in vec3 where; flat in vec3 f0; flat in vec3 f1; flat in vec3 f2; flat in vec3 f3; flat in vec3 f4; flat in vec3 f5;
        uniform sampler2D page; uniform sampler2D lamps; uniform sampler2D upper; uniform sampler2D lower; uniform sampler2D tint; uniform sampler2D dist; uniform sampler2D fine;
        uniform float edge; uniform vec3 ember; uniform float exits; uniform vec3 seat; uniform float flip; uniform float lit; uniform vec2 wave[5]; uniform float reach; uniform float bright; uniform float dust; uniform float time; uniform vec4 beam; uniform float climb; uniform float tops[8]; uniform vec4 spark; uniform float swarm; uniform vec4 film; uniform float show; out vec4 o;
        float some(vec3 p) { p = fract(p * vec3(.1031, .1030, .0973)); p += dot(p, p.yxz + 33.33); return fract((p.x + p.y) * p.z); }
        void main() { vec3 spot = normalize(where) * .4 * exp(texture(dist, at).r * 4.60517); vec3 in_hall = spot + seat; float ahead = -in_hall.z;
          // (what the film covers needs no light: a third of the work. film: half its width and height, its distance, 0: draw all (the distances are stored in steps of 2 %); how far from its middle it's there, see lands)
          if (film.z > 0. && abs(length(in_hall.xz) - film.z) < .03 * film.z && abs(in_hall.y) < film.y - .3 && abs(atan(in_hall.x, ahead)) * film.z < film.x - .3 && length(vec2(atan(in_hall.x, ahead) * film.z / film.x, in_hall.y / film.y * .8)) < film.w) { o = vec4(0., 0., 0., 1.) * show; return; }
          vec3 l = pow(texture(lamps, at).rgb, vec3(2.2)); vec3 u = pow(texture(upper, at).rgb, vec3(2.2)); vec3 d = pow(texture(lower, at).rgb, vec3(2.2)); if (flip > .5) { u = u.bgr; d = d.bgr; }
          float w = lit; for (int i = 0; i < 5; i++) { float x = ahead - wave[i].x; w += wave[i].y * (x > 0. ? exp(-x * x * 1.1) : exp(x * .34)); }
          // (it comes from the screen: first it's there, last behind you)
          float far = length(in_hall - vec3(0., 0., -13.)); float come = smoothstep(reach, reach - 5., far);
          // (the giant hall's lines of light: each pair lit so far up; what's beside them follows softly. Its measures: docs, cinema/big.cpp)
          if (climb > .5) { float foot = .7 - .4167 * clamp(ahead, -4.8, 15.6); float up = (in_hall.y + 1.22 - foot) / (9.6 - foot); float k = clamp((ahead + 3.7) / 3.2, 0., 6.99); int i = int(k); float t1 = mix(tops[i], tops[i + 1], smoothstep(.2, .8, fract(k))); float t2 = tops[int(k + .5)];
            float bulb = smoothstep(.55, .85, min(l.r, min(l.g, l.b))); w *= mix(smoothstep(t1 + .30, t1 - .30, up) * smoothstep(0., .3, t1), smoothstep(t2 + .012, t2 - .012, up), bulb); }
          // (lamps that fall are out behind you first, and get redder; the signs over the doors stay on)
          vec3 c = l * ember * (w * mix(.22, 1., smoothstep(edge - 2.5, edge + 2.5, ahead))) + l * step(2.2 * l.r, l.g) * exits + (u.r * f0 + u.g * f1 + u.b * f2 + d.r * f3 + d.g * f4 + d.b * f5) * texture(tint, at).rgb * 2.5 * come;
          // (the biggest hall's opening: a spark that lights what it passes, then the light of all those round you: as soft as its lamps, but these are off)
          if (spark.w + swarm > 0.) { vec3 to = in_hall - spark.xyz; vec3 warm_ = vec3(1., .78, .52); c += texture(tint, at).rgb * warm_ * spark.w * (.12 + min(dot(l, vec3(1.4)), 1.)) / (1. + dot(to, to) * .20) + l * warm_ * swarm * (1. - smoothstep(.45, .7, min(l.r, min(l.g, l.b)))); }
          // Leather, wood, cloth: finer than the light (docs: cinema/detail.cpp)
          float grain = texture(fine, at, -.8).g; c *= grain * grain * 3.;
          // The projector's beam, from high behind you to the screen: a breath of it, and dust that drifts through
          if (bright * dust > .01) { vec3 dir = normalize(where); float end = min(length(where), beam.x); int steps = beam.x > 25. ? 5 : 9; float gap = beam.x / float(steps + 1); vec3 sum = vec3(0.); // (the largest screen leaves less time for it)
            for (int i = 0; i < steps; i++) { float s = .7 + (float(i) + .5) * gap; if (s > end) break; vec3 p = dir * s + seat; float k = (6. - p.z) / (6. + beam.x); if (k < .06) continue;
              vec2 q = vec2(p.x, p.y - mix(beam.w, 0., k)) / (k * beam.yz); float inside = smoothstep(1., .8, abs(q.x)) * smoothstep(1., .75, abs(q.y)); if (inside <= 0.) continue;
              vec3 light = pow(textureLod(page, q * .5 + .5, 6.).rgb, vec3(2.2));
              vec3 g = p * 7. + vec3(.05, .11, .03) * time * (1. + .3 * float(i)); vec3 id = floor(g); float n = some(id);
              float speck = 0.; if (n > .955) { vec3 mid = vec3(.3) + .4 * vec3(some(id + 7.), some(id + 19.), n); speck = smoothstep(.10, .0, length(fract(g) - mid)) * (.5 + .5 * sin(time * (1. + n * 2.) + n * 90.)); }
              sum += light * inside * (.0035 + .30 * speck) / (k * k + .12); }
            c += sum * (9. / float(steps)) * bright * come * dust; }
          // Bright places roll off softly instead of breaking off
          c = 1. - exp(-c * 1.15); c = pow(c, vec3(1. / 2.2));
          // (dark walls in 256 steps would show rings: a trace of noise hides them)
          c += (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(.06711056, .00583715)))) - .5) / 255.; o = vec4(max(c, 0.) * show, show); }"""
    /** Shared by the pieces and the film they build: any number for the n-th piece, and when (s) the piece at g (-1 to 1) lands: from the middle to the edges, a little mixed. */
    const val PIECES = """float some(float n, float k) { uint x = uint(n) * 1664525u + uint(k) * 1013904223u + 12345u; x ^= x >> 15; x *= 2246822519u; x ^= x >> 13; x *= 3266489917u; x ^= x >> 16; return float(x >> 8) / 16777216.; }
        float lands(float n, vec2 g, float first, float last) { return mix(first, last, pow(clamp(.40 * some(n, 6.) + .60 * min(length(g * vec2(1., .8)) / 1.28, 1.), 0., 1.), .85)); }"""
    /** The gathering, the biggest hall's opening (see Cinema): all of it is round you. 128 x 72 lights, each a piece of the film: they burst out just before you and are a galaxy with you
     *  in it; they open into panes of glass and close into a ball round you, the film on its inside; and it breaks open: past you, left, right and over your head, they fly to the front
     *  and land where they belong. After them the spark; what falls off it; what falls into its middle before the burst; embers at the end. All worked out here from the time: now; when: the burst,
     *  the spark stopped, the first and the last land (s after the spark set out). film: half the screen's width and height, and how far it is; flat_: 1 / the view's tangents. Metres from
     *  the usual seat. solid: 1 the panes (they hide each other), 0 the lights. dist: the hall's own distances, so seats hide what's behind them; flip: -1 for the hall mirrored. */
    const val SWARM_V = """#version 300 es
        precision highp float; uniform mat4 m; uniform vec3 seat; uniform vec2 flat_; uniform vec3 film; uniform float now; uniform vec4 when; uniform vec4 spark; uniform sampler2D dist; uniform float flip; uniform float solid;
        out vec2 q; out vec2 at; flat out vec4 tone; flat out vec4 pane; flat out vec3 slant;
        $PIECES
        const float PI = 3.14159265; const float BALL = 5.6;
        // (its middle: a little before you. User: round your own head you can't see what happens; 4.8 m ahead you aren't in it)
        const vec3 HEART = vec3(0., .10, -2.3);
        // (a disc with three arms, tilted, just below your eyes: some of it an arm's length away; a third all round, above and below. It overshoots, and turns, the inside faster)
        vec3 galaxy(float n, float t) { float s = max(t - when.x, 0.); float x = clamp(s / (1.1 + .8 * some(n, 1.)), 0., 1.) - 1.; float b = 1. + 2.6 * x * x * x + 1.6 * x * x; vec3 p; float kind = some(n, 3.);
          if (kind < .66) { float far = pow(some(n, 1.), 1.35); float r = .45 + 14. * far; float a = floor(some(n, 2.) * 3.) * 2.0944 + 2.6 * log(r) + (some(n, 4.) + some(n, 5.) - 1.) * (1.15 - .035 * r) - (.30 * s + .05 * s * s) * (2.2 / (1. + .22 * r));
            vec2 d = r * vec2(cos(a), sin(a)); float thick = (some(n, 7.) + some(n, 8.) - 1.) * (.35 + .11 * r); p = vec3(d.x, -.25 + thick * .8 + .16 * d.x - .42 * d.y, d.y * .92); }
          else { float h = 2. * some(n, 2.) - 1.; float a = 2. * PI * some(n, 4.) - .16 * s; float r = 1.5 + 9. * some(n, 5.); float k = sqrt(1. - h * h); p = r * vec3(k * cos(a), h, k * sin(a)); }
          return HEART + p * b; }
        float closed(float n, float t) { float x = clamp((t - when.x - 2.35 - .55 * some(n, 9.)) / 1.15, 0., 1.); return x * x * (3. - 2. * x); }
        float gone(float n, vec2 g, float t) { float x = clamp((t - lands(n, g, when.z, when.w)) / 1.75 + 1., 0., 1.); return x * x * (3. - 2. * x); }
        // (the ball breathes with the drums)
        float beat(float t) { float x = t - when.x - 4.124; return x < 0. ? 0. : exp(-x * 3.2) + .5 * exp(-mod(x, 1.031) * 5.) * step(1., x); }
        // (as angles, so they go round you, never through you: across, up, and how far)
        vec3 polar(float n, vec2 g, float t, float e) { float r = BALL + .7 * (some(n, 10.) - .5) + .22 * beat(t); float far = pow(e, 2.4); float dip = 4. * e * (1. - e);
          vec3 from = vec3(g.x * PI + .30 * (t - when.x - 3.5) * (1. - e), g.y * 1.12 + .10, r - 2.2 * dip * (.35 + .65 * some(n, 12.))); float over = (some(n, 11.) - .35) * 1.1 * dip;
          return vec3(mix(from.x, g.x * film.x / film.z, e * e * (3. - 2. * e)), from.y * (1. - e) + over, mix(from.z, film.z, far)); }
        vec3 place(vec3 a) { return vec3(sin(a.x) * cos(a.y), sin(a.y), -cos(a.x) * cos(a.y)) * a.z; }
        // (is it behind a seat or a wall? the hall's picture is finer in front: see RoomRenderer.setHall)
        float hidden(vec3 d) { float l = length(d); float a = atan(d.x * flip, -d.z) / PI; float h = asin(clamp(d.y / l, -1., 1.)) / 1.57079633; float s = a; float t = h; for (int i = 0; i < 4; i++) { s -= (.55 * s + .45 * s * s * s - a) / (.55 + 1.35 * s * s); t -= (.6 * t + .4 * t * t * t - h) / (.6 + 1.2 * t * t); }
          return smoothstep(.0, .35, l - .4 * exp(textureLod(dist, vec2(s * .5 + .5, .5 - t * .5), 0.).r * 4.60517)); }
        vec3 turned(vec3 v, vec3 k, float a) { return v * cos(a) + cross(k, v) * sin(a) + k * dot(k, v) * (1. - cos(a)); }
        // (Cinema.spark, at any time; from your eyes)
        vec3 round_(float s) { float k = s < 3.493 ? log(1. - .26 * (s - .5)) / log(.74) : 5.; float a = 2. * PI * k; float r = 2.8 * (1. - smoothstep(when.y - .9, when.y, s)); return HEART + r * vec3(sin(a), .30 * sin(a + .9), -cos(a)); }
        // (where the n-th is, from your eyes)
        vec3 way(float n, vec2 g, float t, float c, float e) { vec3 p = c < 1. ? galaxy(n, t) : vec3(0.); if (c > 0.) { vec3 w = HEART * (1. - e) + place(polar(n, g, t, e)); vec3 end = vec3(sin(g.x * film.x / film.z) * film.z, g.y * film.y, -cos(g.x * film.x / film.z) * film.z) - seat; w = mix(w, end, pow(e, 3.)); p = mix(p, w, c); } return p; }
        void main() { int id = gl_VertexID / 6; int k = gl_VertexID % 6; vec2 c = vec2(k == 1 || k == 2 || k == 4 ? 1. : -1., k == 2 || k == 4 || k == 5 ? 1. : -1.); float n = float(id); q = c; at = vec2(0.); pane = vec4(0.); slant = vec3(0.); gl_Position = vec4(2., 2., 2., 1.); tone = vec4(0.);
          vec3 p; vec3 b; float size;
          if (id < 9216) { vec2 g = (vec2(float(id % 128), float(id / 128)) + .5) / vec2(64., 36.) - 1.; float over = now - lands(n, g, when.z, when.w); if (now < when.x || over > .03) return;
            float shut = closed(n, now); float e = gone(n, g, now); float opens = smoothstep(.35, .95, shut); if (solid > .5 ? opens <= 0. : opens >= 1.) return; p = way(n, g, now, shut, e); float near = length(p); if (near < .45) return;
            if (solid > .5) { // a pane: it lies in the ball, tumbles on its way, and lies flat as it lands
              vec3 a = polar(n, g, now, e); a.y *= 1. - e; vec3 out_ = vec3(sin(a.x) * cos(a.y), sin(a.y), -cos(a.x) * cos(a.y)); vec3 side = vec3(cos(a.x), 0., sin(a.x)); vec3 up = cross(out_, side) * -1.; if (up.y < 0.) up = -up;
              vec3 k_ = normalize(vec3(some(n, 16.), some(n, 17.), some(n, 18.)) - .5 + vec3(.0, .02, .0)); float turn = (1. - shut) * (4. + 5. * some(n, 15.)) + sin(PI * e) * (1.2 + 3.4 * some(n, 14.)) + .16 * (some(n, 19.) - .5) * (1. - e); side = turned(side, k_, turn); up = turned(up, k_, turn); out_ = turned(out_, k_, turn);
              float grow = pow(e, 2.4); vec2 half_ = mix(vec2(BALL * PI / 128. * .90 * cos(a.y), BALL * 1.12 / 72. * .90), vec2(film.x / 128., film.y / 72.) * 1.02, grow) * mix(.25, 1., opens); vec3 v = p + side * c.x * half_.x + up * c.y * half_.y;
              vec4 z = m * vec4(v, 1.); if (z.w < .25) return; vec3 d = p / near; float face = abs(dot(d, out_)); float gleam = pow(max(dot(reflect(d, out_), normalize(vec3(.35, .75, .55))), 0.), 18.) + pow(max(dot(reflect(d, out_), normalize(vec3(-.7, .3, -.4))), 0.), 30.) * .7;
              float wave = exp(-pow((acos(clamp(-d.z, -1., 1.)) - (now - when.x - 4.10) * 3.6) * 2.4, 2.)); // (a breath of light over the ball, from the front to behind you)
              gl_Position = z; at = (g + c / vec2(128., 72.)) * .5 + .5; tone = vec4(mix(.42 + .58 * face, 1., smoothstep(.85, 1., e)) * mix(.80, 1., e) + .35 * wave * (1. - e), gleam * (1. - e), opens, smoothstep(.75, 1., e)); slant = vec3(dot(side, d), dot(up, d), face); pane = vec4(1., (1. - hidden(p)) * smoothstep(.45, .9, near), wave * (1. - e), 0.); return; }
            float s = now - when.x; float before = .014 + .030 * smoothstep(.7, 0., s); b = way(n, g, now - before, closed(n, now - before), e); float far = clamp(near / 14., 0., 1.);
            vec3 star = mix(vec3(1., .66, .34), vec3(.80, .89, 1.), smoothstep(.05, .75, far + .3 * (some(n, 16.) - .5))) * (some(n, 17.) > .94 ? 1.9 : .50 + .5 * some(n, 18.)); star *= .84 + .16 * sin(now * (2. + 4. * some(n, 8.)) + n); star *= 1. - .40 * exp(-s * 2.4);
            tone = vec4(star * (1. - opens) * smoothstep(.45, 1.1, near), smoothstep(0., .10, s)); size = mix(.010, .034, pow(some(n, 9.), 3.)) * (1. + near * .07); }
          else if (solid > .5) return;
          else if (id == 9216) { if (spark.w <= .003) return; p = spark.xyz - seat; b = p; size = .24 * (.55 + .45 * min(spark.w, 1.8)); tone = vec4(vec3(1., .86, .66) * min(spark.w, 1.5), 2.); }
          else { vec3 h = vec3(some(n, 2.), some(n, 3.), some(n, 4.)) - .5; vec3 gold = mix(vec3(1., .58, .26), vec3(1., .86, .62), some(n, 7.));
            if (now < when.x) {
              if (id < 9617) { float born = when.y * sqrt(some(n, 1.)); float old = now - born; float lives = .5 + 1.1 * some(n, 5.); if (old < 0. || old > lives) return; float x = old / lives; // what falls off the spark
                p = round_(born) + h * (.10 + .75 * old) + vec3(0., -.35 * old * old, 0.); b = p - (h * .75 + vec3(0., -.7 * old, 0.)) * .03; tone = vec4(gold * (1. - x) * .9, 1.); size = .010 + .012 * some(n, 6.); }
              else { if (id >= 10117) return; float x = (now - (2.7 + 1.1 * some(n, 1.))) / .72; if (x <= 0. || x >= 1.) return; vec3 d = normalize(h) * (3.5 + 4. * some(n, 5.)); // from everywhere, into its middle
                p = HEART + d * (1. - x * x * x); float y = max(x - .06, 0.); b = HEART + d * (1. - y * y * y); if (length(p) < .5) return; tone = vec4(gold * smoothstep(0., .3, x) * .8, 1.); size = .012; } }
            else { float s = now - when.w; if (s < 0.) return; float lives = 1.4 + 1.7 * some(n, 5.); if (s > lives) return; float x = s / lives; // embers, from the film over you
              vec3 d = vec3(h.x * 18., 2.2 + h.y * 9., -8.5 + h.z * 13.); p = d + vec3(.3 * sin(s * 1.5 + n), -.36 * s, 2.8 * s); b = p - vec3(0., -.012, .064); tone = vec4(gold * (1. - x) * (1. - x) * smoothstep(0., .15, x) * .7, 1.); size = .016 + .012 * some(n, 6.); } }
          // (a light: a small round one, drawn out along its way)
          float near = length(p); vec4 z = m * vec4(p, 1.); vec4 y = m * vec4(b, 1.); if (z.w < .3 || y.w < .3) return; tone.rgb *= 1. - hidden(p); vec2 one = z.xy / z.w / flat_; vec2 two = y.xy / y.w / flat_; vec2 way_ = one - two; float long_ = length(way_); vec2 u = long_ > 1e-5 ? way_ / long_ : vec2(1., 0.); float wide = max(size / z.w, .0021);
          float thin = wide / (wide + long_ * .5); tone.rgb *= mix(1., sqrt(thin), .8); vec2 o = (one + two) * .5 + u * c.x * (wide + min(long_, .35) * .5) + vec2(-u.y, u.x) * c.y * wide; gl_Position = vec4(o * flat_, z.z / z.w, 1.) * z.w; }"""
    const val SWARM = """#version 300 es
        precision highp float; in vec2 q; in vec2 at; flat in vec4 tone; flat in vec4 pane; flat in vec3 slant; uniform sampler2D page; uniform float show; out vec4 o;
        void main() {
          // (a piece of glass with the film in it: it lies a little deeper than the glass, its ground edges catch the light)
          if (pane.x > .5) { float free_ = 1. - tone.w; vec2 r = abs(q); float edge = max(r.x, r.y); if (length(max(r - .86, 0.)) > .14 && free_ > .5) discard;
            vec3 c = texture(page, at - slant.xy * vec2(.010, .018) * free_, -.4).rgb * tone.x; float ground_ = smoothstep(.80, .90, edge) * free_; vec2 side = r.x > r.y ? vec2(sign(q.x), 0.) : vec2(0., sign(q.y));
            float light = .5 + .5 * dot(side, normalize(vec2(.4, .9))); c = mix(c, c * .55 + vec3(.80, .90, 1.) * (.10 + .34 * light * light), ground_ * .85); c += vec3(.75, .88, 1.) * pow(1. - slant.z, 3.) * .30 * free_ + vec3(1., .95, .86) * tone.y * .55 * (1. - .5 * r.x * r.y) + vec3(1., .84, .60) * pane.z * .10;
            float a = pane.y * tone.z; if (a < .02) discard; o = vec4(min(c, 1.), 1.) * a * show; return; }
          // (a small ball of light: a bright heart, a soft body, a faint shine round it)
          float r = dot(q, q); float round_ = tone.a > 1.5 ? smoothstep(.05, .0, r) + .34 * pow(max(1. - r, 0.), 4.) : (smoothstep(.22, .05, r) * .8 + .30 * pow(max(1. - r, 0.), 2.)) * tone.a;
          vec3 light = tone.rgb * round_; if (max(light.r, max(light.g, light.b)) < .002) discard; o = vec4(pow(light, vec3(.5)) * smoothstep(0., .02, round_), 0.) * show; }"""
    /** The small hall behind the window of the cinema's controls (see Booth; its light: docs, cinema/little.cpp). a: a place in it; put: where the
     *  hall stands behind its window (halls side by side), and how large; unit: metres. kind: 0 the hall, 1 its screen, 2 a leaf of the door. */
    const val LITTLE_V = """#version 300 es
        layout(location = 0) in vec3 a; layout(location = 1) in vec2 c; uniform mat4 m; uniform vec3 put; uniform float unit; uniform highp int kind; uniform vec3 door; uniform vec3 size; uniform sampler2D page;
        out vec2 at; out vec3 where; flat out vec3 f0; flat out vec3 f1; flat out vec3 f2;
        vec3 part(float x) { return pow(mix(textureLod(page, vec2(x, .3), 9.).rgb, textureLod(page, vec2(x, .7), 9.).rgb, .5), vec3(2.2)); }
        void main() { at = c; where = a; f0 = part(1. / 6.); f1 = part(.5); f2 = part(5. / 6.);
          if (kind == 1) { float x = a.x * size.x; float y = .030 + .45 * size.x * (1. + a.y); float z = .498 - .35 * x * x; at = a.xy * .5 + .5; where = vec3(x, .91309 * y + .40776 * z - .250, .91309 * z - .40776 * y + .012); }
          if (kind == 2) { float k = a.x * .5 + .5; at = vec2(k, a.y * .5 + .5); where = vec3(door.x * (.169 - .168 * k * cos(door.y)), -.021 + .183 * a.y, .330 + .168 * k * sin(door.y)); }
          vec3 p = vec3(put.xy, 0.) + where * put.z; gl_Position = m * vec4(p.x * unit, (p.y - .06) * unit, -p.z * unit, 1.); }"""
    /** top, level, spill: how strong the light from above, its lamps (they fill up from below) and the film's are; seats: across, above the floor, along it, and how much
     *  it glows (below 0: yours); ring: waves of light from the screen, how far the last has come and how strong; beam: the projector's; out_: the light behind the doors. */
    const val LITTLE = """#version 300 es
        precision highp float; in vec2 at; in vec3 where; flat in vec3 f0; flat in vec3 f1; flat in vec3 f2;
        uniform sampler2D page; uniform sampler2D base; uniform sampler2D lamps; uniform sampler2D spread; uniform sampler2D marks; uniform highp int kind; uniform vec3 from; uniform float corner;
        uniform float top; uniform float level; uniform float lit; uniform float spill; uniform float film; uniform vec4 seats[9]; uniform vec3 ring; uniform float beam; uniform float away_; uniform vec3 size; uniform float pale; uniform float time; uniform float show; out vec4 o;
        $ROUND
        vec3 lin(vec3 c) { return pow(c, vec3(2.2)); }
        void main() { // Only what's seen through the window, from this very eye
          vec2 w = mix(from.xy, where.xy, from.z / (from.z - where.z)); float a = cover(away(w, vec2(.46, .27), abs(corner))); if (corner < 0.) a = 1.; if (a <= 0.) discard; // (corner below 0: no window, you stand in it)
          vec3 warm = vec3(1., .62, .30); vec3 cool = vec3(.80, .90, 1.); vec3 c = vec3(0.); float y = where.y + .250; float z = where.z - .012; vec3 h = vec3(where.x, .91309 * y - .40776 * z, .91309 * z + .40776 * y);
          if (kind == 1) c = lin(texture(page, at).rgb) * film;
          else if (kind == 2) { // a leaf of the door, x from its hinge: round flutes of wood in a frame, a brass bar to push, a brass plate below
            float px = fwidth(at.x) + .0001; vec2 e = vec2(min(at.x, 1. - at.x) * 1.10, min(at.y, 1. - at.y) * 2.38); float rail = 1. - smoothstep(.060, .064, min(e.x, e.y));
            float u = (at.x - .055) / .89 * 10.; float f = (fract(u) - .5) * 2.; float turn = sqrt(max(1. - f * f, 0.)); float id = floor(u);
            float g = sin(at.x * 330. + 3. * sin(at.y * 4. + id * 2.7) + 1.4 * sin(at.y * 13. + at.x * 60.)); float g2 = sin(at.x * 95. + 2. * sin(at.y * 2.3 + id * 1.3));
            vec3 wood = vec3(.345, .140, .056) * (.86 + .10 * g * smoothstep(.02, .004, px) + .14 * g2); float shape = mix((.16 + .84 * turn) * (1. + .22 * f), .92, rail);
            float seam = smoothstep(.0, .012, abs(min(e.x, e.y) - .062)); float fall = .42 + .75 * at.y * at.y; float under = smoothstep(1., .955, at.y); c = wood * shape * mix(.35, 1., seam) * fall * mix(.30, 1., under) * top * 1.25;
            c += vec3(.9, .72, .5) * pow(turn, 14.) * .035 * (1. - rail) * fall * top;
            vec3 brass = vec3(1., .69, .34);
            if (at.y < .085 && at.x > .03 && at.x < .97) { float b = sin(at.y * 900.) * .04 * smoothstep(.004, .001, fwidth(at.y)); c = brass * (.16 + .20 * exp(-pow((at.x - .55) / .22, 2.)) + b) * smoothstep(.085, .081, at.y) + c * smoothstep(.081, .085, at.y); }
            float t = (at.x - .905) / .0155; float bar = smoothstep(px / .0155, -px / .0155, abs(t) - 1.) * smoothstep(.004, -.004, abs(at.y - .50) - .215); float shadow = smoothstep(2.6, .6, abs(t + 1.2)) * smoothstep(.02, -.01, abs(at.y - .49) - .215); c *= 1. - .6 * shadow;
            c = mix(c, brass * (.10 + .75 * exp(-pow((t + .30) / .30, 2.)) + .16 * exp(-pow((t - .62) / .18, 2.))) * (.55 + .7 * at.y), bar);
            // light through the gap as it opens
            c += vec3(1., .66, .34) * away_ * (.9 * smoothstep(.985, 1., at.x) + (.10 + 1.4 * wood.r * shape) * .30 * exp(-(1. - at.x) / .16)); }
          else { vec3 b = lin(texture(base, at).rgb); vec3 l = lin(texture(lamps, at).rgb); vec3 s = lin(texture(spread, at).rgb); vec4 k = texture(marks, at); vec3 tint = b / (max(b.r, max(b.g, b.b)) + .004);
            // (life-size, all light is soft: it's close to your eyes)
            if (away_ > 0.) { b *= vec3(1.16, .94, .76); }
            c = b * top + l * lit + (s.r * f0 + s.g * f1 + s.b * f2) * tint * spill;
            // a lamp is lit as far up as it's pulled
            float full = smoothstep(k.b - .012, k.b + .012, level); c += k.g * (away_ > 0. ? .16 : 1.) * (warm * (2.6 * full + .035) + vec3(1., .8, .6) * .9 * full * smoothstep(.05, .0, level - k.b));
            float low = smoothstep(.115, .095, h.y); // (seats and floor, not the ceiling)
            if (seats[0].w != 0.) for (int i = 0; i < 9; i++) { vec4 p = seats[i]; vec3 e = h - p.xyz; float n = abs(p.w); vec3 light = p.w < 0. ? warm : cool;
              float here = step(abs(e.x), size.y) * step(abs(e.z), size.z) * smoothstep(-.012, .0, e.y); c += low * light * n * (here * max(smoothstep(.55, .30, tint.g), pale * smoothstep(.006, .03, max(b.g, b.b))) * (.02 + 7. * dot(b, vec3(.33))) + (.015 + tint * .14) * exp(-dot(e, e) / .0012)); }
            if (ring.y > 0.) { float r = length(vec2(h.x, h.z - .50)); float on = 0.; if (ring.z > .5) { float x = r - ring.x; on = exp(-x * x * 2600.) + .35 * exp(-abs(x) * 26.) * step(x, 0.); }
              else { float x = fract((r - time * .075) / .058) - .5; on = exp(-x * x * 60.) * smoothstep(ring.x + .02, ring.x - .05, r) * mix(1., .35, r / .55); }
              c += cool * on * ring.y * (tint * .16 + .02 + dot(b, vec3(.5))) * low * smoothstep(.475, .455, h.z + .35 * h.x * h.x); }
            // outside: warm evening light
            if (away_ > 0. && where.z > .5) c = mix(vec3(1.15, .80, .46), vec3(.95, .50, .20), smoothstep(-.20, .15, where.y)) * (.25 + 1.2 * away_); }
          if (beam > 0.) { vec3 g = vec3(0.); vec3 d = where - from; float t0 = -from.z / d.z; for (int i = 0; i < 10; i++) { vec3 p = from + d * mix(t0, 1., (float(i) + .5) / 10.); float yy = p.y + .250; float zz = p.z - .012; vec3 q = vec3(p.x, .91309 * yy - .40776 * zz, .91309 * zz + .40776 * yy);
              float k = (q.z - .195) / .275; if (k <= .02 || k > 1.) continue; vec2 e = vec2(q.x, q.y - mix(.455, .030 + .45 * size.x, k)) / (k * size.x * vec2(1., .45)); float in_ = smoothstep(1., .82, abs(e.x)) * smoothstep(1., .8, abs(e.y)); if (in_ > 0.) g += lin(textureLod(page, e * .5 + .5, 5.).rgb) * in_ / (k + .25); }
            c += g * beam * .031; }
          c = pow(1. - exp(-c * 1.35), vec3(1. / 2.2)); c += (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(.06711056, .00583715)))) - .5) / 255.; o = vec4(max(c, 0.), 1.) * a * show; }"""
    /** The window's frame, over the small hall: a fine bright edge, and shade below for the words. kind 0: what's behind it all: its shadow, and the dark. */
    const val RIM = """#version 300 es
        precision highp float; in vec2 q; uniform vec4 card; uniform float corner; uniform int kind; uniform float words; uniform float dull; uniform float show; out vec4 o;
        $ROUND
        void main() { vec2 p = q - card.xy; float d = away(p, card.zw, corner); float a = cover(d); float n = p.y / card.w * .5 + .5;
          if (kind == 0) { float s = smoothstep(90., 0., max(away(p - vec2(0., 22.), card.zw, corner), 0.)) * .5; o = vec4(vec3(.012) * a, max(a, s)) * show; return; }
          float shade = max(smoothstep(words, .5 + .5 * words, n) * .78 * step(words, .999), dull) * a; float line = cover(abs(d + 2.) - 1.6); float soft = exp(-abs(d + 2.) / 7.) * .16 * a;
          vec3 metal = mix(vec3(1., .90, .78), vec3(.46, .40, .35), smoothstep(0., .8, n)) * (1. - .5 * dull); o = (vec4(metal * line, line) + vec4(metal * soft, shade) * (1. - line)) * show; }"""
    /** A drawn thing hanging in the room (the ticket). */
    const val PAPER = """#version 300 es
        precision highp float; in vec2 v; uniform sampler2D t; uniform float show; out vec4 o; void main() { o = texture(t, vec2(v.x, 1. - v.y), -.5) * show; }"""
    /** The film's glow in the air around the screen: only added light (behind the film itself: none). */
    const val HALO = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform vec2 area; uniform float low; uniform float warm; uniform float show; out vec4 o;
        $ROUND
        void main() { vec2 s = q - vec2(0., low); if (all(lessThan(abs(s), area - 12.))) discard; float d = max(away(s, area, 4.), 0.); vec2 k = clamp(q / area, -1., 1.) * .5 + .5; vec3 c = mix(textureLod(t, vec2(k.x, 1. - k.y), 7.).rgb, vec3(1., .82, .62), warm);
          vec2 e = smoothstep(vec2(620., 520.), vec2(0.), max(abs(s) - area, 0.)); o = vec4(c * c * (.16 * exp(-d / 60.) + .07 * exp(-d / 240.)) * e.x * e.y * show, 0.); }"""

    /** The page itself, with round corners. lamp: 1, less for a window you don't use. ready: 0 until there's something to show. touched: where (x, y), how wide (z) and
     *  strong (w) the ripple is. */
    const val PAGE = """#version 300 es
        precision highp float; in vec2 q; uniform sampler2D t; uniform vec2 area; uniform float corner; uniform float ready; uniform float show; uniform float lamp; uniform float warm; uniform vec3 built; uniform vec4 touched; uniform sampler2D room; uniform vec2 size; uniform float see; out vec4 o;
        $PIECES
        $ROUND
        $THIN
        void main() { float d = away(q, area, corner); vec2 at = q / area * .5 + .5; vec2 k = vec2(at.x, 1. - at.y);
          // Shown smaller than it was drawn it would be soft: four looks a dot at a finer copy (sharp, and still without flicker), and its edges a little stronger
          vec2 x = dFdx(k); vec2 y = dFdy(k);
          // (shown larger than it was drawn, as on the largest screens, one look is all there is to see)
          vec2 dots = vec2(textureSize(t, 0)); bool large = max(length(x * dots), length(y * dots)) < 1.15;
          vec4 fine = large ? texture(t, k, -1.3) : (texture(t, k + x * .125 + y * .375, -1.3) + texture(t, k - x * .125 - y * .375, -1.3) + texture(t, k + x * .375 - y * .125, -1.3) + texture(t, k - x * .375 + y * .125, -1.3)) * .25; vec3 soft = texture(t, k, .9).rgb;
          // (see-through where its background was, see KEYED: there what's behind, blurred. see 0: solid all the same, as in the cinema)
          vec4 here = mix(vec4(vec3(.05, .052, .07) * (1. - see), 1. - see), vec4(clamp(fine.rgb + (fine.rgb - soft) * .3, 0., 1.), fine.a), ready); vec3 c = here.rgb; if (here.a < .998) c = see > 0. ? c + (1. - here.a) * behind(room, gl_FragCoord.xy / size) : c / max(here.a, .3); c *= lamp; c = mix(c, vec3(.88, .79, .67), warm);
          // (the gathering: only the pieces that have landed, each bright for a moment. built: now, the first, the last)
          if (built.z > 0.) { vec2 cell = min(floor(at * vec2(128., 72.)), vec2(127., 71.)); float n = cell.x + 128. * cell.y; float since = built.x - lands(n, (cell + .5) / vec2(64., 36.) - 1., built.y, built.z); if (since < 0.) discard; float fresh = exp(-since * 4.5); c = c * (1. + .22 * fresh) + vec3(.12, .09, .055) * fresh; float after = built.x - built.z; if (after > 0.) c += c * .22 * exp(-after * 2.2); }
          float r = length(q - touched.xy); c = mix(c, vec3(1.), smoothstep(16., 0., abs(r - touched.z)) * touched.w * .6);
          o = vec4(c, 1.) * cover(d) * show; }"""

    /** A video straight from the player, not by way of the window's picture: 3D, or all round you. film: it; part: where this eye's
     *  picture lies in it; fit: how much of the window it fills. Over it the player's buttons, from the window's picture t: what's black there isn't there. */
    const val REELED = """uniform samplerExternalOES film; uniform sampler2D t; uniform mat4 uv; uniform vec4 part; uniform vec2 fit;
        vec3 seen(vec2 f, float rim) { f = clamp(f, rim, 1. - rim); return texture(film, (uv * vec4(part.xy + f * part.zw, 0., 1.)).xy).rgb; }
        float solid(vec3 g) { return smoothstep(.02, .15, max(g.r, max(g.g, g.b))); }
        vec4 both(vec2 k) { vec3 g = texture(t, k, -1.).rgb; float s = solid(g); if (fit.x <= 0.) return vec4(g * step(.001, s), s);
          vec2 f = (k - .5) / fit + .5; vec3 c = f == clamp(f, 0., 1.) ? seen(f, .0015) : vec3(0.); return vec4(c * (1. - s) + g, 1.); }"""
    const val REEL = """#version 300 es
        #extension GL_OES_EGL_image_external_essl3 : require
        precision highp float; in vec2 q; $REELED
        uniform vec2 area; uniform float corner; uniform float show; uniform float lamp; out vec4 o;
        $ROUND
        void main() { vec2 at = q / area * .5 + .5; vec4 c = both(vec2(at.x, 1. - at.y)); o = vec4(c.rgb * lamp, c.a) * cover(away(q, area, corner)) * show; }"""
    /** The same into a picture of its own: what the cinema's walls take their light from. */
    const val JOIN = """#version 300 es
        #extension GL_OES_EGL_image_external_essl3 : require
        precision highp float; in vec2 v; $REELED
        out vec4 o; void main() { o = vec4(both(v).rgb, 1.); }"""
    /** All round you. to: from where you look to the video's own directions; halfway: only the half before you. */
    const val DOME = """#version 300 es
        #extension GL_OES_EGL_image_external_essl3 : require
        precision highp float; in vec2 v; $REELED
        uniform mat3 to; uniform vec2 reach; uniform float halfway; uniform float show; out vec4 o;
        void main() { vec3 d = normalize(to * vec3((v * 2. - 1.) * reach, -1.)); float yaw = atan(d.x, -d.z) / 3.14159265; float up = asin(clamp(d.y, -1., 1.)) / 3.14159265 + .5;
          vec3 c = halfway > .5 ? seen(vec2(yaw + .5, up), .0015) * smoothstep(.5, .475, abs(yaw)) : seen(vec2(yaw * .5 + .5, up), .0003); o = vec4(c, 1.) * show; }"""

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
