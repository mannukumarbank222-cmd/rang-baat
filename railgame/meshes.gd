extends RefCounted
class_name Meshes
## Procedural mesh builders (vertex coloured). Forward is -Z; a vehicle's front is at local z=0, rear at +L.

# ------------------------------------------------------------------ primitives
static var CEN = null  # outward reference point for quad normals

## emits a triangle wound the way Godot treats as front-facing for the given normals
static func tri(st: SurfaceTool, p0: Vector3, p1: Vector3, p2: Vector3, n0: Vector3, n1: Vector3, n2: Vector3, u0 := Vector2.ZERO, u1 := Vector2.ZERO, u2 := Vector2.ZERO) -> void:
	var g := (p1 - p0).cross(p2 - p0)
	if g.dot(n0 + n1 + n2) > 0:
		st.set_normal(n0); st.set_uv(u0); st.add_vertex(p0)
		st.set_normal(n2); st.set_uv(u2); st.add_vertex(p2)
		st.set_normal(n1); st.set_uv(u1); st.add_vertex(p1)
	else:
		st.set_normal(n0); st.set_uv(u0); st.add_vertex(p0)
		st.set_normal(n1); st.set_uv(u1); st.add_vertex(p1)
		st.set_normal(n2); st.set_uv(u2); st.add_vertex(p2)

static func quad(st: SurfaceTool, a: Vector3, b: Vector3, c: Vector3, d: Vector3, col: Color, uvs := 1.0, cen = null) -> void:
	var n := (b - a).cross(c - a)
	if n.length() < 1e-9: n = (c - a).cross(d - a)
	n = n.normalized()
	var ref = cen if cen != null else CEN
	if ref != null:
		var mid := (a + b + c + d) * 0.25
		var rv: Vector3 = ref
		if ref is Vector3 and absf(rv.z) > 1e8:
			rv = Vector3(rv.x, rv.y, mid.z)  # axis reference (loft)
		if n.dot(mid - rv) < 0: n = -n
	st.set_color(col)
	var lu := (b - a).length() / uvs
	var lv := (d - a).length() / uvs
	tri(st, a, b, c, n, n, n, Vector2(0, 0), Vector2(lu, 0), Vector2(lu, lv))
	tri(st, a, c, d, n, n, n, Vector2(0, 0), Vector2(lu, lv), Vector2(0, lv))

static func box(st: SurfaceTool, x0: float, x1: float, y0: float, y1: float, z0: float, z1: float, col: Color, uvs := 1.0, top_col = null) -> void:
	var tc: Color = col if top_col == null else top_col
	var cc := Vector3((x0 + x1) * 0.5, (y0 + y1) * 0.5, (z0 + z1) * 0.5)
	var saved = CEN
	CEN = cc
	# top (+y)
	quad(st, Vector3(x0, y1, z0), Vector3(x1, y1, z0), Vector3(x1, y1, z1), Vector3(x0, y1, z1), tc, uvs)
	# bottom
	quad(st, Vector3(x0, y0, z1), Vector3(x1, y0, z1), Vector3(x1, y0, z0), Vector3(x0, y0, z0), col.darkened(0.3), uvs)
	# front (-z)
	quad(st, Vector3(x1, y0, z0), Vector3(x0, y0, z0), Vector3(x0, y1, z0), Vector3(x1, y1, z0), col, uvs)
	# back (+z)
	quad(st, Vector3(x0, y0, z1), Vector3(x1, y0, z1), Vector3(x1, y1, z1), Vector3(x0, y1, z1), col, uvs)
	# left (-x)
	quad(st, Vector3(x0, y0, z0), Vector3(x0, y0, z1), Vector3(x0, y1, z1), Vector3(x0, y1, z0), col, uvs)
	# right (+x)
	quad(st, Vector3(x1, y0, z1), Vector3(x1, y0, z0), Vector3(x1, y1, z0), Vector3(x1, y1, z1), col, uvs)
	CEN = saved

## cylinder between two points
static func cyl(st: SurfaceTool, p0: Vector3, p1: Vector3, r0: float, r1: float, col: Color, seg := 10, caps := true) -> void:
	var axis := (p1 - p0)
	var len := axis.length()
	if len < 0.0001: return
	var w := axis / len
	var u := Vector3.UP.cross(w)
	if u.length() < 0.1: u = Vector3.RIGHT.cross(w)
	u = u.normalized()
	var v := w.cross(u).normalized()
	for i in seg:
		var a0 := TAU * i / seg
		var a1 := TAU * (i + 1) / seg
		var n0 := u * cos(a0) + v * sin(a0)
		var n1 := u * cos(a1) + v * sin(a1)
		var A := p0 + n0 * r0
		var B := p0 + n1 * r0
		var C := p1 + n1 * r1
		var D := p1 + n0 * r1
		st.set_color(col)
		tri(st, A, B, C, n0, n1, n1)
		tri(st, A, C, D, n0, n1, n0)
		if caps:
			tri(st, p0, B, A, -w, -w, -w)
			tri(st, p1, D, C, w, w, w)

## ellipsoid
static func ell(st: SurfaceTool, c: Vector3, r: Vector3, col: Color, seg := 10, rings := 7) -> void:
	for j in rings:
		var t0 := PI * j / rings - PI / 2
		var t1 := PI * (j + 1) / rings - PI / 2
		for i in seg:
			var a0 := TAU * i / seg
			var a1 := TAU * (i + 1) / seg
			var pts := []
			for q in [[t0, a0], [t0, a1], [t1, a1], [t1, a0]]:
				var n := Vector3(cos(q[0]) * cos(q[1]), sin(q[0]), cos(q[0]) * sin(q[1]))
				pts.append(n)
			st.set_color(col)
			var P := []; var N := []
			for n in pts:
				N.append(Vector3(n.x / r.x, n.y / r.y, n.z / r.z).normalized())
				P.append(c + Vector3(n.x * r.x, n.y * r.y, n.z * r.z))
			tri(st, P[0], P[2], P[1], N[0], N[2], N[1])
			tri(st, P[0], P[3], P[2], N[0], N[3], N[2])

static func finish(st: SurfaceTool, mat: Material) -> ArrayMesh:
	var m := st.commit()
	if m.get_surface_count() > 0:
		m.surface_set_material(0, mat)
	return m

static func begin() -> SurfaceTool:
	var st := SurfaceTool.new()
	st.begin(Mesh.PRIMITIVE_TRIANGLES)
	return st

# ------------------------------------------------------------------ Vande Bharat car
const VB_W := 1.62
const VB_LEN := 23.0
const WHITE := Color(0.97, 0.42, 0.06)  # bhagwa (saffron) all over
const VB_BLUE := Color(0.86, 0.33, 0.04)  # deeper saffron accent
const GLASS := Color(0.04, 0.06, 0.1)
const SKIRT := Color(0.22, 0.23, 0.25)

## half profile (x, y, colour); colour applies to the segment that ends at this point
static func vb_profile() -> Array:
	return [
		[1.40, 0.95, SKIRT], [1.55, 1.15, SKIRT], [1.60, 1.30, SKIRT],
		[1.62, 1.30, WHITE], [1.62, 1.50, WHITE],
		[1.62, 1.50, VB_BLUE], [1.62, 1.78, VB_BLUE],
		[1.62, 1.78, WHITE], [1.62, 2.12, WHITE],
		[1.61, 2.12, GLASS], [1.585, 2.98, GLASS],
		[1.585, 2.98, VB_BLUE], [1.57, 3.12, VB_BLUE],
		[1.57, 3.12, WHITE], [1.50, 3.55, WHITE], [1.32, 3.85, WHITE], [1.0, 4.0, WHITE], [0.5, 4.07, WHITE], [0.0, 4.09, WHITE],
	]

## extrude the full (mirrored) profile between z0 and z1, with per-station scaling for the nose
static func _loft(st: SurfaceTool, prof: Array, zs: Array, wfs: Array, hfs: Array, nose_glass := false) -> void:
	# build full ring: right side bottom->top, then left side top->bottom
	var ring := []
	for p in prof: ring.append([p[0], p[1], p[2]])
	for i in range(prof.size() - 1, -1, -1):
		var p = prof[i]
		ring.append([-p[0], p[1], p[2]])
	for k in zs.size() - 1:
		for i in ring.size() - 1:
			var a = ring[i]; var b = ring[i + 1]
			if absf(a[0] - b[0]) < 0.0001 and absf(a[1] - b[1]) < 0.0001: continue
			var col: Color = b[2] if a[0] >= 0 else a[2]
			if nose_glass:
				var yy: float = (a[1] + b[1]) * 0.5
				var t: float = float(k) / (zs.size() - 1)
				if yy > 2.55 and yy < 3.85 and t < 0.72 and t > 0.12 and absf((a[0] + b[0]) * 0.5) < 1.45:
					col = GLASS
				elif yy > 1.95 and yy < 2.55 and t <= 0.12:
					col = VB_BLUE
			var P := []
			for q in [[a, k], [b, k], [b, k + 1], [a, k + 1]]:
				var pt = q[0]; var kk: int = q[1]
				var y0 := 0.95
				P.append(Vector3(pt[0] * wfs[kk], y0 + (pt[1] - y0) * hfs[kk], zs[kk]))
			quad(st, P[0], P[3], P[2], P[1], col, 1.0, Vector3(0, 2.2, 1e9))

static func vb_car(mat: Material, front_cab: bool, rear_cab: bool, pantograph: bool) -> ArrayMesh:
	var st := begin()
	var prof := vb_profile()
	var nose := 8.0
	var z0 := nose if front_cab else 0.0
	var z1 := VB_LEN - (nose if rear_cab else 0.0)
	_loft(st, prof, [z0, z1], [1.0, 1.0], [1.0, 1.0])
	if front_cab: _nose(st, prof, 0.0, nose, false)
	if rear_cab: _nose(st, prof, VB_LEN, VB_LEN - nose, true)
	# end walls (gangway side)
	if not front_cab: _endwall(st, prof, 0.0, -1)
	if not rear_cab: _endwall(st, prof, VB_LEN, 1)
	# door recesses (dark) on both sides near each end
	for dz in [1.4, VB_LEN - 2.6]:
		if (front_cab and dz < 5) or (rear_cab and dz > VB_LEN - 5): continue
		for sd in [-1.0, 1.0]:
			var x: float = sd * 1.625
			quad(st, Vector3(x, 1.3, dz), Vector3(x, 1.3, dz + 1.2), Vector3(x, 3.05, dz + 1.2), Vector3(x, 3.05, dz), Color(0.05, 0.05, 0.06), 1.0, Vector3(0, 2.2, dz + 0.6))
	# underframe equipment
	box(st, -1.25, 1.25, 0.55, 0.98, 5.0, VB_LEN - 5.0, Color(0.16, 0.16, 0.17))
	# bogie frames
	for bz in [3.0, VB_LEN - 3.0]:
		box(st, -1.25, 1.25, 0.45, 0.85, bz - 1.4, bz + 1.4, Color(0.12, 0.12, 0.13))
		for sd in [-1.0, 1.0]:
			cyl(st, Vector3(sd * 1.0, 0.62, bz - 0.9), Vector3(sd * 1.0, 0.62, bz + 0.9), 0.09, 0.09, Color(0.5, 0.3, 0.1), 6)
	# roof equipment
	box(st, -0.7, 0.7, 4.05, 4.25, 6.0, 10.0, Color(0.7, 0.7, 0.72))
	if pantograph:
		var pz := 12.0
		box(st, -0.5, 0.5, 4.08, 4.22, pz - 1.2, pz + 1.2, Color(0.3, 0.3, 0.3))
		cyl(st, Vector3(0, 4.2, pz - 1.0), Vector3(0, 5.0, pz + 0.6), 0.04, 0.04, Color(0.25, 0.25, 0.25), 5, false)
		cyl(st, Vector3(0, 5.0, pz + 0.6), Vector3(0, 5.55, pz - 0.4), 0.035, 0.035, Color(0.25, 0.25, 0.25), 5, false)
		cyl(st, Vector3(-0.8, 5.55, pz - 0.4), Vector3(0.8, 5.55, pz - 0.4), 0.04, 0.04, Color(0.2, 0.2, 0.2), 5, false)
	# gangway bellow
	if not rear_cab:
		box(st, -1.0, 1.0, 1.3, 3.6, VB_LEN, VB_LEN + 0.6, Color(0.08, 0.08, 0.08))
	return finish(st, mat)

static func _nose(st: SurfaceTool, prof: Array, ztip: float, zbody: float, rear: bool) -> void:
	var n := 9
	var zs := []; var wfs := []; var hfs := []
	for i in n:
		var t := float(i) / (n - 1)  # 0 tip .. 1 body
		var e := sqrt(t)
		zs.append(lerpf(ztip, zbody, t))
		wfs.append(0.42 + 0.58 * pow(t, 0.42))
		hfs.append(0.40 + 0.60 * pow(t, 0.55))
	if rear:
		zs.reverse(); wfs.reverse(); hfs.reverse()
		_loft(st, prof, zs, wfs, hfs, false)
		# glass on rear cab too (mirror): simple dark band
	else:
		_loft(st, prof, zs, wfs, hfs, true)
	# tip cap
	var ring := []
	for p in prof: ring.append(Vector3(p[0] * 0.42, 0.95 + (p[1] - 0.95) * 0.40, ztip))
	var c := Vector3(0, 1.4, ztip + (0.15 if rear else -0.15))
	for i in ring.size() - 1:
		var a: Vector3 = ring[i]; var b: Vector3 = ring[i + 1]
		var am := Vector3(-a.x, a.y, a.z); var bm := Vector3(-b.x, b.y, b.z)
		st.set_color(WHITE if a.y > 1.3 else SKIRT)
		var nn := Vector3(0, 0, 1 if rear else -1)
		tri(st, c, a, b, nn, nn, nn)
		tri(st, c, bm, am, nn, nn, nn)
	# coupler cover
	var zc := ztip + (0.3 if rear else -0.3)
	box(st, -0.35, 0.35, 0.95, 1.35, minf(zc, ztip), maxf(zc, ztip), Color(0.15, 0.15, 0.15))

static func _endwall(st: SurfaceTool, prof: Array, z: float, dir: int) -> void:
	for i in prof.size() - 1:
		var a = prof[i]; var b = prof[i + 1]
		var A := Vector3(a[0], a[1], z); var B := Vector3(b[0], b[1], z)
		var Am := Vector3(-a[0], a[1], z); var Bm := Vector3(-b[0], b[1], z)
		st.set_color(WHITE)
		var nn := Vector3(0, 0, dir)
		tri(st, A, Am, B, nn, nn, nn)
		tri(st, B, Am, Bm, nn, nn, nn)

static func vb_door(mat: Material) -> ArrayMesh:
	var st := begin()
	box(st, -0.03, 0.03, 1.32, 3.02, 0.0, 1.2, WHITE)
	box(st, -0.04, 0.04, 2.25, 2.85, 0.35, 0.85, GLASS)
	box(st, -0.04, 0.04, 1.5, 1.78, 0.0, 1.2, VB_BLUE)
	return finish(st, mat)

static func wheelset(mat: Material) -> ArrayMesh:
	var st := begin()
	for sd in [-1.0, 1.0]:
		cyl(st, Vector3(sd * 0.68, 0, 0), Vector3(sd * 0.80, 0, 0), 0.46, 0.46, Color(0.32, 0.32, 0.33), 14)
		# spokes so rotation is visible
		box(st, sd * 0.81 - 0.01, sd * 0.81 + 0.01, -0.4, 0.4, -0.05, 0.05, Color(0.6, 0.6, 0.6))
	cyl(st, Vector3(-0.7, 0, 0), Vector3(0.7, 0, 0), 0.08, 0.08, Color(0.2, 0.2, 0.2), 6)
	return finish(st, mat)

static func headlights(mat: Material) -> ArrayMesh:
	var st := begin()
	for sd in [-1.0, 1.0]:
		ell(st, Vector3(sd * 0.55, 1.62, 0.45), Vector3(0.16, 0.09, 0.05), Color(1, 1, 0.9), 8, 5)
	ell(st, Vector3(0, 3.05, 1.9), Vector3(0.18, 0.08, 0.05), Color(1, 1, 0.9), 8, 5)
	return finish(st, mat)

# ------------------------------------------------------------------ other trains
static func lhb_coach(mat: Material, body: Color, stripe: Color) -> ArrayMesh:
	var st := begin()
	var L := 23.5
	box(st, -1.6, 1.6, 1.15, 3.95, 0.0, L, body)
	box(st, -1.45, 1.45, 3.95, 4.25, 0.3, L - 0.3, Color(0.6, 0.6, 0.62))
	box(st, -1.61, 1.61, 2.25, 3.05, 2.2, L - 2.2, GLASS)
	box(st, -1.62, 1.62, 1.75, 2.0, 0.0, L, stripe)
	box(st, -1.3, 1.3, 0.5, 1.15, 2.0, L - 2.0, Color(0.15, 0.15, 0.15))
	for bz in [2.6, L - 2.6]:
		for az in [-1.25, 1.25]:
			for sd in [-1.0, 1.0]:
				cyl(st, Vector3(sd * 0.68, 0.46, bz + az), Vector3(sd * 0.8, 0.46, bz + az), 0.46, 0.46, Color(0.3, 0.3, 0.3), 10)
	box(st, -0.9, 0.9, 1.3, 3.5, L, L + 0.6, Color(0.1, 0.1, 0.1))
	return finish(st, mat)

static func loco_wap7(mat: Material) -> ArrayMesh:
	var st := begin()
	var L := 20.0
	var red := Color(0.75, 0.1, 0.08); var cream := Color(0.95, 0.9, 0.78)
	box(st, -1.55, 1.55, 1.2, 4.2, 1.2, L - 1.2, red)
	box(st, -1.56, 1.56, 2.0, 2.4, 1.2, L - 1.2, cream)
	for zz in [[0.0, 1.2], [L - 1.2, L]]:
		box(st, -1.5, 1.5, 1.2, 3.2, zz[0], zz[1], red)
		box(st, -1.3, 1.3, 3.2, 4.0, zz[0] + 0.3, zz[1] - 0.3, GLASS)
	box(st, -1.3, 1.3, 0.5, 1.2, 1.5, L - 1.5, Color(0.12, 0.12, 0.12))
	for bz in [3.5, L - 3.5]:
		for az in [-1.6, 0.0, 1.6]:
			for sd in [-1.0, 1.0]:
				cyl(st, Vector3(sd * 0.68, 0.55, bz + az), Vector3(sd * 0.8, 0.55, bz + az), 0.55, 0.55, Color(0.25, 0.25, 0.25), 10)
	cyl(st, Vector3(0, 4.2, 5), Vector3(0, 5.3, 6.5), 0.05, 0.05, Color(0.2, 0.2, 0.2), 5, false)
	cyl(st, Vector3(-0.8, 5.3, 6.5), Vector3(0.8, 5.3, 6.5), 0.05, 0.05, Color(0.2, 0.2, 0.2), 5, false)
	return finish(st, mat)

static func wagon_bcn(mat: Material, col: Color) -> ArrayMesh:
	var st := begin()
	var L := 15.0
	box(st, -1.5, 1.5, 1.1, 3.9, 0.4, L - 0.4, col)
	box(st, -1.52, 1.52, 1.4, 3.4, 6.0, 9.0, col.darkened(0.25))
	box(st, -1.4, 1.4, 0.5, 1.1, 1.0, L - 1.0, Color(0.12, 0.12, 0.12))
	for bz in [2.0, L - 2.0]:
		for az in [-0.9, 0.9]:
			for sd in [-1.0, 1.0]:
				cyl(st, Vector3(sd * 0.68, 0.46, bz + az), Vector3(sd * 0.8, 0.46, bz + az), 0.46, 0.46, Color(0.28, 0.28, 0.28), 8)
	return finish(st, mat)

# ------------------------------------------------------------------ people
## kind: 0 man shirt/trousers, 1 woman saree, 2 man kurta, 3 coolie, 4 child, 5 woman salwar
static func person(mat: Material, kind: int, c1: Color, c2: Color, skin: Color, frame: int, sitting := false) -> ArrayMesh:
	var st := begin()
	var h := 1.0 if kind == 4 else 1.0
	var sc := 0.68 if kind == 4 else 1.0
	var hair := Color(0.05, 0.04, 0.04)
	# walk phase: frame 0 = stand, 1..4 walk cycle
	var sw := 0.0
	if frame > 0: sw = sin(TAU * (frame - 1) / 4.0) * 0.32
	var hip := 0.92 * sc
	if sitting: hip = 0.48
	# legs
	var lc := c2
	if kind == 1:
		# saree: draped cone to the ground
		cyl(st, Vector3(0, 0.02, 0), Vector3(0, hip + 0.05, 0), 0.27, 0.17, c2, 10)
	else:
		for sd in [-1.0, 1.0]:
			var ft := Vector3(sd * 0.1 * sc, 0.05, sw * sd * 0.6 * sc)
			if sitting: ft = Vector3(sd * 0.1, 0.05, -0.45)
			var kn := Vector3(sd * 0.1 * sc, hip * 0.52, sw * sd * 0.25 * sc)
			if sitting: kn = Vector3(sd * 0.1, 0.5, -0.45)
			var legc := lc
			if kind == 2: legc = Color(0.92, 0.92, 0.9)
			if kind == 5: legc = c2
			cyl(st, Vector3(sd * 0.1 * sc, hip, 0), kn, 0.075 * sc, 0.065 * sc, legc, 7)
			cyl(st, kn, ft, 0.065 * sc, 0.055 * sc, legc, 7)
			box(st, ft.x - 0.05 * sc, ft.x + 0.05 * sc, 0.0, 0.07, ft.z - 0.14 * sc, ft.z + 0.06 * sc, Color(0.12, 0.08, 0.06))
	# torso
	var top := hip + 0.58 * sc
	if kind == 2 or kind == 5:
		cyl(st, Vector3(0, hip - 0.28 * sc, 0), Vector3(0, top, 0), 0.2 * sc, 0.19 * sc, c1, 9)  # long kurta
	else:
		cyl(st, Vector3(0, hip - 0.05, 0), Vector3(0, top, 0), 0.17 * sc, 0.2 * sc, c1, 9)
	ell(st, Vector3(0, top, 0), Vector3(0.21 * sc, 0.07 * sc, 0.13 * sc), c1, 8, 4)
	if kind == 1:
		# pallu across the shoulder
		cyl(st, Vector3(-0.15, top + 0.02, 0.02), Vector3(0.12, hip + 0.05, 0.1), 0.05, 0.08, c2, 6, false)
	# arms
	for sd in [-1.0, 1.0]:
		var sh := Vector3(sd * 0.22 * sc, top - 0.03, 0)
		var hand := Vector3(sd * 0.26 * sc, hip - 0.02, -sw * sd * 0.5 * sc)
		if kind == 3 and sd > 0:
			hand = Vector3(sd * 0.2, top + 0.45, -0.02)  # holding the load on the head
		var el := (sh + hand) * 0.5 + Vector3(sd * 0.03, 0, 0)
		cyl(st, sh, el, 0.055 * sc, 0.05 * sc, c1, 6)
		cyl(st, el, hand, 0.045 * sc, 0.04 * sc, skin, 6)
	# neck + head
	cyl(st, Vector3(0, top, 0), Vector3(0, top + 0.1 * sc, 0), 0.05 * sc, 0.05 * sc, skin, 6)
	var hc := Vector3(0, top + 0.2 * sc, 0)
	ell(st, hc, Vector3(0.095 * sc, 0.12 * sc, 0.105 * sc), skin, 10, 7)
	if kind == 1 or kind == 5:
		ell(st, hc + Vector3(0, 0.02, 0.02), Vector3(0.105 * sc, 0.12 * sc, 0.115 * sc), c2 if kind == 1 else hair, 10, 6)
	else:
		ell(st, hc + Vector3(0, 0.045 * sc, 0.015), Vector3(0.1 * sc, 0.085 * sc, 0.105 * sc), hair, 10, 5)
	# face: eyes, nose, and a bindi for women, so people read as people up close
	for sd in [-1.0, 1.0]:
		ell(st, hc + Vector3(sd * 0.035 * sc, 0.015 * sc, -0.092 * sc), Vector3(0.016 * sc, 0.011 * sc, 0.01 * sc), Color(0.03, 0.03, 0.03), 5, 3)
	ell(st, hc + Vector3(0, -0.02 * sc, -0.1 * sc), Vector3(0.015 * sc, 0.025 * sc, 0.02 * sc), skin.darkened(0.12), 5, 3)
	if kind == 1 or kind == 5:
		ell(st, hc + Vector3(0, 0.05 * sc, -0.1 * sc), Vector3(0.008, 0.008, 0.006), Color(0.8, 0.05, 0.05), 4, 3)
	# hands
	if not sitting:
		for sd in [-1.0, 1.0]:
			var hand2 := Vector3(sd * 0.26 * sc, hip - 0.06, -sw * sd * 0.5 * sc)
			if not (kind == 3 and sd > 0):
				ell(st, hand2, Vector3(0.04 * sc, 0.06 * sc, 0.035 * sc), skin, 6, 4)
	if kind == 4:
		box(st, -0.13, 0.13, hip + 0.1, hip + 0.42, 0.12, 0.24, Color(0.1, 0.3, 0.7))  # school bag
	if kind == 5:
		cyl(st, Vector3(-0.2, top + 0.02, -0.08), Vector3(0.2, top + 0.02, -0.08), 0.04, 0.04, c2.lightened(0.3), 6, false)  # dupatta
	if kind == 3:
		# red-shirt coolie with brass badge and a suitcase on the head
		box(st, 0.05, 0.12, top - 0.15, top - 0.08, -0.2, -0.16, Color(0.9, 0.7, 0.2))
		box(st, -0.3, 0.3, top + 0.33, top + 0.55, -0.22, 0.22, Color(0.25, 0.18, 0.12))
	return finish(st, mat)

static func bag(mat: Material, col: Color) -> ArrayMesh:
	var st := begin()
	box(st, -0.22, 0.22, 0.0, 0.55, -0.12, 0.12, col)
	box(st, -0.06, 0.06, 0.55, 0.62, -0.02, 0.02, Color(0.1, 0.1, 0.1))
	return finish(st, mat)

# ------------------------------------------------------------------ scenery
static func tree(mat: Material, kind: int) -> ArrayMesh:
	var st := begin()
	var trunk := Color(0.33, 0.24, 0.17)
	var leaf := Color(1, 1, 1)  # tinted per instance
	var rng := RandomNumberGenerator.new(); rng.seed = 77 + kind
	match kind:
		0, 2:  # neem / mango: lumpy clustered crowns
			var th := 3.0 if kind == 0 else 2.2
			cyl(st, Vector3.ZERO, Vector3(0, th, 0), 0.3, 0.22, trunk, 7)
			for br in 3:
				var a := TAU * br / 3.0 + 0.4
				cyl(st, Vector3(0, th - 0.3, 0), Vector3(cos(a) * 1.4, th + 1.2, sin(a) * 1.4), 0.14, 0.08, trunk, 5, false)
			var R := 3.0 if kind == 0 else 3.7
			for q in 11:
				var a := rng.randf() * TAU
				var rr := rng.randf_range(0.0, R * 0.75)
				var c := Vector3(cos(a) * rr, th + 1.4 + rng.randf_range(-0.6, 1.6), sin(a) * rr)
				var sz := rng.randf_range(1.2, 1.9)
				var shade_ := lerpf(0.72, 1.08, clampf((c.y - th) / 3.2, 0, 1))
				ell(st, c, Vector3(sz, sz * 0.78, sz), Color(shade_, shade_, shade_), 8, 5)
		1:  # eucalyptus: tall pale trunk, sparse crown
			cyl(st, Vector3.ZERO, Vector3(0, 9.0, 0), 0.22, 0.12, Color(0.78, 0.75, 0.68), 7)
			for q in 6:
				var c := Vector3(rng.randf_range(-0.9, 0.9), rng.randf_range(7.5, 11.5), rng.randf_range(-0.9, 0.9))
				var sz := rng.randf_range(0.8, 1.3)
				var sh := lerpf(0.8, 1.05, (c.y - 7.5) / 4.0)
				ell(st, c, Vector3(sz, sz * 1.4, sz), Color(sh, sh, sh), 7, 5)
		_:  # pine for the hills: stacked cones
			cyl(st, Vector3.ZERO, Vector3(0, 2.0, 0), 0.2, 0.15, trunk, 6)
			for q in 4:
				var y := 1.6 + q * 1.7
				var r := 2.3 - q * 0.5
				var sh := 0.8 + q * 0.07
				cyl(st, Vector3(0, y, 0), Vector3(0, y + 2.4, 0), r, 0.05, Color(sh, sh, sh), 9)
	return finish(st, mat)

static func house(mat: Material, wall: Color, roof: Color, w: float, d: float, h: float, flat := true) -> ArrayMesh:
	var st := begin()
	box(st, -w / 2, w / 2, 0, h, -d / 2, d / 2, wall, 1.0, wall.lightened(0.05))
	if flat:
		box(st, -w / 2 - 0.1, w / 2 + 0.1, h, h + 0.9, -d / 2 - 0.1, d / 2 + 0.1, wall.darkened(0.05))
	else:
		box(st, -w / 2 - 0.3, w / 2 + 0.3, h, h + 0.25, -d / 2 - 0.3, d / 2 + 0.3, roof)
	# windows and door on the track-facing side (+x)
	for i in int(w / 2.5):
		var z := -d / 2 + 1.2 + i * 2.5
		if z > d / 2 - 0.8: break
		box(st, w / 2, w / 2 + 0.03, 1.0, 2.0, z, z + 0.9, Color(0.15, 0.2, 0.25))
	box(st, w / 2, w / 2 + 0.03, 0.0, 2.1, -0.5, 0.5, Color(0.35, 0.22, 0.12))
	return finish(st, mat)

# ------------------------------------------------------------------ Avadh Assam rake (detailed)
const LHB_LEN := 23.54
const LHB_RED := Color(0.55, 0.07, 0.07)
const LHB_GREY := Color(0.74, 0.75, 0.77)
const LHB_ROOF := Color(0.52, 0.53, 0.55)
const LHB_DOOR_Z := [0.75, LHB_LEN - 1.75]

## one LHB coach; kind: "S" sleeper, "B"/"A" AC, "G" general, "L" SLR/EOG, "P" pantry
static func lhb_car(mat: Material, kind: String) -> ArrayMesh:
	var st := begin()
	var L := LHB_LEN
	var lower := LHB_RED
	var upper := LHB_GREY
	if kind == "L": lower = Color(0.42, 0.06, 0.06)
	# body: lower red, grey window band and upper, rounded roof
	for sd in [-1.0, 1.0]:
		var x: float = sd * 1.6
		quad(st, Vector3(x, 1.15, 0), Vector3(x, 1.15, L), Vector3(x, 2.1, L), Vector3(x, 2.1, 0), lower, 1.0, Vector3(0, 2.2, L / 2))
		quad(st, Vector3(x, 2.1, 0), Vector3(x, 2.1, L), Vector3(x, 3.75, L), Vector3(x, 3.75, 0), upper, 1.0, Vector3(0, 2.2, L / 2))
		# thin dark-red stripe over the windows
		box(st, x - 0.012, x + 0.012, 3.32, 3.4, 0.3, L - 0.3, Color(0.5, 0.06, 0.06))
		quad(st, Vector3(x, 3.75, 0), Vector3(x, 3.75, L), Vector3(sd * 1.25, 4.12, L), Vector3(sd * 1.25, 4.12, 0), LHB_ROOF, 1.0, Vector3(0, 2.0, L / 2))
	quad(st, Vector3(-1.25, 4.12, 0), Vector3(-1.25, 4.12, L), Vector3(1.25, 4.12, L), Vector3(1.25, 4.12, 0), LHB_ROOF, 1.0, Vector3(0, 0, L / 2))
	# end walls
	for e in [[0.0, -1.0], [L, 1.0]]:
		box(st, -1.6, 1.6, 1.15, 3.75, e[0] - 0.01, e[0] + 0.01, Color(0.6, 0.6, 0.62))
	# windows
	var wy0 := 2.25 if kind != "G" else 2.3
	var wy1 := 3.15
	var z := 3.2
	var step := 1.9 if kind == "S" or kind == "G" else 2.35
	var ww := 1.1 if kind == "S" or kind == "G" else 1.45
	var zend := L - 3.2
	if kind == "L": step = 4.2
	while z + ww < zend:
		for sd in [-1.0, 1.0]:
			var x2: float = sd * 1.612
			quad(st, Vector3(x2, wy0, z), Vector3(x2, wy0, z + ww), Vector3(x2, wy1, z + ww), Vector3(x2, wy1, z), GLASS, 1.0, Vector3(0, 2.6, z + ww / 2))
			if kind == "S" or kind == "G":
				# window bars
				for b in 4:
					var by: float = wy0 + 0.18 + b * 0.18
					box(st, x2 - 0.01, x2 + 0.01, by, by + 0.025, z, z + ww, Color(0.55, 0.55, 0.57))
		z += step
	# door recesses and small door windows (doors themselves are separate meshes)
	for dz in LHB_DOOR_Z:
		for sd in [-1.0, 1.0]:
			var x3: float = sd * 1.611
			quad(st, Vector3(x3, 1.15, dz - 0.03), Vector3(x3, 1.15, dz + 1.03), Vector3(x3, 3.25, dz + 1.03), Vector3(x3, 3.25, dz - 0.03), Color(0.06, 0.06, 0.07), 1.0, Vector3(0, 2.2, dz + 0.5))
			# foot step
			box(st, sd * 1.45, sd * 1.62, 0.78, 0.84, dz, dz + 1.0, Color(0.2, 0.2, 0.2))
	# underframe, tanks
	box(st, -1.3, 1.3, 0.62, 1.15, 3.6, L - 3.6, Color(0.14, 0.14, 0.15))
	box(st, -1.1, -0.3, 0.55, 0.95, 8.0, 11.0, Color(0.22, 0.22, 0.24))
	# FIAT bogies: frame + springs + wheels drawn separately
	for bz in [2.56, L - 2.56]:
		box(st, -1.25, 1.25, 0.5, 0.85, bz - 1.5, bz + 1.5, Color(0.12, 0.12, 0.13))
		for sd in [-1.0, 1.0]:
			for az in [-0.6, 0.6]:
				cyl(st, Vector3(sd * 1.05, 0.85, bz + az), Vector3(sd * 1.05, 1.12, bz + az), 0.11, 0.11, Color(0.8, 0.65, 0.1), 6)
			# yellow axle-box covers
			for az2 in [-1.28, 1.28]:
				box(st, sd * 0.84, sd * 0.98, 0.32, 0.6, bz + az2 - 0.15, bz + az2 + 0.15, Color(0.85, 0.7, 0.1))
	# roof: AC units on AC/pantry coaches, vents on others
	if kind == "B" or kind == "A" or kind == "P":
		for rz in [2.5, L - 4.5]:
			box(st, -0.95, 0.95, 4.05, 4.4, rz, rz + 2.0, Color(0.82, 0.83, 0.85))
			for g in 3:
				cyl(st, Vector3(-0.5 + g * 0.5, 4.4, rz + 1.0), Vector3(-0.5 + g * 0.5, 4.43, rz + 1.0), 0.18, 0.18, Color(0.2, 0.2, 0.22), 8)
	else:
		var vz := 3.0
		while vz < L - 3:
			cyl(st, Vector3(0, 4.12, vz), Vector3(0, 4.3, vz), 0.15, 0.17, Color(0.45, 0.46, 0.48), 8)
			vz += 3.4
	if kind == "L":
		# generator car louvers
		for sd in [-1.0, 1.0]:
			for q in 8:
				box(st, sd * 1.6 - 0.02, sd * 1.6 + 0.02, 2.4 + q * 0.12, 2.45 + q * 0.12, 12.0, 17.0, Color(0.3, 0.3, 0.32))
	# gangway bellows and buffers/couplers
	box(st, -0.95, 0.95, 1.3, 3.55, L, L + 0.45, Color(0.08, 0.08, 0.08))
	box(st, -0.25, 0.25, 0.95, 1.3, -0.25, 0.0, Color(0.15, 0.15, 0.15))
	return finish(st, mat)

static func lhb_door(mat: Material) -> ArrayMesh:
	var st := begin()
	box(st, -0.03, 0.03, 1.15, 2.1, 0.0, 1.0, LHB_RED)
	box(st, -0.03, 0.03, 2.1, 3.25, 0.0, 1.0, LHB_GREY)
	box(st, -0.04, 0.04, 2.45, 3.0, 0.3, 0.7, GLASS)
	box(st, -0.05, 0.05, 1.6, 2.6, 0.1, 0.14, Color(0.75, 0.75, 0.75))
	return finish(st, mat)

const WAP7_LEN := 20.56
const W7_RED := Color(0.78, 0.1, 0.07)
const W7_CREAM := Color(0.96, 0.9, 0.74)
const W7_BLUE := Color(0.08, 0.16, 0.42)

## WAP-7 electric loco. z = 0 is the front buffer face, cab 1 leading.
static func wap7(mat: Material) -> ArrayMesh:
	var st := begin()
	var L := WAP7_LEN
	var c0 := 0.35; var c1 := L - 0.35
	# main body sides with livery: red body, cream band, dark blue skirt line
	for sd in [-1.0, 1.0]:
		var x: float = sd * 1.55
		quad(st, Vector3(x, 1.25, c0 + 2.2), Vector3(x, 1.25, c1 - 2.2), Vector3(x, 1.6, c1 - 2.2), Vector3(x, 1.6, c0 + 2.2), W7_BLUE, 1.0, Vector3(0, 2.5, L / 2))
		quad(st, Vector3(x, 1.6, c0 + 2.2), Vector3(x, 1.6, c1 - 2.2), Vector3(x, 2.35, c1 - 2.2), Vector3(x, 2.35, c0 + 2.2), W7_RED, 1.0, Vector3(0, 2.5, L / 2))
		quad(st, Vector3(x, 2.35, c0 + 2.2), Vector3(x, 2.35, c1 - 2.2), Vector3(x, 2.75, c1 - 2.2), Vector3(x, 2.75, c0 + 2.2), W7_CREAM, 1.0, Vector3(0, 2.5, L / 2))
		quad(st, Vector3(x, 2.75, c0 + 2.2), Vector3(x, 2.75, c1 - 2.2), Vector3(x, 3.95, c1 - 2.2), Vector3(x, 3.95, c0 + 2.2), W7_RED, 1.0, Vector3(0, 2.5, L / 2))
		# machine-room louvres
		for q in 6:
			var lz: float = 5.0 + q * 1.9
			for r in 5:
				box(st, x - sd * 0.0 - 0.02, x + 0.02, 2.95 + r * 0.16, 3.0 + r * 0.16, lz, lz + 1.3, Color(0.45, 0.07, 0.05))
		# roof edge
		quad(st, Vector3(x, 3.95, c0 + 2.2), Vector3(x, 3.95, c1 - 2.2), Vector3(sd * 1.2, 4.2, c1 - 2.2), Vector3(sd * 1.2, 4.2, c0 + 2.2), Color(0.5, 0.5, 0.52), 1.0, Vector3(0, 2.0, L / 2))
	quad(st, Vector3(-1.2, 4.2, c0 + 2.2), Vector3(-1.2, 4.2, c1 - 2.2), Vector3(1.2, 4.2, c1 - 2.2), Vector3(1.2, 4.2, c0 + 2.2), Color(0.5, 0.5, 0.52), 1.0, Vector3(0, 0, L / 2))
	# two cabs
	for cab in [[c0, c0 + 2.2, -1.0], [c1, c1 - 2.2, 1.0]]:
		var zf: float = cab[0]; var zb: float = cab[1]; var dir: float = cab[2]
		var zmin := minf(zf, zb); var zmax := maxf(zf, zb)
		# cab body
		box(st, -1.55, 1.55, 1.25, 2.6, zmin, zmax, W7_RED)
		box(st, -1.56, 1.56, 2.35, 2.75, zmin, zmax, W7_CREAM)
		# cab sides above the band (the windscreen slopes back 0.6 m)
		if dir < 0: box(st, -1.55, 1.55, 2.75, 3.95, zmin + 0.6, zmax, W7_RED)
		else: box(st, -1.55, 1.55, 2.75, 3.95, zmin, zmax - 0.6, W7_RED)
		# sloped windscreen face
		var zt: float = zf + dir * 0.0
		var zs: float = zf - dir * 0.6
		quad(st, Vector3(-1.5, 2.75, zt), Vector3(1.5, 2.75, zt), Vector3(1.45, 3.95, zs), Vector3(-1.45, 3.95, zs), W7_RED, 1.0, Vector3(0, 3.0, zf - dir * 5))
		# windscreen glass (two panes)
		for sx in [-1.0, 1.0]:
			var gx0: float = sx * 0.08; var gx1: float = sx * 1.3
			var lo := 2.95; var hi := 3.72
			var zlo: float = zf + dir * 0.012 - dir * 0.6 * (lo - 2.75) / 1.2
			var zhi: float = zf + dir * 0.012 - dir * 0.6 * (hi - 2.75) / 1.2
			quad(st, Vector3(minf(gx0, gx1), lo, zlo), Vector3(maxf(gx0, gx1), lo, zlo), Vector3(maxf(gx0, gx1), hi, zhi), Vector3(minf(gx0, gx1), hi, zhi), GLASS, 1.0, Vector3(0, 3.0, zf - dir * 5))
		# front face lower with cream band and number plate area
		quad(st, Vector3(-1.55, 1.25, zf), Vector3(1.55, 1.25, zf), Vector3(1.55, 2.75, zf), Vector3(-1.55, 2.75, zf), W7_RED, 1.0, Vector3(0, 2.0, zf - dir * 5))
		box(st, -1.56, 1.56, 2.35, 2.75, zf - 0.02, zf + 0.02, W7_CREAM)
		# cab side windows and doors
		for sd in [-1.0, 1.0]:
			var x4: float = sd * 1.562
			var wz: float = zf - dir * 0.9
			quad(st, Vector3(x4, 2.95, wz - 0.45), Vector3(x4, 2.95, wz + 0.45), Vector3(x4, 3.6, wz + 0.45), Vector3(x4, 3.6, wz - 0.45), GLASS, 1.0, Vector3(0, 3, wz))
			var dz2: float = zf - dir * 1.75
			quad(st, Vector3(x4, 1.35, dz2 - 0.35), Vector3(x4, 1.35, dz2 + 0.35), Vector3(x4, 3.6, dz2 + 0.35), Vector3(x4, 3.6, dz2 - 0.35), Color(0.5, 0.06, 0.05), 1.0, Vector3(0, 3, dz2))
			# grab rails
			cyl(st, Vector3(x4 + sd * 0.05, 1.4, dz2 + 0.42), Vector3(x4 + sd * 0.05, 3.3, dz2 + 0.42), 0.025, 0.025, Color(0.85, 0.85, 0.85), 5, false)
		# buffer beam, buffers, coupler, cow-catcher
		box(st, -1.5, 1.5, 0.85, 1.25, zf - dir * 0.0 - 0.15, zf + 0.15, Color(0.12, 0.12, 0.13))
		for bx in [-0.95, 0.95]:
			cyl(st, Vector3(bx, 1.05, zf), Vector3(bx, 1.05, zf + dir * 0.45), 0.2, 0.2, Color(0.15, 0.15, 0.16), 10)
		box(st, -0.18, 0.18, 0.9, 1.15, minf(zf, zf + dir * 0.55), maxf(zf, zf + dir * 0.55), Color(0.2, 0.2, 0.2))
		quad(st, Vector3(-1.45, 0.85, zf + dir * 0.15), Vector3(1.45, 0.85, zf + dir * 0.15), Vector3(1.2, 0.3, zf + dir * 0.55), Vector3(-1.2, 0.3, zf + dir * 0.55), Color(0.18, 0.18, 0.19), 1.0, Vector3(0, 3, zf - dir * 5))
		# marker lights frames
		for mx in [-1.15, 1.15]:
			box(st, mx - 0.18, mx + 0.18, 1.55, 1.8, zf + dir * 0.01 - 0.01, zf + dir * 0.01 + 0.01, Color(0.1, 0.1, 0.1))
	# underframe tanks and transformer
	box(st, -1.3, 1.3, 0.75, 1.25, 4.8, L - 4.8, Color(0.13, 0.13, 0.14))
	box(st, -1.1, 1.1, 0.5, 0.75, 8.0, 12.5, Color(0.2, 0.2, 0.22))
	# Co-Co bogies frames
	for bz in [4.1, L - 4.1]:
		box(st, -1.3, 1.3, 0.45, 1.0, bz - 2.3, bz + 2.3, Color(0.11, 0.11, 0.12))
		for sd in [-1.0, 1.0]:
			for az in [-1.0, 1.0]:
				cyl(st, Vector3(sd * 1.15, 1.0, bz + az), Vector3(sd * 1.15, 1.25, bz + az), 0.13, 0.13, Color(0.75, 0.6, 0.1), 6)
	# roof: two pantographs, main circuit breaker, insulators, roof bus bar
	for pz in [4.2, L - 4.2]:
		box(st, -0.6, 0.6, 4.2, 4.32, pz - 1.0, pz + 1.0, Color(0.3, 0.3, 0.3))
		for ix in [-0.45, 0.45]:
			cyl(st, Vector3(ix, 4.2, pz - 0.6), Vector3(ix, 4.45, pz - 0.6), 0.07, 0.06, Color(0.75, 0.55, 0.35), 6)
			cyl(st, Vector3(ix, 4.2, pz + 0.6), Vector3(ix, 4.45, pz + 0.6), 0.07, 0.06, Color(0.75, 0.55, 0.35), 6)
	# leading pantograph raised (rear one), front one folded
	var pr := L - 4.2
	cyl(st, Vector3(0, 4.45, pr + 0.8), Vector3(0, 5.25, pr - 0.4), 0.04, 0.04, Color(0.25, 0.25, 0.25), 5, false)
	cyl(st, Vector3(0, 5.25, pr - 0.4), Vector3(0, 5.85, pr + 0.5), 0.035, 0.035, Color(0.25, 0.25, 0.25), 5, false)
	cyl(st, Vector3(-0.85, 5.85, pr + 0.5), Vector3(0.85, 5.85, pr + 0.5), 0.045, 0.045, Color(0.15, 0.15, 0.15), 5, false)
	var pf := 4.2
	cyl(st, Vector3(0, 4.45, pf - 0.8), Vector3(0, 4.6, pf + 0.8), 0.04, 0.04, Color(0.25, 0.25, 0.25), 5, false)
	cyl(st, Vector3(-0.85, 4.62, pf + 0.8), Vector3(0.85, 4.62, pf + 0.8), 0.045, 0.045, Color(0.15, 0.15, 0.15), 5, false)
	box(st, -0.25, 0.25, 4.2, 4.5, L / 2 - 1.0, L / 2 + 1.0, Color(0.55, 0.55, 0.57))
	cyl(st, Vector3(0, 4.42, 5.2), Vector3(0, 4.42, L - 5.2), 0.04, 0.04, Color(0.7, 0.55, 0.3), 5, false)
	return finish(st, mat)

static func wap7_lights(mat: Material) -> ArrayMesh:
	var st := begin()
	# twin headlight in the roof dome and two marker lights
	ell(st, Vector3(0, 3.82, 0.0), Vector3(0.22, 0.11, 0.06), Color(1, 1, 0.9), 8, 5)
	for mx in [-1.15, 1.15]:
		ell(st, Vector3(mx, 1.68, -0.03), Vector3(0.1, 0.07, 0.04), Color(1, 1, 0.85), 8, 5)
	return finish(st, mat)
