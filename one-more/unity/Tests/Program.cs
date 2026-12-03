using System.Numerics;
using System.Text.Json;
using OneMore.Core;

int failures = 0;
void Check(bool condition, string name)
{
    Console.WriteLine((condition ? "PASS " : "FAIL ") + name);
    if (!condition) failures++;
}

var catalog = JsonSerializer.Deserialize<Catalog>(
    File.ReadAllText(Path.Combine(AppContext.BaseDirectory, "catalog.json")),
    new JsonSerializerOptions { IncludeFields = true });
Check(catalog.heroes.Length == 10 && catalog.heroes[catalog.defaultHero].name == "ВЕГА", "Ten authored heroes and the Vega default");
Check(catalog.abilities.Length == 16 && catalog.recipes.Length == 10 &&
    catalog.recipes.All(recipe => recipe.ingredients.Length >= 2 && recipe.ingredients.All(id => catalog.abilities[id].rarity == 2)),
    "All ten recipes use existing epic abilities");
Check(catalog.biomes.Length == 5 && catalog.bounds == 72 && catalog.gateLevels.SequenceEqual(new[] { 1, 10, 20, 35, 50, 75, 100 }),
    "Biome, playable bounds and gate ranks match the source");
Check(catalog.terrainChecks.Length == 25 && catalog.terrainChecks.All(sample =>
    MathF.Abs(TerrainHeight.Sample(sample.biome, sample.x, sample.z, catalog.bounds) - sample.height) < .00005f),
    "Unity terrain elevations match 25 Godot samples, including outskirts");
Check(catalog.recipes.All(recipe => catalog.Shot(recipe.id).id == recipe.id) &&
    catalog.shotStyles.Select(style => style.shape).Distinct().Count() == 6,
    "Synthesis shots keep their colors, recoil data and six authored forms");
Check(RunSimulation.Growth(1) == 1 && RunSimulation.Growth(20) < 1.18f && RunSimulation.Growth(1000) <= 1.22f,
    "Operator growth stays below the established cap");
Check(RunSimulation.Stage(4) == 0 && RunSimulation.Stage(5) == 1 && RunSimulation.Stage(10) == 2,
    "Enemy escalation remains tied to each fifth level");

string directory = Path.Combine(Path.GetTempPath(), "onemore-port-" + Guid.NewGuid().ToString("N"));
Directory.CreateDirectory(directory);
try
{
    string path = Path.Combine(directory, "records.cfg");
    File.WriteAllText(path, "[records]\nbest=765\ncredits=700\n" +
        "[collection]\nowned=Array[int]([0, 6, 8])\nselected=8\n" +
        "[awakening]\nlevel=12\nstats=Array[int]([4, 3, 2, 1, 0])\n" +
        "[quests]\nprogress=Array[int]([12, 3, 942])\n" +
        "[extension]\nvalue=\"keep this\"\n");
    Profile profile = Profile.Load(path, catalog);
    Check(profile.Selected == 8 && profile.Owned.Contains(6) && profile.Best == 765 && profile.HunterLevel == 12 &&
        profile.Stats[1] == 3 && profile.QuestProgress[2] == 942,
        "Godot records, collection, awakening and quest progress import");
    profile.Best = 810;
    Check(profile.TrySave(path, catalog) && File.ReadAllText(path).Contains("keep this"),
        "Saving replaces the main profile and preserves unknown data");
    File.WriteAllText(path, "[records]\nbest=");
    Check(Profile.Load(path, catalog).Best == 765, "A damaged primary save falls back to the prior verified profile");
    Check(profile.TrySave(path, catalog) && Profile.Load(path, catalog).Best == 810 &&
        File.ReadAllText(Path.Combine(directory, "records.backup.cfg")).Contains("best=765"),
        "Restoring from damage keeps the valid backup");
    profile.QuestProgress[0] = 45;
    Check(!profile.TryClaimQuest(0, () => false) && profile.QuestProgress[0] == 45 && profile.QuestTiers[0] == 0 &&
        profile.Credits == 700, "A failed quest reward write restores all progress and the wallet");
    Check(profile.TryClaimQuest(0, () => true) && profile.QuestProgress[0] == 25 && profile.QuestTarget(0) == 40 &&
        profile.Credits == 750, "Quest claims preserve overflow and raise the next goal");
    profile.Credits = 700;

    var loadout = new RunLoadout(catalog, catalog.heroes[catalog.defaultHero], new int[5]);
    Check(!loadout.Buy(110, profile, () => true) && profile.Credits == 700, "Cannot buy without components");
    loadout.AddAbility(10);
    loadout.AddAbility(13);
    Check(!loadout.Buy(110, profile, () => false) && profile.Credits == 700 && loadout.Rank(10) == 1 && loadout.Rank(13) == 1,
        "Failed profile write does not spend the wallet or remove ingredients");
    Check(loadout.Buy(110, profile, () => true) && profile.Credits == 400 && loadout.Rank(110) == 1 &&
        loadout.Rank(10) == 0 && loadout.Stats.damage == 6, "Purchased synthesis retains component effects");
    loadout.PickUpCell(110);
    Check(loadout.Rank(110) == 2 && loadout.Stats.damage == 11 && profile.Credits == 400,
        "Free cell adds a fully stacked rank and spends zero credits");
    Check(RunSimulation.DropChance(false, false) == .03f && RunSimulation.DropChance(false, true) == .08f &&
        RunSimulation.DropChance(true, false) == .55f, "Ready-made drop probabilities match Godot");

    var run = new RunSimulation(catalog, profile, RunMode.Sprint, 3, 42);
    int shots = 0;
    run.Fired += (_, _, _) => shots++;
    run.Paused = true;
    run.Step(.1f, Vector2.One);
    Check(run.Position == Vector2.Zero && run.Elapsed == 0, "Pause freezes movement and time");
    run.Paused = false;
    run.Loadout.Stats.health = 100000;
    run.Loadout.Health = 100000;
    bool sawBoss = false;
    for (int tick = 0; tick < 1300 && !run.Finished; tick++)
    {
        run.Step(.05f, run.Elapsed < 18 ? Vector2.UnitX : Vector2.Zero);
        if (run.Choosing) run.Choose(0);
        sawBoss |= run.Enemies.Any(enemy => enemy.Kind == ActorKind.Crystal);
    }
    Check(run.Position.X == catalog.bounds && run.Elapsed >= 60 && run.Elapsed < 60.11f, "Movement stays inside 144 units and sprint finishes at 60 seconds");
    Check(shots > 0 && sawBoss, "Autofire and biome-specific boss occur in a live simulation");
    run.RecordResult(profile);
    long runs = profile.Runs;
    run.RecordResult(profile);
    Check(profile.Runs == runs && profile.SprintBest == run.Score && profile.Best == 810,
        "Results are recorded exactly once and keep separate sprint records");
}
finally
{
    Directory.Delete(directory, true);
}
Console.WriteLine($"ONE MORE transfer checks: {failures} failures");
return failures == 0 ? 0 : 1;
