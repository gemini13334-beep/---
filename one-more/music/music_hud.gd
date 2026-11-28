extends Control
var rhythm: Node
var tint := Color.CYAN
var bars: Array[float] = []
func _ready() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	for i in range(24):
		bars.append(0.0)
func _process(dt: float) -> void:
	if not is_instance_valid(rhythm):
		return
	visible = rhythm.active
	if not visible:
		return
	for i in range(bars.size()):
		var band := float(i) / 23.0
		var value := lerpf(rhythm.energy, rhythm.high, band)
		var target := clampf(value * (0.45 + 0.55 * absf(sin(i * 1.7 + rhythm.clock * 5.0))) + rhythm.strength * 0.22, 0.0, 1.0)
		bars[i] = lerpf(bars[i], target, minf(dt * 12.0, 1.0))
	queue_redraw()
func _draw() -> void:
	var panel := Rect2(Vector2.ZERO, size)
	draw_style_box(_panel_style(), panel)
	var font := ThemeDB.fallback_font
	var title: String = rhythm.song_title if is_instance_valid(rhythm) else ""
	draw_string(font, Vector2(14, 23), "♪  " + title.left(30), HORIZONTAL_ALIGNMENT_LEFT, size.x - 28, 16, Color.WHITE)
	var step := (size.x - 28.0) / 24.0
	for i in range(bars.size()):
		var h := 3.0 + bars[i] * 22.0
		draw_rect(Rect2(14.0 + i * step, 51.0 - h, step - 2.0, h), tint)
func _panel_style() -> StyleBoxFlat:
	var style := StyleBoxFlat.new()
	style.bg_color = Color(0.04, 0.06, 0.12, 0.84)
	style.border_color = Color(tint, 0.65)
	style.set_border_width_all(1)
	style.set_corner_radius_all(12)
	return style
