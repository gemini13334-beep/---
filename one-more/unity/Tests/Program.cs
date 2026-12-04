using System.Numerics;
using System.Text;
using System.Text.Json;
using OneMore.Core;

int failures = 0;
void Check(bool condition, string name)
{
    Console.WriteLine((condition ? "PASS " : "FAIL ") + name);
    if (!condition) failures++;
}

Check(InterfaceRules.ClockSeconds(RunMode.Sprint, 0) == 60 &&
    InterfaceRules.ClockSeconds(RunMode.Sprint, 59.4f) == 1 &&
    InterfaceRules.ClockSeconds(RunMode.Sprint, 61f) == 0,
    "Sprint HUD starts at 60 and never shows a negative countdown");
Check(InterfaceRules.ClockSeconds(RunMode.Gate, 109.9f) == 11 &&
    InterfaceRules.ClockSeconds(RunMode.Gate, 110f) == 10 &&
    InterfaceRules.TimerWarning(RunMode.Gate, 10) && !InterfaceRules.TimerWarning(RunMode.Gate, 11),
    "Gate countdown only warns in the final ten displayed seconds");
Check(InterfaceRules.ClockSeconds(RunMode.Endless, 70.99f) == 70 &&
    InterfaceRules.ClockSeconds(RunMode.Endless, float.NaN) == 0 &&
    !InterfaceRules.TimerWarning(RunMode.Endless, 3),
    "Endless HUD counts up and does not display a deadline warning");
Check(InterfaceRules.ScrollHeight(760, 510) == 760 &&
    InterfaceRules.ScrollHeight(730, 1167) == 1167 &&
    InterfaceRules.ScrollHeight(0, 0) == 1,
    "A short list fills its viewport and a long list can scroll to its last card");

var catalog = JsonSerializer.Deserialize<Catalog>(
    File.ReadAllText(Path.Combine(AppContext.BaseDirectory, "catalog.json")),
    new JsonSerializerOptions { IncludeFields = true });
var city = JsonSerializer.Deserialize<ArenaLayout>(File.ReadAllText(Path.Combine(AppContext.BaseDirectory, "city-layout.json")),
    new JsonSerializerOptions { IncludeFields = true });
Check(city.IsValid(1, catalog.bounds) && city.obstacles.Length == 24 && city.IsFree(Vector2.Zero, 1f),
    "Depot map has 24 valid obstacles and a clear spawn");
var wall = city.obstacles[1];
var beforeWall = new Vector2(wall.x, 3f);
var dash = city.Move(beforeWall, new Vector2(0, 9f), .43f);
Check(dash.Y < wall.z - wall.depth / 2 - .43f && city.IsFree(dash, .43f),
    "Fast traversal cannot tunnel through a thin concrete barrier");
var slide = city.Move(new Vector2(4.1f, 4.5f), new Vector2(4.5f, 3f), .43f);
Check(slide.X > 5.2f && slide.Y < 5.23f && city.IsFree(slide, .43f),
    "Diagonal movement slides along the concrete instead of freezing");
var afterWall = new Vector2(wall.x, 9.5f);
Check(city.Blocks(beforeWall, afterWall) && !city.Blocks(new Vector2(0, 3), new Vector2(0, 9.5f)),
    "Walls occlude line of sight but intersections remain open");
var spawn = city.FindFree(new Vector2(wall.x, wall.z), .36f, catalog.bounds);
Check(city.IsFree(spawn, .36f) && Vector2.Distance(spawn, new Vector2(wall.x, wall.z)) < 3,
    "An enemy spawned inside a prop is relocated to open ground");
var route = beforeWall;
for (int i = 0; i < 140; i++) route = city.Steer(route, afterWall, .17f, .36f);
Check(Vector2.Distance(route, afterWall) < .6f && city.IsFree(route, .36f),
    "Enemy detour rounds an isolated barrier");
var depotRun = new RunSimulation(catalog, Profile.Load(Path.Combine(Path.GetTempPath(), Guid.NewGuid()+".cfg"), catalog), RunMode.Endless, 1, 41, arena: city);
Check(depotRun.Items.All(i => city.IsFree(i.Position,.19f)), "Depot crates are not placed inside static props");
for (int i = 0; i < 87; i++) depotRun.Step(.05f, i < 18 ? Vector2.UnitX : Vector2.UnitY);
Check(city.IsFree(depotRun.Position,.43f) && depotRun.Enemies.All(e => city.IsFree(e.Position,.36f)) &&
    depotRun.Position.Y > 5.0f && depotRun.Position.Y < 5.23f, "Live Depot simulation blocks player movement and keeps enemies outside colliders");

ArenaCollisionRegression.Check(city, Check);
RunCheckpointRegression.Check(catalog, city, Check);
BossRulesRegression.Check(Check);
BossRulesRegression.CheckDamage(catalog, Check);
SpawnNetworkRegression.Check(catalog, Check);
ArenaCollisionRegression.CheckBiomes(city, catalog.bounds, Check);
RunLoopRegression.Check(catalog, Check);
RunLoopRegression.CheckDepot(catalog, city, Check);
RunLoopRegression.CheckOriginal(catalog, city, Check);
Check(catalog.IsPlayable(), "The game catalog satisfies boot-time checks");
int[] originalIngredients = catalog.recipes[0].ingredients;
catalog.recipes[0].ingredients = new[] { originalIngredients[0], originalIngredients[0] };
Check(!catalog.IsPlayable(), "Boot validation catches a recipe that would spend a component twice");
catalog.recipes[0].ingredients = originalIngredients;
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
    string transferPath = Path.Combine(directory, "transfer", "records.cfg");
    byte[] document = Encoding.UTF8.GetBytes("\ufeff[records]\nbest=1720\ncredits=99\n[collection]\nowned=[0, 6, 8]\nselected=8\n" +
        "[awakening]\nlevel=12\n[extension]\nvalue=\"Прогресс Веги\"\n");
    Check(Profile.TryReadDocument(document, catalog, out Profile imported) && imported.Best == 1720 &&
        imported.Selected == 8 && Encoding.UTF8.GetString(imported.ExportDocument()).Contains("Прогресс Веги"),
        "Android import accepts a BOM, legacy hero lists and Cyrillic fields");
    byte[][] invalidDocuments =
    {
        new byte[Profile.MaxDocumentBytes + 1],
        new byte[] { 0xff, 0x80 },
        Encoding.UTF8.GetBytes("[records]\nbest=1\0\n"),
        Encoding.UTF8.GetBytes("[records]\nbest=1\ncredits=broken\n"),
        Encoding.UTF8.GetBytes("[records]\nbest=1\n[records]\nbest=2\n"),
        Encoding.UTF8.GetBytes("[records]\nbest=1\n[meta]\nversion=5\n"),
        Encoding.UTF8.GetBytes("[records]\nbest=1\n[gates]\nwins=Array[int]([0,"),
    };
    Check(invalidDocuments.All(bytes => !Profile.TryReadDocument(bytes, catalog, out _)),
        "Import rejects oversize, wrong encoding, duplicate fields and incomplete or future saves");
    Check(imported.TryInstall(transferPath, catalog, profile) && Profile.Load(transferPath, catalog).Best == 1720 &&
        Profile.TryReadBeforeImport(transferPath, catalog, out Profile initial) && initial.Best == 810,
        "First import backs up the active profile before replacing it");
    imported.Best = 1770;
    Check(imported.TrySave(transferPath, catalog) && Profile.TryReadBeforeImport(transferPath, catalog, out Profile prior) &&
        prior.Best == 810 && prior.TryInstall(transferPath, catalog, imported) &&
        Profile.Load(transferPath, catalog).Best == 810 && Profile.TryReadBeforeImport(transferPath, catalog, out Profile undo) &&
        undo.Best == 1770, "A later save keeps the pre-import profile and restore safely swaps it back");
    string recoveredPath = Path.Combine(directory, "transfer", "damaged", "records.cfg");
    Check(profile.TrySave(recoveredPath, catalog) && profile.TrySave(recoveredPath, catalog),
        "Prepare backup for migration from a corrupt current file");
    File.WriteAllText(recoveredPath, "[records]\nbest=");
    Check(imported.TryInstall(recoveredPath, catalog, Profile.Load(recoveredPath, catalog)) &&
        Profile.TryReadBeforeImport(recoveredPath, catalog, out Profile recovered) && recovered.Best == profile.Best,
        "Import takes its rollback copy from the repaired backup when the current save is corrupt");
    string invalidPath = Path.Combine(directory, "records.cfg", "records.cfg");
    Check(!imported.TryInstall(invalidPath, catalog, profile) && Profile.Load(path, catalog).Best == 810,
        "A failed install leaves the current profile on disk");
    profile.QuestProgress[0] = 45;
    Check(!profile.TryClaimQuest(0, () => false) && profile.QuestProgress[0] == 45 && profile.QuestTiers[0] == 0 &&
        profile.Credits == 700, "A failed quest reward write restores all progress and the wallet");
    Check(profile.TryClaimQuest(0, () => true) && profile.QuestProgress[0] == 25 && profile.QuestTarget(0) == 40 &&
        profile.Credits == 750, "Quest claims preserve overflow and raise the next goal");
    profile.Credits = 700;
    Profile experience = Profile.New(catalog);
    experience.AddHunterExperience(50);
    experience.AddHunterExperience(int.MaxValue);
    Check(experience.HunterLevel == 1000 && experience.HunterXp == 99999,
        "Large experience rewards reach the cap without overflowing");

    Check(EconomyRules.HeroPrice(catalog.heroes[1]) == 150 &&
        EconomyRules.HeroPrice(catalog.heroes[5]) == 540, "Hero prices are paced from early to late unlocks");
    int previousHero = profile.Selected;
    Check(!profile.TrySelectHero(catalog.heroes[1], () => false) && profile.Credits == 700 &&
        !profile.Owned.Contains(1) && profile.Selected == previousHero, "Failed hero purchase restores ownership, balance and selection");
    Check(profile.TrySelectHero(catalog.heroes[1], () => true) && profile.Credits == 550 &&
        profile.Owned.Contains(1) && profile.Selected == 1, "Hero purchase is permanent and charges once");
    Check(profile.TrySelectHero(catalog.heroes[1], () => false) && profile.Credits == 550,
        "An already selected hero cannot be charged twice");
    int p0 = profile.Points, s0 = profile.Stats[0];
    Check(!profile.TryRaiseStat(0, () => false) && profile.Points == p0 && profile.Stats[0] == s0,
        "Failed stat upgrade restores points and attributes");
    profile.Points = 5;
    profile.Stats[2] = EconomyRules.StatCap(2);
    Check(!profile.TryRaiseStat(2, () => true) && profile.Points == 5,
        "Points cannot be spent beyond the effective stat ceiling");
    Check(EconomyRules.HunterThreshold(1) == 110 && EconomyRules.HunterThreshold(20) == 965 &&
        EconomyRules.HunterThreshold(100) < 10000, "Persistent XP has a faster midgame curve");
    // Old profiles may hold more raw XP than the current threshold. Loading must preserve it.
    profile.HunterLevel = 12;
    profile.HunterXp = 1100;
    Check(Profile.TryReadDocument(profile.ExportDocument(), catalog, out var fromV4) && fromV4.HunterXp == 1100 &&
        fromV4.HunterLevel == 12 && fromV4.Credits == 550, "V4 round-trip preserves bank, level and legacy XP without normalizing it down");
    fromV4.AddHunterExperience(1);
    Check(fromV4.HunterLevel == 13 && fromV4.HunterXp > 0, "Excess legacy XP rolls forward on the next real award");
    var loadout = new RunLoadout(catalog, catalog.heroes[catalog.defaultHero], new int[5]);
    Check(!loadout.Craft(110) && loadout.SynthesisCharge == 12, "Crafting without ingredients or charge costs nothing");
    loadout.AddAbility(10);
    loadout.AddAbility(13);
    Check(!loadout.Craft(110) && loadout.Rank(10) == 1 && loadout.Rank(13) == 1,
        "Insufficient charge does not consume components");
    loadout.EarnCharge(6);
    Check(loadout.Craft(110) && loadout.SynthesisCharge == 0 && profile.Credits == 550 && loadout.Rank(110) == 1 &&
        loadout.Rank(10) == 0 && loadout.Stats.damage == 6, "Synthesis charges the run meter and preserves component effects");
    loadout.PickUpCell(110);
    Check(loadout.Rank(110) == 2 && loadout.Stats.damage == 11 && loadout.SynthesisCharge == 0,
        "Free cell adds a fully stacked rank and uses no charge");
    loadout.EarnCharge(int.MaxValue);
    loadout.AddAbility(10);
    loadout.AddAbility(13);
    Check(loadout.Craft(110) && loadout.Rank(110) == 3 && loadout.SynthesisCharge == 65,
        "Charge stays capped and each paid recipe rank costs more");
    loadout.AddAbility(10);
    loadout.AddAbility(13);
    Check(!loadout.Craft(110) && loadout.SynthesisCharge == 65 && loadout.Rank(10) > 0,
        "Paid synthesis stops at its rank cap without taking components");
    var early = EconomyRules.Settlement(RunMode.Endless, 8, 3, 5, 800, 0, false, false);
    var idle = EconomyRules.Settlement(RunMode.Sprint, 60, 0, 0, 0, 0, false, false);
    var sprintQuote = EconomyRules.Settlement(RunMode.Sprint, 60, 20, 15, 2200, 0, false, false);
    var repeatedGate = EconomyRules.Settlement(RunMode.Gate, 48, 30, 25, 3000, 2, true, false);
    var firstGate = EconomyRules.Settlement(RunMode.Gate, 48, 30, 25, 3000, 2, true, true);
    Check(early.Credits == 0 && !early.CountsForQuests && idle.Credits == 0 && !idle.CountsForQuests,
        "Short resets and an idle sprint cannot farm money or quest credit");
    Check(sprintQuote.Credits == 136 && sprintQuote.Objective == 40 && sprintQuote.HunterXp > 100,
        "An active 60-second sprint earns the documented itemized reward");
    Check(firstGate.Credits - repeatedGate.Credits == 140 && repeatedGate.FirstGate == 0,
        "First clear grants a separate one-time reward rather than inflating every run");
    Check(EconomyRules.Settlement(RunMode.Endless, 300, int.MaxValue, int.MaxValue, int.MaxValue, 0, false, false).Credits == 228 &&
        EconomyRules.AddBounded(long.MaxValue - 1, 200) == long.MaxValue, "Economy counters cannot wrap or grow without caps");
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
        // A timer/bounds fixture, not a survivability test: growth caps may reset the artificial health.
        run.Loadout.Stats.health = 100000;
        run.Loadout.Health = 100000;
        run.Step(.05f, run.Elapsed < 18 ? Vector2.UnitX : Vector2.Zero);
        if (run.Choosing) run.Choose(0);
        sawBoss |= run.Enemies.Any(enemy => enemy.Kind == ActorKind.Crystal);
    }
    Check(run.Position.X == catalog.bounds && run.Elapsed >= 60 && run.Elapsed < 60.11f, "Movement stays inside 144 units and sprint finishes at 60 seconds");
    Check(shots > 0 && sawBoss, "Autofire and biome-specific boss occur in a live simulation");
    var lowFps = new RunSimulation(catalog, profile, RunMode.Endless, 0, 17);
    var highFps = new RunSimulation(catalog, profile, RunMode.Endless, 0, 17);
    lowFps.Step(.2f, Vector2.UnitX);
    for (int frame = 0; frame < 4; frame++) highFps.Step(.05f, Vector2.UnitX);
    Check(MathF.Abs(lowFps.Elapsed - highFps.Elapsed) < .00001f &&
        Vector2.Distance(lowFps.Position, highFps.Position) < .00001f,
        "Long frames advance the same clock and movement as short ones");
    lowFps.Step(float.NaN, Vector2.One);
    lowFps.Step(.05f, new Vector2(float.NaN, 0));
    Check(float.IsFinite(lowFps.Position.X) && MathF.Abs(lowFps.Elapsed - .25f) < .00001f,
        "Invalid frame and input values cannot poison the simulation");

    var gate = new RunSimulation(catalog, profile, RunMode.Gate, 0, 17);
    var hostiles = (List<Actor>)gate.Enemies;
    hostiles.Add(new Actor(-1, ActorKind.Enemy, new Vector2(2, 0)) { Health = 100 });
    gate.Step(.01f, Vector2.Zero); // Autofire is on cooldown during the next tick.
    hostiles.Clear();
    hostiles.Add(new Actor(-2, ActorKind.Overlord, new Vector2(1.7f, 0)) { Health = 1 });
    ((List<Actor>)gate.Items).Add(new Actor(-3, ActorKind.Crate, Vector2.Zero));
    gate.Step(.01f, Vector2.Zero);
    Check(gate.Cleared && gate.Finished, "A boss killed by a crate immediately completes the gate");
    long beforeCredits = profile.Credits, beforeRuns = profile.Runs, beforeBest = profile.SprintBest;
    int beforeXp = profile.HunterXp;
    long[] beforeQuests = (long[])profile.QuestProgress.Clone();
    Check(!run.TryRecordResult(profile, () => false, out var pending) && pending.Credits > 0 &&
        profile.Credits == beforeCredits && profile.Runs == beforeRuns && profile.SprintBest == beforeBest &&
        profile.HunterXp == beforeXp && profile.QuestProgress.SequenceEqual(beforeQuests),
        "Failed settlement rolls back the wallet, records, XP and quest progress for a retry");
    Check(run.TryRecordResult(profile, () => true, out var paid) && paid.Credits == pending.Credits &&
        profile.Credits == beforeCredits + paid.Credits && profile.Runs == beforeRuns + 1,
        "Retry pays the full receipt once after saving");
    Check(run.TryRecordResult(profile, () => throw new Exception("Repeated write"), out var receipt) &&
        receipt.Credits == paid.Credits && profile.Runs == beforeRuns + 1 &&
        profile.SprintBest == run.Score && profile.Best == 810,
        "Completed settlements cannot be doubled and keep separate sprint records");
    Check(gate.TryRecordResult(profile, () => true, out var gateReceipt) && gateReceipt.FirstGate == 90 &&
        profile.GateWins[0] == 1, "Confirmed gate clear records its first-clear reward and win together");
}
finally
{
    Directory.Delete(directory, true);
}
Console.WriteLine($"ONE MORE transfer checks: {failures} failures");
return failures == 0 ? 0 : 1;
