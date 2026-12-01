extends Node3D
class_name World
## Streams scenery along the route. Route position S (m from Patna) maps to local z = -(S - base).

const CHUNK := 250.0
const RH := 0.5           # rail top height above ground
const LINE2 := 5.3        # the other main line (oncoming traffic)
const PH := RH + 0.76     # platform surface height (high-level platform)
const AHEAD := 2600.0
const BEHIND := 900.0

var base := 0.0
var chunks := {}          # index -> Node3D
var stations := {}        # station index -> Node3D
var signal_nodes := {}    # signal id -> {lamps:[MeshInstance3D x4]}
var main: Node
var tree_meshes := []
var person_meshes := []   # [variant][frame]
var bag_mesh: Mesh
var crowd := []           # active people at the current station
var crowd_station := -1
var oncoming: Node3D = null
var oncoming_s := 0.0
var oncoming_v := 0.0
var oncoming_len := 0.0
var lamp_mat_on := {}

func setup(m: Node) -> void:
	main = m
	for k in 4:
		tree_meshes.append(Meshes.tree(Mat.leaf, k))
	var rng := RandomNumberGenerator.new(); rng.seed = 42
	var shirts := [Color(0.85, 0.85, 0.88), Color(0.2, 0.35, 0.65), Color(0.55, 0.12, 0.12), Color(0.15, 0.4, 0.3), Color(0.9, 0.75, 0.4), Color(0.35, 0.35, 0.38), Color(0.95, 0.95, 0.95), Color(0.5, 0.3, 0.55)]
	var sarees := [Color(0.85, 0.2, 0.35), Color(0.95, 0.6, 0.1), Color(0.2, 0.5, 0.3), Color(0.3, 0.25, 0.7), Color(0.9, 0.85, 0.3), Color(0.7, 0.1, 0.15), Color(0.95, 0.5, 0.6)]
	var pants := [Color(0.15, 0.17, 0.22), Color(0.3, 0.28, 0.25), Color(0.2, 0.25, 0.4), Color(0.12, 0.12, 0.12)]
	var skins := [Color(0.55, 0.38, 0.27), Color(0.45, 0.3, 0.2), Color(0.62, 0.45, 0.33), Color(0.38, 0.25, 0.17)]
	var kinds := [0, 0, 0, 1, 1, 2, 2, 3, 4, 5, 5, 0, 1, 2, 0, 1]
	for v in kinds.size():
		var k: int = kinds[v]
		var c1: Color; var c2: Color
		match k:
			1: c1 = sarees[rng.randi() % sarees.size()].darkened(0.2); c2 = sarees[rng.randi() % sarees.size()]
			2: c1 = [Color(0.95, 0.95, 0.93), Color(0.9, 0.85, 0.6), Color(0.6, 0.7, 0.8)][rng.randi() % 3]; c2 = c1
			3: c1 = Color(0.75, 0.08, 0.08); c2 = Color(0.25, 0.22, 0.2)
			5: c1 = sarees[rng.randi() % sarees.size()]; c2 = sarees[rng.randi() % sarees.size()].lightened(0.2)
			_: c1 = shirts[rng.randi() % shirts.size()]; c2 = pants[rng.randi() % pants.size()]
		var sk: Color = skins[rng.randi() % skins.size()]
		var frames := []
		for f in 5:
			frames.append(Meshes.person(Mat.people, k, c1, c2, sk, f))
		frames.append(Meshes.person(Mat.people, k, c1, c2, sk, 0, true))
		person_meshes.append(frames)
	bag_mesh = Meshes.bag(Mat.vcol, Color(0.25, 0.2, 0.3))

func zpos(S: float) -> float:
	return -(S - base)

func rebase(shift: float) -> void:
	base += shift
	for c in get_children():
		(c as Node3D).position.z += shift

func update(S: float) -> void:
	var c0 := int(floor((S - BEHIND) / CHUNK))
	var c1 := int(floor((S + AHEAD) / CHUNK))
	for k in chunks.keys():
		if k < c0 or k > c1:
			chunks[k].queue_free(); chunks.erase(k)
	var made := 0
	for ci in range(c0, c1 + 1):
		if not chunks.has(ci) and made < 2:
			chunks[ci] = _make_chunk(ci)
			made += 1
	for i in Route.count():
		var d := Route.km(i) * 1000.0 - S
		var want := d > -1400 and d < 3400
		if want and not stations.has(i):
			stations[i] = _make_station(i)
		elif not want and stations.has(i):
			stations[i].queue_free(); stations.erase(i)
			if crowd_station == i:
				crowd.clear(); crowd_station = -1

# =====================================================================
#  chunk
# =====================================================================
func _region(S: float) -> int:
	var km := S / 1000.0
	if km > 1580: return 3   # hills
	if km > 1180: return 2   # Haryana / Punjab
	if km > 120: return 1    # UP
	return 0                 # Bihar

func _near_station(S: float) -> int:
	for i in Route.count():
		var d := S - Route.km(i) * 1000.0
		if d > -1300 and d < 700: return i
	return -1

func _make_chunk(ci: int) -> Node3D:
	var n := Node3D.new()
	var S0 := ci * CHUNK
	n.position = Vector3(0, 0, zpos(S0))
	add_child(n)
	var rng := RandomNumberGenerator.new(); rng.seed = ci * 7919 + 3
	var reg := _region(S0)
	var st_i := _near_station(S0 + CHUNK * 0.5)
	var big_st := st_i >= 0 and Route.big(st_i)
	var bridge = _bridge_at(S0, S0 + CHUNK)
	var tun := Route.in_tunnel((S0 + CHUNK * 0.5) / 1000.0)
	# local z runs from 0 (S0) to -CHUNK (S0+CHUNK)
	var z0 := 0.0; var z1 := -CHUNK
	# --- ground ---
	var g := Meshes.begin()
	var gc: Color = [Color(0.36, 0.42, 0.22), Color(0.4, 0.42, 0.26), Color(0.33, 0.43, 0.21), Color(0.34, 0.38, 0.22)][reg]
	Meshes.quad(g, Vector3(-500, 0, z0), Vector3(500, 0, z0), Vector3(500, 0, z1), Vector3(-500, 0, z1), gc, 6.0, Vector3(0, -10, -125))
	# fields
	if reg <= 2 and not big_st:
		for side in [-1.0, 1.0]:
			var x := 18.0
			while x < 420:
				var w := rng.randf_range(30, 90)
				var zz := 0.0
				while zz > -CHUNK:
					var l := rng.randf_range(40, 120)
					var k := rng.randi() % 10
					var fc := gc
					if k < 4: fc = Color(0.3, 0.46, 0.18)          # young wheat
					elif k < 6 and reg >= 1: fc = Color(0.78, 0.68, 0.16)  # mustard in bloom
					elif k < 8: fc = Color(0.46, 0.38, 0.28)        # ploughed
					var xa: float = side * x; var xb: float = side * (x + w)
					Meshes.quad(g, Vector3(minf(xa, xb), 0.03, zz), Vector3(maxf(xa, xb), 0.03, zz), Vector3(maxf(xa, xb), 0.03, maxf(zz - l, -CHUNK)), Vector3(minf(xa, xb), 0.03, maxf(zz - l, -CHUNK)), fc, 6.0, Vector3(0, -10, zz))
					zz -= l + 1.5
				x += w + 2
	var gm := MeshInstance3D.new(); gm.mesh = Meshes.finish(g, Mat.ground); n.add_child(gm)
	# --- track bed and rails ---
	var tracks := [0.0, LINE2]
	if big_st: tracks = [0.0, LINE2, 14.3, 19.6]
	var b := Meshes.begin()
	var e := Meshes.begin()
	for tx in tracks:
		_ballast_strip(b, tx, z0, z1)
		# shoulders
		Meshes.quad(e, Vector3(tx - 1.3, RH - 0.2, z0), Vector3(tx - 2.4, 0.02, z0), Vector3(tx - 2.4, 0.02, z1), Vector3(tx - 1.3, RH - 0.2, z1), Color(0.5, 0.47, 0.43), 1.0, Vector3(tx, -5, -125))
		Meshes.quad(e, Vector3(tx + 1.3, RH - 0.2, z0), Vector3(tx + 2.4, 0.02, z0), Vector3(tx + 2.4, 0.02, z1), Vector3(tx + 1.3, RH - 0.2, z1), Color(0.5, 0.47, 0.43), 1.0, Vector3(tx, -5, -125))
	if bridge == null:
		var em := MeshInstance3D.new(); em.mesh = Meshes.finish(e, Mat.ballast); n.add_child(em)
	var bm := MeshInstance3D.new(); bm.mesh = Meshes.finish(b, Mat.ballast); n.add_child(bm)
	var r := Meshes.begin()
	for tx in tracks:
		for sd in [-0.838, 0.838]:
			Meshes.box(r, tx + sd - 0.036, tx + sd + 0.036, RH - 0.16, RH, z1, z0, Color(0.45, 0.4, 0.36), 1.0, Color(0.85, 0.85, 0.88))
	var rm := MeshInstance3D.new(); rm.mesh = Meshes.finish(r, Mat.rail); n.add_child(rm)
	# --- OHE ---
	var o := Meshes.begin()
	var mast_x := [-3.4, LINE2 + 3.4]
	var zz := -fposmod(S0, 55.0)
	while zz > -CHUNK:
		if big_st:
			Meshes.box(o, -3.6, -3.2, 0, 8.2, zz - 0.2, zz + 0.2, Color(0.45, 0.47, 0.5))
			Meshes.box(o, 22.0, 22.4, 0, 8.2, zz - 0.2, zz + 0.2, Color(0.45, 0.47, 0.5))
			Meshes.box(o, -3.6, 22.4, 7.8, 8.2, zz - 0.15, zz + 0.15, Color(0.45, 0.47, 0.5))
		else:
			for mx in mast_x:
				Meshes.box(o, mx - 0.18, mx + 0.18, 0, 7.6, zz - 0.15, zz + 0.15, Color(0.45, 0.47, 0.5))
				var tx: float = 0.0 if mx < 0 else LINE2
				Meshes.cyl(o, Vector3(mx, 7.0, zz), Vector3(tx, 6.9, zz), 0.04, 0.04, Color(0.5, 0.5, 0.52), 5, false)
				Meshes.cyl(o, Vector3(mx, 6.2, zz), Vector3(tx, 5.75, zz), 0.035, 0.035, Color(0.5, 0.5, 0.52), 5, false)
		zz -= 55.0
	for tx in tracks:
		Meshes.box(o, tx - 0.012, tx + 0.012, 5.6, 5.625, z1, z0, Color(0.35, 0.25, 0.15))
		Meshes.box(o, tx - 0.01, tx + 0.01, 6.85, 6.87, z1, z0, Color(0.2, 0.2, 0.2))
	var om := MeshInstance3D.new(); om.mesh = Meshes.finish(o, Mat.vcol); n.add_child(om)
	# --- trees ---
	if not tun:
		var counts := [0, 0, 0, 0]
		var xf := []
		for k in 4: xf.append([])
		var ntrees := 22 if reg < 3 else 40
		if big_st: ntrees = 6
		for t in ntrees:
			var side := -1.0 if rng.randf() < 0.5 else 1.0
			var x := side * rng.randf_range(16 if side < 0 else 22, 260)
			var z := rng.randf_range(z1, z0)
			var kind: int = 3 if reg == 3 else [0, 0, 1, 2, 2, 0, 1][rng.randi() % 7]
			if reg == 2 and rng.randf() < 0.5: kind = 1
			var sc := rng.randf_range(0.7, 1.35)
			var tr := Transform3D(Basis(Vector3.UP, rng.randf() * TAU).scaled(Vector3(sc, sc * rng.randf_range(0.85, 1.2), sc)), Vector3(x, 0, z))
			var col := Color(0.2, 0.42, 0.15).lerp(Color(0.35, 0.5, 0.18), rng.randf())
			if kind == 3: col = Color(0.14, 0.3, 0.16).lerp(Color(0.22, 0.36, 0.2), rng.randf())
			xf[kind].append([tr, col])
		# lines of trees along field bunds
		if reg < 3 and not big_st and rng.randf() < 0.5:
			var lx := (-1.0 if rng.randf() < 0.5 else 1.0) * rng.randf_range(40, 150)
			var z := 0.0
			while z > -CHUNK:
				xf[1].append([Transform3D(Basis().scaled(Vector3.ONE * rng.randf_range(0.8, 1.2)), Vector3(lx + rng.randf_range(-1, 1), 0, z)), Color(0.25, 0.42, 0.2)])
				z -= rng.randf_range(9, 14)
		for k in 4:
			if xf[k].is_empty(): continue
			var mm := MultiMesh.new()
			mm.transform_format = MultiMesh.TRANSFORM_3D
			mm.use_colors = true
			mm.mesh = tree_meshes[k]
			mm.instance_count = xf[k].size()
			for j in xf[k].size():
				mm.set_instance_transform(j, xf[k][j][0])
				mm.set_instance_color(j, xf[k][j][1])
			var mmi := MultiMeshInstance3D.new(); mmi.multimesh = mm; n.add_child(mmi)
	# --- villages ---
	if reg < 3 and not big_st and bridge == null and rng.randf() < 0.28:
		var h := Meshes.begin()
		var side := -1.0 if rng.randf() < 0.5 else 1.0
		var cx := side * rng.randf_range(45, 160)
		var cz := rng.randf_range(-200, -50)
		var walls := [Color(0.92, 0.88, 0.78), Color(0.85, 0.6, 0.45), Color(0.75, 0.82, 0.88), Color(0.95, 0.85, 0.55), Color(0.8, 0.55, 0.4), Color(0.9, 0.9, 0.9)]
		for q in rng.randi_range(5, 14):
			var w := rng.randf_range(5, 10); var d := rng.randf_range(6, 12); var hh := rng.randf_range(3, 7)
			var x := cx + rng.randf_range(-35, 35); var z := cz + rng.randf_range(-40, 40)
			var wc: Color = walls[rng.randi() % walls.size()]
			Meshes.box(h, x - w / 2, x + w / 2, 0, hh, z - d / 2, z + d / 2, wc)
			Meshes.box(h, x - w / 2 - 0.1, x + w / 2 + 0.1, hh, hh + 0.8, z - d / 2 - 0.1, z + d / 2 + 0.1, wc.darkened(0.08))
			var face: float = x + (w / 2 + 0.02) * (-side)
			for wi in int(d / 2.6):
				var wz := z - d / 2 + 1.0 + wi * 2.6
				Meshes.box(h, face - 0.03, face + 0.03, 1.1, 2.0, wz, wz + 0.9, Color(0.15, 0.18, 0.22))
			if rng.randf() < 0.3:
				Meshes.cyl(h, Vector3(x, hh + 0.8, z), Vector3(x, hh + 2.0, z), 0.6, 0.6, Color(0.1, 0.1, 0.1), 10)
		var hm := MeshInstance3D.new(); hm.mesh = Meshes.finish(h, Mat.vcol); n.add_child(hm)
	# --- level crossing ---
	if not big_st and bridge == null and reg < 3 and ci % 17 == 5:
		_level_crossing(n, -125.0, rng)
	# --- bridge ---
	if bridge != null:
		_bridge(n, S0, bridge)
	# --- hills and tunnels ---
	if reg == 3:
		_hills(n, rng, tun)
	if tun:
		_tunnel(n, S0)
	# --- km posts ---
	var kmS: float = ceil(S0 / 1000.0) * 1000.0
	if kmS < S0 + CHUNK:
		var kz: float = -(kmS - S0)
		var p := Meshes.begin()
		Meshes.box(p, -3.0, -2.6, 0, 1.0, kz - 0.12, kz + 0.12, Color(0.95, 0.95, 0.93))
		var pm := MeshInstance3D.new(); pm.mesh = Meshes.finish(p, Mat.vcol); n.add_child(pm)
		var l := Mat.label(str(int(kmS / 1000.0)), 40, Color(0.05, 0.05, 0.05))
		l.position = Vector3(-2.8, 0.7, kz + 0.13)
		l.pixel_size = 0.006
		n.add_child(l)
	# signals and speed boards that fall inside this chunk
	for sg in main.signals:
		if sg["pos"] >= S0 and sg["pos"] < S0 + CHUNK:
			_signal(n, -(sg["pos"] - S0), sg)
	for zn in main.zones:
		var bs: float = zn["a"] - 900.0
		if bs >= S0 and bs < S0 + CHUNK:
			_speed_board(n, -(bs - S0), str(zn["limit"]))
		var ts: float = zn["b"]
		if ts >= S0 and ts < S0 + CHUNK:
			_speed_board(n, -(ts - S0), "T/P")
	return n

func _ballast_strip(st: SurfaceTool, tx: float, z0: float, z1: float) -> void:
	var y := RH - 0.2
	var a := Vector3(tx - 1.3, y, z0); var b_ := Vector3(tx + 1.3, y, z0)
	var c := Vector3(tx + 1.3, y, z1); var d := Vector3(tx - 1.3, y, z1)
	var vlen := absf(z1 - z0) / 1.2
	st.set_color(Color(1, 1, 1))
	var up := Vector3.UP
	Meshes.tri(st, a, b_, c, up, up, up, Vector2(0, 0), Vector2(1, 0), Vector2(1, vlen))
	Meshes.tri(st, a, c, d, up, up, up, Vector2(0, 0), Vector2(1, vlen), Vector2(0, vlen))

func _bridge_at(a: float, b: float):
	for br in Route.BRIDGES:
		var ba: float = br[0] * 1000.0 - 60; var bb: float = br[1] * 1000.0 + 60
		if bb > a and ba < b: return br
	return null

func _bridge(n: Node3D, S0: float, br: Array) -> void:
	var ba: float = br[0] * 1000.0; var bb: float = br[1] * 1000.0
	var za := clampf(-(ba - S0), -CHUNK, 0.0); var zb := clampf(-(bb - S0), -CHUNK, 0.0)
	if absf(za - zb) < 0.5: return
	var w := Meshes.begin()
	Meshes.quad(w, Vector3(-500, 0.06, za), Vector3(500, 0.06, za), Vector3(500, 0.06, zb), Vector3(-500, 0.06, zb), Color(1, 1, 1), 8.0, Vector3(0, -5, (za + zb) / 2))
	var wm := MeshInstance3D.new(); wm.mesh = Meshes.finish(w, Mat.water); n.add_child(wm)
	var s := Meshes.begin()
	# banks of sand
	for zz in [za, zb]:
		var dir := 1.0 if zz == za else -1.0
		if (zz == za and ba < S0) or (zz == zb and bb > S0 + CHUNK): continue
		Meshes.quad(s, Vector3(-500, 0.08, zz), Vector3(500, 0.08, zz), Vector3(500, 0.08, zz + dir * 25), Vector3(-500, 0.08, zz + dir * 25), Color(0.82, 0.75, 0.58), 4.0, Vector3(0, -5, zz))
	# piers, deck and steel trusses for both lines
	var zz := za
	while zz > zb:
		for tx in [0.0, LINE2]:
			Meshes.box(s, tx - 1.6, tx + 1.6, -2.0, RH - 0.25, zz - 1.0, zz + 1.0, Color(0.6, 0.58, 0.55))
		zz -= 30.0
	for tx in [0.0, LINE2]:
		Meshes.box(s, tx - 1.7, tx + 1.7, RH - 0.45, RH - 0.2, zb, za, Color(0.35, 0.37, 0.4))
		for sd in [-1.0, 1.0]:
			var x: float = tx + sd * 2.35
			Meshes.box(s, x - 0.15, x + 0.15, RH - 0.4, RH + 0.3, zb, za, Color(0.42, 0.46, 0.5))
			Meshes.box(s, x - 0.15, x + 0.15, RH + 6.4, RH + 6.8, zb, za, Color(0.42, 0.46, 0.5))
			var k := za
			var flip := false
			while k > zb:
				var k2 := maxf(k - 10.0, zb)
				Meshes.box(s, x - 0.12, x + 0.12, RH, RH + 6.6, k - 0.15, k + 0.15, Color(0.42, 0.46, 0.5))
				Meshes.cyl(s, Vector3(x, RH + 0.2, k if flip else k2), Vector3(x, RH + 6.5, k2 if flip else k), 0.1, 0.1, Color(0.42, 0.46, 0.5), 4, false)
				flip = not flip
				k = k2
		var k := za
		while k > zb:
			Meshes.box(s, tx - 2.4, tx + 2.4, RH + 6.5, RH + 6.7, k - 0.12, k + 0.12, Color(0.42, 0.46, 0.5))
			k -= 10.0
	var sm := MeshInstance3D.new(); sm.mesh = Meshes.finish(s, Mat.vcol); n.add_child(sm)
	if ba >= S0 and ba < S0 + CHUNK:
		var l := Mat.label(br[2], 60, Color(1, 1, 1), 8)
		l.position = Vector3(-3.5, 3.5, za + 40)
		l.rotation_degrees = Vector3(0, 0, 0)
		n.add_child(l)

func _hills(n: Node3D, rng: RandomNumberGenerator, tun: bool) -> void:
	var h := Meshes.begin()
	for q in 5:
		var side := -1.0 if rng.randf() < 0.5 else 1.0
		var x := side * rng.randf_range(60, 320)
		var z := rng.randf_range(-CHUNK, 0)
		var r := rng.randf_range(60, 160)
		Meshes.ell(h, Vector3(x, -r * 0.25, z), Vector3(r, r * rng.randf_range(0.5, 0.9), r), Color(0.45, 0.48, 0.32).lerp(Color(0.5, 0.45, 0.35), rng.randf()), 14, 8)
	# cuttings beside the track
	for side in [-1.0, 1.0]:
		var x0: float = -6.0 if side < 0 else LINE2 + 6.0
		Meshes.quad(h, Vector3(x0, 0, 0), Vector3(x0 + side * 25, 14, 0), Vector3(x0 + side * 25, 14, -CHUNK), Vector3(x0, 0, -CHUNK), Color(0.55, 0.48, 0.36), 6.0, Vector3(2.6, 30, -125))
	var hm := MeshInstance3D.new(); hm.mesh = Meshes.finish(h, Mat.hill); n.add_child(hm)

func _tunnel(n: Node3D, S0: float) -> void:
	for t in Route.TUNNELS:
		var a: float = t[0] * 1000.0; var b: float = t[1] * 1000.0
		if b < S0 or a > S0 + CHUNK: continue
		var za := clampf(-(a - S0), -CHUNK, 0.0); var zb := clampf(-(b - S0), -CHUNK, 0.0)
		var st := Meshes.begin()
		var c := Color(0.16, 0.15, 0.14)
		Meshes.box(st, -4.2, -3.6, 0, 7.5, zb, za, c)
		Meshes.box(st, LINE2 + 3.6, LINE2 + 4.2, 0, 7.5, zb, za, c)
		Meshes.box(st, -4.2, LINE2 + 4.2, 7.5, 8.2, zb, za, c)
		var tm := MeshInstance3D.new(); tm.mesh = Meshes.finish(st, Mat.dark); n.add_child(tm)
		# lamps inside
		var g := Meshes.begin()
		var k := za
		while k > zb:
			Meshes.box(g, -3.58, -3.5, 4.5, 4.7, k - 0.3, k + 0.3, Color(1, 0.9, 0.6))
			k -= 40.0
		var gm := MeshInstance3D.new(); gm.mesh = Meshes.finish(g, Mat.glow); n.add_child(gm)
		# portals
		var p := Meshes.begin()
		for zz in [za, zb]:
			var at_end: bool = (zz == za and a >= S0) or (zz == zb and b <= S0 + CHUNK)
			if not at_end: continue
			Meshes.box(p, -14, -4.2, 0, 16, zz - 1.5, zz + 1.5, Color(0.62, 0.6, 0.56))
			Meshes.box(p, LINE2 + 4.2, LINE2 + 18, 0, 16, zz - 1.5, zz + 1.5, Color(0.62, 0.6, 0.56))
			Meshes.box(p, -4.2, LINE2 + 4.2, 8.2, 16, zz - 1.5, zz + 1.5, Color(0.62, 0.6, 0.56))
			Meshes.ell(p, Vector3(LINE2 / 2, 14, zz + (-18 if zz == zb else 18)), Vector3(40, 22, 30), Color(0.42, 0.46, 0.3), 12, 7)
		var pm := MeshInstance3D.new(); pm.mesh = Meshes.finish(p, Mat.vcol); n.add_child(pm)

func _level_crossing(n: Node3D, z: float, rng: RandomNumberGenerator) -> void:
	var st := Meshes.begin()
	Meshes.quad(st, Vector3(-300, 0.05, z + 3.5), Vector3(300, 0.05, z + 3.5), Vector3(300, 0.05, z - 3.5), Vector3(-300, 0.05, z - 3.5), Color(0.38, 0.38, 0.4), 4.0, Vector3(0, -5, z))
	Meshes.box(st, -2.5, LINE2 + 2.5, 0.05, RH - 0.02, z - 3.5, z + 3.5, Color(0.36, 0.36, 0.38))
	var rm := MeshInstance3D.new(); rm.mesh = Meshes.finish(st, Mat.road); n.add_child(rm)
	var b := Meshes.begin()
	for side in [-1.0, 1.0]:
		var gx: float = -6.0 if side < 0 else LINE2 + 6.0
		var gz: float = z + 4.2 * side
		Meshes.box(b, gx - 0.25, gx + 0.25, 0, 1.2, gz - 0.25, gz + 0.25, Color(0.2, 0.2, 0.2))
		# boom (lowered), red and white
		for k in 7:
			var x0: float = gx - side * (0.3 + k * 1.0)
			var col := Color(0.85, 0.1, 0.1) if k % 2 == 0 else Color(0.95, 0.95, 0.95)
			Meshes.box(b, minf(x0, x0 - side), maxf(x0, x0 - side), 0.95, 1.1, gz - 0.06, gz + 0.06, col)
		# waiting vehicles
		for q in rng.randi_range(1, 4):
			var vx: float = gx + side * (4.0 + q * 6.0)
			var vz: float = z + rng.randf_range(-2.5, 2.5) * 0.4
			var k := rng.randi() % 3
			if k == 0:   # auto rickshaw
				Meshes.box(b, vx - 1.3, vx + 1.3, 0.3, 1.7, vz - 0.65, vz + 0.65, Color(0.95, 0.8, 0.1))
				Meshes.box(b, vx - 1.3, vx + 1.3, 1.7, 1.9, vz - 0.7, vz + 0.7, Color(0.1, 0.4, 0.15))
			elif k == 1: # tractor with trolley
				Meshes.box(b, vx - 1.5, vx + 1.5, 0.6, 1.6, vz - 0.8, vz + 0.8, Color(0.75, 0.12, 0.1))
				Meshes.box(b, vx + side * 2.0 - 2.2, vx + side * 2.0 + 2.2, 0.8, 1.6, vz - 1.0, vz + 1.0, Color(0.3, 0.45, 0.6))
			else:        # car
				Meshes.box(b, vx - 2.0, vx + 2.0, 0.3, 1.0, vz - 0.85, vz + 0.85, [Color(0.9, 0.9, 0.92), Color(0.6, 0.1, 0.1), Color(0.2, 0.25, 0.3)][rng.randi() % 3])
				Meshes.box(b, vx - 1.2, vx + 1.0, 1.0, 1.5, vz - 0.75, vz + 0.75, Color(0.1, 0.12, 0.15))
	# gate hut
	Meshes.box(b, -10, -7, 0, 2.6, z - 8, z - 5, Color(0.85, 0.8, 0.6))
	var bm := MeshInstance3D.new(); bm.mesh = Meshes.finish(b, Mat.vcol); n.add_child(bm)
	# whistle board ("सी/फा") 600 m before is placed by signals code; label on the hut
	var l := Mat.label("समपार फाटक", 36, Color(0.1, 0.1, 0.1))
	l.position = Vector3(-8.5, 2.2, z - 4.95)
	n.add_child(l)

func _signal(n: Node3D, z: float, sg: Dictionary) -> void:
	var st := Meshes.begin()
	var x := -2.7
	# post with black and white bands
	for k in 6:
		Meshes.box(st, x - 0.09, x + 0.09, k * 0.9, (k + 1) * 0.9, z - 0.09, z + 0.09, Color(0.95, 0.95, 0.95) if k % 2 == 0 else Color(0.1, 0.1, 0.1))
	Meshes.box(st, x - 0.28, x + 0.28, 5.4, 7.6, z - 0.15, z + 0.15, Color(0.05, 0.05, 0.05))
	Meshes.box(st, x - 0.3, x + 0.3, 7.6, 7.65, z - 0.15, z + 0.4, Color(0.05, 0.05, 0.05))
	var pm := MeshInstance3D.new(); pm.mesh = Meshes.finish(st, Mat.vcol); n.add_child(pm)
	var lamps := []
	var cols := [Color(1, 0.8, 0.1), Color(0.1, 1, 0.4), Color(1, 0.8, 0.1), Color(1, 0.08, 0.05)]
	var ys := [7.25, 6.75, 6.25, 5.75]
	for k in 4:
		var s2 := Meshes.begin()
		Meshes.ell(s2, Vector3(x, ys[k], z + 0.17), Vector3(0.14, 0.14, 0.04), cols[k], 10, 6)
		var lm := MeshInstance3D.new(); lm.mesh = Meshes.finish(s2, Mat.glow); n.add_child(lm)
		lm.visible = false
		lamps.append(lm)
	var plate := "A" if sg["kind"] == "auto" else ""
	var lab := {"distant": "D", "home": "H", "starter": "S", "adv": "AS"}
	if lab.has(sg["kind"]): plate = lab[sg["kind"]]
	if plate != "":
		var l := Mat.label(plate, 40, Color(0, 0, 0))
		l.position = Vector3(x, 4.9, z + 0.1)
		l.pixel_size = 0.008
		var bg := Meshes.begin()
		Meshes.box(bg, x - 0.22, x + 0.22, 4.7, 5.15, z + 0.05, z + 0.09, Color(1, 0.85, 0.1) if plate == "A" else Color(1, 1, 1))
		var bgm := MeshInstance3D.new(); bgm.mesh = Meshes.finish(bg, Mat.vcol); n.add_child(bgm)
		n.add_child(l)
	signal_nodes[sg["id"]] = lamps
	set_aspect(sg["id"], sg["aspect"])

func set_aspect(id: int, a: int) -> void:
	if not signal_nodes.has(id): return
	var lamps: Array = signal_nodes[id]
	if not is_instance_valid(lamps[0]): signal_nodes.erase(id); return
	# 0 red, 1 yellow, 2 double yellow, 3 green
	lamps[0].visible = a == 2
	lamps[1].visible = a == 3
	lamps[2].visible = a == 1 or a == 2
	lamps[3].visible = a == 0

func _speed_board(n: Node3D, z: float, txt: String) -> void:
	var st := Meshes.begin()
	Meshes.box(st, -3.05, -2.95, 0, 2.6, z - 0.05, z + 0.05, Color(0.5, 0.5, 0.5))
	Meshes.box(st, -3.45, -2.55, 2.6, 3.4, z - 0.04, z + 0.04, Color(1, 1, 1) if txt != "T/P" else Color(1, 0.85, 0.1))
	var m := MeshInstance3D.new(); m.mesh = Meshes.finish(st, Mat.vcol); n.add_child(m)
	var l := Mat.label(txt, 64, Color(0, 0, 0))
	l.position = Vector3(-3.0, 3.0, z + 0.06)
	l.pixel_size = 0.009
	n.add_child(l)

# =====================================================================
#  stations
# =====================================================================
func _make_station(i: int) -> Node3D:
	var S := Route.km(i) * 1000.0
	var n := Node3D.new()
	n.position = Vector3(0, 0, zpos(S))
	add_child(n)
	var big := Route.big(i)
	var rng := RandomNumberGenerator.new(); rng.seed = i * 101 + 9
	# local z: 0 = stop point for the train front, platform extends from -60 (ahead) to +L (behind)
	var pa := -60.0; var pb := 520.0 if big else 470.0
	var ph := PH
	var plats := [[-12.5, -1.72], [7.0, 12.6], [21.3, 30.0]] if big else [[-10.0, -1.72], [7.0, 11.0]]
	var p := Meshes.begin()
	var edge := Meshes.begin()
	for pl in plats:
		var x0: float = pl[0]; var x1: float = pl[1]
		Meshes.quad(p, Vector3(x0, ph, pa), Vector3(x1, ph, pa), Vector3(x1, ph, pb), Vector3(x0, ph, pb), Color(1, 1, 1), 2.0, Vector3(0, -10, 0))
		# vertical faces
		Meshes.box(edge, x0, x1, 0, ph - 0.01, pa, pb, Color(0.55, 0.52, 0.48))
		# yellow safety strip and white line on track side(s)
		for ex in [x1, x0]:
			var inward := -1.0 if ex == x1 else 1.0
			if ex == x0 and x0 < -5: continue
			var yx: float = ex + inward * 0.6
			Meshes.box(edge, minf(ex, yx), maxf(ex, yx), ph, ph + 0.012, pa, pb, Color(0.95, 0.78, 0.1))
			var wx: float = ex + inward * 0.62
			Meshes.box(edge, minf(wx, wx + inward * 0.08), maxf(wx, wx + inward * 0.08), ph, ph + 0.013, pa, pb, Color(0.95, 0.95, 0.95))
		# platform ramps at ends
		Meshes.quad(edge, Vector3(x0, ph, pb), Vector3(x1, ph, pb), Vector3(x1, 0.02, pb + 12), Vector3(x0, 0.02, pb + 12), Color(0.6, 0.58, 0.55), 1.0, Vector3((x0 + x1) / 2, -5, pb))
		Meshes.quad(edge, Vector3(x0, ph, pa), Vector3(x1, ph, pa), Vector3(x1, 0.02, pa - 12), Vector3(x0, 0.02, pa - 12), Color(0.6, 0.58, 0.55), 1.0, Vector3((x0 + x1) / 2, -5, pa))
	var pmi := MeshInstance3D.new(); pmi.mesh = Meshes.finish(p, Mat.concrete); n.add_child(pmi)
	var emi := MeshInstance3D.new(); emi.mesh = Meshes.finish(edge, Mat.vcol); n.add_child(emi)
	# canopies with steel columns and trusses
	var c := Meshes.begin()
	var ca := pa + 80.0; var cb := pb - (80.0 if big else 160.0)
	for pl in plats:
		var x0: float = pl[0] + 0.9; var x1: float = pl[1] - 0.9
		var mid := (x0 + x1) / 2
		var zz := ca
		while zz < cb:
			Meshes.box(c, mid - 0.13, mid + 0.13, ph, ph + 4.6, zz - 0.13, zz + 0.13, Color(0.42, 0.5, 0.48))
			Meshes.cyl(c, Vector3(mid, ph + 4.6, zz), Vector3(x0, ph + 4.3, zz), 0.07, 0.07, Color(0.42, 0.5, 0.48), 5, false)
			Meshes.cyl(c, Vector3(mid, ph + 4.6, zz), Vector3(x1, ph + 4.3, zz), 0.07, 0.07, Color(0.42, 0.5, 0.48), 5, false)
			zz += 10.0
		# roof sheets (slightly gabled)
		Meshes.quad(c, Vector3(x0 - 0.4, ph + 4.25, ca - 5), Vector3(mid, ph + 4.75, ca - 5), Vector3(mid, ph + 4.75, cb + 5), Vector3(x0 - 0.4, ph + 4.25, cb + 5), Color(0.55, 0.6, 0.58), 1.0, Vector3(mid, 0, (ca + cb) / 2))
		Meshes.quad(c, Vector3(mid, ph + 4.75, ca - 5), Vector3(x1 + 0.4, ph + 4.25, ca - 5), Vector3(x1 + 0.4, ph + 4.25, cb + 5), Vector3(mid, ph + 4.75, cb + 5), Color(0.55, 0.6, 0.58), 1.0, Vector3(mid, 0, (ca + cb) / 2))
		# benches, dustbins, water booth, tea stalls
		zz = ca + 5
		var k := 0
		while zz < cb:
			if k % 3 == 0:
				Meshes.box(c, mid - 1.0, mid + 1.0, ph + 0.42, ph + 0.48, zz - 0.25, zz + 0.25, Color(0.3, 0.35, 0.4))
				Meshes.box(c, mid - 1.0, mid + 1.0, ph + 0.48, ph + 0.9, zz + 0.2, zz + 0.25, Color(0.3, 0.35, 0.4))
				for lx in [-0.9, 0.9]:
					Meshes.box(c, mid + lx - 0.03, mid + lx + 0.03, ph, ph + 0.42, zz - 0.2, zz + 0.2, Color(0.2, 0.2, 0.2))
			if k % 8 == 4:
				Meshes.box(c, mid - 1.4, mid + 1.4, ph, ph + 2.6, zz - 1.5, zz + 1.5, Color(0.15, 0.42, 0.25))
				Meshes.box(c, mid - 1.45, mid + 1.45, ph + 2.6, ph + 2.8, zz - 1.6, zz + 1.6, Color(0.8, 0.3, 0.1))
			if k % 8 == 7:
				Meshes.box(c, mid - 0.5, mid + 0.5, ph, ph + 1.5, zz - 0.6, zz + 0.6, Color(0.7, 0.72, 0.75))
			zz += 10.0
			k += 1
	var cmi := MeshInstance3D.new(); cmi.mesh = Meshes.finish(c, Mat.vcol); n.add_child(cmi)
	# lights under the canopy (emissive tubes)
	var lg := Meshes.begin()
	for pl in plats:
		var mid: float = (pl[0] + pl[1]) / 2
		var zz := ca
		while zz < cb:
			Meshes.box(lg, mid - 1.6, mid - 1.0, ph + 4.25, ph + 4.3, zz + 4, zz + 5.2, Color(1, 0.97, 0.88))
			Meshes.box(lg, mid + 1.0, mid + 1.6, ph + 4.25, ph + 4.3, zz + 4, zz + 5.2, Color(1, 0.97, 0.88))
			zz += 10.0
	var lgm := MeshInstance3D.new(); lgm.mesh = Meshes.finish(lg, Mat.glow); n.add_child(lgm)
	# foot over bridge
	if big:
		var f := Meshes.begin()
		var fz := 170.0
		Meshes.box(f, -14, 31, ph + 6.5, ph + 6.8, fz - 2, fz + 2, Color(0.75, 0.75, 0.72))
		Meshes.box(f, -14, 31, ph + 6.8, ph + 9.0, fz - 2, fz - 1.9, Color(0.55, 0.6, 0.62))
		Meshes.box(f, -14, 31, ph + 6.8, ph + 9.0, fz + 1.9, fz + 2, Color(0.55, 0.6, 0.62))
		Meshes.box(f, -14, 31, ph + 9.0, ph + 9.3, fz - 2.3, fz + 2.3, Color(0.5, 0.52, 0.5))
		for pl in plats:
			var sx: float = (pl[0] + pl[1]) / 2
			for q in 14:
				var y0 := ph + q * 0.47
				Meshes.box(f, sx - 1.0, sx + 1.0, ph, y0 + 0.47, fz + 2 + (13 - q) * 0.8, fz + 2 + (14 - q) * 0.8, Color(0.7, 0.7, 0.68))
			Meshes.box(f, sx - 0.15, sx + 0.15, 0, ph + 6.5, fz - 0.15, fz + 0.15, Color(0.5, 0.52, 0.5))
		var fm := MeshInstance3D.new(); fm.mesh = Meshes.finish(f, Mat.vcol); n.add_child(fm)
	# station building
	var style := 0 if Route.state(i) in ["BR", "UP"] else (1 if Route.state(i) in ["PB", "HR", "JK"] else 2)
	var bw := 120.0 if big else 50.0
	var bz0 := 150.0; var bz1 := bz0 + bw
	var bx0 := -34.0; var bx1 := -13.0
	var bh := 11.0 if big else 6.0
	var bb := Meshes.begin()
	Meshes.quad(bb, Vector3(bx1, 0, bz0), Vector3(bx1, 0, bz1), Vector3(bx1, bh, bz1), Vector3(bx1, bh, bz0), Color(1, 1, 1), bh, Vector3(bx0, bh / 2, (bz0 + bz1) / 2))
	var bmi := MeshInstance3D.new(); bmi.mesh = Meshes.finish(bb, Mat.facade(style)); n.add_child(bmi)
	# facade UVs: stretch texture across the face
	var bw2 := Meshes.begin()
	var wall: Color = [Color(0.78, 0.36, 0.25), Color(0.93, 0.86, 0.66), Color(0.85, 0.85, 0.86)][style]
	Meshes.box(bw2, bx0, bx1 - 0.02, 0, bh, bz0, bz1, wall)
	Meshes.box(bw2, bx0 - 0.3, bx1 + 0.3, bh, bh + 0.5, bz0 - 0.3, bz1 + 0.3, Color(0.95, 0.93, 0.88))
	if big:
		Meshes.box(bw2, bx0 + 4, bx1 - 2, bh + 0.5, bh + 6, bz0 + bw / 2 - 12, bz0 + bw / 2 + 12, wall)
		Meshes.box(bw2, bx0 + 3.6, bx1 - 1.6, bh + 6, bh + 6.4, bz0 + bw / 2 - 12.4, bz0 + bw / 2 + 12.4, Color(0.95, 0.93, 0.88))
		for q in 2:
			var tz := bz0 + 8 + q * (bw - 16)
			Meshes.box(bw2, bx1 - 5, bx1 - 1, bh, bh + 4, tz - 2, tz + 2, wall)
			Meshes.cyl(bw2, Vector3(bx1 - 3, bh + 4, tz), Vector3(bx1 - 3, bh + 6.5, tz), 2.1, 0.2, Color(0.95, 0.93, 0.88), 10)
	var bm2 := MeshInstance3D.new(); bm2.mesh = Meshes.finish(bw2, Mat.vcol); n.add_child(bm2)
	_fix_facade_uv(bmi, bw, bh)
	# city blocks behind
	if big:
		var city := Meshes.begin()
		for q in 40:
			var x := rng.randf_range(-260, -45) if rng.randf() < 0.6 else rng.randf_range(45, 260)
			var z := rng.randf_range(-300, 700)
			var w := rng.randf_range(10, 25); var d := rng.randf_range(10, 25); var hh := rng.randf_range(8, 35)
			var col: Color = [Color(0.85, 0.82, 0.75), Color(0.75, 0.7, 0.65), Color(0.9, 0.88, 0.85), Color(0.7, 0.6, 0.5), Color(0.6, 0.65, 0.7)][rng.randi() % 5]
			Meshes.box(city, x - w / 2, x + w / 2, 0, hh, z - d / 2, z + d / 2, col)
			var face: float = x + (w / 2 + 0.03) * (1.0 if x < 0 else -1.0)
			var fy := 2.0
			while fy < hh - 1.5:
				var fz := z - d / 2 + 1.5
				while fz < z + d / 2 - 1.5:
					Meshes.box(city, face - 0.03, face + 0.03, fy, fy + 1.4, fz, fz + 1.2, Color(0.2, 0.25, 0.3))
					fz += 3.0
				fy += 3.2
		var cym := MeshInstance3D.new(); cym.mesh = Meshes.finish(city, Mat.vcol); n.add_child(cym)
	# --- name boards: yellow, 3 scripts ---
	for bzp in ([-40.0, 120.0, 330.0, 500.0] if big else [-40.0, 200.0, 450.0]):
		_name_board(n, i, -7.0, ph, bzp)
		if big: _name_board(n, i, 9.8, ph, bzp + 30)
	# building name
	var nm := Mat.label(Route.hi(i), 220, Color(1, 1, 1), 18)
	nm.position = Vector3(bx1 + 0.4, bh - 2.6, bz0 + bw / 2)
	nm.rotation_degrees = Vector3(0, 90, 0)
	n.add_child(nm)
	var nm2 := Mat.label(Route.en(i), 140, Color(1, 1, 1), 14)
	nm2.position = Vector3(bx1 + 0.4, bh - 4.6, bz0 + bw / 2)
	nm2.rotation_degrees = Vector3(0, 90, 0)
	n.add_child(nm2)
	# platform number boards, coach position indicators, info display, stop marker
	var pfb := Mat.label("प्लेटफॉर्म संख्या %d  •  Platform No. %d" % [Route.pf(i), Route.pf(i)], 48, Color(1, 1, 1))
	_board_bg(n, Vector3(-5.5, ph + 3.7, 90), Vector2(4.6, 0.55), Color(0.05, 0.25, 0.55))
	pfb.position = Vector3(-5.5, ph + 3.7, 90.03)
	n.add_child(pfb)
	for car in 20:
		var cz := car * 23.6 + 11.8
		_board_bg(n, Vector3(-2.6, ph + 3.6, cz), Vector2(0.9, 0.42), Color(0.03, 0.03, 0.03))
		var cl := Mat.label(Route.COACHES[car], 46, Color(1, 0.15, 0.1))
		cl.position = Vector3(-2.6, ph + 3.6, cz + 0.03)
		n.add_child(cl)
	var info := Mat.label("", 34, Color(1, 0.75, 0.2))
	info.name = "Info"
	_board_bg(n, Vector3(-6.0, ph + 2.6, 60), Vector2(4.2, 1.1), Color(0.02, 0.02, 0.04))
	info.position = Vector3(-6.0, ph + 2.6, 60.03)
	n.add_child(info)
	# 20-car stop marker at the stop point
	var sm := Meshes.begin()
	Meshes.box(sm, -2.4, -2.3, ph, ph + 2.2, -0.05, 0.05, Color(0.4, 0.4, 0.4))
	Meshes.box(sm, -2.7, -2.0, ph + 2.2, ph + 2.9, -0.04, 0.04, Color(1, 1, 1))
	var smi := MeshInstance3D.new(); smi.mesh = Meshes.finish(sm, Mat.vcol); n.add_child(smi)
	var sl := Mat.label("20\nरुकें", 30, Color(0.8, 0, 0))
	sl.position = Vector3(-2.35, ph + 2.55, 0.06)
	sl.pixel_size = 0.008
	n.add_child(sl)
	# a train waiting on line 3 at big stations
	if big and rng.randf() < 0.75:
		var t := _make_lhb_train(rng, 18, rng.randf() < 0.5)
		t.position = Vector3(14.3, RH, 20.0)
		n.add_child(t)
	_spawn_crowd(n, i, big, ph, rng)
	return n

func _fix_facade_uv(mi: MeshInstance3D, w: float, h: float) -> void:
	# rebuild with explicit uvs so the facade texture spans the whole wall
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	var x := -12.98; var z0 := 150.0; var z1 := 150.0 + w
	var reps := maxf(1.0, round(w / 30.0))
	var n := Vector3.RIGHT
	st.set_color(Color.WHITE)
	Meshes.tri(st, Vector3(x, 0, z0), Vector3(x, 0, z1), Vector3(x, h, z1), n, n, n, Vector2(0, 1), Vector2(reps, 1), Vector2(reps, 0))
	Meshes.tri(st, Vector3(x, 0, z0), Vector3(x, h, z1), Vector3(x, h, z0), n, n, n, Vector2(0, 1), Vector2(reps, 0), Vector2(0, 0))
	var mat: Material = mi.mesh.surface_get_material(0)
	var m := st.commit()
	m.surface_set_material(0, mat)
	mi.mesh = m

func _board_bg(n: Node3D, p: Vector3, size: Vector2, col: Color) -> void:
	var st := Meshes.begin()
	Meshes.box(st, p.x - size.x / 2, p.x + size.x / 2, p.y - size.y / 2, p.y + size.y / 2, p.z - 0.02, p.z + 0.02, col)
	var m := MeshInstance3D.new(); m.mesh = Meshes.finish(st, Mat.glow if col.v < 0.1 else Mat.vcol); n.add_child(m)

func _name_board(n: Node3D, i: int, x: float, ph: float, z: float) -> void:
	var st := Meshes.begin()
	for lx in [-1.9, 1.9]:
		Meshes.box(st, x + lx - 0.06, x + lx + 0.06, ph, ph + 2.2, z - 0.06, z + 0.06, Color(0.3, 0.3, 0.3))
	Meshes.box(st, x - 2.2, x + 2.2, ph + 2.2, ph + 3.9, z - 0.04, z + 0.04, Color(0.98, 0.82, 0.1))
	Meshes.box(st, x - 2.25, x + 2.25, ph + 2.15, ph + 2.2, z - 0.05, z + 0.05, Color(0.05, 0.05, 0.05))
	Meshes.box(st, x - 2.25, x + 2.25, ph + 3.9, ph + 3.95, z - 0.05, z + 0.05, Color(0.05, 0.05, 0.05))
	var m := MeshInstance3D.new(); m.mesh = Meshes.finish(st, Mat.vcol); n.add_child(m)
	var lines := [Route.hi(i), Route.en(i), Route.extra(i)]
	var ys := [ph + 3.45, ph + 2.95, ph + 2.5]
	if Route.punjab(i):
		lines = [Route.extra(i), Route.hi(i), Route.en(i)]
	for side in [-1.0, 1.0]:
		for k in 3:
			var size := 62 if k == 0 else 46
			var l := Mat.label(lines[k], size, Color(0.03, 0.03, 0.03))
			l.position = Vector3(x, ys[k], z + side * 0.05)
			l.pixel_size = 0.009
			if side < 0: l.rotation_degrees = Vector3(0, 180, 0)
			l.double_sided = false
			var avail := 4.2
			l.width = avail / l.pixel_size
			l.autowrap_mode = TextServer.AUTOWRAP_OFF
			n.add_child(l)

# =====================================================================
#  crowd
# =====================================================================
func _spawn_crowd(n: Node3D, i: int, big: bool, ph: float, rng: RandomNumberGenerator) -> void:
	if crowd_station >= 0 and crowd_station != i:
		return
	crowd.clear()
	crowd_station = i
	var num := 260 if big else 120
	if i == Route.count() - 1: num = 60
	var plats := [[-12.0, -2.4], [7.6, 12.0], [21.8, 29.5]] if big else [[-9.5, -2.4], [7.6, 10.5]]
	for q in num:
		var pl: Array = plats[0] if q < num * 0.6 else plats[1 + (rng.randi() % (plats.size() - 1))]
		var x := rng.randf_range(pl[0], pl[1])
		if pl == plats[0]: x = lerpf(pl[1], pl[0], pow(rng.randf(), 1.6))
		var z := 230.0 + rng.randfn(0.0, 120.0)
		z = clampf(z, -40, 500)
		var v := rng.randi() % person_meshes.size()
		var mi := MeshInstance3D.new()
		var sitting := rng.randf() < 0.12
		mi.mesh = person_meshes[v][5 if sitting else 0]
		mi.position = Vector3(x, ph, z)
		mi.rotation.y = rng.randf() * TAU
		n.add_child(mi)
		var walking := not sitting and rng.randf() < 0.4
		var p := {"node": mi, "v": v, "x": x, "z": z, "vz": (1 if rng.randf() < 0.5 else -1) * rng.randf_range(0.8, 1.4) if walking else 0.0,
			"state": "sit" if sitting else ("walk" if walking else "idle"), "ph": rng.randf() * 4.0, "ours": pl == plats[0], "zmin": -40.0, "zmax": 500.0, "tx": 0.0, "tz": 0.0}
		if not sitting and rng.randf() < 0.25:
			var bgm := MeshInstance3D.new(); bgm.mesh = bag_mesh; bgm.position = Vector3(0.35, 0, 0.1); mi.add_child(bgm)
		crowd.append(p)

## per frame: walking, boarding and alighting. door_pts are in the station's local frame.
func update_crowd(dt: float, doors_open: bool, door_pts: Array, boarding_allowed: bool) -> void:
	if crowd_station < 0 or not stations.has(crowd_station): return
	var st: Node3D = stations[crowd_station]
	for p in crowd.duplicate():
		var mi: MeshInstance3D = p["node"]
		if not is_instance_valid(mi): crowd.erase(p); continue
		match p["state"]:
			"walk":
				p["z"] += p["vz"] * dt
				if p["z"] > p["zmax"] or p["z"] < p["zmin"]: p["vz"] = -p["vz"]
				mi.rotation.y = 0.0 if p["vz"] < 0 else PI
				_anim(p, dt, true)
			"idle":
				_anim(p, dt, false)
				if doors_open and boarding_allowed and p["ours"] and randf() < dt * 0.25:
					# pick nearest door
					var best = null; var bd := 1e9
					for dp in door_pts:
						var d := absf(dp.z - p["z"])
						if d < bd: bd = d; best = dp
					if best != null and bd < 30:
						p["state"] = "board"; p["tx"] = best.x; p["tz"] = best.z
			"board", "alight_in":
				var target := Vector2(p["tx"], p["tz"])
				var cur := Vector2(p["x"], p["z"])
				var dvec := target - cur
				if dvec.length() < 0.25:
					if p["state"] == "board":
						if doors_open:
							mi.queue_free(); crowd.erase(p); continue
						else:
							p["state"] = "idle"
					else:
						p["state"] = "walk"; p["vz"] = (1 if randf() < 0.5 else -1) * randf_range(0.9, 1.3)
				else:
					var stepv := dvec.normalized() * 1.2 * dt
					p["x"] += stepv.x; p["z"] += stepv.y
					mi.rotation.y = atan2(-dvec.x, -dvec.y)
					_anim(p, dt, true)
			"sit":
				pass
		mi.position = Vector3(p["x"], mi.position.y, p["z"])
	if doors_open and boarding_allowed:
		pass

## spawn a passenger stepping out of a door (local station coords)
func alight_one(dp: Vector3) -> void:
	if crowd_station < 0 or not stations.has(crowd_station): return
	var st: Node3D = stations[crowd_station]
	var v := randi() % person_meshes.size()
	var mi := MeshInstance3D.new()
	mi.mesh = person_meshes[v][1]
	var ph := PH
	mi.position = Vector3(dp.x + 0.3, ph, dp.z)
	st.add_child(mi)
	if randf() < 0.5:
		var bgm := MeshInstance3D.new(); bgm.mesh = bag_mesh; bgm.position = Vector3(0.35, 0, 0.1); mi.add_child(bgm)
	crowd.append({"node": mi, "v": v, "x": dp.x - 0.1, "z": dp.z, "vz": 0.0, "state": "alight_in", "ph": randf() * 4.0, "ours": true,
		"zmin": -40.0, "zmax": 500.0, "tx": randf_range(-9.0, -4.0), "tz": dp.z + randf_range(-6, 6)})

func _anim(p: Dictionary, dt: float, walking: bool) -> void:
	var mi: MeshInstance3D = p["node"]
	if walking:
		p["ph"] = fmod(p["ph"] + dt * 2.2, 4.0)
		mi.mesh = person_meshes[p["v"]][1 + int(p["ph"])]
	else:
		mi.mesh = person_meshes[p["v"]][0]

func set_info(i: int, txt: String) -> void:
	if stations.has(i):
		var l = stations[i].get_node_or_null("Info")
		if l: l.text = txt

# =====================================================================
#  other trains
# =====================================================================
func _make_lhb_train(rng: RandomNumberGenerator, n: int, goods: bool) -> Node3D:
	var t := Node3D.new()
	var loco := MeshInstance3D.new()
	loco.mesh = Meshes.loco_wap7(Mat.body)
	t.add_child(loco)
	var z := 20.6
	var m_red := Meshes.lhb_coach(Mat.body, Color(0.62, 0.12, 0.1), Color(0.85, 0.85, 0.85))
	var m_ac := Meshes.lhb_coach(Mat.body, Color(0.72, 0.72, 0.74), Color(0.7, 0.12, 0.1))
	var m_w1 := Meshes.wagon_bcn(Mat.vcol, Color(0.45, 0.25, 0.15))
	var m_w2 := Meshes.wagon_bcn(Mat.vcol, Color(0.35, 0.3, 0.28))
	for k in n:
		var c := MeshInstance3D.new()
		if goods:
			c.mesh = m_w1 if k % 3 else m_w2
		else:
			c.mesh = m_ac if (k > 4 and k < 10) else m_red
		c.position = Vector3(0, 0, z)
		t.add_child(c)
		z += 15.2 if goods else 24.1
	t.set_meta("len", z)
	return t

func update_oncoming(S: float, dt: float, active_run: bool) -> bool:
	## returns true when a train passes close by (for sound)
	if oncoming == null:
		if active_run and randf() < dt / 70.0 and not Route.in_tunnel(S / 1000.0):
			var rng := RandomNumberGenerator.new(); rng.randomize()
			var goods := rng.randf() < 0.45
			oncoming = _make_lhb_train(rng, 40 if goods else 22, goods)
			oncoming.rotation_degrees = Vector3(0, 180, 0)   # facing us
			oncoming_len = oncoming.get_meta("len")
			oncoming_s = S + 2800.0
			oncoming_v = rng.randf_range(14, 19) if goods else rng.randf_range(25, 31)
			add_child(oncoming)
		return false
	oncoming_s -= oncoming_v * dt
	oncoming.position = Vector3(LINE2, RH, zpos(oncoming_s))
	if oncoming_s + oncoming_len < S - 800:
		oncoming.queue_free(); oncoming = null
		return false
	return absf(oncoming_s - S) < 60.0
