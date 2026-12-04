extends Node3D
class_name VBTrain
## 15909 Avadh Assam Express: WAP-7 loco + 23 LHB coaches. Local z=0 is the loco's front buffer, the rake extends towards +z.

const CARS := 24
const PITCH := 24.0   # LHB coach + gangway (used for camera offsets)
const LOCO_PITCH := 20.9
var length_m := LOCO_PITCH + (CARS - 1) * PITCH
var car_z := []
var cars: Array[Node3D] = []
var car_meshes: Array[MeshInstance3D] = []
var doors := []        # [car][k] -> {node, z0, side}
var wheels: Array[Node3D] = []
var door_open := 0.0
var head_light: SpotLight3D
var cab: Node3D
var speed_label: Label3D
var info_label: Label3D
var head_mesh: MeshInstance3D

static func z_of(i: int) -> float:
	return 0.0 if i == 0 else LOCO_PITCH + (i - 1) * PITCH

static func kind_of(code: String) -> String:
	if code == "WAP-7": return "W"
	if code == "SLR" or code == "EOG" or code == "HCP": return "L"
	if code == "PC": return "P"
	if code.begins_with("GS") or code == "GN": return "G"
	if code.begins_with("HA"): return "A"
	if code.begins_with("B"): return "B"
	if code.begins_with("A"): return "A"
	return "S"

func build() -> void:
	var cache := {}
	var m_door := Meshes.lhb_door(Mat.body)
	var m_wheel := Meshes.wheelset(Mat.vcol)
	for i in CARS:
		var code: String = Route.COACHES[i]
		var kind := kind_of(code)
		var c := Node3D.new()
		c.position = Vector3(0, 0, z_of(i))
		add_child(c)
		cars.append(c)
		car_z.append(z_of(i))
		var mi := MeshInstance3D.new()
		if not cache.has(kind):
			cache[kind] = Meshes.wap7(Mat.body) if kind == "W" else Meshes.lhb_car(Mat.body, kind)
		mi.mesh = cache[kind]
		c.add_child(mi)
		car_meshes.append(mi)
		var dl := []
		if kind != "W":
			for dz in Meshes.LHB_DOOR_Z:
				for sd in [-1.0, 1.0]:
					var d := MeshInstance3D.new()
					d.mesh = m_door
					d.position = Vector3(sd * 1.62, 0, dz)
					c.add_child(d)
					dl.append({"node": d, "z0": dz, "side": sd})
			for az in [1.28, 3.84, Meshes.LHB_LEN - 3.84, Meshes.LHB_LEN - 1.28]:
				var w := MeshInstance3D.new()
				w.mesh = m_wheel
				w.position = Vector3(0, 0.46, az)
				c.add_child(w)
				wheels.append(w)
			# coach code + train number on both sides
			for sd in [-1.0, 1.0]:
				var l := Mat.label(code, 56, Color(1, 1, 1))
				l.position = Vector3(sd * 1.63, 3.55, 2.6)
				l.rotation_degrees = Vector3(0, 90 * sd, 0)
				c.add_child(l)
				var l2 := Mat.label("15909  अवध असम एक्सप्रेस", 34, Color(1, 0.95, 0.85))
				l2.position = Vector3(sd * 1.63, 1.62, Meshes.LHB_LEN / 2)
				l2.rotation_degrees = Vector3(0, 90 * sd, 0)
				c.add_child(l2)
		else:
			for bz in [4.1, Meshes.WAP7_LEN - 4.1]:
				for az in [-1.85, 0.0, 1.85]:
					var w2 := MeshInstance3D.new()
					w2.mesh = m_wheel
					w2.scale = Vector3(1, 1.2, 1.2)
					w2.position = Vector3(0, 0.55, bz + az)
					c.add_child(w2)
					wheels.append(w2)
			for sd in [-1.0, 1.0]:
				var ln := Mat.label("WAP-7  30212", 48, Color(1, 0.95, 0.8))
				ln.position = Vector3(sd * 1.57, 3.35, Meshes.WAP7_LEN / 2)
				ln.rotation_degrees = Vector3(0, 90 * sd, 0)
				c.add_child(ln)
				var lr := Mat.label("भारतीय रेल", 44, Color(1, 0.95, 0.8))
				lr.position = Vector3(sd * 1.57, 1.95, Meshes.WAP7_LEN / 2)
				lr.rotation_degrees = Vector3(0, 90 * sd, 0)
				c.add_child(lr)
			var fn := Mat.label("30212", 40, Color(1, 1, 1))
			fn.position = Vector3(0, 2.55, -0.03)
			fn.rotation_degrees = Vector3(0, 180, 0)
			c.add_child(fn)
		doors.append(dl)
	head_mesh = MeshInstance3D.new(); head_mesh.mesh = Meshes.wap7_lights(Mat.glow); cars[0].add_child(head_mesh)
	# tail lamp (red, flashing look) on the EOG
	var st := Meshes.begin()
	Meshes.ell(st, Vector3(0.0, 1.9, Meshes.LHB_LEN + 0.05), Vector3(0.12, 0.12, 0.05), Color(1, 0.05, 0.05), 8, 5)
	var tl := MeshInstance3D.new(); tl.mesh = Meshes.finish(st, Mat.glow); cars[CARS - 1].add_child(tl)
	# X board on the last coach
	var xb := Mat.label("X", 90, Color(1, 0.95, 0.2))
	xb.position = Vector3(0, 2.7, Meshes.LHB_LEN + 0.06)
	cars[CARS - 1].add_child(xb)
	head_light = SpotLight3D.new()
	head_light.position = Vector3(0, 3.9, -0.2)
	head_light.spot_range = 300
	head_light.spot_angle = 13
	head_light.light_energy = 0
	head_light.light_color = Color(1, 0.97, 0.88)
	cars[0].add_child(head_light)
	_build_cab()

func _build_cab() -> void:
	# WAP-7 cab interior (seen from the driver camera)
	cab = Node3D.new()
	cars[0].add_child(cab)
	var st := Meshes.begin()
	Meshes.box(st, -1.45, 1.45, 1.2, 2.25, 0.9, 2.0, Color(0.33, 0.36, 0.4))
	Meshes.quad(st, Vector3(-1.45, 2.25, 0.9), Vector3(1.45, 2.25, 0.9), Vector3(1.45, 2.5, 2.0), Vector3(-1.45, 2.5, 2.0), Color(0.24, 0.27, 0.3), 1.0, Vector3(0, 2.0, 1.5))
	# windscreen frame + centre pillar
	Meshes.box(st, -1.5, -1.38, 2.6, 3.95, 0.6, 1.4, Color(0.75, 0.73, 0.68))
	Meshes.box(st, 1.38, 1.5, 2.6, 3.95, 0.6, 1.4, Color(0.75, 0.73, 0.68))
	Meshes.box(st, -1.5, 1.5, 3.72, 3.98, 0.6, 3.6, Color(0.8, 0.78, 0.72))
	Meshes.box(st, -0.08, 0.08, 2.7, 3.75, 0.62, 0.9, Color(0.75, 0.73, 0.68))
	Meshes.box(st, -1.5, 1.5, 2.5, 2.95, 0.4, 0.95, Color(0.75, 0.73, 0.68))
	# side walls
	Meshes.box(st, -1.55, -1.5, 1.2, 3.95, 0.5, 3.6, Color(0.78, 0.76, 0.7))
	Meshes.box(st, 1.5, 1.55, 1.2, 3.95, 0.5, 3.6, Color(0.78, 0.76, 0.7))
	# master controller and brake handles
	Meshes.cyl(st, Vector3(-0.9, 2.3, 1.6), Vector3(-0.9, 2.55, 1.6), 0.05, 0.04, Color(0.1, 0.1, 0.1), 6)
	Meshes.ell(st, Vector3(-0.9, 2.58, 1.6), Vector3(0.06, 0.06, 0.06), Color(0.8, 0.1, 0.1), 6, 4)
	Meshes.cyl(st, Vector3(-0.35, 2.3, 1.7), Vector3(-0.35, 2.5, 1.7), 0.04, 0.035, Color(0.1, 0.1, 0.1), 6)
	Meshes.ell(st, Vector3(-0.35, 2.52, 1.7), Vector3(0.05, 0.05, 0.05), Color(0.1, 0.1, 0.1), 6, 4)
	var mi := MeshInstance3D.new(); mi.mesh = Meshes.finish(st, Mat.vcol); cab.add_child(mi)
	# analogue gauges + display
	var st2 := Meshes.begin()
	Meshes.quad(st2, Vector3(-1.1, 2.29, 1.0), Vector3(-0.55, 2.29, 1.0), Vector3(-0.55, 2.47, 1.85), Vector3(-1.1, 2.47, 1.85), Color(0.02, 0.06, 0.12), 1.0, Vector3(-0.8, 2.0, 1.4))
	Meshes.quad(st2, Vector3(-0.4, 2.29, 1.0), Vector3(0.2, 2.29, 1.0), Vector3(0.2, 2.47, 1.85), Vector3(-0.4, 2.47, 1.85), Color(0.02, 0.06, 0.12), 1.0, Vector3(0, 2.0, 1.4))
	var sc := MeshInstance3D.new(); sc.mesh = Meshes.finish(st2, Mat.glow); cab.add_child(sc)
	speed_label = Mat.label("0", 40, Color(0.4, 1, 0.6))
	speed_label.position = Vector3(-0.82, 2.4, 1.42)
	speed_label.rotation_degrees = Vector3(-77, 0, 0)
	speed_label.pixel_size = 0.0035
	cab.add_child(speed_label)
	info_label = Mat.label("", 22, Color(0.7, 0.85, 1))
	info_label.position = Vector3(-0.1, 2.4, 1.42)
	info_label.rotation_degrees = Vector3(-77, 0, 0)
	info_label.pixel_size = 0.0022
	cab.add_child(info_label)
	cab.visible = false

func update(s_moved: float, dt: float, target_open: bool) -> void:
	for w in wheels:
		w.rotation.x = -s_moved / 0.46
	var want := 1.0 if target_open else 0.0
	door_open = move_toward(door_open, want, dt / 1.8)
	for dl in doors:
		for d in dl:
			if d["side"] < 0:
				# LHB doors swing inwards: show as the panel moving into the coach
				var o := door_open
				d["node"].position = Vector3(-1.62 + o * 0.9, 0, d["z0"])
				d["node"].rotation_degrees = Vector3(0, -o * 85.0 * (1.0 if d["z0"] < 5 else -1.0), 0)

## train-local positions of the open left doors
func door_points() -> Array:
	var out := []
	for i in CARS:
		for d in doors[i]:
			if d["side"] < 0:
				out.append(Vector3(-1.7, 0, car_z[i] + d["z0"] + 0.5))
	return out
