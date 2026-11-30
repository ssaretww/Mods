extends Control
## Диалоговые кат-сцены с анимированными портретами.

const UI := preload("res://scripts/ui_kit.gd")
const SafeScript := preload("res://scripts/SafeAreaAdapter.gd")
const PortraitScript := preload("res://scripts/portrait.gd")
const StoryData := preload("res://scripts/story_data.gd")

const NAMES := {"jack": "Старый Джек", "violet": "Леди Вайолет", "baron": "Барон фон Голд"}

var lines: Array = []
var reward := 0
var idx := 0
var typing := false
var portrait: Control
var name_lbl: Label
var text_lbl: Label
var hint_lbl: Label
var _tw: Tween


func _ready() -> void:
	set_anchors_preset(Control.PRESET_FULL_RECT)
	var data: Dictionary = StoryData.STORIES.get(GameState.pending_story, {})
	if data.is_empty():
		_leave()
		return
	lines = data["lines"]
	reward = int(data.get("reward", 0))
	add_child(UI.make_bg(int(GameState.lvl()["style"])))
	var safe: Control = SafeScript.new()
	add_child(safe)
	var vb := VBoxContainer.new()
	vb.set_anchors_preset(Control.PRESET_FULL_RECT)
	vb.add_theme_constant_override("separation", 2)
	safe.add_child(vb)
	portrait = PortraitScript.new()
	portrait.size_flags_vertical = Control.SIZE_EXPAND_FILL
	portrait.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	portrait.custom_minimum_size = Vector2(0, 90)
	portrait.mouse_filter = Control.MOUSE_FILTER_IGNORE
	vb.add_child(portrait)
	name_lbl = UI.label("", 14, GameState.pal()["accent"])
	vb.add_child(name_lbl)
	var pc := UI.panel()
	pc.custom_minimum_size = Vector2(0, 76)
	pc.mouse_filter = Control.MOUSE_FILTER_IGNORE
	vb.add_child(pc)
	text_lbl = UI.label("", 13)
	text_lbl.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	text_lbl.vertical_alignment = VERTICAL_ALIGNMENT_TOP
	text_lbl.size_flags_vertical = Control.SIZE_EXPAND_FILL
	pc.add_child(text_lbl)
	hint_lbl = UI.label("тап — дальше", 10, Color(0.8, 0.8, 0.8))
	vb.add_child(hint_lbl)
	var catcher := Control.new()
	catcher.set_anchors_preset(Control.PRESET_FULL_RECT)
	catcher.gui_input.connect(_on_input)
	add_child(catcher)
	var skip := UI.button("Пропустить", Color(0.25, 0.25, 0.3), 10)
	skip.set_anchors_preset(Control.PRESET_BOTTOM_RIGHT)
	skip.grow_horizontal = Control.GROW_DIRECTION_BEGIN
	skip.grow_vertical = Control.GROW_DIRECTION_BEGIN
	skip.custom_minimum_size = Vector2(70, 22)
	skip.pressed.connect(_finish)
	skip.visible = false
	add_child(skip)
	_show(0)


func _show(i: int) -> void:
	idx = i
	var line: Array = lines[i]
	portrait.who = line[0]
	name_lbl.text = NAMES.get(line[0], "")
	text_lbl.text = line[1]
	text_lbl.visible_ratio = 0.0
	typing = true
	portrait.talking = true
	if _tw:
		_tw.kill()
	_tw = create_tween()
	_tw.tween_property(text_lbl, "visible_ratio", 1.0, maxf(0.4, float(String(line[1]).length()) * 0.03))
	_tw.tween_callback(_typed)
	hint_lbl.text = "тап — дальше" if i < lines.size() - 1 else "тап — продолжить"
	Sfx.sfx("tick")


func _typed() -> void:
	typing = false
	portrait.talking = false


func _on_input(ev: InputEvent) -> void:
	if ev is InputEventMouseButton and ev.pressed and ev.button_index == MOUSE_BUTTON_LEFT:
		if typing:
			if _tw:
				_tw.kill()
			text_lbl.visible_ratio = 1.0
			_typed()
		elif idx + 1 < lines.size():
			_show(idx + 1)
		else:
			_finish()


func _finish() -> void:
	var key := GameState.pending_story
	GameState.pending_story = ""
	if reward > 0:
		GameState.add_balance(reward)
		Sfx.sfx("bigwin")
		Fx.vibrate(150)
	if key == "level4":
		Sfx.sfx("jackpot")
	GameState.save_game()
	_leave()


func _leave() -> void:
	get_tree().change_scene_to_file.call_deferred("res://scenes/main_menu.tscn")


func _notification(what: int) -> void:
	if what == NOTIFICATION_WM_GO_BACK_REQUEST:
		_finish()
