extends Control
## Start menu: continue, pick a start station, how to play.

var main: Node
var list: VBoxContainer
var help: Label
var theme_: Theme

func _ready() -> void:
	theme_ = Theme.new()
	theme_.default_font = Mat.font
	theme_.default_font_size = 30
	theme = theme_
	var bg := ColorRect.new()
	bg.color = Color(0.02, 0.05, 0.12, 0.78)
	bg.set_anchors_preset(Control.PRESET_FULL_RECT)
	add_child(bg)
	var root := HBoxContainer.new()
	root.set_anchors_preset(Control.PRESET_FULL_RECT)
	root.offset_left = 30; root.offset_right = -30; root.offset_top = 20; root.offset_bottom = -20
	root.add_theme_constant_override("separation", 30)
	add_child(root)
	var left := VBoxContainer.new()
	left.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	left.size_flags_stretch_ratio = 1.0
	root.add_child(left)
	var title := Label.new()
	title.text = "अवध असम पायलट"
	title.add_theme_font_size_override("font_size", 58)
	title.add_theme_color_override("font_color", Color(1, 0.85, 0.3))
	left.add_child(title)
	var sub := Label.new()
	sub.text = "15909 अवध असम एक्सप्रेस\nबरौनी → लखनऊ → दिल्ली → बठिंडा\n1449 km • 46 स्टेशन • अधिकतम 110 km/h"
	sub.add_theme_font_size_override("font_size", 26)
	left.add_child(sub)
	var cont := Button.new()
	cont.name = "Continue"
	cont.custom_minimum_size = Vector2(0, 80)
	cont.pressed.connect(func():
		if main.has_run_checkpoint(): main.resume_run()
		else: main.start_from(main.saved_station(), true))
	left.add_child(cont)
	var resume := Button.new()
	resume.name = "Resume"
	resume.text = "खेल पर लौटें"
	resume.custom_minimum_size = Vector2(0, 70)
	resume.pressed.connect(func(): visible = false; main.paused = false; main.hud.visible = true)
	left.add_child(resume)
	var hb := Button.new()
	hb.text = "कैसे चलाएँ"
	hb.custom_minimum_size = Vector2(0, 70)
	hb.pressed.connect(func(): help.visible = not help.visible; list.get_parent().visible = not help.visible)
	left.add_child(hb)
	var vb := Button.new()
	vb.text = "घोषणा की आवाज़: चालू"
	vb.custom_minimum_size = Vector2(0, 60)
	vb.pressed.connect(func():
		main.audio.voice_on = not main.audio.voice_on
		vb.text = "घोषणा की आवाज़: " + ("चालू" if main.audio.voice_on else "बंद"))
	left.add_child(vb)
	var rs := Button.new()
	rs.text = "स्कोर और प्रगति रीसेट करें"
	rs.custom_minimum_size = Vector2(0, 60)
	rs.pressed.connect(func(): main.reset_save(); _refresh())
	left.add_child(rs)
	var right := VBoxContainer.new()
	right.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	right.size_flags_stretch_ratio = 1.2
	root.add_child(right)
	var lt := Label.new()
	lt.text = "कहाँ से शुरू करें?"
	right.add_child(lt)
	var sc := ScrollContainer.new()
	sc.size_flags_vertical = Control.SIZE_EXPAND_FILL
	right.add_child(sc)
	list = VBoxContainer.new()
	list.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	sc.add_child(list)
	for i in Route.count() - 1:
		var b := Button.new()
		b.text = "%s (%s)  %s  →  %s" % [Route.hi(i), Route.code(i), Route.hhmm(Route.dep(i)), Route.train_no_for_leg(i)]
		b.custom_minimum_size = Vector2(0, 70)
		b.alignment = HORIZONTAL_ALIGNMENT_LEFT
		var idx := i
		b.pressed.connect(func(): main.start_from(idx, false))
		list.add_child(b)
	help = Label.new()
	help.visible = false
	help.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	help.size_flags_vertical = Control.SIZE_EXPAND_FILL
	help.add_theme_font_size_override("font_size", 24)
	help.text = "• बायाँ लीवर पावर, दायाँ लीवर ब्रेक। ऊपर-नीचे खिसकाइए।\n" \
		+ "• स्टेशन पर रुककर 'दरवाज़े खोलें' दबाइए: यात्री उतरेंगे और चढ़ेंगे। दरवाज़े खुले हों तो पावर नहीं लगेगी (डोर इंटरलॉक)।\n" \
		+ "• गार्ड कहें तब दरवाज़े बंद कीजिए। हरी झंडी और हरा/पीला सिग्नल मिलने पर ही चलिए।\n" \
		+ "• लाल सिग्नल कभी पार मत कीजिए: ड्यूटी खत्म। कवच तेज़ गति या लाल सिग्नल पर खुद ब्रेक लगाता है।\n" \
		+ "• गति सीमा (सलाह): 110, पुल 100, कॉशन ऑर्डर 75/50, दिल्ली क्षेत्र 60, यार्ड 30-50।\n" \
		+ "• स्टेशन पर '20 रुकें' बोर्ड के सामने रोकिए: जितना सही, उतने अंक। समय पर पहुँचने के भी अंक।\n" \
		+ "• हर 70 सेकंड में VCD दबाइए (ब्रेक या पावर हिलाने से भी चलता है), वरना चेतावनी और अंक कटेंगे।\n" \
		+ "• कैमरा बटन: 10 कैमरे। स्क्रीन पर उंगली घुमाकर चारों तरफ देखिए। x2/x4/x8 से समय तेज़।\n" \
		+ "• घोषणाएँ फ़ोन की Google बोली (TTS) से होती हैं: सेटिंग में हिंदी आवाज़ डाउनलोड रखें।"
	right.add_child(help)
	_refresh()

func _refresh() -> void:
	var c: Button = find_child("Continue", true, false)
	var st: int = main.saved_station() if main else 0
	c.text = "जारी रखें: %s से" % Route.hi(st)
	if main and main.has_run_checkpoint(): c.text = "जहाँ छोड़ा था वहीं से जारी रखें"
	var r: Button = find_child("Resume", true, false)
	r.visible = main != null and main.phase != main.MENU

func show_menu() -> void:
	visible = true
	main.hud.visible = false
	_refresh()
