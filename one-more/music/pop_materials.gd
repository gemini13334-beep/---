extends RefCounted

static func apply(root: Node) -> void:
	if root is MeshInstance3D:
		var mesh_node := root as MeshInstance3D
		if mesh_node.mesh != null:
			for i in range(mesh_node.mesh.get_surface_count()):
				var source := mesh_node.get_active_material(i) as StandardMaterial3D
				if source == null:
					continue
				var mat := source.duplicate() as StandardMaterial3D
				var c := mat.albedo_color
				mat.albedo_color = Color.from_hsv(c.h, minf(c.s * 1.18, 0.92), minf(c.v * 1.12, 1.0), c.a)
				mat.roughness = clampf(mat.roughness, 0.48, 0.78)
				mesh_node.set_surface_override_material(i, mat)
	for child in root.get_children():
		apply(child)
