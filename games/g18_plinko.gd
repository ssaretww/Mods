extends "res://scripts/base_game.gd"
## 18. Плинко: честная 2D-физика (RigidBody2D + StaticBody2D пины), лунки от x0.2 до x10.

const ROWS := 8
const MULTS := [10.0, 3.5, 1.6, 0.6, 0.2, 0.6, 1.6, 3.5, 10.0]

class Ball extends RigidBody2D:
	var stake := 0
	var age := 0.0

	func _draw() -> void:
		draw_circle(Vector2.ZERO, 4.5, Color(1, 0.85, 0.25))
		draw_circle(Vector2(-1.2, -1.5), 1.6, Color(1, 1, 1, 0.8))

class Board extends Control:
	var pins: Array = []
	var cx := 0.0
	var dx := 26.0
	var floor_y := 0.0
	var mults: Array = []

	func _draw() -> void:
		var acc: Color = GameState.pal()["accent"]
		for p in pins:
			draw_circle(p, 2.6, Color(0.95, 0.95, 1))
		for i in mults.size():
			var x := cx + (float(i) - 4.0) * dx
			var m: float = mults[i]
			var col := Color(0.15, 0.55, 0.25)
			if m >= 3.0:
				col = Color(0.95, 0.7, 0.1)
			elif m < 1.0:
				col = Color(0.6, 0.15, 0.15)
			draw_rect(Rect2(x - dx * 0.5 + 1, floor_y, dx - 2, size.y - floor_y), col)
			draw_string(ThemeDB.fallback_font, Vector2(x - dx * 0.5 + 2, floor_y + 14), ("%s" % str(m)), HORIZONTAL_ALIGNMENT_CENTER, dx - 4, 9, Color(1, 1, 1))
		draw_line(Vector2(cx - 5.5 * dx, 0), Vector2(cx - 5.5 * dx, floor_y), acc, 2.0)
		draw_line(Vector2(cx + 5.5 * dx, 0), Vector2(cx + 5.5 * dx, floor_y), acc, 2.0)

var board: Control
var world: Node2D
var balls: Array = []
var ready_phys := false


func _configure() -> void:
	title_text = "Плинко"


func build_field(f: Control) -> void:
	board = Board.new()
	board.set_anchors_preset(Control.PRESET_FULL_RECT)
	board.offset_top = 14
	board.mults = MULTS
	board.mouse_filter = Control.MOUSE_FILTER_IGNORE
	f.add_child(board)
	add_action("БРОСИТЬ ШАР", _drop, Color(0.1, 0.5, 0.2))


func _static_circle(pos: Vector2, r: float, mat: PhysicsMaterial) -> void:
	var sb := StaticBody2D.new()
	sb.position = pos
	sb.physics_material_override = mat
	var cs := CollisionShape2D.new()
	var sh := CircleShape2D.new()
	sh.radius = r
	cs.shape = sh
	sb.add_child(cs)
	world.add_child(sb)


func _static_rect(pos: Vector2, sz: Vector2) -> void:
	var sb := StaticBody2D.new()
	sb.position = pos
	var cs := CollisionShape2D.new()
	var sh := RectangleShape2D.new()
	sh.size = sz
	cs.shape = sh
	sb.add_child(cs)
	world.add_child(sb)


func field_ready() -> void:
	var W := board.size.x
	var H := board.size.y
	var top := 10.0
	var bucket_h := 20.0
	var floor_y := H - bucket_h
	var dx := minf(W / 11.5, 30.0)
	var dy := (floor_y - top - 12.0) / float(ROWS)
	var cx := W * 0.5
	world = Node2D.new()
	board.add_child(world)
	var mat := PhysicsMaterial.new()
	mat.bounce = 0.45
	mat.friction = 0.1
	var pins: Array = []
	for r in ROWS:
		var count := r + 3
		for i in count:
			var p := Vector2(cx + (float(i) - float(count - 1) * 0.5) * dx, top + 10.0 + float(r) * dy)
			pins.append(p)
			_static_circle(p, 2.6, mat)
	board.pins = pins
	board.cx = cx
	board.dx = dx
	board.floor_y = floor_y
	_static_rect(Vector2(cx - 5.5 * dx - 6, floor_y * 0.5), Vector2(12, floor_y + 40))
	_static_rect(Vector2(cx + 5.5 * dx + 6, floor_y * 0.5), Vector2(12, floor_y + 40))
	board.queue_redraw()
	ready_phys = true


func _drop() -> void:
	if not ready_phys:
		return
	if not spend(bet):
		return
	var b := Ball.new()
	b.stake = bet
	b.position = Vector2(board.cx + randf_range(-0.6, 0.6), 4.0)
	b.gravity_scale = 0.45
	b.linear_damp = 0.25
	var pm := PhysicsMaterial.new()
	pm.bounce = 0.35
	pm.friction = 0.1
	b.physics_material_override = pm
	var cs := CollisionShape2D.new()
	var sh := CircleShape2D.new()
	sh.radius = 4.5
	cs.shape = sh
	b.add_child(cs)
	world.add_child(b)
	balls.append(b)
	Sfx.sfx("ball")


func _physics_process(delta: float) -> void:
	if not ready_phys:
		return
	var i := balls.size() - 1
	while i >= 0:
		var b: Ball = balls[i]
		b.age += delta
		if b.age > 8.0 and b.linear_velocity.length() < 12.0:
			b.apply_impulse(Vector2(randf_range(-25, 25), -10))
			b.age = 4.0
		if b.position.y >= board.floor_y:
			_settle(b)
			balls.remove_at(i)
		i -= 1


func _settle(b: Ball) -> void:
	var idx := clampi(roundi((b.position.x - board.cx) / board.dx) + 4, 0, 8)
	var m: float = MULTS[idx]
	var amount := roundi(float(b.stake) * m)
	var gp := b.global_position
	b.queue_free()
	Sfx.sfx("ball")
	if amount > 0:
		GameState.add_balance(amount)
	Fx.float_text(self, gp, "x%s" % str(m), Color(1, 0.9, 0.4) if m >= 1.0 else Color(1, 0.5, 0.5), 14)
	if m >= 10.0:
		Sfx.sfx("jackpot")
		Fx.shake(cam, 10.0, 0.6)
		Fx.vibrate(300)
		Fx.rainbow_burst(gp, 20)
		banner("x10!")
	elif m >= 3.5:
		Sfx.sfx("bigwin")
		Fx.vibrate(120)
		Fx.burst(gp, Color(1, 0.85, 0.3), 30, 220.0)
	elif m >= 1.0:
		Sfx.sfx("win")
		Fx.vibrate(30)
	if balls.size() <= 1:
		await wait(0.5)
		if balls.is_empty():
			end_round()
