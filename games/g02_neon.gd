extends "res://scripts/slot_base.gd"
## 2. Neon Cyber Slot: сетка 3x3, 5 линий, множители x2/x5, респин последнего барабана.


func _configure() -> void:
	title_text = "Neon Cyber Slot"
	cols = 3
	rows = 3
	sym_ids = ["bolt", "ring", "tri", "star", "gem_c", "gem_p"]
	sym_w = [3, 4, 5, 6, 7, 8]
	paytable = {"bolt": 75, "ring": 37, "tri": 19, "star": 11, "gem_c": 6, "gem_p": 4}


func do_spin() -> void:
	grid = gen_grid()
	await animate(grid)
	var r := eval_lines()
	if float(r["mult"]) <= 0.0 and _near_miss():
		toast("РЕСПИН!", Color(0.3, 1, 1))
		Sfx.sfx("levelup")
		await wait(0.6)
		grid[2] = gen_col()
		await animate(grid, [2])
	var roll := randf()
	var mx := 5.0 if roll < 0.06 else (2.0 if roll < 0.26 else 1.0)
	var r2 := eval_lines()
	if float(r2["mult"]) > 0.0 and mx > 1.0:
		toast("МНОЖИТЕЛЬ x%d!" % int(mx), Color(1, 0.4, 0.9))
		Fx.burst(field_center(), Color(1, 0.3, 0.9), 40, 260.0)
		await wait(0.6)
	await resolve(mx)


func _near_miss() -> bool:
	for ln in lines:
		if grid[0][ln[0]] == grid[1][ln[1]]:
			return true
	return false
