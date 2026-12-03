extends MeshInstance3D

const LIFT := 0.62
const PREFIX := "fusion_"
const CORE_MESH := preload("res://assets/fusion/cell_core.tres")
const FRAME_MESH := preload("res://assets/fusion/cell_frame.tres")

var phase := 0.0
var crystal: MeshInstance3D
var band: MeshInstance3D

func configure(recipe_id: int, halo: Color, light: Color) -> void:
	set_meta("model_asset", PREFIX + str(recipe_id))
	set_meta("fusion_id", recipe_id)
	phase = float(recipe_id) * 0.63
	crystal = part(CORE_MESH, light)
	band = part(FRAME_MESH, halo)

func part(shape: Mesh, tint: Color) -> MeshInstance3D:
	var piece := MeshInstance3D.new()
	piece.mesh = shape
	var mat := StandardMaterial3D.new()
	mat.albedo_color = tint
	mat.metallic = 0.42
	mat.roughness = 0.33
	mat.emission_enabled = true
	mat.emission = tint
	mat.emission_energy_multiplier = 0.75
	piece.material_override = mat
	piece.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(piece)
	return piece

func _process(dt: float) -> void:
	if not is_visible_in_tree():
		return
	phase = fposmod(phase + dt * 2.8, TAU)
	var lift := sin(phase) * 0.14
	crystal.position.y = lift
	crystal.rotation.y = phase
	band.position.y = lift
	band.rotation = Vector3(0.48 * cos(phase), -phase, 0.52 * sin(phase))
