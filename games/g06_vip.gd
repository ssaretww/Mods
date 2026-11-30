extends "res://scripts/slot_base.gd"
## 6. VIP Diamond: высокие ставки и накопительный виртуальный джекпот (3 бриллианта).

var jp_label: Label


func _configure() -> void:
	title_text = "VIP Diamond"
	cols = 3
	rows = 3
	lines = [[1, 1, 1]]
	sym_ids = ["diamond", "crown", "seven", "bar", "bell"]
	sym_w = [3, 5, 7, 9, 12]
	paytable = {"diamond": 0, "crown": 80, "seven": 32, "bar": 13, "bell": 7}
	wild_id = ""


func extra_build(f: Control) -> void:
	jp_label = UI.label("", 15, Color(1, 0.9, 0.3))
	jp_label.material = UI.gold_material(0.9)
	jp_label.set_anchors_preset(Control.PRESET_CENTER_TOP)
	jp_label.grow_horizontal = Control.GROW_DIRECTION_BOTH
	jp_label.offset_top = 0
	f.add_child(jp_label)
	_upd_jp()


func _upd_jp() -> void:
	jp_label.text = "ДЖЕКПОТ  " + GameState.fmt(GameState.vip_jackpot)


func pre_spin() -> void:
	GameState.vip_jackpot += maxi(1, int(float(bet) * 0.05))
	_upd_jp()


func do_spin() -> void:
	grid = gen_grid()
	await animate(grid)
	if grid[0][1] == "diamond" and grid[1][1] == "diamond" and grid[2][1] == "diamond":
		flash_cells([Vector2i(0, 1), Vector2i(1, 1), Vector2i(2, 1)])
		var amount := GameState.vip_jackpot
		GameState.vip_jackpot = 25000
		_upd_jp()
		await wait(0.4)
		pay(maxi(amount, bet * 25), "ДЖЕКПОТ!")
		await wait(1.0)
	else:
		await resolve(1.0)
