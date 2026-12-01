extends Node3D
class_name VBTrain
## The 20-car Vande Bharat rake. Local z=0 is the front tip, the rake extends towards +z.

const CARS := 20
const PITCH := 23.6   # car length + gangway
var length_m := CARS * PITCH
var cars: Array[Node3D] = []
var car_meshes: Array[MeshInstance3D] = []
var doors := []        # [car][k] -> {node, z0, side}
var wheels: Array[Node3D] = []
var door_open := 0.0   # 0 closed .. 1 fully open (left side)
var head_light: SpotLight3D
var cab: Node3D
var speed_label: Label3D
var info_label: Label3D
var head_mesh: MeshInstance3D

func build() -> void:
	var m_front := Meshes.vb_car(Mat.body, true, false, false)
	var m_rear := Meshes.vb_car(Mat.body, false, true, false)
	var m_mid := Meshes.vb_car(Mat.body, false, false, false)
	var m_panto := Meshes.vb_car(Mat.body, false, false, true)
	var m_door := Meshes.vb_door(Mat.body)
	var m_wheel := Meshes.wheelset(Mat.vcol)
	for i in CARS:
		var c := Node3D.new()
		c.position = Vector3(0, 0, i * PITCH)
		add_child(c)
		cars.append(c)
		var mi := MeshInstance3D.new()
		if i == 0: mi.mesh = m_front
		elif i == CARS - 1: mi.mesh = m_rear
		elif i in [2, 6, 11, 15]: mi.mesh = m_panto
		else: mi.mesh = m_mid
		c.add_child(mi)
		car_meshes.append(mi)
		var dl := []
		for dz in [1.4, Meshes.VB_LEN - 2.6]:
			if (i == 0 and dz < 5) or (i == CARS - 1 and dz > Meshes.VB_LEN - 5): continue
			for sd in [-1.0, 1.0]:
				var d := MeshInstance3D.new()
				d.mesh = m_door
				d.position = Vector3(sd * 1.635, 0, dz)
				c.add_child(d)
				dl.append({"node": d, "z0": dz, "side": sd})
		doors.append(dl)
		for az in [1.75, 4.25, Meshes.VB_LEN - 4.25, Meshes.VB_LEN - 1.75]:
			var w := MeshInstance3D.new()
			w.mesh = m_wheel
			w.position = Vector3(0, 0.46, az)
			c.add_child(w)
			wheels.append(w)
		# coach number on both sides
		var code: String = Route.COACHES[i]
		for sd in [-1.0, 1.0]:
			var l := Mat.label(code, 64, Color(0.1, 0.15, 0.4))
			l.position = Vector3(sd * 1.64, 3.35, 4.2 if i > 0 else 11.0)
			l.rotation_degrees = Vector3(0, 90 * sd, 0)
			c.add_child(l)
		if i == 0 or i == CARS - 1:
			for sd in [-1.0, 1.0]:
				var l := Mat.label("वन्दे भारत", 80, Color(0.05, 0.2, 0.6))
				l.position = Vector3(sd * 1.64, 1.64, 14.0 if i == 0 else 9.0)
				l.rotation_degrees = Vector3(0, 90 * sd, 0)
				c.add_child(l)
	# lights
	head_mesh = MeshInstance3D.new(); head_mesh.mesh = Meshes.headlights(Mat.glow); cars[0].add_child(head_mesh)
	var st := Meshes.begin()
	for sd in [-1.0, 1.0]:
		Meshes.ell(st, Vector3(sd * 0.55, 1.62, Meshes.VB_LEN - 0.45), Vector3(0.12, 0.07, 0.05), Color(1, 0.05, 0.05), 8, 5)
	var tl := MeshInstance3D.new(); tl.mesh = Meshes.finish(st, Mat.glow); cars[CARS - 1].add_child(tl)
	head_light = SpotLight3D.new()
	head_light.position = Vector3(0, 3.0, 1.0)
	head_light.spot_range = 260
	head_light.spot_angle = 14
	head_light.light_energy = 0
	head_light.light_color = Color(1, 0.97, 0.88)
	cars[0].add_child(head_light)
	_build_cab()

func _build_cab() -> void:
	cab = Node3D.new()
	cars[0].add_child(cab)
	var st := Meshes.begin()
	# desk (dark grey console with a sloping top) and the windscreen frame
	Meshes.box(st, -1.4, 1.4, 1.2, 2.25, 1.6, 2.7, Color(0.2, 0.21, 0.23))
	Meshes.quad(st, Vector3(-1.4, 2.25, 1.6), Vector3(1.4, 2.25, 1.6), Vector3(1.4, 2.45, 2.7), Vector3(-1.4, 2.45, 2.7), Color(0.13, 0.13, 0.15), 1.0, Vector3(0, 0, 2.2))
	Meshes.box(st, -1.5, -1.38, 2.2, 3.7, 1.3, 2.0, Color(0.1, 0.1, 0.11))
	Meshes.box(st, 1.38, 1.5, 2.2, 3.7, 1.3, 2.0, Color(0.1, 0.1, 0.11))
	Meshes.box(st, -1.5, 1.5, 3.6, 3.8, 1.2, 4.2, Color(0.75, 0.75, 0.77))
	Meshes.box(st, -0.03, 0.03, 2.4, 3.6, 1.45, 1.5, Color(0.1, 0.1, 0.11))
	# cab side walls with windows
	Meshes.box(st, -1.55, -1.5, 1.2, 2.4, 2.0, 4.5, Color(0.7, 0.7, 0.72))
	Meshes.box(st, 1.5, 1.55, 1.2, 2.4, 2.0, 4.5, Color(0.7, 0.7, 0.72))
	Meshes.box(st, -1.55, -1.5, 3.3, 3.6, 2.0, 4.5, Color(0.7, 0.7, 0.72))
	Meshes.box(st, 1.5, 1.55, 3.3, 3.6, 2.0, 4.5, Color(0.7, 0.7, 0.72))
	var mi := MeshInstance3D.new(); mi.mesh = Meshes.finish(st, Mat.vcol); cab.add_child(mi)
	# two driver displays
	var st2 := Meshes.begin()
	Meshes.quad(st2, Vector3(-1.0, 2.36, 2.2), Vector3(-0.45, 2.36, 2.2), Vector3(-0.45, 2.44, 2.62), Vector3(-1.0, 2.44, 2.62), Color(0.02, 0.06, 0.14), 1.0, Vector3(-0.7, 2.0, 2.4))
	Meshes.quad(st2, Vector3(-0.3, 2.36, 2.2), Vector3(0.25, 2.36, 2.2), Vector3(0.25, 2.44, 2.62), Vector3(-0.3, 2.44, 2.62), Color(0.02, 0.06, 0.14), 1.0, Vector3(0, 2.0, 2.4))
	var sc := MeshInstance3D.new(); sc.mesh = Meshes.finish(st2, Mat.glow); cab.add_child(sc)
	speed_label = Mat.label("0", 40, Color(0.4, 1, 0.6))
	speed_label.position = Vector3(-0.72, 2.42, 2.4)
	speed_label.rotation_degrees = Vector3(-80, 0, 0)
	speed_label.pixel_size = 0.0035
	cab.add_child(speed_label)
	info_label = Mat.label("", 22, Color(0.7, 0.85, 1))
	info_label.position = Vector3(-0.02, 2.42, 2.4)
	info_label.rotation_degrees = Vector3(-80, 0, 0)
	info_label.pixel_size = 0.0022
	cab.add_child(info_label)
	cab.visible = false

func update(s_moved: float, dt: float, target_open: bool) -> void:
	for w in wheels:
		w.rotation.x = -s_moved / 0.46
	var want := 1.0 if target_open else 0.0
	door_open = move_toward(door_open, want, dt / 2.2)
	for dl in doors:
		for d in dl:
			if d["side"] < 0:
				var o := door_open
				var out := clampf(o * 3.0, 0, 1) * 0.08
				var slide := clampf((o - 0.3) / 0.7, 0, 1) * 1.15
				var dir := 1.0 if d["z0"] > 5 else -1.0
				d["node"].position = Vector3(-1.635 - out, 0, d["z0"] - dir * slide)

## world-space (train-local) positions of the open left doors
func door_points() -> Array:
	var out := []
	for i in CARS:
		for d in doors[i]:
			if d["side"] < 0:
				out.append(Vector3(-1.7, 0, i * PITCH + d["z0"] + 0.6))
	return out
