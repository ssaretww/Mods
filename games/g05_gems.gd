extends "res://scripts/base_game.gd"
## 5. Space Gems: каскадное сгорание кристаллов (кластеры 4+), взрывы частиц, растущий множитель.

const GEMS := ["gem_r", "gem_g", "gem_b", "gem_y", "gem_p"]
const GCOLS := [Color(1, 0.3, 0.3), Color(0.3, 1, 0.5), Color(0.4, 0.6, 1), Color(1, 0.9, 0.3), Color(0.9, 0.4, 1)]
const NC := 6
const NR := 5

class GemView extends Control:
	var g: Array = []
	var off: Array = []
	var pop: Dictionary = {}
	var cell := 40.0
	var origin := Vector2.ZERO

	func _init() -> void:
		clip_contents = true
		for c in 6:
			var col: Array = []
			var oc: Array = []
			for r in 5:
				col.append(-1)
				oc.append(0.0)
			g.append(col)
			off.append(oc)

	func layout() -> void:
		cell = minf(size.x / 6.0, size.y / 5.0)
		origin = Vector2((size.x - cell * 6.0) * 0.5, (size.y - cell * 5.0) * 0.5)

	func fill_random() -> void:
		layout()
		for c in 6:
			for r in 5:
				g[c][r] = randi() % 5
				off[c][r] = -float(5 + r) - 1.0 - float(c) * 0.3
		pop.clear()

	func settled() -> bool:
		for c in 6:
			for r in 5:
				if float(off[c][r]) < -0.001:
					return false
		return true

	func find_clusters(minsize: int) -> Array:
		var seen := {}
		var res: Array = []
		for c in 6:
			for r in 5:
				var key := Vector2i(c, r)
				if seen.has(key) or g[c][r] < 0:
					continue
				var comp: Array = []
				var st: Array = [key]
				seen[key] = true
				while not st.is_empty():
					var p: Vector2i = st.pop_back()
					comp.append(p)
					for d in [Vector2i(1, 0), Vector2i(-1, 0), Vector2i(0, 1), Vector2i(0, -1)]:
						var q: Vector2i = p + d
						if q.x >= 0 and q.x < 6 and q.y >= 0 and q.y < 5 and not seen.has(q) and g[q.x][q.y] == g[c][r]:
							seen[q] = true
							st.append(q)
				if comp.size() >= minsize:
					res.append(comp)
		return res

	func explode(comps: Array) -> void:
		for comp in comps:
			for p in comp:
				pop[p] = 0.0

	func collapse() -> void:
		for c in 6:
			var rem: Array = []
			for r in 5:
				if not pop.has(Vector2i(c, r)):
					rem.append([g[c][r], r])
			var cnt := 5 - rem.size()
			for i in 5:
				if i < cnt:
					g[c][i] = randi() % 5
					off[c][i] = -float(cnt) - 1.0
				else:
					var item: Array = rem[i - cnt]
					g[c][i] = item[0]
					off[c][i] = float(item[1] - i)
		pop.clear()

	func gem_center(c: int, r: int) -> Vector2:
		return origin + Vector2((float(c) + 0.5) * cell, (float(r) + 0.5) * cell)

	func _process(d: float) -> void:
		for c in 6:
			for r in 5:
				var o: float = off[c][r]
				if o < 0.0:
					off[c][r] = minf(0.0, o + 11.0 * d)
		for k in pop.keys():
			pop[k] = float(pop[k]) + d * 3.5
		queue_redraw()

	func _draw() -> void:
		var acc: Color = GameState.pal()["accent"]
		draw_rect(Rect2(origin, Vector2(cell * 6.0, cell * 5.0)), Color(0, 0, 0, 0.35))
		var ids := ["gem_r", "gem_g", "gem_b", "gem_y", "gem_p"]
		for c in 6:
			for r in 5:
				var v: int = g[c][r]
				if v < 0:
					continue
				var y := (float(r) + float(off[c][r])) * cell
				var rect := Rect2(origin.x + float(c) * cell, origin.y + y, cell, cell).grow(-2)
				var key := Vector2i(c, r)
				if pop.has(key):
					var t: float = pop[key]
					var sc := 1.0 + t * 0.6
					var cen := rect.get_center()
					rect = Rect2(cen - rect.size * 0.5 * sc, rect.size * sc)
					preload("res://scripts/sym_draw.gd").symbol(self, ids[v], rect)
					draw_circle(cen, cell * 0.5 * t, Color(1, 1, 1, maxf(0.0, 0.6 - t * 0.6)))
				else:
					preload("res://scripts/sym_draw.gd").symbol(self, ids[v], rect)
		draw_rect(Rect2(origin, Vector2(cell * 6.0, cell * 5.0)), acc, false, 2.0)

var view: Control
var spin_btn: Button


func _configure() -> void:
	title_text = "Space Gems"


func build_field(f: Control) -> void:
	view = GemView.new()
	view.set_anchors_preset(Control.PRESET_FULL_RECT)
	view.offset_top = 16
	view.mouse_filter = Control.MOUSE_FILTER_IGNORE
	f.add_child(view)
	spin_btn = add_action("СБРОС КРИСТАЛЛОВ", _spin, Color(0.1, 0.5, 0.2))


func field_ready() -> void:
	view.layout()
	view.fill_random()


func _cluster_pay(n: int) -> float:
	match n:
		4: return 0.18
		5: return 0.37
		6: return 0.67
		7: return 1.1
		8: return 1.7
		_: return 2.7


func _wait_settled() -> void:
	var guard := 0
	while not view.settled() and guard < 120:
		await get_tree().process_frame
		guard += 1


func _spin() -> void:
	if busy or not take_bet():
		return
	spin_btn.disabled = true
	view.layout()
	view.fill_random()
	Sfx.sfx("whoosh")
	await wait(0.2)
	await _wait_settled()
	await wait(0.2)
	var casc := 0
	var total := 0.0
	while true:
		var clusters: Array = view.find_clusters(4)
		if clusters.is_empty():
			break
		var gain := 0.0
		for cl in clusters:
			gain += _cluster_pay(cl.size())
			var p: Vector2i = cl[0]
			var col: Color = GCOLS[view.g[p.x][p.y]]
			var cen: Vector2 = view.global_position + view.gem_center(p.x, p.y)
			Fx.burst(cen, col, 30, 200.0, 0.8)
		total += gain * (1.0 + 0.5 * float(casc))
		view.explode(clusters)
		Sfx.sfx("explode")
		Fx.vibrate(30 + casc * 10)
		if casc > 0:
			toast("КАСКАД x%.1f" % (1.0 + 0.5 * float(casc)), Color(0.6, 1, 0.9))
			Fx.shake(cam, 3.0 + float(casc), 0.25)
		await wait(0.4)
		view.collapse()
		Sfx.sfx("gem")
		await wait(0.1)
		await _wait_settled()
		await wait(0.15)
		casc += 1
	if total > 0.0:
		pay(maxi(1, roundi(float(bet) * total)), "x%.2f" % total)
		await wait(0.8)
	else:
		lose_fx("Нет кластеров")
	spin_btn.disabled = false
	end_round()
