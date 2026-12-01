extends RefCounted
class_name Mat
## Shared materials and procedurally generated textures.

static var vcol: StandardMaterial3D
static var body: StandardMaterial3D
static var glow: StandardMaterial3D
static var leaf: StandardMaterial3D
static var ground: StandardMaterial3D
static var ballast: StandardMaterial3D
static var concrete: StandardMaterial3D
static var rail: StandardMaterial3D
static var water: StandardMaterial3D
static var dark: StandardMaterial3D
static var people: StandardMaterial3D
static var road: StandardMaterial3D
static var hill: StandardMaterial3D
static var font: FontFile
static var _facades := {}

static func _base(rough: float) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.vertex_color_use_as_albedo = true
	m.roughness = rough
	m.cull_mode = BaseMaterial3D.CULL_DISABLED
	return m

static func init() -> void:
	vcol = _base(0.85)
	body = _base(0.28)
	body.metallic = 0.15
	body.metallic_specular = 0.7
	glow = StandardMaterial3D.new()
	glow.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	glow.vertex_color_use_as_albedo = true
	leaf = _base(0.95)
	people = _base(0.8)
	dark = StandardMaterial3D.new()
	dark.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	dark.vertex_color_use_as_albedo = true
	ground = _base(1.0)
	ground.albedo_texture = _noise_tex(512, 0.03, Color(0.72, 0.74, 0.62), Color(1.0, 1.0, 0.95), 3)
	ground.uv1_scale = Vector3(1, 1, 1)
	ground.texture_filter = BaseMaterial3D.TEXTURE_FILTER_LINEAR_WITH_MIPMAPS_ANISOTROPIC
	ballast = _base(1.0)
	ballast.albedo_texture = _ballast_tex()
	ballast.texture_filter = BaseMaterial3D.TEXTURE_FILTER_LINEAR_WITH_MIPMAPS_ANISOTROPIC
	concrete = _base(0.95)
	concrete.metallic_specular = 0.15
	concrete.albedo_color = Color(1.0, 0.9, 0.78)
	concrete.albedo_texture = _tiles_tex()
	concrete.texture_filter = BaseMaterial3D.TEXTURE_FILTER_LINEAR_WITH_MIPMAPS_ANISOTROPIC
	road = _base(0.95)
	road.albedo_texture = _noise_tex(256, 0.08, Color(0.85, 0.85, 0.85), Color(1.05, 1.05, 1.05), 4)
	hill = _base(1.0)
	hill.albedo_texture = _noise_tex(512, 0.02, Color(0.75, 0.8, 0.7), Color(1.1, 1.1, 1.05), 5)
	rail = StandardMaterial3D.new()
	rail.vertex_color_use_as_albedo = true
	rail.metallic = 0.9
	rail.roughness = 0.35
	water = StandardMaterial3D.new()
	water.albedo_color = Color(0.25, 0.38, 0.42, 0.9)
	water.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	water.roughness = 0.08
	water.metallic = 0.3
	water.albedo_texture = _noise_tex(256, 0.05, Color(0.85, 0.9, 0.9), Color(1.1, 1.1, 1.1), 6)
	water.cull_mode = BaseMaterial3D.CULL_DISABLED
	var dev: FontFile = load("res://fonts/NotoSansDevanagari.ttf")
	var lat: FontFile = load("res://fonts/NotoSans.ttf")
	var gur: FontFile = load("res://fonts/NotoSansGurmukhi.ttf")
	var ara: FontFile = load("res://fonts/NotoNaskhArabic.ttf")
	font = dev
	font.fallbacks = [lat, gur, ara]

static func _noise_tex(size: int, freq: float, lo: Color, hi: Color, seed_: int) -> Texture2D:
	var n := FastNoiseLite.new()
	n.seed = seed_
	n.frequency = freq
	n.fractal_octaves = 4
	var t := NoiseTexture2D.new()
	t.width = size; t.height = size
	t.seamless = true
	t.generate_mipmaps = true
	t.noise = n
	var g := Gradient.new()
	g.set_color(0, lo); g.set_color(1, hi)
	t.color_ramp = g
	return t

## ballast with concrete sleepers every 0.6 m (texture spans 2.6 m wide x 1.2 m long)
static func _ballast_tex() -> Texture2D:
	var w := 256; var h := 128
	var img := Image.create(w, h, true, Image.FORMAT_RGB8)
	var rng := RandomNumberGenerator.new(); rng.seed = 7
	for y in h:
		for x in w:
			var g := rng.randf_range(0.55, 1.15)
			img.set_pixel(x, y, Color(0.62 * g, 0.58 * g, 0.54 * g))
	# stones blobs
	for i in 900:
		var cx := rng.randi_range(0, w - 1); var cy := rng.randi_range(0, h - 1)
		var c := rng.randf_range(0.35, 0.95)
		for dy in range(-1, 2):
			for dx in range(-2, 3):
				img.set_pixel((cx + dx + w) % w, (cy + dy + h) % h, Color(0.6 * c, 0.57 * c, 0.53 * c))
	# two sleepers per texture repeat (0.6 m spacing)
	for k in 2:
		var y0 := int(h * (0.25 + 0.5 * k)) - 7
		for y in range(y0, y0 + 14):
			for x in range(int(w * 0.04), int(w * 0.96)):
				var g := rng.randf_range(0.86, 1.0)
				img.set_pixel(x, y, Color(0.72 * g, 0.71 * g, 0.68 * g))
	img.generate_mipmaps()
	return ImageTexture.create_from_image(img)

static func _tiles_tex() -> ImageTexture:
	var s := 256
	var img := Image.create(s, s, true, Image.FORMAT_RGB8)
	var rng := RandomNumberGenerator.new(); rng.seed = 11
	for y in s:
		for x in s:
			var g := rng.randf_range(0.92, 1.04)
			var c := Color(0.58 * g, 0.55 * g, 0.5 * g)
			if x % 64 < 2 or y % 64 < 2: c = Color(0.4, 0.38, 0.35)
			img.set_pixel(x, y, c)
	img.generate_mipmaps()
	return ImageTexture.create_from_image(img)

## facade texture for station buildings (one per style)
static func facade(style: int) -> StandardMaterial3D:
	if _facades.has(style): return _facades[style]
	var w := 256; var h := 128
	var img := Image.create(w, h, true, Image.FORMAT_RGB8)
	var wall: Color; var trim: Color
	match style:
		0: wall = Color(0.78, 0.36, 0.25); trim = Color(0.96, 0.93, 0.85)   # red with cream (ECR / NR)
		1: wall = Color(0.93, 0.86, 0.66); trim = Color(0.72, 0.3, 0.2)     # cream with red trim
		_: wall = Color(0.85, 0.85, 0.86); trim = Color(0.3, 0.4, 0.55)     # modern grey glass
	var rng := RandomNumberGenerator.new(); rng.seed = 100 + style
	for y in h:
		for x in w:
			var g := rng.randf_range(0.95, 1.03)
			img.set_pixel(x, y, wall * g)
	# cornices
	for y in range(0, 5):
		for x in w: img.set_pixel(x, y, trim)
	for y in range(h / 2 - 2, h / 2 + 2):
		for x in w: img.set_pixel(x, y, trim)
	# arched openings ground floor, windows first floor
	for i in 8:
		var cx := 16 + i * 32
		for y in range(h / 2 + 10, h - 2):
			for x in range(cx - 9, cx + 9):
				var top := h / 2 + 10 + 9
				var inside := y > top or Vector2(x - cx, y - top).length() < 9
				if inside: img.set_pixel(x, y, Color(0.12, 0.1, 0.09) if style != 2 else Color(0.2, 0.3, 0.4))
		for y in range(14, h / 2 - 9):
			for x in range(cx - 6, cx + 6):
				img.set_pixel(x, y, Color(0.18, 0.22, 0.28) if style != 2 else Color(0.35, 0.5, 0.65))
		for y in range(h / 2 - 9, h / 2 - 6):
			for x in range(cx - 8, cx + 8):
				img.set_pixel(x, y, trim)
	img.generate_mipmaps()
	var m := StandardMaterial3D.new()
	m.albedo_texture = ImageTexture.create_from_image(img)
	m.roughness = 0.9
	m.texture_filter = BaseMaterial3D.TEXTURE_FILTER_LINEAR_WITH_MIPMAPS_ANISOTROPIC
	_facades[style] = m
	return m

static func label(text: String, size_px: int, col: Color, outline := 0, bg := false) -> Label3D:
	var l := Label3D.new()
	l.text = text
	l.font = font
	l.font_size = size_px
	l.pixel_size = 0.01
	l.modulate = col
	l.outline_size = outline
	l.outline_modulate = Color(0, 0, 0, 0.8)
	l.double_sided = true
	l.shaded = false
	l.no_depth_test = false
	l.alpha_cut = Label3D.ALPHA_CUT_OPAQUE_PREPASS
	return l
