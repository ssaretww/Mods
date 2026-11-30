extends "res://scripts/slot_base.gd"
## 1. Classic 777: 3 барабана, центральная линия, джекпот тройных семёрок (x190).


func _configure() -> void:
	title_text = "Classic 777"
	cols = 3
	rows = 3
	lines = [[1, 1, 1]]
	sym_ids = ["seven", "bar", "bell", "cherry", "lemon", "star"]
	sym_w = [3, 5, 7, 9, 10, 6]
	paytable = {"seven": 190, "bar": 57, "bell": 28, "cherry": 15, "lemon": 11, "star": 19}
	pay2 = {"cherry": 4}
