extends "res://scripts/base_game.gd"
## Универсальный слот: барабаны, линии, выплаты. Игры 1-4 и 6 настраивают _configure().

const ReelScript := preload("res://scripts/reel.gd")

var cols := 3
var rows := 3
var sym_ids: Array = []
var sym_w: Array = []
var paytable := {}
var pay2 := {}
var wild_id := ""
var lines: Array = [[0, 0, 0], [1, 1, 1], [2, 2, 2], [0, 1, 2], [2, 1, 0]]
var reels: Array = []
var grid: Array = []
var spin_btn: Button
var _tick_gate := 0.0


func build_field(f: Control) -> void:
	var hb := HBoxContainer.new()
	hb.set_anchors_preset(Control.PRESET_FULL_RECT)
	hb.offset_top = 20
	hb.add_theme_constant_override("separation", 4)
	f.add_child(hb)
	for c in cols:
		var rl: Control = ReelScript.new()
		rl.wild_id = wild_id
		rl.setup(sym_ids, sym_w, rows)
		rl.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		rl.size_flags_vertical = Control.SIZE_EXPAND_FILL
		rl.tick.connect(_on_tick)
		rl.stopped.connect(_on_stopped)
		hb.add_child(rl)
		reels.append(rl)
	if lines.size() == 1:
		var pl := ColorRect.new()
		pl.color = Color(1, 0.15, 0.15, 0.55)
		pl.set_anchors_preset(Control.PRESET_HCENTER_WIDE)
		pl.anchor_top = 0.5
		pl.anchor_bottom = 0.5
		pl.offset_top = 9
		pl.offset_bottom = 11
		pl.mouse_filter = Control.MOUSE_FILTER_IGNORE
		pl.z_index = 5
		f.add_child(pl)
	spin_btn = add_action("КРУТИТЬ", on_spin)
	extra_build(f)


func extra_build(_f: Control) -> void:
	pass


func _on_tick() -> void:
	var now := Time.get_ticks_msec() / 1000.0
	if now - _tick_gate > 0.05:
		_tick_gate = now
		Sfx.sfx("reel")


func _on_stopped() -> void:
	Sfx.sfx("stop")
	Fx.vibrate(15)


func pick_symbol() -> String:
	var tot := 0.0
	for w in sym_w:
		tot += float(w)
	var r := randf() * tot
	for i in sym_ids.size():
		r -= float(sym_w[i])
		if r <= 0.0:
			return sym_ids[i]
	return sym_ids[0]


func gen_col() -> Array:
	var a: Array = []
	for r in rows:
		a.append(pick_symbol())
	return a


func gen_grid() -> Array:
	var g: Array = []
	for c in cols:
		g.append(gen_col())
	return g


func on_spin() -> void:
	if busy:
		return
	if not take_bet():
		return
	spin_btn.disabled = true
	pre_spin()
	await do_spin()
	spin_btn.disabled = false
	end_round()


func pre_spin() -> void:
	pass


func do_spin() -> void:
	grid = gen_grid()
	await animate(grid)
	await resolve(1.0)


func animate(g: Array, which: Array = []) -> void:
	var list: Array = which
	if list.is_empty():
		list = range(cols)
	var last: Control = null
	var n := 0
	for i in list:
		var rl: Control = reels[i]
		rl.spin_to(g[i], randi_range(9, 14) + n * 3, 0.8 + 0.28 * float(n))
		last = rl
		n += 1
	await last.stopped


func line_win(syms: Array) -> float:
	var base := ""
	for s in syms:
		if s != wild_id:
			base = s
			break
	if base == "":
		return float(paytable.get(wild_id, 0.0))
	var n := 0
	for s in syms:
		if s == base or s == wild_id:
			n += 1
		else:
			break
	if n == syms.size():
		return float(paytable.get(base, 0.0))
	if n == 2 and pay2.has(base):
		return float(pay2[base])
	return 0.0


func eval_lines() -> Dictionary:
	var total := 0.0
	var cells: Array = []
	for ln in lines:
		var syms: Array = []
		for c in cols:
			syms.append(grid[c][ln[c]])
		var m := line_win(syms)
		if m > 0.0:
			total += m / float(lines.size())
			for c in cols:
				cells.append(Vector2i(c, ln[c]))
	return {"mult": total, "cells": cells}


func flash_cells(cells: Array) -> void:
	for c in cols:
		var rws: Array = []
		for v in cells:
			if v.x == c and not rws.has(v.y):
				rws.append(v.y)
		if not rws.is_empty():
			reels[c].flash(rws)


func resolve(extra: float) -> void:
	var r := eval_lines()
	var mult: float = r["mult"] * extra
	if mult > 0.0:
		flash_cells(r["cells"])
		var amount := maxi(1, roundi(float(bet) * mult))
		await wait(0.35)
		pay(amount, "x%.1f" % mult)
		await wait(0.6)
	else:
		lose_fx("Не повезло")
