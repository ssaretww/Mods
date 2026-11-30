extends "res://scripts/slot_base.gd"
## 3. Pirate Gold: 3+ сундука запускают бонус со вскрытием сундуков (череп завершает раунд).

signal bonus_finished

var _bonus_sum := 0


func _configure() -> void:
	title_text = "Pirate Gold"
	cols = 3
	rows = 3
	sym_ids = ["skull", "coin", "cutlass", "bottle", "chest"]
	sym_w = [4, 5, 6, 7, 2]
	paytable = {"skull": 35, "coin": 15, "cutlass": 8, "bottle": 4}


func do_spin() -> void:
	grid = gen_grid()
	await animate(grid)
	await resolve(1.0)
	var chests: Array = []
	for c in cols:
		for r in rows:
			if grid[c][r] == "chest":
				chests.append(Vector2i(c, r))
	if chests.size() >= 3:
		flash_cells(chests)
		toast("БОНУС: СУНДУКИ!", Color(1, 0.85, 0.3))
		Sfx.sfx("bigwin")
		await wait(1.0)
		_bonus_sum = 0
		_run_bonus()
		await bonus_finished
		if _bonus_sum > 0:
			pay(bet * _bonus_sum, "бонус x%d" % _bonus_sum)
			await wait(1.0)


func _run_bonus() -> void:
	var vals := [2, 3, 5, 8, 15, 0]
	vals.shuffle()
	var ov := ColorRect.new()
	ov.color = Color(0, 0, 0, 0.82)
	ov.set_anchors_preset(Control.PRESET_FULL_RECT)
	ov.z_index = 80
	field.add_child(ov)
	var vb := VBoxContainer.new()
	vb.set_anchors_preset(Control.PRESET_FULL_RECT)
	ov.add_child(vb)
	var hint := UI.label("Открой до 3 сундуков. Череп = конец!", 12, Color(1, 0.9, 0.4))
	vb.add_child(hint)
	var gc := GridContainer.new()
	gc.columns = 3
	gc.size_flags_vertical = Control.SIZE_EXPAND_FILL
	gc.add_theme_constant_override("h_separation", 6)
	gc.add_theme_constant_override("v_separation", 6)
	vb.add_child(gc)
	var st := {"opened": 0, "done": false}
	for i in 6:
		var b := UI.button("?", Color(0.45, 0.25, 0.08), 20)
		b.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		b.size_flags_vertical = Control.SIZE_EXPAND_FILL
		gc.add_child(b)
		var idx := i
		b.pressed.connect(func():
			if st["done"] or b.disabled:
				return
			b.disabled = true
			var v: int = vals[st["opened"]]
			st["opened"] += 1
			if v == 0:
				b.text = "ЧЕРЕП"
				Sfx.sfx("lose")
				st["done"] = true
			else:
				b.text = "x%d" % v
				_bonus_sum += v
				Sfx.sfx("coin")
				Fx.burst(b.global_position + b.size * 0.5, Color(1, 0.85, 0.2), 20, 160.0)
			if st["opened"] >= 3:
				st["done"] = true
			if st["done"]:
				await get_tree().create_timer(1.0).timeout
				ov.queue_free()
				bonus_finished.emit())
