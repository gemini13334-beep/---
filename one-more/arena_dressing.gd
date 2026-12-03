extends MultiMeshInstance3D

const Landscape = preload("res://landscape.gd")
const Stone = preload("res://shaders/forest_stone.gdshader")
const COLORS := ["#454d2b","#4b5255","#8a6246","#6593aa","#332e35"]
const COUNTS := [132, 156, 164, 144, 164]

func configure(biome: int, surface_texture: Texture2D) -> void:
	var rng := RandomNumberGenerator.new()
	rng.seed = 702 + 31 * biome
	var instances := MultiMesh.new()
	instances.transform_format = MultiMesh.TRANSFORM_3D
	instances.use_colors = true
	instances.mesh = fragment_mesh(biome)
	instances.instance_count = COUNTS[biome]
	for i in instances.instance_count:
		var radius := 14.0 if i % 3 == 0 else Landscape.PLAY_HALF - 0.6
		var x := rng.randf_range(-radius, radius)
		var z := rng.randf_range(-radius, radius)
		if biome == 1 and absf(x + z * 0.18) < 3.8:
			x = -z * 0.18 + (4.1 + rng.randf_range(0.0, 1.5)) * (1.0 if x > 0 else -1.0)
		var size := rng.randf_range(0.12, 0.53)
		var height := size * rng.randf_range(0.72, 1.15) if biome == 3 else size * rng.randf_range(0.31, 0.69)
		var pose := Basis(Vector3.UP, rng.randf_range(0.0, TAU)) * Basis.from_scale(Vector3(size,height,size * 0.83))
		var point := Landscape.positioned(biome,Vector3(x,0,z),-height * 0.18)
		instances.set_instance_transform(i, Transform3D(pose, point))
		instances.set_instance_color(i, Color.from_hsv(0.1,0.07,rng.randf_range(0.60,1.0)))
	multimesh = instances
	var stone := ShaderMaterial.new()
	stone.shader = Stone
	stone.set_shader_parameter("stone_surface", surface_texture)
	stone.set_shader_parameter("tint", Color(COLORS[biome]))
	stone.set_shader_parameter("instance_variation", true)
	material_override = stone
	cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	layers = 1

func set_density(preset: String) -> void:
	var ratio := 0.42 if preset == "LOW" else (0.72 if preset == "MEDIUM" else 1.0)
	multimesh.visible_instance_count = roundi(multimesh.instance_count * ratio)

func fragment_mesh(biome: int) -> ArrayMesh:
	var builder := SurfaceTool.new()
	builder.begin(Mesh.PRIMITIVE_TRIANGLES)
	builder.set_smooth_group(-1)
	var peaks := [
		Vector3(0.83,0.0,0.17),Vector3(0.34,0.0,0.80),Vector3(-0.49,0.0,0.71),
		Vector3(-0.89,0.0,-0.19),Vector3(-0.21,0.0,-0.78),Vector3(0.49,0.0,-0.60),
	]
	var cap := Vector3(-0.29,1.54 if biome == 3 else 0.91,0.16)
	for i in peaks.size():
		var a: Vector3 = peaks[i]
		var b: Vector3 = peaks[(i + 1) % peaks.size()]
		var top_a := a * 0.72 + Vector3(0.06,0.48 + 0.22 * sin(float(i) * 2.2),-0.09)
		var top_b := b * 0.72 + Vector3(0.06,0.48 + 0.22 * sin(float((i + 1) % peaks.size()) * 2.2),-0.09)
		for vertex in [a,b,top_a,b,top_b,top_a,top_a,top_b,cap]:
			builder.add_vertex(vertex)
	builder.generate_normals()
	return builder.commit()
