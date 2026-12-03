extends Control
const Rhythm = preload("res://music/rhythm_player.gd")
const BAND_COUNT := Rhythm.BAND_COUNT
var rhythm: Node
var tint := Color.CYAN
var bars := PackedFloat32Array()
var panel_style := StyleBoxFlat.new()
var beat_glow := 0.0

func _ready() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	bars.resize(BAND_COUNT)
	panel_style.bg_color = Color(0.04, 0.06, 0.12, 0.9)
	panel_style.set_border_width_all(1)
	panel_style.set_corner_radius_all(8)

func _process(dt: float) -> void:
	if not is_visible_in_tree() or not is_instance_valid(rhythm):
		return
	beat_glow = rhythm.strength
	for i in range(bars.size()):
		var target: float = rhythm.bands[i] if rhythm.bands.size() > i else 0.0
		bars[i] = lerpf(bars[i], target, minf(dt * 12.0, 1.0))
	queue_redraw()

func _draw() -> void:
	panel_style.border_color = Color(tint.lerp(Color.WHITE, beat_glow * 0.4), 0.55 + beat_glow * 0.35)
	draw_style_box(panel_style, Rect2(Vector2.ZERO, size))
	var font := get_theme_default_font()
	var title: String = rhythm.song_title if is_instance_valid(rhythm) else ""
	var spectrum_x := size.x * 0.67
	var baseline := size.y - 7.0
	draw_circle(Vector2(15, size.y * 0.5), 3.0 + beat_glow * 2.0, tint, true, -1.0, true)
	draw_string(font, Vector2(26, size.y * 0.5 + 6), title, HORIZONTAL_ALIGNMENT_LEFT, spectrum_x - 31, 16, Color.WHITE)
	var step := (size.x - spectrum_x - 9.0) / BAND_COUNT
	for i in range(bars.size()):
		var h := 2.0 + bars[i] * (size.y - 13.0)
		draw_rect(Rect2(spectrum_x + i * step, baseline - h, step - 1.0, h), tint.lerp(Color.WHITE, bars[i] * 0.45))
