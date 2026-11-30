extends Node
## Глобальное состояние: баланс, уровень, сохранение, пассивный доход.

signal balance_changed(new_balance)
signal level_up(new_level)

const SAVE_PATH := "user://savegame.dat"

const LEVELS := [
	{"name": "Подпольный клуб на окраине", "short": "Окраина", "threshold": 0, "min_bet": 10, "max_bet": 100, "char": "jack", "style": 0},
	{"name": "Неоновый бар в центре", "short": "Неон-бар", "threshold": 10000, "min_bet": 100, "max_bet": 1000, "char": "violet", "style": 1},
	{"name": "Гранд-Отель Рояль", "short": "Рояль", "threshold": 100000, "min_bet": 1000, "max_bet": 25000, "char": "baron", "style": 2},
	{"name": "Империя Лас-Вегаса", "short": "Вегас", "threshold": 1000000, "min_bet": 5000, "max_bet": 500000, "char": "jack", "style": 3},
]

const PALETTES := [
	{"accent": Color(0.92, 0.72, 0.30), "panel": Color(0.07, 0.16, 0.10, 0.85), "btn": Color(0.55, 0.14, 0.12), "text": Color(1, 0.96, 0.85)},
	{"accent": Color(0.20, 0.95, 1.00), "panel": Color(0.08, 0.03, 0.18, 0.85), "btn": Color(0.55, 0.10, 0.70), "text": Color(0.95, 0.90, 1.0)},
	{"accent": Color(1.00, 0.82, 0.30), "panel": Color(0.25, 0.04, 0.10, 0.88), "btn": Color(0.50, 0.08, 0.18), "text": Color(1.0, 0.95, 0.80)},
	{"accent": Color(1.00, 0.84, 0.25), "panel": Color(0.03, 0.05, 0.16, 0.88), "btn": Color(0.10, 0.30, 0.65), "text": Color(1.0, 0.97, 0.85)},
]

# level = уровень, на котором игра открывается
const GAMES := [
	{"id": "g01", "name": "Classic 777", "cat": "A", "level": 1, "scene": "res://games/g01_classic777.tscn"},
	{"id": "g07", "name": "Орёл и Решка", "cat": "B", "level": 1, "scene": "res://games/g07_coinflip.tscn"},
	{"id": "g08", "name": "Кости", "cat": "B", "level": 1, "scene": "res://games/g08_dice.tscn"},
	{"id": "g16", "name": "Больше-Меньше", "cat": "C", "level": 1, "scene": "res://games/g16_hilo.tscn"},
	{"id": "g12", "name": "Напёрстки", "cat": "B", "level": 1, "scene": "res://games/g12_shell.tscn"},
	{"id": "g02", "name": "Neon Cyber Slot", "cat": "A", "level": 2, "scene": "res://games/g02_neon.tscn"},
	{"id": "g09", "name": "Сапёр", "cat": "B", "level": 2, "scene": "res://games/g09_mines.tscn"},
	{"id": "g10", "name": "Crash Ракета", "cat": "B", "level": 2, "scene": "res://games/g10_crash.tscn"},
	{"id": "g13", "name": "Блэкджек", "cat": "C", "level": 2, "scene": "res://games/g13_blackjack.tscn"},
	{"id": "g19", "name": "Мини-Кено", "cat": "D", "level": 2, "scene": "res://games/g19_keno.tscn"},
	{"id": "g18", "name": "Плинко", "cat": "C", "level": 2, "scene": "res://games/g18_plinko.tscn"},
	{"id": "g03", "name": "Pirate Gold", "cat": "A", "level": 3, "scene": "res://games/g03_pirate.tscn"},
	{"id": "g04", "name": "Pharaoh's Tomb", "cat": "A", "level": 3, "scene": "res://games/g04_pharaoh.tscn"},
	{"id": "g11", "name": "Колесо Фортуны", "cat": "B", "level": 3, "scene": "res://games/g11_wheel.tscn"},
	{"id": "g14", "name": "Видеопокер", "cat": "C", "level": 3, "scene": "res://games/g14_poker.tscn"},
	{"id": "g15", "name": "Баккара", "cat": "C", "level": 3, "scene": "res://games/g15_baccarat.tscn"},
	{"id": "g17", "name": "Рулетка", "cat": "C", "level": 3, "scene": "res://games/g17_roulette.tscn"},
	{"id": "g05", "name": "Space Gems", "cat": "A", "level": 4, "scene": "res://games/g05_gems.tscn"},
	{"id": "g06", "name": "VIP Diamond", "cat": "A", "level": 4, "scene": "res://games/g06_vip.tscn"},
	{"id": "g20", "name": "Lucky Darts", "cat": "D", "level": 4, "scene": "res://games/g20_darts.tscn"},
	{"id": "g21", "name": "Сейф", "cat": "D", "level": 4, "scene": "res://games/g21_vault.tscn"},
	{"id": "g22", "name": "Pixel Derby", "cat": "D", "level": 4, "scene": "res://games/g22_derby.tscn"},
]

const INCOME_PER_MIN := 3000
const INCOME_CAP_SEC := 8 * 3600

var balance := 0
var level := 1
var muted := false
var round_screen := true
var flags := {}
var pending_story := ""
var vip_jackpot := 25000
var income_pool := 0
var income_acc := 0.0
var duel_level := 2
var last_ts := 0
var _save_timer := 0.0


func _ready() -> void:
	var win := get_window().size
	var ar := float(win.x) / maxf(1.0, float(win.y))
	round_screen = ar > 0.85 and ar < 1.18
	if not load_game():
		pending_story = "intro1"
		save_game()


func lvl() -> Dictionary:
	return LEVELS[level - 1]


func pal() -> Dictionary:
	return PALETTES[level - 1]


func min_bet() -> int:
	return int(lvl()["min_bet"])


func max_bet() -> int:
	return int(lvl()["max_bet"])


func next_threshold() -> int:
	if level >= LEVELS.size():
		return -1
	return int(LEVELS[level]["threshold"])


func gold_skin() -> bool:
	return level >= 4


func is_unlocked(g: Dictionary) -> bool:
	return level >= int(g["level"])


func add_balance(delta: int) -> void:
	balance = maxi(0, balance + delta)
	balance_changed.emit(balance)
	if delta > 0:
		_check_level()


func _check_level() -> void:
	while level < LEVELS.size() and balance >= int(LEVELS[level]["threshold"]):
		level += 1
		pending_story = "level%d" % level
		level_up.emit(level)
		save_game()


func try_rescue() -> bool:
	if balance <= 0 and pending_story == "":
		pending_story = "bankrupt"
		save_game()
		return true
	return false


func income_rate_per_sec() -> float:
	return INCOME_PER_MIN / 60.0 if level >= 4 else 0.0


func collect_income() -> int:
	var got := income_pool
	income_pool = 0
	if got > 0:
		add_balance(got)
		save_game()
	return got


func _process(delta: float) -> void:
	if level >= 4:
		income_acc += income_rate_per_sec() * delta
		if income_acc >= 1.0:
			var whole := int(income_acc)
			income_acc -= whole
			income_pool = mini(income_pool + whole, int(INCOME_PER_MIN / 60.0 * INCOME_CAP_SEC))
	_save_timer += delta
	if _save_timer > 20.0:
		_save_timer = 0.0
		save_game()


func fmt(n: int) -> String:
	if n >= 10000000:
		return "%.1fM" % (n / 1000000.0)
	if n >= 1000000:
		return "%.2fM" % (n / 1000000.0)
	if n >= 10000:
		return "%.1fK" % (n / 1000.0)
	var s := str(n)
	if s.length() > 3:
		s = s.insert(s.length() - 3, " ")
	return s


func save_game() -> void:
	var d := {
		"balance": balance, "level": level, "muted": muted, "flags": flags,
		"pending_story": pending_story, "vip_jackpot": vip_jackpot,
		"income_pool": income_pool, "round_screen": round_screen,
		"ts": int(Time.get_unix_time_from_system()),
	}
	var f := FileAccess.open(SAVE_PATH, FileAccess.WRITE)
	if f:
		f.store_string(JSON.stringify(d))
		f.close()


func load_game() -> bool:
	if not FileAccess.file_exists(SAVE_PATH):
		return false
	var f := FileAccess.open(SAVE_PATH, FileAccess.READ)
	if f == null:
		return false
	var txt := f.get_as_text()
	f.close()
	var parsed = JSON.parse_string(txt)
	if typeof(parsed) != TYPE_DICTIONARY:
		return false
	var d: Dictionary = parsed
	balance = int(d.get("balance", 0))
	level = clampi(int(d.get("level", 1)), 1, LEVELS.size())
	muted = bool(d.get("muted", false))
	flags = d.get("flags", {})
	pending_story = str(d.get("pending_story", ""))
	vip_jackpot = int(d.get("vip_jackpot", 25000))
	income_pool = int(d.get("income_pool", 0))
	round_screen = bool(d.get("round_screen", round_screen))
	var ts := int(d.get("ts", 0))
	if level >= 4 and ts > 0:
		var away := clampi(int(Time.get_unix_time_from_system()) - ts, 0, INCOME_CAP_SEC)
		income_pool += int(away * income_rate_per_sec())
	return true


func _notification(what: int) -> void:
	if what == NOTIFICATION_WM_CLOSE_REQUEST or what == NOTIFICATION_APPLICATION_PAUSED:
		save_game()
