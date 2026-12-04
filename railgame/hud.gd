extends Control
## Driver's display and touch controls.

var main: Node
var font: Font
var touches := {}          # index -> role
var look_last := {}        # index -> Vector2
var rects := {}

func _ready() -> void:
	font = Mat.font
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	visible = false

func _r(name: String) -> Rect2:
	return rects.get(name, Rect2())

func _layout() -> void:
	var W := size.x; var H := size.y
	var u := H / 100.0
	# levers kept away from the screen edges: Android's edge swipe (back gesture / nav bar)
	# swallows touches there
	rects["power"] = Rect2(W * 0.045, H * 0.34, W * 0.07, H * 0.5)
	rects["brake"] = Rect2(W * 0.885, H * 0.34, W * 0.07, H * 0.5)
	var by := H * 0.84; var bh := H * 0.13; var bw := W * 0.09
	rects["horn"] = Rect2(W * 0.13, by, bw, bh)
	rects["htype"] = Rect2(W * 0.13, by - bh * 0.62, bw, bh * 0.55)
	rects["doors"] = Rect2(W * 0.23, by, bw * 1.2, bh)
	rects["vcd"] = Rect2(W * 0.346, by, bw * 0.8, bh)
	rects["cam"] = Rect2(W * 0.585, by, bw * 1.05, bh)
	rects["ff"] = Rect2(W * 0.685, by, bw * 0.75, bh)
	rects["eb"] = Rect2(W * 0.76, by, bw * 1.1, bh)
	rects["pause"] = Rect2(W - u * 19, u * 2, u * 11, u * 8)
	rects["menu"] = Rect2(W - u * 31, u * 2, u * 11, u * 8)

func _text(t: String, p: Vector2, sz: int, col := Color.WHITE, align := HORIZONTAL_ALIGNMENT_LEFT, w := -1.0) -> void:
	draw_string(font, p, t, align, w, sz, col)

func _panel(r: Rect2, col := Color(0, 0, 0, 0.55)) -> void:
	draw_rect(r, col)

func _button(name: String, label: String, col: Color) -> void:
	var r := _r(name)
	draw_rect(r, col)
	draw_rect(r, Color(1, 1, 1, 0.35), false, 2.0)
	var sz := int(size.y * 0.032)
	_text(label, Vector2(r.position.x, r.position.y + r.size.y * 0.62), sz, Color.WHITE, HORIZONTAL_ALIGNMENT_CENTER, r.size.x)

func _draw() -> void:
	if main == null: return
	_layout()
	var W := size.x; var H := size.y; var u := H / 100.0
	var m = main
	var tgt: int = mini(m.target, Route.count() - 1)
	# window frame when looking out of a coach window
	if m.cam_mode == 6:
		var fc := Color(0.82, 0.83, 0.85)
		draw_rect(Rect2(0, 0, W, H * 0.2), fc)
		draw_rect(Rect2(0, H * 0.72, W, H * 0.28), fc.darkened(0.15))
		draw_rect(Rect2(0, 0, W * 0.14, H), fc)
		draw_rect(Rect2(W * 0.86, 0, W * 0.14, H), fc)
		draw_rect(Rect2(W * 0.14, H * 0.2, W * 0.72, H * 0.52), Color(0.1, 0.1, 0.12), false, u * 1.6)
		draw_rect(Rect2(W * 0.14, H * 0.72, W * 0.72, H * 0.05), Color(0.35, 0.36, 0.4))
		draw_rect(Rect2(W * 0.03, H * 0.35, W * 0.1, H * 0.65), Color(0.15, 0.2, 0.45))
		draw_rect(Rect2(W * 0.87, H * 0.35, W * 0.1, H * 0.65), Color(0.15, 0.2, 0.45))
	# --- top bar ---
	_panel(Rect2(0, 0, W, u * 10), Color(0.02, 0.05, 0.12, 0.72))
	var dist: float = Route.km(tgt) * 1000.0 - m.s
	var dtxt := ("%.1f km" % (dist / 1000.0)) if absf(dist) >= 1000 else ("%d m" % int(dist))
	var tn := Route.train_no_for_leg(m.target - 1 if m.phase != m.HALT else m.target - 1)
	_text("%s वन्दे भारत  |  अगला: %s (%s)  %s" % [tn, Route.hi(tgt), Route.code(tgt), dtxt], Vector2(u * 1.5, u * 4.3), int(u * 3.4))
	_text("समय %s   निर्धारित आगमन %s   स्कोर %d" % [Route.hhmm(m.clock), Route.hhmm(Route.arr(tgt)), m.score], Vector2(u * 1.5, u * 8.6), int(u * 2.9), Color(1, 0.86, 0.4))
	_button("pause", "जारी" if m.paused else "रोकें", Color(0.2, 0.25, 0.3, 0.9))
	_button("menu", "मेनू", Color(0.2, 0.25, 0.3, 0.9))
	# --- signal / limit / Kavach panel ---
	var pr := Rect2(W - u * 46, u * 11.5, u * 45, u * 21)
	_panel(pr)
	var g: Dictionary = m._next_signal()
	if not g.is_empty():
		var colmap := [Color(1, 0.1, 0.05), Color(1, 0.8, 0.1), Color(1, 0.8, 0.1), Color(0.15, 1, 0.4)]
		var a: int = g["aspect"]
		var cx := pr.position.x + u * 5
		draw_rect(Rect2(cx - u * 3, pr.position.y + u * 1.5, u * 6, u * 18), Color(0.05, 0.05, 0.05))
		var ys := [3.5, 7.8, 12.1, 16.4]
		var lit := [a == 2, a == 3, a == 1 or a == 2, a == 0]
		var cols := [Color(1, 0.8, 0.1), Color(0.15, 1, 0.4), Color(1, 0.8, 0.1), Color(1, 0.1, 0.05)]
		for k in 4:
			draw_circle(Vector2(cx, pr.position.y + u * ys[k]), u * 1.7, cols[k] if lit[k] else Color(0.18, 0.18, 0.18))
		var names := ["लाल", "पीला", "दो पीले", "हरा"]
		var kinds := {"starter": "स्टार्टर", "adv": "एडवांस्ड स्टार्टर", "auto": "ऑटो सिग्नल", "distant": "डिस्टेंट", "home": "होम"}
		_text("%s: %s" % [kinds.get(g["kind"], ""), names[a]], Vector2(pr.position.x + u * 10, pr.position.y + u * 5), int(u * 2.8), colmap[a])
		_text("%d m" % int(g["pos"] - m.s), Vector2(pr.position.x + u * 10, pr.position.y + u * 9), int(u * 3.2))
	var lim: float = m._limit_now()
	var lc := Vector2(pr.end.x - u * 6, pr.position.y + u * 6.5)
	draw_circle(lc, u * 5, Color(1, 1, 1))
	draw_arc(lc, u * 4.6, 0, TAU, 40, Color(0.85, 0.05, 0.05), u * 0.9)
	_text(str(int(lim)), Vector2(lc.x - u * 5, lc.y + u * 1.4), int(u * 3.6), Color.BLACK, HORIZONTAL_ALIGNMENT_CENTER, u * 10)
	var kv := "कवच: सामान्य"
	var kc := Color(0.5, 1, 0.6)
	if m.kavach: kv = "कवच: ब्रेक लगाइए!"; kc = Color(1, 0.3, 0.2)
	elif m.kavach_warn: kv = "कवच: चेतावनी"; kc = Color(1, 0.8, 0.2)
	_text(kv, Vector2(pr.position.x + u * 10, pr.position.y + u * 14), int(u * 2.8), kc)
	var z: Dictionary = m._next_zone()
	if not z.is_empty() and z["a"] - m.s < 5000:
		_text("आगे %d km/h: %d m" % [z["limit"], int(z["a"] - m.s)], Vector2(pr.position.x + u * 10, pr.position.y + u * 18.5), int(u * 2.5), Color(1, 0.9, 0.6))
	# --- levers ---
	_lever("power", m.power, "पावर", Color(0.2, 0.75, 0.35), "%d%%" % int(m.power * 100))
	_lever("brake", m.brake, "ब्रेक", Color(0.9, 0.3, 0.2), "%d%%" % int(m.brake * 100))
	# --- speedometer ---
	var sc := Vector2(W * 0.5, H * 0.87)
	var rr := u * 12
	draw_circle(sc, rr + u * 0.8, Color(0, 0, 0, 0.7))
	var kmh: float = m.v * 3.6
	var a0 := PI * 0.8; var a1 := PI * 2.2
	draw_arc(sc, rr, a0, a1, 50, Color(0.4, 0.4, 0.45), u * 1.2)
	var fr := clampf(kmh / 160.0, 0, 1)
	draw_arc(sc, rr, a0, lerpf(a0, a1, fr), 50, Color(0.2, 0.8, 1.0) if kmh <= lim + 2 else Color(1, 0.3, 0.2), u * 1.2)
	var la := lerpf(a0, a1, clampf(lim / 160.0, 0, 1))
	draw_line(sc + Vector2(cos(la), sin(la)) * (rr - u * 2), sc + Vector2(cos(la), sin(la)) * (rr + u * 1.5), Color(1, 0.2, 0.2), u * 0.7)
	_text("%d" % int(round(kmh)), Vector2(sc.x - rr, sc.y + u * 2.0), int(u * 7), Color.WHITE, HORIZONTAL_ALIGNMENT_CENTER, rr * 2)
	_text("km/h", Vector2(sc.x - rr, sc.y + u * 6.2), int(u * 2.4), Color(0.7, 0.8, 0.9), HORIZONTAL_ALIGNMENT_CENTER, rr * 2)
	# --- buttons ---
	_button("horn", "हॉर्न", Color(0.15, 0.3, 0.5, 0.85))
	_button("htype", m.audio.HORN_NAMES[m.audio.horn_type] + "  >", Color(0.12, 0.2, 0.32, 0.8))
	var door_label := "दरवाज़े खोलें"
	var dcol := Color(0.15, 0.45, 0.3, 0.85)
	if m.doors_cmd: door_label = "दरवाज़े बंद करें"; dcol = Color(0.6, 0.35, 0.1, 0.9)
	_button("doors", door_label, dcol)
	_button("vcd", "VCD", Color(0.8, 0.6, 0.1, 0.9) if m.vcd_alarm else Color(0.3, 0.3, 0.32, 0.85))
	_button("cam", "कैमरा %d/10" % (m.cam_mode + 1), Color(0.25, 0.28, 0.35, 0.85))
	_button("ff", "x%d" % m.time_scale, Color(0.25, 0.28, 0.35, 0.85))
	_button("eb", "इमरजेंसी", Color(0.6, 0.05, 0.05, 0.9))
	# door status lamp
	var dl: float = m.train.door_open
	var dtx := "दरवाज़े बंद" if dl < 0.01 else ("दरवाज़े खुले" if dl > 0.99 else "दरवाज़े चल रहे")
	_text(dtx, Vector2(W * 0.215, H * 0.825), int(u * 2.6), Color(0.5, 1, 0.6) if dl < 0.01 else Color(1, 0.7, 0.3))
	# camera name + hint
	_text(main.CAM_NAMES[m.cam_mode] + "  (स्क्रीन पर उंगली घुमाकर देखें)", Vector2(u * 1.5, u * 14), int(u * 2.5), Color(1, 1, 1, 0.85))
	# message banner
	if m.msg != "" and m.msg_until > m.sim_t:
		var sz := int(u * 3.4)
		var tw := font.get_string_size(m.msg, HORIZONTAL_ALIGNMENT_LEFT, -1, sz).x
		_panel(Rect2(W / 2 - tw / 2 - u * 2, u * 18, tw + u * 4, u * 6), Color(0, 0, 0, 0.75))
		_text(m.msg, Vector2(W / 2 - tw / 2, u * 22.4), sz, Color(1, 0.95, 0.6))
	if m.paused:
		_text("रुका हुआ", Vector2(0, H * 0.5), int(u * 8), Color.WHITE, HORIZONTAL_ALIGNMENT_CENTER, W)

	# tiny diagnostics line (frame counter / seconds since last touch / since last voice)
	frames += 1
	var nowm := Time.get_ticks_msec()
	var tb: int = m.audio.tts_busy_since
	var diag := "F%d  T%d  V%d%s  %dfps" % [frames % 1000, (nowm - last_input_ms) / 1000, (nowm - m.audio.last_tts_ms) / 1000, " B" if tb > 0 and nowm - tb > 1500 else "", Engine.get_frames_per_second()]
	_text(diag, Vector2(W * 0.005, H * 0.99), int(u * 2.2), Color(1, 1, 1, 0.55))
	# small ring where the last touch landed, so a missed touch is easy to see
	if Time.get_ticks_msec() / 1000.0 - tap_t < 0.35:
		draw_arc(tap_pos, size.y * 0.03, 0, TAU, 24, Color(1, 1, 1, 0.8), 3.0)

func _lever(name: String, val: float, label: String, col: Color, vt: String) -> void:
	var r := _r(name)
	var u := size.y / 100.0
	draw_rect(r, Color(0, 0, 0, 0.55))
	var track := Rect2(r.position.x + r.size.x * 0.4, r.position.y + u * 5, r.size.x * 0.2, r.size.y - u * 10)
	draw_rect(track, Color(0.25, 0.25, 0.28))
	draw_rect(Rect2(track.position.x, track.position.y + track.size.y * (1 - val), track.size.x, track.size.y * val), col)
	var ky := track.position.y + track.size.y * (1 - val)
	draw_rect(Rect2(r.position.x + r.size.x * 0.1, ky - u * 2, r.size.x * 0.8, u * 4), Color(0.9, 0.9, 0.92))
	_text(label, Vector2(r.position.x, r.position.y + u * 3.6), int(u * 2.8), Color.WHITE, HORIZONTAL_ALIGNMENT_CENTER, r.size.x)
	_text(vt, Vector2(r.position.x, r.end.y - u * 1.4), int(u * 2.6), Color.WHITE, HORIZONTAL_ALIGNMENT_CENTER, r.size.x)

func _lever_value(name: String, y: float) -> float:
	var r := _r(name)
	var u := size.y / 100.0
	var top := r.position.y + u * 5; var h := r.size.y - u * 10
	return clampf(1.0 - (y - top) / h, 0, 1)

var last_input_ms := 0
var frames := 0
var tap_pos := Vector2.ZERO
var tap_t := -10.0

func _notification(what: int) -> void:
	# when Android takes the focus away (nav bar, notification shade, call) forget all touches
	if what == NOTIFICATION_APPLICATION_FOCUS_OUT or what == NOTIFICATION_WM_WINDOW_FOCUS_OUT or what == NOTIFICATION_APPLICATION_PAUSED:
		touches.clear(); look_last.clear()
		if main != null: main.audio.horn = false

func _input(ev: InputEvent) -> void:
	if not visible or main == null: return
	if ev is InputEventScreenTouch:
		var p: Vector2 = ev.position
		if ev.pressed: tap_pos = p; tap_t = Time.get_ticks_msec() / 1000.0
		last_input_ms = Time.get_ticks_msec()
		if ev.pressed:
			var role := _hit(p)
			touches[ev.index] = role
			if role != "": main.vcd_t = 0; main.vcd_alarm = false
			match role:
				"htype": main.audio.horn_type = (main.audio.horn_type + 1) % 4; main._say(main.audio.HORN_NAMES[main.audio.horn_type] + " चुना गया")
				"power": main.power = _snap(_lever_value("power", p.y))
				"brake": main.brake = _snap(_lever_value("brake", p.y)); main.vcd_t = 0
				"horn": main.audio.horn = true; main.vcd_t = 0
				"doors": _doors()
				"vcd": main.vcd_t = 0; main.vcd_alarm = false
				"cam": main.next_camera()
				"ff": main.time_scale = 1 if main.time_scale >= 8 else main.time_scale * 2
				"eb": main.emergency = true; main.power = 0; main.brake = 1
				"pause": main.paused = not main.paused
				"menu": main.paused = true; main.menu.show_menu()
				"": look_last[ev.index] = p
		else:
			if touches.get(ev.index, "") == "horn": main.audio.horn = false
			touches.erase(ev.index); look_last.erase(ev.index)
	elif ev is InputEventScreenDrag:
		var role: String = touches.get(ev.index, "x")
		match role:
			"power": main.power = _snap(_lever_value("power", ev.position.y)); main.vcd_t = 0; main.vcd_alarm = false
			"brake": main.brake = _snap(_lever_value("brake", ev.position.y)); main.vcd_t = 0; main.vcd_alarm = false
			"":
				var d: Vector2 = ev.relative
				main.look_yaw = wrapf(main.look_yaw - d.x / size.x * 3.0, -PI, PI)
				main.look_pitch = clampf(main.look_pitch - d.y / size.y * 1.8, -1.1, 1.1)

func _snap(x: float) -> float:
	return round(x * 20.0) / 20.0

func _hit(p: Vector2) -> String:
	for k in ["power", "brake", "htype", "horn", "doors", "vcd", "cam", "ff", "eb", "pause", "menu"]:
		if _r(k).grow(6).has_point(p): return k
	return ""

func _doors() -> void:
	var m = main
	if m.doors_cmd:
		m.doors_cmd = false
		return
	if m.v > 0.05:
		m._say("चलती गाड़ी में दरवाज़े नहीं खुलते")
		return
	if m.phase != m.HALT:
		m._say("यहाँ प्लेटफॉर्म नहीं है — दरवाज़े नहीं खोल सकते")
		return
	if m.guard_given:
		m._say("हरी झंडी मिल चुकी है")
		return
	m.doors_cmd = true
	m.audio.say("hi", "दरवाज़े खुल रहे हैं।")
