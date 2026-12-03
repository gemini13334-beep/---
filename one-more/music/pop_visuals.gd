extends Node3D
const COUNT := 12
const Landscape = preload("res://landscape.gd")
const TerrainRing = preload("res://shaders/terrain_ring.gdshader")
var rings: Array[MeshInstance3D] = []
var ages: Array[float] = []
var colors: Array[Color] = []
var cursor := 0
func _ready() -> void:
	var mesh := TorusMesh.new()
	mesh.inner_radius = 0.94
	mesh.outer_radius = 1.0
	mesh.rings = 32
	mesh.ring_segments = 8
	for i in range(COUNT):
		var ring := MeshInstance3D.new()
		ring.mesh = mesh
		var mat := ShaderMaterial.new()
		mat.shader = TerrainRing
		mat.set_shader_parameter("play_half", Landscape.PLAY_HALF)
		mat.set_shader_parameter("floor_half", Landscape.FLOOR_HALF)
		ring.material_override = mat
		ring.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		ring.extra_cull_margin = 1.5
		add_child(ring)
		ring.hide()
		rings.append(ring)
		ages.append(1.0)
		colors.append(Color.TRANSPARENT)
func emit_ring(point: Vector3, tint: Color, biome: int) -> void:
	var ring := rings[cursor]
	ring.global_position = point
	ring.scale = Vector3(0.5, 0.2, 0.5)
	var mat := ring.material_override as ShaderMaterial
	colors[cursor] = Color(tint, 0.85 * tint.a)
	mat.set_shader_parameter("biome", biome)
	mat.set_shader_parameter("tint", colors[cursor])
	ages[cursor] = 0.0
	ring.show()
	cursor = (cursor + 1) % COUNT
func _process(dt: float) -> void:
	for i in range(COUNT):
		if not rings[i].visible:
			continue
		ages[i] += dt
		var t := ages[i] / 0.65
		if t >= 1.0:
			rings[i].hide()
			continue
		var radius := 0.5 + t * 5.0
		rings[i].scale = Vector3(radius, 0.2, radius)
		var mat := rings[i].material_override as ShaderMaterial
		mat.set_shader_parameter("tint", Color(colors[i], colors[i].a * (1.0 - t)))
