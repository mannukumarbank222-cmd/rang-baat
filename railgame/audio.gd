extends Node
class_name Audio
## Procedural train sounds and the announcement queue (chime + Android text-to-speech).

const RATE := 16000.0
const NOTES := [783.99, 659.25, 523.25, 659.25]
var player: AudioStreamPlayer
var pb: AudioStreamGeneratorPlayback
# inputs from the sim
var speed := 0.0      # m/s
var power := 0.0      # 0..1
var brake := 0.0
var horn := false
var horn_type := 0
const HORNS := [[311.0, 392.0, 0.0], [440.0, 554.0, 659.0], [233.0, 277.0, 0.0], [349.0, 440.0, 523.0]]
const HORN_NAMES := ["हॉर्न 1", "हॉर्न 2", "हॉर्न 3", "हॉर्न 4"]
var ph_h3 := 0.0
var beep := false
var door_beep := false
var tunnel := false
var passing := 0.0    # 0..1 loudness of a passing train
# oscillators
var ph_m := 0.0; var ph_m2 := 0.0; var ph_h1 := 0.0; var ph_h2 := 0.0; var ph_b := 0.0; var ph_c := 0.0
var lp := 0.0; var lp2 := 0.0
var chime_t := -1.0
var whistle_t := -1.0
var t := 0.0
# speech queue
var queue := []
var wait_until := 0.0
var voices := {}
var tts_ok := false
var voice_on := true
# speech runs on its own thread so the game loop / touch input never waits on Android's TTS
var tts_thread: Thread
var tts_mutex := Mutex.new()
var tts_sem := Semaphore.new()
var tts_jobs := []
var tts_quit := false
var last_tts_ms := 0
var tts_busy_since := 0

func _ready() -> void:
	player = AudioStreamPlayer.new()
	var g := AudioStreamGenerator.new()
	g.mix_rate = RATE
	g.buffer_length = 0.25
	player.stream = g
	add_child(player)
	player.play()
	pb = player.get_stream_playback()
	tts_ok = DisplayServer.has_feature(DisplayServer.FEATURE_TEXT_TO_SPEECH)
	if tts_ok:
		for lang in ["hi", "en", "pa"]:
			var v := DisplayServer.tts_get_voices_for_language(lang)
			if v.size() > 0: voices[lang] = v[0]
		if not voices.has("pa") and voices.has("hi"): voices["pa"] = voices["hi"]
		tts_thread = Thread.new()
		tts_thread.start(_tts_worker)

func _tts_worker() -> void:
	while true:
		tts_sem.wait()
		tts_mutex.lock()
		if tts_quit:
			tts_mutex.unlock()
			return
		var job = tts_jobs.pop_front() if not tts_jobs.is_empty() else null
		tts_mutex.unlock()
		if job == null: continue
		tts_busy_since = Time.get_ticks_msec()
		DisplayServer.tts_speak(job[0], job[1], 90, 1.0, 0.95)
		tts_busy_since = 0

func _exit_tree() -> void:
	if tts_thread != null:
		tts_mutex.lock(); tts_quit = true; tts_mutex.unlock()
		tts_sem.post()
		tts_thread.wait_to_finish()

func chime() -> void: chime_t = 0.0
func whistle() -> void: whistle_t = 0.0

func say(lang: String, text: String) -> void:
	if queue.size() > 5: queue.pop_front()
	queue.append([lang, text])

func announce(lines: Array) -> void:
	queue.append(["chime", ""])
	for l in lines: queue.append(l)

func urgent(text: String) -> void:
	# never call tts_stop(): on some phones it blocks the touch input thread
	queue.clear()
	queue.append(["hi", text])

func _speech(now: float) -> void:
	if queue.is_empty() or now < wait_until: return
	var it = queue.pop_front()
	if it[0] == "chime":
		chime()
		wait_until = now + 2.4
		return
	if tts_ok:
		var v: String = voices.get(it[0], voices.get("hi", ""))
		if v == "" and voices.size() > 0: v = voices.values()[0]
		if v != "" and voice_on and tts_thread != null:
			tts_mutex.lock()
			if tts_jobs.size() < 3: tts_jobs.append([it[1], v])
			tts_mutex.unlock()
			tts_sem.post()
			last_tts_ms = Time.get_ticks_msec()
	# no per-frame tts_is_speaking() polling (JNI lock on Android); estimate the length instead
	wait_until = now + 1.0 + it[1].length() * 0.075

func _process(delta: float) -> void:
	var now := Time.get_ticks_msec() / 1000.0
	_speech(now)
	if pb == null: return
	var n := mini(pb.get_frames_available(), int(RATE * 0.06))
	var kmh := speed * 3.6
	var mf := 180.0 + kmh * 11.0          # traction motor whine
	var mamp := 0.05 + power * 0.12 + (brake * 0.06 if kmh > 3 else 0.0)
	if kmh < 0.5 and power < 0.01: mamp = 0.0
	var roll := clampf(kmh / 130.0, 0, 1) * (0.22 if not tunnel else 0.4)
	var hiss := clampf(brake * 0.06, 0, 0.08)
	for i in n:
		t += 1.0 / RATE
		var s := 0.0
		ph_m = fmod(ph_m + mf / RATE, 1.0)
		ph_m2 = fmod(ph_m2 + mf * 1.5 / RATE, 1.0)
		s += (sin(TAU * ph_m) * 0.7 + sin(TAU * ph_m2) * 0.3) * mamp
		var nz := randf() * 2.0 - 1.0
		lp += (nz - lp) * 0.08
		lp2 += (nz - lp2) * 0.35
		s += lp * roll * 1.6 + lp2 * hiss
		s += lp * passing * 1.4
		if horn:
			var hz: Array = HORNS[horn_type]
			ph_h1 = fmod(ph_h1 + hz[0] / RATE, 1.0)
			ph_h2 = fmod(ph_h2 + hz[1] / RATE, 1.0)
			var hs: float = _saw(ph_h1) + _saw(ph_h2)
			if hz[2] > 0.0:
				ph_h3 = fmod(ph_h3 + hz[2] / RATE, 1.0)
				hs += _saw(ph_h3)
			s += hs * 0.08
		if beep or door_beep:
			var on := fmod(t, 0.5) < (0.25 if door_beep else 0.12)
			if on:
				ph_b = fmod(ph_b + (2400.0 if door_beep else 1800.0) / RATE, 1.0)
				s += sin(TAU * ph_b) * 0.07
		if chime_t >= 0:
			chime_t += 1.0 / RATE
			var idx := int(chime_t / 0.42)
			if idx >= 6: chime_t = -1.0
			else:
				for k in mini(idx + 1, 4):
					var tt: float = chime_t - k * 0.42
					if tt < 0: continue
					var env := exp(-tt / 0.55)
					var phs: float = TAU * NOTES[k] * tt
					s += (sin(phs) + 0.35 * sin(2 * phs)) * env * 0.11
		if whistle_t >= 0:
			whistle_t += 1.0 / RATE
			if whistle_t > 1.3: whistle_t = -1.0
			else:
				ph_c = fmod(ph_c + (2900.0 + sin(t * 60) * 120) / RATE, 1.0)
				s += sin(TAU * ph_c) * 0.06 * (1.0 if whistle_t < 1.1 else (1.3 - whistle_t) * 5)
		s = clampf(s, -1, 1)
		pb.push_frame(Vector2(s, s))

func _saw(p: float) -> float:
	return p * 2.0 - 1.0
