extends Node3D
## Avadh Assam Pilot: 15909 Barauni Jn -> Bathinda Jn (WAP-7 + 23 LHB).

const MPS := 110.0
const MASS := 1.32e6
const MAX_TE := 322e3
const POWER_W := 4.75e6
const SAVE := "user://save.cfg"
enum { MENU, HALT, RUN, DONE, SPAD }

var world: World
var train: VBTrain
var audio: Audio
var hud: Control
var menu: Control
var cam: Camera3D
var sun: DirectionalLight3D
var moon: DirectionalLight3D
var env: Environment
var sky_mat: ProceduralSkyMaterial

# ---- sim state ----
var phase := MENU
var start_i := 0
var target := 1                  # next station to stop at
var s := 0.0                     # route position of the front (m)
var v := 0.0                     # m/s
var power := 0.0                 # 0..1 lever
var brake := 0.0                 # 0..1 lever
var brake_act := 0.0
var emergency := false
var kavach := false
var kavach_warn := false
var doors_cmd := false
var doors_were_opened := false
var halt_need := 30.0            # seconds the doors must stay open
var halt_open_t := 0.0
var halt_wait_t := 0.0
var close_asked := false
var guard_given := false
var night_skip_done := false
var alight_left := 0
var alight_acc := 0.0
var clock := 600.0               # minutes
var sim_t := 0.0
var score := 0
var time_scale := 1
var paused := false
var vcd_t := 0.0
var vcd_alarm := false
var over_t := 0.0
var msg := ""
var msg_until := 0.0
var last_stop_msg := ""
var ann_soon := false
var ann_arr := false
var ann_zone := {}
var red_warned := -1
var moved := 0.0
var hold_moved := 0.0

var signals := []                # {id,pos,kind,red,clear_at,held,aspect,st}
var zones := []                  # {a,b,limit,name}
var sig_ptr := 0

# ---- cameras ----
var cam_mode := 0
var lineside_s := -1.0
var look_yaw := 0.0
var look_pitch := 0.0
const CAM_NAMES := ["कैब (लोको पायलट)", "छत के ऊपर", "ड्रोन", "बायाँ साइड", "दायाँ साइड", "पहिया कैमरा", "यात्री खिड़की (C13)", "दरवाज़ा कैमरा", "पीछे का कैब", "प्लेटफॉर्म कैमरा"]

func _ready() -> void:
	Mat.init()
	_make_environment()
	world = World.new()
	add_child(world)
	world.setup(self)
	train = VBTrain.new()
	add_child(train)
	train.build()
	cam = Camera3D.new()
	cam.fov = 62
	cam.near = 0.1
	cam.far = 4000
	add_child(cam)
	cam.current = true
	audio = Audio.new()
	add_child(audio)
	var layer := CanvasLayer.new()
	add_child(layer)
	hud = preload("res://hud.gd").new()
	hud.main = self
	hud.set_anchors_preset(Control.PRESET_FULL_RECT)
	layer.add_child(hud)
	menu = preload("res://menu.gd").new()
	menu.main = self
	menu.set_anchors_preset(Control.PRESET_FULL_RECT)
	layer.add_child(menu)
	_build_signals()
	# a nice background behind the menu
	s = Route.km(0) * 1000.0
	clock = 595
	world.update(s)
	_place_camera(0.0)
	if "--shots" in OS.get_cmdline_user_args():
		_shots()
	if "--simtest" in OS.get_cmdline_user_args():
		_simtest()
	if "--chaos" in OS.get_cmdline_user_args():
		_chaos()
	if "--resumetest" in OS.get_cmdline_user_args():
		_resumetest()
	if "--sweep" in OS.get_cmdline_user_args():
		_sweep()

func _chaos() -> void:
	start_from(int(OS.get_cmdline_user_args()[1]) if OS.get_cmdline_user_args().size() > 1 else 0, false)
	var rng := RandomNumberGenerator.new(); rng.seed = 5
	var end_m := Route.km(Route.count() - 1) * 1000.0
	var n := 0
	while s < end_m - 100 and n < 60000:
		n += 1
		if phase == HALT:
			if not doors_cmd and not guard_given: hud._doors()
			if close_asked and doors_cmd: hud._doors()
			for k in 40: _step(0.25)
			if guard_given or n % 50 == 0:
				phase = RUN
				target = mini(target, Route.count() - 1)
			continue
		if phase == SPAD or phase == DONE: phase = RUN
		v = rng.randf_range(5, 36); power = rng.randf(); brake = 0.0 if rng.randf() < 0.7 else rng.randf()
		vcd_t = rng.randf_range(0, 90)
		for k in 8: _step(0.25)
		_process(0.05)
		if n % 2000 == 0:
			print("km ", s / 1000.0, " target ", target, " phase ", phase)
			await get_tree().process_frame
	print("CHAOS DONE ", n, " km ", s / 1000.0)
	get_tree().quit()

func _sweep() -> void:
	var st0 := 20 if "--leg2" in OS.get_cmdline_user_args() else 0
	start_from(st0, false)
	for f in 10: await get_tree().process_frame
	hud._doors()
	time_scale = 8
	for f in 400:
		await get_tree().process_frame
		if close_asked and doors_cmd: hud._doors()
		if guard_given: break
	print("LEG2 guard=", guard_given, " clock=", Route.hhmm(clock), " phase=", phase)
	brake = 0; power = 1.0
	for f in 600:
		await get_tree().process_frame
		vcd_t = 0
		if v * 3.6 > _limit_now() - 5: power = 0.0
		else: power = 1.0
	print("DRIVE s=", s / 1000.0, " v=", v * 3.6, " phase=", phase, " clock=", Route.hhmm(clock), " msg=", msg)
	time_scale = 1
	for g in signals: g["held"] = false
	var end_m := Route.km(Route.count() - 1) * 1000.0
	var x := s
	var n := 0
	while x < end_m:
		x += 30.0
		s = x; v = 30.0; phase = RUN; clock = 1795.0 + (x - Route.km(0) * 1000.0) / 15000.0; emergency = false; kavach = false; power = 1.0; brake = 0.0; vcd_t = 0
		for g in signals: g["held"] = false
		var t0 := Time.get_ticks_usec()
		_process(0.05)
		var t1 := Time.get_ticks_usec()
		audio._process(0.016)
		var t2 := Time.get_ticks_usec()
		if t1 - t0 > 15000 or t2 - t1 > 8000: print("SLOW km ", int(s/1000.0), " main ", (t1-t0)/1000, "ms audio ", (t2-t1)/1000, "ms")
		await get_tree().process_frame
		n += 1
		if n % 500 == 0: print("km ", int(s / 1000.0), " nodes ", get_tree().get_node_count(), " obj ", Performance.get_monitor(Performance.OBJECT_COUNT), " world ", world.get_child_count(), " crowd ", world.crowd.size())
	print("SWEEP DONE ", n)
	get_tree().quit()

func _simtest() -> void:
	start_from(0, false)
	for f in 10: await get_tree().process_frame
	hud._doors()
	time_scale = 8
	for f in 90: await get_tree().process_frame
	print("T1 phase=", phase, " door=", train.door_open, " open_t=", halt_open_t, " crowd=", world.crowd.size(), " close_asked=", close_asked)
	hud._doors()
	for f in 40: await get_tree().process_frame
	print("T2 guard=", guard_given, " door=", train.door_open, " clock=", Route.hhmm(clock))
	brake = 0; power = 1.0
	for f in 260:
		await get_tree().process_frame
		vcd_t = 0
		if v * 3.6 > _limit_now() - 5: power = 0.0
		else: power = 1.0
	print("T3 s=", s, " v=", v * 3.6, " phase=", phase, " score=", score, " msg=", msg, " chunks=", world.chunks.size(), " fps=", Engine.get_frames_per_second())
	for nm in ["brake", "power", "eb"]:
		var r: Rect2 = hud._r(nm)
		var e := InputEventScreenTouch.new(); e.index = 0; e.pressed = true; e.position = r.position + Vector2(r.size.x * 0.5, r.size.y * 0.3)
		hud._input(e)
		await get_tree().process_frame
		var e2 := InputEventScreenTouch.new(); e2.index = 0; e2.pressed = false; e2.position = e.position
		hud._input(e2)
		await get_tree().process_frame
		print("T4 ", nm, " r=", r, " hudsize=", hud.size, " vis=", hud.visible, " paused=", paused, " brake=", brake, " power=", power, " emergency=", emergency)
	get_tree().quit()

func _shots() -> void:
	var args := OS.get_cmdline_user_args()
	var st := 0
	var off := 0.0
	var clk := -1.0
	for a in args:
		if a.begins_with("st="): st = int(a.substr(3))
		if a.begins_with("off="): off = float(a.substr(4))
		if a.begins_with("clock="): clk = float(a.substr(6))
	start_from(st, false)
	if off != 0.0:
		phase = RUN
		target = st + 1
		s += off
		v = 25.0
		world.base = s
		for c in world.get_children(): c.queue_free()
		world.chunks.clear(); world.stations.clear(); world.signal_nodes.clear(); world.crowd.clear(); world.crowd_station = -1
		for k in 16: world.update(s)
	if clk >= 0: clock = clk
	doors_cmd = "doors" in args
	for f in 40: await get_tree().process_frame
	var tag := "st%d_off%d" % [st, int(off)]
	for c in 10:
		cam_mode = c
		for f in 3: await get_tree().process_frame
		get_viewport().get_texture().get_image().save_png("/tmp/shots/%s_cam%d.png" % [tag, c])
	get_tree().quit()

func _make_environment() -> void:
	var we := WorldEnvironment.new()
	env = Environment.new()
	env.background_mode = Environment.BG_SKY
	var sky := Sky.new()
	sky_mat = ProceduralSkyMaterial.new()
	sky.sky_material = sky_mat
	env.sky = sky
	env.ambient_light_source = Environment.AMBIENT_SOURCE_SKY
	env.ambient_light_energy = 0.45
	env.tonemap_exposure = 0.9
	env.tonemap_white = 6.0
	env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
	env.fog_enabled = true
	env.fog_density = 0.0009
	env.fog_sky_affect = 0.4
	env.glow_enabled = false
	we.environment = env
	add_child(we)
	sun = DirectionalLight3D.new()
	sun.shadow_enabled = true
	sun.directional_shadow_max_distance = 90
	sun.directional_shadow_mode = DirectionalLight3D.SHADOW_ORTHOGONAL
	sun.light_energy = 1.2
	add_child(sun)
	moon = DirectionalLight3D.new()
	moon.light_color = Color(0.55, 0.62, 0.85)
	moon.light_energy = 0.0
	moon.rotation_degrees = Vector3(-50, 30, 0)
	add_child(moon)

# =====================================================================
#  route setup
# =====================================================================
func _build_signals() -> void:
	signals.clear(); zones.clear()
	var id := 0
	var rng := RandomNumberGenerator.new(); rng.seed = 2251
	for i in Route.count():
		var S := Route.km(i) * 1000.0
		# starter just ahead of the stop point, held until the guard's right-away
		signals.append({"id": id, "pos": S + 45.0, "kind": "starter", "red": false, "clear_at": -1.0, "held": true, "aspect": 0, "st": i}); id += 1
		if i == Route.count() - 1: break
		var S2 := Route.km(i + 1) * 1000.0
		signals.append({"id": id, "pos": S + 1200.0, "kind": "adv", "red": false, "clear_at": -1.0, "held": false, "aspect": 3, "st": -1}); id += 1
		var x := S + 3400.0
		while x < S2 - 3600.0:
			signals.append({"id": id, "pos": x, "kind": "auto", "red": rng.randf() < 0.06, "clear_at": -1.0, "held": false, "aspect": 3, "st": -1}); id += 1
			x += rng.randf_range(1800, 2600)
		signals.append({"id": id, "pos": S2 - 2300.0, "kind": "distant", "red": false, "clear_at": -1.0, "held": false, "aspect": 2, "st": -1}); id += 1
		signals.append({"id": id, "pos": S2 - 1150.0, "kind": "home", "red": false, "clear_at": -1.0, "held": false, "aspect": 1, "st": -1}); id += 1
		# caution orders on long sections
		var L := S2 - S
		if L > 40000:
			for q in int(L / 90000.0) + 1:
				var a := S + 8000 + rng.randf() * (L - 18000)
				zones.append({"a": a, "b": a + rng.randf_range(700, 1500), "limit": 75 if rng.randf() < 0.6 else 50, "name": "कॉशन ऑर्डर"})
	for br in Route.BRIDGES:
		zones.append({"a": br[0] * 1000.0 - 200, "b": br[1] * 1000.0 + 100, "limit": 100, "name": br[2]})
	zones.append({"a": 0.0, "b": 900.0, "limit": 30, "name": "यार्ड"})
	zones.append({"a": 1143000.0, "b": 1166000.0, "limit": 60, "name": "दिल्ली क्षेत्र"})
	zones.append({"a": 660000.0, "b": 669000.0, "limit": 50, "name": "लखनऊ यार्ड"})
	zones.append({"a": 390000.0, "b": 396500.0, "limit": 50, "name": "गोरखपुर यार्ड"})
	zones.append({"a": 1447500.0, "b": 1450000.0, "limit": 30, "name": "यार्ड"})
	zones.sort_custom(func(a, b): return a["a"] < b["a"])

func _limit_now() -> float:
	var l := MPS
	for z in zones:
		if s >= z["a"] and s - train.length_m <= z["b"]: l = minf(l, z["limit"])
	return l

func _next_zone() -> Dictionary:
	for z in zones:
		if z["a"] > s: return z
	return {}

func _next_signal() -> Dictionary:
	while sig_ptr < signals.size() and signals[sig_ptr]["pos"] < s - 2:
		sig_ptr += 1
	if sig_ptr < signals.size(): return signals[sig_ptr]
	return {}

func _update_aspects() -> void:
	var a0 := maxi(sig_ptr - 3, 0)
	var a1 := mini(sig_ptr + 12, signals.size() - 1)
	var nxt := 3
	for k in range(a1, a0 - 1, -1):
		var g: Dictionary = signals[k]
		if g["red"] and g["clear_at"] < 0 and g["pos"] - s < 2600:
			g["clear_at"] = sim_t + randf_range(20, 55)
		if g["red"] and g["clear_at"] >= 0 and sim_t > g["clear_at"]:
			g["red"] = false
		var a := 3
		if g["held"] or g["red"]: a = 0
		elif k == a1: a = 3
		else: a = 1 if nxt == 0 else (2 if nxt == 1 else 3)
		if a != g["aspect"]:
			g["aspect"] = a
			world.set_aspect(g["id"], a)
		nxt = a

# =====================================================================
#  start / save
# =====================================================================
func start_from(i: int, keep_score: bool) -> void:
	start_i = i
	target = i + 1
	s = Route.km(i) * 1000.0
	v = 0; power = 0; brake = 0.5; brake_act = 0.5
	emergency = false; kavach = false
	clock = float(Route.dep(i)) - 2.0
	score = _load_score() if keep_score else 0
	phase = HALT
	_reset_halt(true)
	for g in signals:
		g["held"] = g["kind"] == "starter" and g["st"] >= i
	sig_ptr = 0
	_next_signal()
	# rebuild the world around the start
	for c in world.get_children(): c.queue_free()
	world.chunks.clear(); world.stations.clear(); world.signal_nodes.clear(); world.crowd.clear(); world.crowd_station = -1; world.oncoming = null
	world.base = s
	for k in 14: world.update(s)
	menu.visible = false
	hud.visible = true
	_say("ड्यूटी शुरू: " + Route.hi(i) + " से गाड़ी " + Route.train_no_for_leg(i))
	var tn := Route.train_no_for_leg(i)
	audio.say("hi", "नमस्ते लोको पायलट जी। आप अवध असम एक्सप्रेस, गाड़ी संख्या " + Route.digits_hi(tn) + " चला रहे हैं। पहले बायीं ओर के दरवाज़े खोलिए ताकि यात्री चढ़ सकें।")
	_announce_ready(i)

func _reset_halt(at_start: bool) -> void:
	doors_cmd = false
	doors_were_opened = false
	halt_open_t = 0
	halt_wait_t = 0
	close_asked = false
	guard_given = false
	var st := target - 1
	var mins := maxf(2.0, float(Route.dep(st) - Route.arr(st))) if Route.arr(st) >= 0 and Route.dep(st) >= 0 else 2.0
	halt_need = clampf(mins * 9.0, 25.0, 80.0)
	alight_left = 0 if at_start else (40 if Route.big(st) else 20)
	ann_soon = false; ann_arr = false; ann_zone = {}

func _save() -> void:
	var cf := ConfigFile.new()
	cf.set_value("g", "station", target - 1 if phase == HALT else start_i)
	cf.set_value("g", "score", score)
	cf.save(SAVE)

# --- mid-run checkpoint: if Android stops giving touches, a restart continues from the same spot ---
var ckpt_t := 0.0
func _checkpoint() -> void:
	var cf := ConfigFile.new()
	cf.load(SAVE)
	if phase == RUN and v > 0.0:
		cf.set_value("run", "target", target)
		cf.set_value("run", "start_i", start_i)
		cf.set_value("run", "s", s)
		cf.set_value("run", "v", v)
		cf.set_value("run", "clock", clock)
		cf.set_value("run", "score", score)
	elif cf.has_section("run"):
		cf.erase_section("run")
	cf.save(SAVE)

func _resumetest() -> void:
	await get_tree().process_frame
	reset_save()
	start_from(3, false)
	s = Route.km(3) * 1000.0 + 9000.0; phase = RUN; v = 33.0; clock += 600; score = 77
	_checkpoint()
	print("CK has=", has_run_checkpoint())
	start_from(0, false)
	resume_run()
	print("RESUMED s=", s, " v=", v * 3.6, " phase=", phase, " target=", target, " score=", score)
	power = 0.5
	for f in 120: await get_tree().process_frame
	print("AFTER s=", s, " v=", v * 3.6, " phase=", phase, " msg=", msg)
	get_tree().quit()

func has_run_checkpoint() -> bool:
	var cf := ConfigFile.new()
	return cf.load(SAVE) == OK and cf.has_section("run")

func resume_run() -> void:
	var cf := ConfigFile.new()
	if cf.load(SAVE) != OK or not cf.has_section("run"):
		start_from(saved_station(), true)
		return
	var tg: int = cf.get_value("run", "target", 1)
	start_from(clampi(tg - 1, 0, Route.count() - 2), true)
	start_i = cf.get_value("run", "start_i", tg - 1)
	s = cf.get_value("run", "s", s)
	clock = cf.get_value("run", "clock", clock)
	score = cf.get_value("run", "score", score)
	v = cf.get_value("run", "v", 0.0)
	power = 0.0; brake = 0.0; brake_act = 0.0
	phase = RUN
	guard_given = true; doors_cmd = false
	for g in signals:
		if g["pos"] < s: g["held"] = false
	sig_ptr = 0
	_next_signal()
	for c in world.get_children(): c.queue_free()
	world.chunks.clear(); world.stations.clear(); world.signal_nodes.clear(); world.crowd.clear(); world.crowd_station = -1; world.oncoming = null
	world.base = s
	for k in 14: world.update(s)
	audio.queue.clear()
	_say("जहाँ छोड़ा था वहीं से गाड़ी चल रही है — पावर/ब्रेक संभालिए")

func saved_station() -> int:
	var cf := ConfigFile.new()
	if cf.load(SAVE) != OK: return 0
	return clampi(cf.get_value("g", "station", 0), 0, Route.count() - 2)

func _load_score() -> int:
	var cf := ConfigFile.new()
	if cf.load(SAVE) != OK: return 0
	return cf.get_value("g", "score", 0)

func reset_save() -> void:
	DirAccess.remove_absolute(ProjectSettings.globalize_path(SAVE))

# =====================================================================
#  frame
# =====================================================================
var slow_t := 0.0
var quality := 2
func _notification(what: int) -> void:
	if what == NOTIFICATION_APPLICATION_PAUSED or what == NOTIFICATION_APPLICATION_FOCUS_OUT or what == NOTIFICATION_WM_CLOSE_REQUEST:
		if hud != null and hud.visible: _checkpoint()

func _process(delta: float) -> void:
	ckpt_t += delta
	if ckpt_t > 4.0 and hud != null and hud.visible and not paused:
		ckpt_t = 0.0
		_checkpoint()
	var dt := minf(delta, 0.05)
	# if the phone is struggling, lower the graphics so the controls stay responsive
	if delta > 0.045: slow_t += delta
	else: slow_t = maxf(0.0, slow_t - delta * 0.5)
	if slow_t > 2.5 and quality > 0:
		quality -= 1; slow_t = 0.0
		if quality == 1:
			get_viewport().scaling_3d_scale = 0.55
			sun.shadow_enabled = false
		else:
			get_viewport().scaling_3d_scale = 0.42
			get_viewport().msaa_3d = Viewport.MSAA_DISABLED
			if time_scale > 4: time_scale = 4
		_say("फोन धीमा है: ग्राफ़िक्स हल्के किए गए")
	if phase != MENU and not paused:
		var total := dt * time_scale
		while total > 0.0:
			var st := minf(0.05, total)
			_step(st)
			total -= st
	# floating origin
	if s - world.base > 3000.0:
		var shift := s - world.base
		shift = floor(shift / 1000.0) * 1000.0
		world.rebase(shift)
	world.update(s)
	train.position = Vector3(0, World.RH, world.zpos(s))
	train.update(s, dt * (1 if paused else time_scale), doors_cmd)
	var passing := world.update_oncoming(s, dt * time_scale, phase == RUN and not paused)
	_crowd(dt * (0 if paused else time_scale))
	_lighting()
	_place_camera(dt)
	audio.speed = v; audio.power = power if _traction_ok() else 0.0; audio.brake = brake_act
	audio.beep = vcd_alarm or kavach_warn or over_t > 0.4
	audio.door_beep = train.door_open > 0.02 and train.door_open < 0.98 and not doors_cmd
	audio.tunnel = Route.in_tunnel(s / 1000.0)
	audio.passing = lerpf(audio.passing, 1.0 if passing else 0.0, dt * 3)
	train.speed_label.text = "%d" % int(round(v * 3.6))
	train.info_label.text = "%s\n%.1f km" % [Route.en(target) if target < Route.count() else "", (Route.km(mini(target, Route.count() - 1)) * 1000.0 - s) / 1000.0]
	hud.queue_redraw()

func _traction_ok() -> bool:
	return train.door_open < 0.01 and not doors_cmd and not emergency

func _step(dt: float) -> void:
	sim_t += dt
	if phase == DONE or phase == SPAD:
		v = maxf(0, v - 1.2 * dt)
		return
	_update_aspects()
	# vigilance
	if v > 1: vcd_t += dt
	else: vcd_t = 0
	if vcd_t > 60 and not vcd_alarm:
		vcd_alarm = true; _say("VCD बटन दबाइए! (कोई भी बटन/लीवर छूने से भी चलेगा)")
	if vcd_alarm and vcd_t > 75:
		vcd_alarm = false; vcd_t = 0; score -= 50
		audio.urgent("सतर्कता बटन नहीं दबाया।")
		_say("VCD नहीं दबाया (-50) — ब्रेक आप ही लगाएँगे")
	if phase == HALT: _halt_step(dt)
	else: clock += dt / 60.0
	# --- physics ---
	var cmd := brake  # no automatic brake: only the driver brakes
	if emergency: cmd = 1.0
	brake_act += (cmd - brake_act) * minf(1.0, dt / 1.2)
	var F := 0.0
	if power > 0.01 and _traction_ok():
		F = power * minf(MAX_TE, POWER_W / maxf(v, 1.0))
	if power > 0.05 and not _traction_ok() and doors_cmd and msg_until < sim_t:
		_say("दरवाज़े खुले हैं: ट्रैक्शन बंद (डोर इंटरलॉक)")
	var res := (14e3 + 9 * v * v * 3.6) if v > 0.01 else 0.0
	var dec := brake_act * 1.15 + (0.35 if emergency else 0.0)
	var a := (F - res) / MASS - (dec if v > 0 else 0.0)
	v = maxf(0.0, v + a * dt)
	# brakes hold the train once it has (almost) stopped: no creeping
	if F == 0.0 and brake_act > 0.05 and v < 0.6: v = 0.0
	s += v * dt
	moved += v * dt
	if emergency and v == 0.0:
		emergency = false
		_say("गाड़ी रुक गई। अब ब्रेक छोड़कर पावर दीजिए।")
	# --- limits & Kavach ---
	var lim := _limit_now()
	var kmh := v * 3.6
	kavach_warn = false
	kavach = false
	# free driving: speed limits are advice only (no penalty, no warning beeps)
	over_t = 0
	var g := _next_signal()
	if not g.is_empty():
		var dist: float = g["pos"] - s
		if g["aspect"] == 0 and v > 0.3:
			if dist < 1800 and red_warned != g["id"] and g["kind"] != "starter" and phase == RUN:
				red_warned = g["id"]
				audio.say("hi", "सावधान, आगे सिग्नल लाल है।")
		if dist < 0 and g["aspect"] == 0 and v > 0.1:
			_spad()
	# --- run phase events ---
	if phase == RUN:
		var to_stop := Route.km(target) * 1000.0 - s
		if not ann_soon and to_stop < 7000 and to_stop > 2500:
			ann_soon = true; _announce_soon(to_stop)
		if not ann_arr and to_stop < 1400:
			ann_arr = true; _announce_arriving()
		var z := _next_zone()
		if not z.is_empty() and z["a"] - s < 1600 and not ann_zone.has(z["a"]):
			ann_zone[z["a"]] = true
			if z["name"] == "कॉशन ऑर्डर":
				audio.say("hi", "कॉशन ऑर्डर। आगे गति %d किलोमीटर प्रति घंटा रखें।" % z["limit"])
			elif "पुल" in z["name"]:
				audio.say("hi", "आगे %s है।" % z["name"])
			_say("आगे: %s — %d km/h" % [z["name"], z["limit"]])
		world.set_info(target, "%s  %s  PF %d\n%s  %s" % [Route.train_no_for_leg(target - 1), Route.hi(target), Route.pf(target), "आ रही है" if to_stop < 3000 else "समय पर", Route.hhmm(Route.arr(target))])
		if v == 0.0 and to_stop < 40.0 and to_stop > -150.0:
			_arrive(to_stop)
		elif v == 0.0 and to_stop >= 40.0 and to_stop < 900.0 and msg_until < sim_t:
			_say("स्टॉप बोर्ड अभी %d मीटर आगे है" % int(to_stop))
		elif to_stop < -40.0 and v == 0.0 and msg_until < sim_t:
			_say("आप स्टॉप बोर्ड से आगे निकल गए!")

func _halt_step(dt: float) -> void:
	var st := target - 1
	if doors_cmd and train.door_open > 0.95:
		doors_were_opened = true
		halt_open_t += dt
	else:
		halt_wait_t += dt
	var dep := float(Route.dep(st)) if Route.dep(st) >= 0 else clock
	var arrm := float(Route.arr(st)) if Route.arr(st) >= 0 else dep - 2
	# the clock runs towards departure while the doors are open
	if doors_were_opened and clock < dep:
		clock = minf(dep, clock + dt * maxf(0.2, (dep - arrm)) / halt_need)
	elif not doors_were_opened:
		clock += dt / 60.0
	if st == Route.NIGHT and doors_were_opened and halt_open_t > 18 and not night_skip_done:
		night_skip_done = true
		clock = 1790.0
		_say("रात का विश्राम। सुबह 05:50 — अब गाड़ी 22439 बनकर कटरा जाएगी")
		audio.say("hi", "नई दिल्ली पहुँचकर रात का विश्राम हुआ। अब सुबह के पाँच बजकर पचास मिनट हैं। यही रेक अब गाड़ी संख्या दो दो चार तीन नौ बनकर श्री माता वैष्णो देवी कटरा जाएगी।")
		halt_open_t = 0.0
		alight_left = 0
		_announce_ready(st)
	if st == Route.count() - 1:
		if doors_were_opened and halt_open_t > 15 and phase != DONE:
			phase = DONE
			audio.say("hi", "बधाई हो लोको पायलट जी! आपने अवध असम एक्सप्रेस को बरौनी से बठिंडा तक पहुँचा दिया। आपका स्कोर %d है।" % score)
			_say("ड्यूटी पूरी! स्कोर %d" % score)
			_save()
		return
	if not doors_were_opened and halt_wait_t > 25 and msg_until < sim_t:
		_say("बायीं ओर के दरवाज़े खोलिए (दरवाज़ा बटन)")
	if doors_were_opened and halt_open_t >= halt_need and not close_asked:
		close_asked = true
		audio.say("hi", "गार्ड: लोको पायलट जी, दरवाज़े बंद कीजिए।")
		_say("गार्ड: दरवाज़े बंद कीजिए")
	if close_asked and not doors_cmd and train.door_open < 0.01 and not guard_given:
		guard_given = true
		for g in signals:
			if g["kind"] == "starter" and g["st"] == st: g["held"] = false
		audio.whistle()
		var nx := target
		var dist := int(Route.km(nx) - Route.km(st))
		audio.say("hi", "गार्ड साहब ने हरी झंडी दिखा दी है। अगला ठहराव %s, दूरी %d किलोमीटर।" % [Route.hi(nx), dist])
		_say("हरी झंडी! अगला ठहराव %s (%d km)" % [Route.hi(nx), dist])
	if v > 0.3 and not guard_given and absf(s - Route.km(st) * 1000.0) < 200:
		if msg_until < sim_t:
			score -= 20
			audio.urgent("रुकिए! अभी हरी झंडी नहीं मिली।")
			_say("हरी झंडी से पहले चल पड़े (-20)")
	if s > Route.km(st) * 1000.0 + 60 and (guard_given or s > Route.km(st) * 1000.0 + 250):
		# left the platform (even without the green flag): the run continues normally
		if not guard_given:
			guard_given = true; doors_cmd = false
			for g in signals:
				if g["kind"] == "starter" and g["st"] == st: g["held"] = false
		phase = RUN
		if not doors_were_opened:
			score -= 60
			_say("दरवाज़े नहीं खोले — यात्री नहीं उतर/चढ़ पाए (-60)")

func _arrive(to_stop: float) -> void:
	var err := int(round(absf(to_stop)))
	var pts := 100 if err <= 3 else (70 if err <= 10 else (40 if err <= 25 else 10))
	var late := clock - Route.arr(target)
	var lp := 50 if absf(late) <= 3 else (20 if late <= 15 and late > 0 else 5)
	score += pts + lp
	var acc := "एकदम सही जगह रोका!" if err <= 3 else ("बढ़िया रोका।" if err <= 10 else ("ठीक है।" if err <= 25 else "निशान से दूर रुके।"))
	var lt := "समय पर" if absf(late) <= 3 else ("%d मिनट लेट" % int(late) if late > 0 else "%d मिनट जल्दी" % int(-late))
	last_stop_msg = "%s: %s (%d m, +%d)  %s (+%d)" % [Route.hi(target), acc, err, pts, lt, lp]
	_say(last_stop_msg)
	target += 1
	phase = HALT
	_reset_halt(false)
	var st := target - 1
	var tn := Route.train_no_for_leg(st - 1) if st > 0 else Route.TRAIN1
	audio.announce([["hi", "यात्रीगण कृपया ध्यान दें। %s से चलकर %s को जाने वाली गाड़ी संख्या %s, अवध असम एक्सप्रेस, प्लेटफॉर्म संख्या %d पर खड़ी है।" % [Route.from_hi(st - 1), Route.dest_hi(st - 1), Route.digits_hi(tn), Route.pf(st)]]])
	audio.say("hi", acc + " अब बायीं ओर के दरवाज़े खोलिए।")
	world.set_info(st, "%s  %s\nप्लेटफॉर्म %d पर खड़ी है" % [tn, Route.dest_hi(st - 1), Route.pf(st)])
	_save()

func _spad() -> void:
	score -= 100
	var g := _next_signal()
	if not g.is_empty(): g["held"] = false; g["red"] = false; g["aspect"] = 1
	audio.urgent("लाल सिग्नल पार हो गया! यह गंभीर गलती है।")
	_say("लाल सिग्नल पार (SPAD) -100")

func _announce_soon(to_stop: float) -> void:
	var st := target
	var eta := clock + (to_stop / maxf(15.0, v)) / 60.0
	var late := int(round(eta - Route.arr(st)))
	var tn := Route.train_no_for_leg(st - 1)
	var dl := " अपने निर्धारित समय से %d मिनट की देरी से" % late if late >= 5 else ""
	var lines := [["hi", "यात्रीगण कृपया ध्यान दें। %s से चलकर %s को जाने वाली गाड़ी संख्या %s, अवध असम एक्सप्रेस,%s थोड़ी ही देर में प्लेटफॉर्म संख्या %d पर आने वाली है।" % [Route.from_hi(st - 1), Route.dest_hi(st - 1), Route.digits_hi(tn), dl, Route.pf(st)]],
		["en", "May I have your attention please. Train number %s, %s to %s Avadh Assam Express,%s is expected shortly on platform number %d." % [Route.digits_en(tn), Route.from_en(st - 1), Route.dest_en(st - 1), " running late by %d minutes," % late if late >= 5 else "", Route.pf(st)]]]
	if Route.punjab(st):
		lines.append(["pa", "ਯਾਤਰੀ ਕਿਰਪਾ ਕਰਕੇ ਧਿਆਨ ਦੇਣ। ਗੱਡੀ ਨੰਬਰ %s ਅਵਧ ਅਸਮ ਐਕਸਪ੍ਰੈਸ ਥੋੜ੍ਹੀ ਦੇਰ ਵਿੱਚ ਪਲੇਟਫਾਰਮ ਨੰਬਰ %d ਉੱਤੇ ਆਉਣ ਵਾਲੀ ਹੈ।" % [" ".join(tn.split("")), Route.pf(st)]])
	var coaches := []
	var sp := {"WAP-7": "इंजन", "HCP": "पार्सल यान", "EOG": "पावर कार", "GN": "जनरल", "PC": "पैंट्री कार", "HA1": "एच ए वन"}
	for c in Route.COACHES:
		if sp.has(c): coaches.append(sp[c])
		else: coaches.append(c.substr(0, 1) + " " + c.substr(1))
	lines.append(["hi", "इंजन की ओर से डिब्बों की स्थिति इस प्रकार है: " + ", ".join(coaches) + "।"])
	audio.announce(lines)
	_say("%s: गाड़ी आने की घोषणा" % Route.hi(st))

func _announce_arriving() -> void:
	var st := target
	var tn := Route.train_no_for_leg(st - 1)
	audio.announce([["hi", "यात्रीगण कृपया ध्यान दें। गाड़ी संख्या %s, %s से %s जाने वाली अवध असम एक्सप्रेस, प्लेटफॉर्म संख्या %d पर आ रही है।" % [Route.digits_hi(tn), Route.from_hi(st - 1), Route.dest_hi(st - 1), Route.pf(st)]],
		["en", "Train number %s, Avadh Assam Express, is arriving on platform number %d." % [Route.digits_en(tn), Route.pf(st)]]])
	_say("%s — प्लेटफॉर्म %d, स्टॉप बोर्ड पर रोकिए" % [Route.hi(st), Route.pf(st)])

func _announce_ready(st: int) -> void:
	var tn := Route.train_no_for_leg(st)
	audio.announce([["hi", "यात्रीगण कृपया ध्यान दें। %s से चलकर %s को जाने वाली गाड़ी संख्या %s, अवध असम एक्सप्रेस, प्लेटफॉर्म संख्या %d पर खड़ी है और %s बजे चलेगी।" % [Route.from_hi(st), Route.dest_hi(st), Route.digits_hi(tn), Route.pf(st), Route.hhmm(Route.dep(st))]],
		["en", "Train number %s, %s to %s Avadh Assam Express, is ready on platform number %d." % [Route.digits_en(tn), Route.from_en(st), Route.dest_en(st), Route.pf(st)]]])
	world.set_info(st, "%s  %s\nPF %d  %s" % [tn, Route.dest_hi(st), Route.pf(st), Route.hhmm(Route.dep(st))])

func _say(t: String) -> void:
	msg = t
	msg_until = sim_t + 6.0

# =====================================================================
#  crowd glue
# =====================================================================
func _crowd(dt: float) -> void:
	if world.crowd_station < 0 or not world.stations.has(world.crowd_station): return
	var stn: Node3D = world.stations[world.crowd_station]
	var at_this := phase == HALT and target - 1 == world.crowd_station
	var pts := []
	if at_this and train.door_open > 0.9:
		var off := train.position.z - stn.position.z
		for dp in train.door_points():
			pts.append(Vector3(dp.x, 0, dp.z + off))
		# passengers stepping out
		if alight_left > 0:
			alight_acc += dt * 3.0
			while alight_acc >= 1.0 and alight_left > 0:
				alight_acc -= 1.0
				alight_left -= 1
				world.alight_one(pts[randi() % pts.size()])
	world.update_crowd(dt, at_this and train.door_open > 0.9, pts, alight_left < 10)

# =====================================================================
#  lighting
# =====================================================================
func _lighting() -> void:
	var h := fposmod(clock, 1440.0) / 60.0
	var rise := 6.9; var set_ := 17.45
	var day := clampf((h - rise) / (set_ - rise), -0.2, 1.2)
	var elev := sin(clampf(day, 0, 1) * PI) * 42.0
	var tw := 0.0  # twilight factor
	if h < rise: tw = clampf((h - (rise - 0.8)) / 0.8, 0, 1)
	elif h > set_: tw = clampf(((set_ + 0.8) - h) / 0.8, 0, 1)
	var daylight := clampf(elev / 12.0, 0, 1)
	var night := 1.0 - maxf(daylight, tw * 0.6)
	# leg 1 runs west (sun rises behind, sets ahead); leg 2 runs north-west
	var heading := 0.0 if s < 1000000.0 else -45.0
	var az := lerpf(-90.0, 90.0, clampf(day, 0, 1)) + heading
	sun.rotation_degrees = Vector3(-maxf(elev, 3.0), 180.0 + az, 0)
	var warm := 1.0 - clampf(elev / 25.0, 0, 1)
	sun.light_color = Color(1, 0.95, 0.85).lerp(Color(1, 0.62, 0.35), warm)
	var tunnel := Route.in_tunnel(s / 1000.0) and cam_mode in [0, 1, 5, 6, 7, 8]
	sun.light_energy = (0.0 if tunnel else 0.95 * daylight)
	sun.shadow_enabled = daylight > 0.05 and quality == 2
	moon.light_energy = 0.0 if tunnel else 0.18 * night
	env.ambient_light_energy = (0.06 if tunnel else lerpf(0.45, 0.1, night))
	sky_mat.sky_top_color = Color(0.32, 0.5, 0.78).lerp(Color(0.02, 0.03, 0.08), night)
	sky_mat.sky_horizon_color = Color(0.72, 0.76, 0.8).lerp(Color(0.9, 0.55, 0.35), warm * (1 - night)).lerp(Color(0.05, 0.06, 0.12), night)
	sky_mat.ground_horizon_color = sky_mat.sky_horizon_color
	sky_mat.ground_bottom_color = Color(0.2, 0.2, 0.2).lerp(Color(0.02, 0.02, 0.03), night)
	sky_mat.sun_angle_max = 30
	# winter fog in the mornings north of Kanpur
	var fog := 0.0007
	if s > 500000.0 and h > 5.0 and h < 10.0: fog = 0.0007 + 0.0035 * (1.0 - absf(h - 7.0) / 3.0)
	env.fog_density = fog
	env.fog_light_color = sky_mat.sky_horizon_color
	train.head_light.light_energy = 6.0 * night if not tunnel else 6.0
	train.head_light.visible = night > 0.2 or tunnel

# =====================================================================
#  cameras
# =====================================================================
func next_camera() -> void:
	cam_mode = (cam_mode + 1) % 10
	look_yaw = 0; look_pitch = 0
	_say("कैमरा: " + CAM_NAMES[cam_mode])

func _place_camera(_dt: float) -> void:
	var tz := train.position.z
	var y0 := World.RH
	var pos := Vector3.ZERO
	var target_p := Vector3.ZERO
	var use_look := true
	var fixed_dir := Vector3(0, 0, -1)
	for i in train.car_meshes.size():
		train.car_meshes[i].visible = true
	train.cab.visible = false
	train.head_mesh.visible = cam_mode != 0
	match cam_mode:
		0:
			pos = Vector3(-0.6, y0 + 3.05, tz + 2.3); use_look = false; fixed_dir = Vector3(0, -0.07, -1)
			train.car_meshes[0].visible = false; train.cab.visible = true
		1:
			pos = Vector3(0, y0 + 6.2, tz + 12.0); use_look = false; fixed_dir = Vector3(0, -0.12, -1)
		2:
			pos = Vector3(-34, 28, tz + 90); target_p = Vector3(0, 2, tz + 40)
		3:
			pos = Vector3(-13, 3.8, tz + 55); target_p = Vector3(0, 2.6, tz + 10)
		4:
			pos = Vector3(9.8, 3.6, tz + 55); target_p = Vector3(0, 2.6, tz + 10)
		5:
			pos = Vector3(2.55, y0 + 0.6, tz + 7.0); target_p = Vector3(1.3, y0 + 0.45, tz + 24)
		6:
			var cz: float = tz + VBTrain.z_of(5) + 12.0
			pos = Vector3(-0.9, y0 + 2.45, cz); use_look = false; fixed_dir = Vector3(-1, -0.05, 0)
			train.car_meshes[5].visible = false
		7:
			var dz: float = tz + VBTrain.z_of(1) + 1.2
			pos = Vector3(-1.95, y0 + 2.3, dz); target_p = Vector3(-1.75, y0 + 2.5, tz - 60)
		8:
			var rz: float = tz + VBTrain.z_of(VBTrain.CARS - 1) + Meshes.LHB_LEN - 2.0
			pos = Vector3(0.55, y0 + 2.95, rz); use_look = false; fixed_dir = Vector3(0, -0.035, 1)
			train.car_meshes[VBTrain.CARS - 1].visible = false
		9:
			var k := mini(target, Route.count() - 1)
			if phase == HALT: k = target - 1
			var sk := Route.km(k) * 1000.0
			if absf(sk - s) < 3000.0:
				pos = Vector3(-6.5, World.PH + 1.65, world.zpos(sk) - 35.0); use_look = false; fixed_dir = Vector3(0.08, -0.02, 1)
			else:
				# lineside camera: waits ahead, the train passes it, then it jumps ahead again
				if lineside_s < s - 120.0 or lineside_s > s + 1500.0: lineside_s = s + 700.0
				pos = Vector3(-9.0, 1.7, world.zpos(lineside_s)); target_p = Vector3(0, 2.4, tz + 15.0)
	var dir: Vector3 = (target_p - pos).normalized() if use_look else fixed_dir.normalized()
	# free look
	var b := Basis.looking_at(dir, Vector3.UP)
	b = Basis(Vector3.UP, look_yaw) * b
	b = b * Basis(Vector3.RIGHT, look_pitch)
	cam.global_transform = Transform3D(b.orthonormalized(), pos)
