extends SceneTree

const Arena = preload("res://arena.gd")
const Landscape = preload("res://landscape.gd")
const ShotStyles = preload("res://shot_styles.gd")

func _initialize() -> void:
	var args := OS.get_cmdline_user_args()
	if args.size() != 1:
		push_error("Pass the output JSON path after --.")
		quit(1)
		return
	var heroes: Array = []
	for id in Arena.HEROES.size():
		var hero: Array = Arena.HEROES[id]
		heroes.append({"id":id,"name":Arena.HERO_NAMES[id],"model":Arena.HERO_ART[id],"cost":hero[1],
			"health":hero[3],"moveBonus":hero[4],"magnet":hero[5],"power":hero[6],"color":Arena.PALETTE[id]})
	var abilities: Array = []
	for id in Arena.ABILITIES.size():
		abilities.append({"id":id,"name":Arena.ABILITIES[id][0],"description":Arena.ABILITIES[id][1],"rarity":Arena.ABILITIES[id][2]})
	var recipes: Array = []
	for id in Arena.FUSION_RECIPES:
		var recipe: Dictionary = Arena.FUSION_RECIPES[id]
		recipes.append({"id":id,"name":recipe["name"],"description":recipe["bonus"],"cost":recipe["credits"],
			"ingredients":recipe["ingredients"],"stats":recipe["stats"]})
	var biomes: Array = []
	var terrain_checks: Array = []
	var shot_styles: Array = []
	for id in ShotStyles.STYLES:
		var style: Array = ShotStyles.STYLES[id]
		shot_styles.append({"id":id,"core":style[ShotStyles.CORE],"halo":style[ShotStyles.HALO],
			"shape":style[ShotStyles.SHAPE],"recoil":style[ShotStyles.RECOIL]})
	for id in Arena.BIOMES.size():
		biomes.append({"id":id,"name":Arena.BIOME_NAMES[id],"sun":Arena.BIOME_KEY_LIGHT[id],
			"surface":Arena.GROUND_COLORS[id],"fog":Arena.BIOME_FOG[id]})
		for point in [Vector2.ZERO,Vector2(12,-5),Vector2(-13,38),Vector2(72,-72),Vector2(103,21)]:
			terrain_checks.append({"biome":id,"x":point.x,"z":point.y,"height":Landscape.height(id,point.x,point.y)})
	var file := FileAccess.open(args[0], FileAccess.WRITE)
	if file == null:
		push_error("Cannot write the ONE MORE catalog.")
		quit(1)
		return
	file.store_string(JSON.stringify({"heroes":heroes,"abilities":abilities,"recipes":recipes,"biomes":biomes,
		"defaultHero":Arena.DEFAULT_HERO,"bounds":Landscape.PLAY_HALF,"gateLevels":Arena.GATE_LEVELS,
		"terrainChecks":terrain_checks,"shotStyles":shot_styles}, "\t") + "\n")
	file.close()
	quit()
