extends Control
## Базовый класс всех 22 игр: интерфейс ставок, баланс, эффекты, прогресс сюжета.
## Наследники переопределяют _configure(), build_field(), field_ready().

const UI := preload("res://scripts/ui_kit.gd")
const SafeScript := preload("res://scripts/SafeAreaAdapter.gd")
const CardView := preload("res://scripts/card_view.gd")
const Cards := preload("res://scripts/cards.gd")
const SymDraw := preload("res://scripts/sym_draw.gd")

var title_text := "Игра"
var bet := 10
var busy := false
var allin := false
var field: Control
var cam: Camera2D
var bal_label: Label
var bet_label: Label
var msg_label: Label
var action_row: HBoxContainer
var btn_back: Button
var bet_buttons: Array = []
var _msg_tw: Tween


func _configure() -> void:
	pass


func build_field(_f: Control) -> void:
	pass


func field_ready() -> void:
	pass


func _ready() -> void:
	_configure()
	_build_ui()
	bet = GameState.min_bet()
	set_bet(bet)
	GameState.balance_changed.connect(_on_balance)
	_on_balance(GameState.balance)
	build_field(field)
	await get_tree().process_frame
	field_ready()


func _build_ui() -> void:
	set_anchors_preset(Control.PRESET_FULL_RECT)
	var bg := UI.make_bg(int(GameState.lvl()["style"]))
	add_child(bg)
	cam = Camera2D.new()
	cam.anchor_mode = Camera2D.ANCHOR_MODE_FIXED_TOP_LEFT
	add_child(cam)
	var safe: Control = SafeScript.new()
	add_child(safe)
	var vb := VBoxContainer.new()
	vb.set_anchors_preset(Control.PRESET_FULL_RECT)
	vb.add_theme_constant_override("separation", 2)
	safe.add_child(vb)
	# верхняя панель
	var top_m := MarginContainer.new()
	top_m.add_to_group("safe_bar")
	vb.add_child(top_m)
	var top := HBoxContainer.new()
	top.add_theme_constant_override("separation", 4)
	top_m.add_child(top)
	btn_back = UI.button("<", Color(-1, 0, 0, 1), 14)
	btn_back.custom_minimum_size = Vector2(30, 28)
	btn_back.pressed.connect(go_menu)
	top.add_child(btn_back)
	var tl := UI.label(title_text, 13, GameState.pal()["accent"])
	tl.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	tl.clip_text = true
	top.add_child(tl)
	bal_label = UI.label("0", 14, Color(1, 0.9, 0.4))
	bal_label.material = UI.gold_material(0.7)
	top.add_child(bal_label)
	# поле
	field = Control.new()
	field.size_flags_vertical = Control.SIZE_EXPAND_FILL
	field.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	field.mouse_filter = Control.MOUSE_FILTER_PASS
	vb.add_child(field)
	msg_label = UI.label("", 13, Color(1, 0.95, 0.6))
	msg_label.set_anchors_preset(Control.PRESET_CENTER_TOP)
	msg_label.grow_horizontal = Control.GROW_DIRECTION_BOTH
	msg_label.z_index = 50
	msg_label.modulate.a = 0.0
	field.add_child(msg_label)
	# действия
	var act_m := MarginContainer.new()
	act_m.add_to_group("safe_bar")
	vb.add_child(act_m)
	action_row = HBoxContainer.new()
	action_row.add_theme_constant_override("separation", 4)
	action_row.alignment = BoxContainer.ALIGNMENT_CENTER
	act_m.add_child(action_row)
	# ставки
	var bet_m := MarginContainer.new()
	bet_m.add_to_group("safe_bar")
	vb.add_child(bet_m)
	var br := HBoxContainer.new()
	br.add_theme_constant_override("separation", 3)
	bet_m.add_child(br)
	var bmin := UI.button("Min", Color(-1, 0, 0, 1), 11)
	var bhalf := UI.button("1/2", Color(-1, 0, 0, 1), 11)
	bet_label = UI.label("10", 13, Color(1, 0.9, 0.4))
	bet_label.custom_minimum_size = Vector2(54, 0)
	var bdbl := UI.button("x2", Color(-1, 0, 0, 1), 11)
	var bmax := UI.button("Max", Color(-1, 0, 0, 1), 11)
	for b in [bmin, bhalf, bdbl, bmax]:
		b.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		b.custom_minimum_size = Vector2(0, 28)
		bet_buttons.append(b)
	bmin.pressed.connect(func(): allin = false; set_bet(GameState.min_bet()))
	bhalf.pressed.connect(func(): allin = false; set_bet(bet / 2))
	bdbl.pressed.connect(func(): allin = false; set_bet(bet * 2))
	bmax.pressed.connect(_on_max)
	br.add_child(bmin)
	br.add_child(bhalf)
	br.add_child(bet_label)
	br.add_child(bdbl)
	br.add_child(bmax)


func _on_max() -> void:
	if busy:
		return
	var cap := bet_cap()
	if GameState.level >= 4 and bet >= cap and GameState.balance > cap:
		allin = true
		bet = GameState.balance
		_refresh_bet_ui()
		Fx.vibrate(40)
		return
	allin = false
	set_bet(cap)


func bet_cap() -> int:
	return maxi(mini(GameState.max_bet(), GameState.balance), mini(GameState.min_bet(), GameState.balance))


func bet_floor() -> int:
	return mini(GameState.min_bet(), GameState.balance)


func set_bet(v: int) -> void:
	if busy:
		return
	bet = clampi(v, bet_floor(), bet_cap())
	_refresh_bet_ui()


func _refresh_bet_ui() -> void:
	if bet_label == null:
		return
	bet_label.text = "ВА-БАНК" if allin else GameState.fmt(bet)
	bet_label.add_theme_font_size_override("font_size", 10 if allin else 13)
	for b in bet_buttons:
		b.disabled = busy


func _on_balance(v: int) -> void:
	if bal_label:
		bal_label.text = GameState.fmt(v)


func spend(amount: int) -> bool:
	if amount <= 0 or GameState.balance < amount:
		toast("Мало фишек!", Color(1, 0.4, 0.4))
		return false
	GameState.add_balance(-amount)
	Sfx.sfx("chip")
	return true


func take_bet() -> bool:
	if busy:
		return false
	if not spend(bet):
		return false
	busy = true
	_refresh_bet_ui()
	return true


func toast(text: String, color: Color = Color(1, 0.95, 0.6)) -> void:
	if msg_label == null:
		return
	msg_label.text = text
	msg_label.add_theme_color_override("font_color", color)
	if _msg_tw:
		_msg_tw.kill()
	msg_label.modulate.a = 1.0
	_msg_tw = create_tween()
	_msg_tw.tween_interval(1.6)
	_msg_tw.tween_property(msg_label, "modulate:a", 0.0, 0.5)


func field_center() -> Vector2:
	return field.global_position + field.size * 0.5


func banner(text: String, color: Color = Color(1, 0.85, 0.2)) -> void:
	var l := UI.label(text, 30, color)
	l.material = UI.gold_material(0.8)
	l.set_anchors_preset(Control.PRESET_CENTER)
	l.grow_horizontal = Control.GROW_DIRECTION_BOTH
	l.grow_vertical = Control.GROW_DIRECTION_BOTH
	l.z_index = 90
	l.pivot_offset = Vector2(60, 20)
	field.add_child(l)
	l.scale = Vector2(0.2, 0.2)
	var tw := l.create_tween()
	tw.tween_property(l, "scale", Vector2(1.2, 1.2), 0.25).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT)
	tw.tween_interval(1.0)
	tw.tween_property(l, "modulate:a", 0.0, 0.4)
	tw.tween_callback(l.queue_free)


func pay(amount: int, label: String = "") -> void:
	## Начислить выигрыш (полная сумма, включая возврат ставки) + эффекты.
	if amount <= 0:
		return
	GameState.add_balance(amount)
	toast("+%s %s" % [GameState.fmt(amount), label])
	celebrate(amount)


func celebrate(amount: int) -> void:
	var ratio := float(amount) / maxf(1.0, float(bet))
	var c := field_center()
	if ratio >= 20.0:
		Sfx.sfx("jackpot")
		Fx.shake(cam, 14.0, 0.9)
		Fx.vibrate(450)
		Fx.rainbow_burst(c, 30)
		banner("ДЖЕКПОТ!")
	elif ratio >= 5.0:
		Sfx.sfx("bigwin")
		Fx.shake(cam, 7.0, 0.5)
		Fx.vibrate(200)
		Fx.burst(c, Color(1, 0.85, 0.3), 60, 320.0, 1.1)
		banner("BIG WIN!", Color(0.4, 1, 0.6))
	elif ratio > 1.0:
		Sfx.sfx("win")
		Fx.vibrate(50)
		Fx.burst(c, Color(1, 0.9, 0.4), 24, 200.0)
	else:
		Sfx.sfx("coin")
		Fx.vibrate(25)


func lose_fx(text: String = "Мимо") -> void:
	Sfx.sfx("lose")
	toast(text, Color(1, 0.5, 0.5))
	Fx.vibrate(60)


func end_round() -> void:
	busy = false
	allin = false
	GameState.save_game()
	set_bet(bet)
	_refresh_bet_ui()
	_check_progress()


func _check_progress() -> void:
	if GameState.balance <= 0 and GameState.try_rescue():
		toast("Фишки закончились! Идёт Старый Джек...", Color(1, 0.7, 0.4))
		await wait(1.6)
		go_story()
	elif GameState.pending_story != "":
		Sfx.sfx("levelup")
		banner("НОВЫЙ УРОВЕНЬ!", Color(0.5, 1, 0.8))
		Fx.rainbow_burst(field_center(), 24)
		await wait(2.4)
		go_story()


func wait(sec: float) -> void:
	await get_tree().create_timer(sec).timeout


func go_menu() -> void:
	GameState.save_game()
	get_tree().change_scene_to_file("res://scenes/main_menu.tscn")


func go_story() -> void:
	GameState.save_game()
	get_tree().change_scene_to_file("res://scenes/story.tscn")


func _notification(what: int) -> void:
	if what == NOTIFICATION_WM_GO_BACK_REQUEST:
		go_menu()


# ---------- помощники интерфейса ----------

func add_action(text: String, cb: Callable, color: Color = Color(-1, 0, 0, 1)) -> Button:
	var b := UI.button(text, color, 13)
	b.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	b.pressed.connect(cb)
	action_row.add_child(b)
	return b


func clear_actions() -> void:
	for c in action_row.get_children():
		c.queue_free()


func make_card(rank: int, suit: int, up: bool, cw: float, ch: float) -> Control:
	var cv: Control = CardView.new()
	cv.size = Vector2(cw, ch)
	cv.setup(rank, suit, up)
	return cv


func layout_cards(row: Control, cards: Array, cw: float, ch: float, animate_last: bool = false) -> void:
	var n := cards.size()
	var avail := maxf(row.size.x, cw)
	var step := 0.0
	if n > 1:
		step = minf(cw + 4.0, (avail - cw) / float(n - 1))
	var total := cw + step * float(maxi(0, n - 1))
	var x0 := (avail - total) * 0.5
	for i in n:
		var c: Control = cards[i]
		c.size = Vector2(cw, ch)
		c.pivot_offset = c.size * 0.5
		var target := Vector2(x0 + step * float(i), 0)
		if animate_last and i == n - 1:
			c.position = Vector2(avail, -10)
			var tw := c.create_tween()
			tw.tween_property(c, "position", target, 0.2).set_trans(Tween.TRANS_CUBIC).set_ease(Tween.EASE_OUT)
		else:
			c.position = target
