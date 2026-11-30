extends "res://scripts/slot_base.gd"
## 4. Pharaoh's Tomb: Wild-анкх расширяется на весь барабан с эффектом песка.


func _configure() -> void:
	title_text = "Pharaoh's Tomb"
	cols = 3
	rows = 3
	wild_id = "ankh"
	sym_ids = ["eye", "scarab", "pyramid", "sun", "ankh"]
	sym_w = [3, 5, 6, 8, 1]
	paytable = {"eye": 18, "scarab": 8, "pyramid": 5, "sun": 2.5, "ankh": 25}


func do_spin() -> void:
	grid = gen_grid()
	await animate(grid)
	var any := false
	for c in cols:
		if grid[c].has("ankh"):
			any = true
			grid[c] = ["ankh", "ankh", "ankh"]
			reels[c].show_grid(grid[c])
			reels[c].expand_wild()
			Sfx.sfx("whoosh")
			Fx.burst(reels[c].global_position + reels[c].size * 0.5, Color(0.93, 0.78, 0.45), 40, 200.0, 1.0, 120.0)
	if any:
		toast("WILD РАСШИРЯЕТСЯ!", Color(1, 0.85, 0.3))
		Fx.shake(cam, 5.0, 0.4)
		await wait(1.0)
	await resolve(1.0)
