shader_type canvas_item;

uniform int style = 0;

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float noise(vec2 p) {
	vec2 i = floor(p);
	vec2 f = fract(p);
	f = f * f * (3.0 - 2.0 * f);
	return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

void fragment() {
	vec2 uv = UV;
	vec2 c = uv - 0.5;
	float vig = 1.0 - smoothstep(0.15, 0.85, length(c));
	vec3 col = vec3(0.0);
	if (style == 0) {
		float fibers = noise(uv * vec2(180.0, 120.0)) * 0.5 + noise(uv * 40.0) * 0.5;
		vec3 felt = mix(vec3(0.02, 0.17, 0.09), vec3(0.05, 0.30, 0.15), fibers);
		float flick = 0.9 + 0.1 * sin(TIME * 7.0) * sin(TIME * 2.3);
		float lamp = (1.0 - smoothstep(0.0, 0.7, length(c - vec2(0.0, -0.45)))) * flick;
		float smoke = noise(vec2(uv.x * 3.0 + TIME * 0.05, uv.y * 2.0 - TIME * 0.04)) * 0.10;
		col = felt * (0.35 + vig * 0.8) + vec3(1.0, 0.75, 0.35) * lamp * 0.22 + vec3(smoke);
	} else if (style == 1) {
		vec3 base = mix(vec3(0.03, 0.0, 0.12), vec3(0.16, 0.0, 0.26), uv.y);
		float horizon = 0.55;
		float gy = uv.y - horizon;
		float pulse = 0.65 + 0.35 * sin(TIME * 2.0);
		col = base;
		float sun = 1.0 - smoothstep(0.0, 0.22, length(c * vec2(1.0, 1.2) - vec2(0.0, -0.06)));
		col += vec3(1.0, 0.25, 0.6) * sun * 0.55 * pulse;
		if (gy > 0.0) {
			vec2 g = vec2(c.x / (gy + 0.06) * 1.2, 1.0 / (gy + 0.06) + TIME * 0.9);
			float lx = abs(fract(g.x) - 0.5);
			float ly = abs(fract(g.y) - 0.5);
			float line = 1.0 - smoothstep(0.0, 0.07, min(0.5 - lx, 0.5 - ly));
			vec3 lc = mix(vec3(0.0, 0.9, 1.0), vec3(1.0, 0.1, 0.8), uv.x);
			col = mix(col * 0.5, col * 0.5 + lc * line * (0.4 + 0.6 * pulse), clamp(gy * 5.0, 0.0, 1.0));
		}
		col += vec3(0.0, 0.5, 0.9) * (1.0 - smoothstep(0.0, 0.02, abs(gy))) * pulse;
	} else if (style == 2) {
		vec2 p = uv * 9.0;
		float d = abs(fract(p.x + p.y) - 0.5) + abs(fract(p.x - p.y) - 0.5);
		vec3 velvet = mix(vec3(0.26, 0.02, 0.07), vec3(0.50, 0.06, 0.14), noise(uv * 60.0) * 0.4 + (1.0 - d) * 0.4);
		float s = fract(uv.x * 0.7 - uv.y * 0.5 - TIME * 0.07);
		float gleam = smoothstep(0.0, 0.06, s) * (1.0 - smoothstep(0.06, 0.18, s));
		float gl = 1.0 - smoothstep(0.0, 0.05, abs(d - 1.0));
		col = velvet * (0.4 + vig * 0.7) + vec3(1.0, 0.8, 0.3) * (gleam * 0.18 + gl * 0.16);
	} else {
		vec3 sky = mix(vec3(0.0, 0.0, 0.06), vec3(0.20, 0.05, 0.32), uv.y);
		vec2 sc = floor(uv * vec2(120.0, 70.0));
		float st = step(0.985, hash(sc));
		float tw = 0.5 + 0.5 * sin(TIME * 3.0 + hash(sc) * 30.0);
		col = sky + vec3(st * tw * (1.0 - uv.y));
		float q = uv.x - 0.3;
		float ang = atan(q, 1.0 - uv.y + 0.001);
		float beam = 1.0 - smoothstep(0.0, 0.06, abs(ang - sin(TIME * 0.6) * 0.5));
		col += vec3(0.8, 0.8, 1.0) * beam * 0.10 * (1.0 - uv.y);
		float bx = floor(uv.x * 14.0);
		float h = 0.16 + 0.34 * hash(vec2(bx, 3.0));
		if (uv.y > 1.0 - h) {
			vec3 bcol = vec3(0.02, 0.02, 0.07);
			vec2 cell = floor(uv * vec2(42.0, 40.0));
			vec2 w = fract(uv * vec2(42.0, 40.0));
			float lit = step(0.55, hash(cell + vec2(0.0, floor(TIME * 0.3 + hash(cell) * 5.0))));
			float mask = step(0.2, w.x) * step(w.x, 0.7) * step(0.25, w.y) * step(w.y, 0.7);
			vec3 wc = mix(vec3(1.0, 0.85, 0.4), vec3(1.0, 0.4, 0.7), hash(cell + 7.0));
			col = bcol + wc * lit * mask * 0.9;
		}
	}
	COLOR = vec4(col, 1.0);
}
