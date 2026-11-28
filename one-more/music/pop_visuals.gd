extends Node3D
const COUNT := 12
var rings: Array[MeshInstance3D] = []
var ages: Array[float] = []
var cursor := 0
func _ready() -> void:
	for i in range(COUNT):
		var ring := MeshInstance3D.new()
		var mesh := TorusMesh.new()
		mesh.inner_radius = 0.94
		mesh.outer_radius = 1.0
		mesh.rings = 32
		mesh.ring_segments = 8
		ring.mesh = mesh
		var mat := StandardMaterial3D.new()
		mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
		mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
		ring.material_override = mat
		ring.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		add_child(ring)
		ring.hide()
		rings.append(ring)
		ages.append(1.0)
func emit_ring(point: Vector3, tint: Color) -> void:
	var ring := rings[cursor]
	ring.global_position = point
	ring.scale = Vector3(0.5, 0.2, 0.5)
	var mat := ring.material_override as StandardMaterial3D
	mat.albedo_color = Color(tint, 0.65)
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
		var mat := rings[i].material_override as StandardMaterial3D
		mat.albedo_color.a = 0.65 * (1.0 - t)
