extends Control
## Барабан слота: инерция + отскок (TRANS_BACK) + щелчки при смене символа.

const SymDraw := preload("res://scripts/sym_draw.gd")
const SAND := preload("res://shaders/sand.gdshader")

signal tick
signal stopped

const L := 28

var rows := 3
var strip: Array = []
var ids: Array = []
var weights: Array = []
var spinning := false
var win_rows: Array = []
var wild_col := false
var wild_id := "ankh"
var pos := 0.0:
	set(v):
		if floori(v) != floori(pos):
			tick.emit()
		pos = v
		queue_redraw()
var _glow := 0.0
var _sand: ColorRect


func _init() -> void:
	clip_contents = true
	mouse_filter = Control.MOUSE_FILTER_IGNORE


func setup(p_ids: Array, p_weights: Array, p_rows: int) -> void:
	ids = p_ids
	weights = p_weights
	rows = p_rows
	strip.clear()
	for i in L:
		strip.append(random_symbol())
	queue_redraw()


func random_symbol() -> String:
	var tot := 0.0
	for w in weights:
		tot += float(w)
	var r := randf() * tot
	for i in ids.size():
		r -= float(weights[i])
		if r <= 0.0:
			return ids[i]
	return ids[0]


func show_grid(col: Array) -> void:
	for r in rows:
		strip[posmod(floori(pos) + r, L)] = col[r]
	queue_redraw()


func spin_to(final: Array, k_cells: int, dur: float) -> void:
	spinning = true
	win_rows = []
	wild_col = false
	var target := floorf(pos) - float(k_cells)
	for r in rows:
		strip[posmod(int(target) + r, L)] = final[r]
	var tw := create_tween()
	tw.tween_property(self, "pos", target, dur).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT)
	await tw.finished
	pos = target
	spinning = false
	stopped.emit()


func expand_wild() -> void:
	wild_col = true
	queue_redraw()
	if _sand == null:
		_sand = ColorRect.new()
		_sand.set_anchors_preset(Control.PRESET_FULL_RECT)
		_sand.mouse_filter = Control.MOUSE_FILTER_IGNORE
		var m := ShaderMaterial.new()
		m.shader = SAND
		_sand.material = m
		add_child(_sand)
	var tw := create_tween()
	tw.tween_method(func(v: float): (_sand.material as ShaderMaterial).set_shader_parameter("progress", v), 0.0, 1.45, 0.9)


func flash(rows_list: Array) -> void:
	win_rows = rows_list
	_glow = 1.0
	var tw := create_tween().set_loops(4)
	tw.tween_property(self, "_glow", 0.2, 0.18)
	tw.tween_property(self, "_glow", 1.0, 0.18)
	tw.finished.connect(func():
		_glow = 0.0
		queue_redraw())
	tw.step_finished.connect(func(_i): queue_redraw())


func _draw() -> void:
	var p := GameState.pal()
	var cell_h := size.y / float(rows)
	draw_rect(Rect2(Vector2.ZERO, size), Color(0.02, 0.02, 0.05, 0.92))
	if strip.is_empty():
		return
	var base := floori(pos)
	for j in range(base, base + rows + 1):
		var y := (float(j) - pos) * cell_h
		var id: String = strip[posmod(j, L)]
		var alpha := 1.0
		if spinning:
			alpha = 0.8
		var rect := Rect2(0, y, size.x, cell_h)
		if wild_col and not spinning:
			id = wild_id
		SymDraw.symbol(self, id, rect.grow(-3))
	if not spinning:
		for r in win_rows:
			draw_rect(Rect2(1, float(r) * cell_h + 1, size.x - 2, cell_h - 2), Color(1, 0.9, 0.3, 0.55 * _glow), false, 3.0)
	draw_rect(Rect2(Vector2.ZERO, size), p["accent"], false, 2.0)
	# затемнение краёв как у барабана
	draw_rect(Rect2(0, 0, size.x, size.y * 0.08), Color(0, 0, 0, 0.35))
	draw_rect(Rect2(0, size.y * 0.92, size.x, size.y * 0.08), Color(0, 0, 0, 0.35))
