extends Control
## Сюжетный вызов: Леди Вайолет (карточная дуэль до 2 побед) и Барон (кости до 3 побед).
## Соперник иногда жульничает: поймай его кнопкой «ШУЛЕР!» в течение 3 секунд после раунда.

const UI := preload("res://scripts/ui_kit.gd")
const SafeScript := preload("res://scripts/SafeAreaAdapter.gd")
const PortraitScript := preload("res://scripts/portrait.gd")
const CardView := preload("res://scripts/card_view.gd")
const Cards := preload("res://scripts/cards.gd")

var kind := 2
var need := 2
var p_wins := 0
var o_wins := 0
var portrait: Control
var info: Label
var score: Label
var res_lbl: Label
var deal_btn: Button
var accuse_btn: Button
var p_card: Control
var o_card: Control
var card_row: HBoxContainer
var cheated := false
var window := false
var accused := false
var busy := false


func _ready() -> void:
	kind = GameState.duel_level
	need = 2 if kind == 2 else 3
	set_anchors_preset(Control.PRESET_FULL_RECT)
	add_child(UI.make_bg(int(GameState.lvl()["style"])))
	var safe: Control = SafeScript.new()
	add_child(safe)
	var vb := VBoxContainer.new()
	vb.set_anchors_preset(Control.PRESET_FULL_RECT)
	vb.add_theme_constant_override("separation", 2)
	safe.add_child(vb)
	portrait = PortraitScript.new()
	portrait.who = "violet" if kind == 2 else "baron"
	portrait.custom_minimum_size = Vector2(0, 70)
	portrait.size_flags_vertical = Control.SIZE_EXPAND_FILL
	portrait.mouse_filter = Control.MOUSE_FILTER_IGNORE
	vb.add_child(portrait)
	score = UI.label("", 14, GameState.pal()["accent"])
	vb.add_child(score)
	card_row = HBoxContainer.new()
	card_row.alignment = BoxContainer.ALIGNMENT_CENTER
	card_row.add_theme_constant_override("separation", 24)
	card_row.custom_minimum_size = Vector2(0, 70)
	vb.add_child(card_row)
	res_lbl = UI.label("", 13, Color(1, 0.95, 0.6))
	res_lbl.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	vb.add_child(res_lbl)
	var bm := MarginContainer.new()
	bm.add_to_group("safe_bar")
	vb.add_child(bm)
	var bb := HBoxContainer.new()
	bb.add_theme_constant_override("separation", 4)
	bm.add_child(bb)
	var back := UI.button("<", Color(0.25, 0.25, 0.3), 13)
	back.custom_minimum_size = Vector2(30, 32)
	back.pressed.connect(_back)
	bb.add_child(back)
	deal_btn = UI.button("КАРТЫ!" if kind == 2 else "КОСТИ!", Color(0.1, 0.5, 0.2), 13)
	deal_btn.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	deal_btn.pressed.connect(_round)
	bb.add_child(deal_btn)
	accuse_btn = UI.button("ШУЛЕР!", Color(0.75, 0.1, 0.1), 13)
	accuse_btn.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	accuse_btn.disabled = true
	accuse_btn.pressed.connect(_accuse)
	bb.add_child(accuse_btn)
	_upd_score()
	res_lbl.text = "Выиграй %d раунда. Поймай шулера!" % need if kind == 2 else "Бери %d раунда. Следи за жуликом!" % need


func _upd_score() -> void:
	score.text = "Ты %d : %d Соперник  (до %d)" % [p_wins, o_wins, need]


func _roll() -> int:
	if kind == 2:
		return randi_range(2, 14)
	return randi_range(1, 6) + randi_range(1, 6)


func _txt(v: int) -> String:
	if kind == 2:
		return Cards.rank_name(v if v <= 13 else 1)
	return str(v)


func _round() -> void:
	if busy:
		return
	busy = true
	deal_btn.disabled = true
	accused = false
	cheated = false
	var pv := _roll()
	var ov := _roll()
	while pv == ov:
		ov = _roll()
	var cap := 14 if kind == 2 else 12
	if ov < pv and pv < cap and randf() < 0.55:
		ov = mini(cap, pv + randi_range(1, 2))
		cheated = true
	for c in card_row.get_children():
		c.queue_free()
	var pl := _val_view(pv, "ТЫ")
	var ol := _val_view(ov, "ОН")
	card_row.add_child(pl)
	card_row.add_child(ol)
	Sfx.sfx("card")
	if cheated:
		portrait.flash = 0.3
	var opp_wins := ov > pv
	res_lbl.text = "Ты: %s   Соперник: %s" % [_txt(pv), _txt(ov)]
	await get_tree().create_timer(0.8).timeout
	if not opp_wins:
		p_wins += 1
		res_lbl.text += "\nРаунд твой!"
		Sfx.sfx("win")
		Fx.burst(get_viewport_rect().size * 0.5, Color(1, 0.85, 0.3), 24, 200.0)
	else:
		window = true
		accuse_btn.disabled = false
		res_lbl.text += "\nСоперник берёт раунд... Жулик? (3 сек)"
		Sfx.sfx("lose")
		var t := 3.0
		while t > 0.0 and not accused:
			await get_tree().process_frame
			t -= get_process_delta_time()
		window = false
		accuse_btn.disabled = true
		if accused:
			if cheated:
				p_wins += 1
				res_lbl.text = "ШУЛЕР ПОЙМАН! Раунд твой!"
				portrait.flash = 0.5
				Sfx.sfx("bigwin")
				Fx.vibrate(200)
			else:
				o_wins += 2
				res_lbl.text = "Ложное обвинение! Штраф."
				Sfx.sfx("lose")
		else:
			o_wins += 1
	_upd_score()
	await get_tree().create_timer(1.3).timeout
	if p_wins >= need:
		_end(true)
	elif o_wins >= need:
		_end(false)
	else:
		busy = false
		deal_btn.disabled = false


func _val_view(v: int, who: String) -> Control:
	var vb := VBoxContainer.new()
	vb.add_theme_constant_override("separation", 0)
	if kind == 2:
		var cv: Control = CardView.new()
		cv.custom_minimum_size = Vector2(44, 60)
		cv.setup(v if v <= 13 else 1, randi() % 4, true)
		vb.add_child(cv)
	else:
		var l := UI.label(str(v), 36, Color(1, 0.9, 0.4))
		l.custom_minimum_size = Vector2(60, 60)
		vb.add_child(l)
	vb.add_child(UI.label(who, 10))
	return vb


func _accuse() -> void:
	if window:
		accused = true


func _end(win: bool) -> void:
	if win:
		GameState.flags["duel%d" % kind] = true
		GameState.pending_story = "duel%d_win" % kind
	else:
		GameState.pending_story = "duel%d_lose" % kind
	GameState.save_game()
	get_tree().change_scene_to_file("res://scenes/story.tscn")


func _back() -> void:
	get_tree().change_scene_to_file("res://scenes/main_menu.tscn")


func _notification(what: int) -> void:
	if what == NOTIFICATION_WM_GO_BACK_REQUEST:
		_back()
