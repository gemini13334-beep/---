using System;
using System.Collections.Generic;
using System.Linq;
using System.Numerics;
using OneMore.Core;

internal static class RunLoopRegression
{
    public static void CheckOriginal(Catalog catalog, ArenaLayout depot, Action<bool, string> report)
    {
        const float radius = .43f;
        var prop = depot.obstacles.First(o => o.yaw != 0 &&
            depot.IsFree(o.ToWorld(new Vector2(0, -o.Half(radius).Y - 1)), radius));
        var start = prop.ToWorld(new Vector2(0, -prop.Half(radius).Y - 1));
        var profile = Profile.New(catalog);
        var saved = new RunSimulation(catalog, profile, RunMode.Sprint, 1, 151, spawnLayout: depot).CaptureCheckpoint();
        saved.x = start.X;
        saved.z = start.Y;
        saved.items = Array.Empty<RunActorSnapshot>();
        bool originalRestored = RunSimulation.TryRestore(saved, catalog, profile, depot, depot, out var original);
        saved.usesArena = true;
        bool authoredRestored = RunSimulation.TryRestore(saved, catalog, profile, depot, depot, out var authored);
        if (originalRestored && authoredRestored)
        {
            var direction = prop.ToWorldDirection(Vector2.UnitY);
            for (int tick = 0; tick < 22; tick++)
            {
                original.Step(.05f, direction);
                authored.Step(.05f, direction);
            }
        }
        report(originalRestored && authoredRestored && prop.ToLocal(original.Position).Y >= 0 &&
            prop.ToLocal(authored.Position).Y < -prop.Half(radius).Y && original.CaptureCheckpoint().usesSpawnLayout,
            "Original walks through the absent Depot prop while authored terrain blocks the rotated face; spawn layout stays enabled");
    }

    public static void CheckDepot(Catalog catalog, ArenaLayout depot, Action<bool, string> report)
    {
        var profile = Profile.New(catalog);
        profile.Stats[1] = 100;
        var origin = new RunSimulation(catalog, profile, RunMode.Sprint, 1, 151, arena: depot);
        var points = new[] { new Vector2(0,7), new Vector2(2,0), new Vector2(0,-7), new Vector2(-2,0) };
        Vector2 Input(RunSimulation run) => (points[(int)(run.Elapsed / 4) % points.Length] - run.Position) / 3;
        for (int tick = 0; tick < 1200 && !origin.Choosing && !origin.Finished; tick++)
            origin.Step(.05f, Input(origin));
        report(origin.Choosing && origin.Offers.Select(RunGrowth.AbilityFocus).Distinct().Count() == 3,
            $"Depot Nine: a shared first upgrade at {origin.Elapsed:0.00}s offers all three styles");
        if (!origin.Choosing) return;

        var snapshot = origin.CaptureCheckpoint();
        var totals = new List<int>();
        foreach (var focus in new[] { RunFocus.Assault, RunFocus.Endurance, RunFocus.Scavenge })
        {
            if (!RunSimulation.TryRestore(snapshot, catalog, profile, depot, depot, out var run))
            {
                report(false, "Depot Nine: restore the same first upgrade for " + focus);
                continue;
            }
            int healthSample = (int)run.Loadout.Health;
            int killsStart = run.Kills, shardsStart = run.Collected;
            var roles = new int[3];
            bool chooseStyle()
            {
                int slot = run.Offers.ToList().FindIndex(id => RunGrowth.AbilityFocus(id) == focus);
                if (slot < 0) return false;
                run.Choose(slot);
                return run.Focus == focus;
            }
            bool selected = chooseStyle();
            for (int tick = 0; tick < 1400 && !run.Finished; tick++)
            {
                var previous = run.IncomingWave;
                run.Step(.05f, Input(run));
                if (previous.HasValue && !run.IncomingWave.HasValue && run.LastWavePoint == previous && run.LastWaveRole >= 0)
                    roles[run.LastWaveRole]++;
                if (run.Choosing) selected &= chooseStyle();
            }
            int total = Enumerable.Range(1, run.Level - 1).Sum(RunGrowth.RequiredFor) + run.Experience;
            totals.Add(total);
            int desired = SpawnNetwork.PreferredRole(focus);
            report(selected && run.Finished && run.Elapsed >= 60 && run.Elapsed <= 60.06f &&
                run.Kills > killsStart && run.Collected > shardsStart && roles[desired] > 0 && roles[desired] == roles.Max(),
                $"Depot Nine {focus}: {total} XP, L{run.Level}, {run.Kills - killsStart} kills, {run.Collected - shardsStart} shards, " +
                $"HP {healthSample}→{run.Loadout.Health:0}, entries {roles[0]}/{roles[1]}/{roles[2]}, {run.Elapsed:0.00}s");
        }
        report(totals.Count == 3 && totals.Distinct().Count() >= 2,
            "The same input and first-choice checkpoint produce different progression by style");
    }

    public static void Check(Catalog catalog, Action<bool, string> report)
    {
        var patient = new RunGrowth();
        for (int i = 0; i < 30; i++) patient.RegisterShard();
        report(patient.Points == 2 && !patient.TryAdvance(60), "Shard-only collection cannot level up the default style");
        var fastGrowth = new RunGrowth();
        for (int i = 0; i < 30; i++) fastGrowth.RegisterKill(false,false);
        report(!fastGrowth.TryAdvance(11.99f) && fastGrowth.TryAdvance(12) && fastGrowth.Level == 2 &&
            !fastGrowth.TryAdvance(12.01f) && fastGrowth.TryAdvance(24),
            "High kills build XP early but consecutive upgrades stay separated by active time");
        var attack = new RunGrowth();
        var utility = new RunGrowth();
        var defend = new RunGrowth();
        attack.ChooseFocus(RunFocus.Assault);
        utility.ChooseFocus(RunFocus.Scavenge);
        defend.ChooseFocus(RunFocus.Endurance);
        for (int i = 0; i < 4; i++) { attack.RegisterKill(false,false); utility.RegisterKill(false,false); defend.RegisterKill(false,false); }
        report(attack.Points == 5 && utility.Points == 4 && defend.Points == 4,
            "Assault's actual selected style awards extra kill experience");
        for (int i = 0; i < 5; i++) { attack.RegisterShard(); utility.RegisterShard(); defend.RegisterShard(); }
        report(utility.Points == 7 && defend.Points == 6, "Scavenge gains more experience from the same shard route");
        int Timeline(bool aggressive, RunFocus focus)
        {
            var meter = new RunGrowth();
            meter.ChooseFocus(focus);
            for (int s = 1; s <= 60; s++)
            {
                if (aggressive || s % 3 == 0) meter.RegisterKill(false,false);
                if (s % 2 == 0) meter.RegisterShard();
                meter.TryAdvance(s);
            }
            return meter.Level;
        }
        int cautious = Timeline(false,RunFocus.Endurance), pressure = Timeline(true,RunFocus.Assault);
        report(cautious < pressure && pressure <= 5 && cautious >= 2,
            $"Minute curve: scripted cautious route L{cautious}, high-defeat route L{pressure}; no instant stack");
        var bounds = new RunLoadout(catalog,catalog.heroes[catalog.defaultHero],new int[5]);
        float startHealth = bounds.Stats.health, startSpeed = bounds.Stats.speed;
        for (int i = 0; i < 25; i++)
        {
            for (int k = 0; k < catalog.abilities.Length; k++) bounds.AddAbility(k);
            foreach (var recipe in catalog.recipes) bounds.PickUpCell(recipe.id);
        }
        report(bounds.Rank(15) == 2 && bounds.Rank(catalog.recipes[0].id) == EconomyRules.PaidSynthesisRanks &&
            bounds.Stats.health <= startHealth + 100 && bounds.Stats.speed <= startSpeed + 3f &&
            bounds.Stats.armor <= .60f && bounds.AttackDamage <= 7f && bounds.Stats.regen <= 1.3f,
            "Repeated abilities and free synthesis cells cannot snowball past run caps");

        var trapped = new RunSimulation(catalog,Profile.New(catalog),RunMode.Sprint,1,151);
        var escape = new RunSimulation(catalog,Profile.New(catalog),RunMode.Sprint,1,151);
        var b1 = new Actor(-40,ActorKind.Overlord,new Vector2(5,0)) { Health=90, Maximum=90 };
        var b2 = new Actor(-40,ActorKind.Overlord,new Vector2(5,0)) { Health=90, Maximum=90 };
        ((List<Actor>)trapped.Enemies).Add(b1); ((List<Actor>)escape.Enemies).Add(b2);
        float full = trapped.Loadout.Health;
        trapped.Step(.05f,Vector2.Zero); escape.Step(.05f,Vector2.Zero);
        bool warning = b1.TelegraphActive && trapped.Loadout.Health == full;
        for (int j=0;j<23;j++)
        {
            trapped.Step(.05f,Vector2.Zero);
            escape.Step(.05f,Vector2.UnitY);
        }
        report(warning && !b1.TelegraphActive && trapped.Loadout.Health < full &&
            escape.Loadout.Health > trapped.Loadout.Health,
            "Boss deals no telegraph damage and the corridor can be dodged by changing route");

        for (int biome = 0; biome < catalog.biomes.Length; biome++)
        {
            var contact = new RunSimulation(catalog, Profile.New(catalog), RunMode.Sprint, biome, 151);
            var boss = new Actor(-41, BossRules.ForBiome(biome).Kind, new Vector2(.6f, 0))
            {
                Health = 100, Maximum = 100
            };
            ((List<Actor>)contact.Enemies).Add(boss);
            float initialHealth = contact.Loadout.Health;
            contact.Step(.05f, Vector2.Zero);
            bool warningStarted = boss.TelegraphActive && contact.Loadout.Health == initialHealth;
            contact.Step(.25f, Vector2.Zero);
            report(warningStarted && boss.TelegraphActive && contact.Loadout.Health == initialHealth,
                $"{biome}: touching a boss during its warning does not deal early damage");
        }

        var echo = new RunEcho();
        for (int i = 0; i < RunEcho.KillsRequired; i++) echo.AddKill();
        for (int i = 0; i <= 20; i++) echo.Step(.15f,Vector2.Zero);
        report(!echo.Trigger(Vector2.Zero) && echo.IsCharged, "Echo charges but does not consume a use if the player stood still");
        for (int i = 0; i <= 20; i++) echo.Step(.15f,new Vector2(i*.5f,0));
        bool activated = echo.Trigger(new Vector2(10,0));
        Vector2 startEcho = echo.Position;
        for (int i = 0; i < 30; i++) echo.Step(.05f,new Vector2(13,0));
        var center = echo.Position;
        report(activated && startEcho.X >= 9.5f && center.X < 8f && center.X > 2f && echo.Used == 1 &&
            !echo.Trigger(new Vector2(13,0)), "Echo follows the actual route backward and cannot be stacked");
        report(echo.Distracts(center - Vector2.UnitX,new Vector2(13,0),null) &&
            !echo.Distracts(new Vector2(12.5f,0),new Vector2(13,0),null),
            "Echo attracts nearby pursuers but cannot cancel immediate contact beside the player");
        var shadow = new RunEcho();
        report(shadow.TryLoad(echo.Capture(),72,RunEcho.KillsRequired) && shadow.Position == center &&
            shadow.Remaining == echo.Remaining && !new RunEcho().TryLoad(echo.Capture(),72,1),
            "Active Echo resumes in the exact position, and impossible kill credit is rejected");
        var oldEcho = new RunEchoSnapshot
        {
            used = 1, remaining = 1.5f, recentX = new[] { 1f, 4f }, recentZ = new float[2],
            replayX = new[] { 1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f }, replayZ = new float[12]
        };
        var restored = new RunEcho();
        var restoredAgain = new RunEcho();
        report(restored.TryLoad(oldEcho, 72, RunEcho.KillsRequired) &&
            restoredAgain.TryLoad(restored.Capture(), 72, RunEcho.KillsRequired) && restored.Position == restoredAgain.Position,
            "An active legacy Echo checkpoint can be restored and saved again");
        for (int i = 0; i < 40; i++) echo.Step(.05f,new Vector2(14+i*.05f,0));
        for (int i = 0; i < RunEcho.KillsRequired; i++) echo.AddKill();
        bool secondEcho = echo.Trigger(new Vector2(16,0));
        for (int i = 0; i < 62; i++) echo.Step(.05f,new Vector2(16+i*.09f,0));
        for (int i = 0; i < RunEcho.KillsRequired; i++) echo.AddKill();
        report(secondEcho && echo.Used == 2 && !echo.Trigger(new Vector2(22,0)),
            "Two tactical uses per run cap Echo without adding a permanent stat");

        var prop = new ArenaObstacle { x = 8, z = -4, width = 2, depth = 2, height = 1, yaw = 34 };
        var corner = new ArenaLayout { obstacles = new[] { prop } };
        var aroundCorner = new RunEcho();
        for (int i = 0; i < RunEcho.KillsRequired; i++) aroundCorner.AddKill();
        Vector2 endOfRoute = Vector2.Zero;
        for (int i = 0; i < 100; i++)
        {
            endOfRoute = prop.ToWorld(i <= 51 ? new Vector2(1.433f, 1.433f - (51 - i) * .12f)
                : new Vector2(1.433f - (i - 51) * .12f, 1.433f));
            aroundCorner.Step(.03f, endOfRoute);
        }
        bool followedCorner = aroundCorner.Trigger(endOfRoute);
        for (int i = 0; i < 160 && aroundCorner.IsActive; i++)
        {
            followedCorner &= corner.IsFree(aroundCorner.Position, .43f);
            aroundCorner.Step(.02f, endOfRoute);
        }
        report(followedCorner && !aroundCorner.IsActive, "Echo follows a tight turn around a rotated collider without cutting through it");

        var decoyRun = new RunSimulation(catalog, Profile.New(catalog), RunMode.Sprint, 1, 17);
        for (int i = 0; i < RunEcho.KillsRequired; i++) decoyRun.Echo.AddKill();
        for (int i = 0; i <= 20; i++) decoyRun.Echo.Step(.15f, new Vector2((i - 20) * .75f, 0));
        bool echoUsed = decoyRun.TriggerEcho();
        for (int i = 0; i < 30; i++) decoyRun.Echo.Step(.05f, decoyRun.Position);
        var chaser = new Actor(-42, ActorKind.Fast, new Vector2(-5.5f, 0)) { Health = 100 };
        var immuneBoss = new Actor(-43, ActorKind.Overlord, chaser.Position) { Health = 100, NextPulse = 10 };
        ((List<Actor>)decoyRun.Enemies).Add(chaser);
        ((List<Actor>)decoyRun.Enemies).Add(immuneBoss);
        int shots = 0;
        decoyRun.Fired += (_, _, _) => shots++;
        decoyRun.Step(.05f, Vector2.Zero);
        report(echoUsed && decoyRun.Echo.IsActive && chaser.Position.X < -5.5f && immuneBoss.Position.X > -5.5f &&
            chaser.Health == 100 && immuneBoss.Health == 100 && shots == 0,
            "The Echo lures a regular enemy, the boss keeps chasing the player, and the Echo deals no damage");

        var melee = new RunSimulation(catalog, Profile.New(catalog), RunMode.Sprint, 1, 17);
        var fast = new Actor(-1, ActorKind.Fast, new Vector2(1f, 0)) { Health = 50 };
        ((List<Actor>)melee.Enemies).Add(fast);
        float health = melee.Loadout.Health;
        melee.Step(.05f, Vector2.Zero);
        report(fast.Position.X < .9f && melee.Loadout.Health < health,
            "A hostile entering contact this step damages using its current position");
        var ranged = new RunSimulation(catalog, Profile.New(catalog), RunMode.Sprint, 1, 17);
        var inbound = new Actor(-2, ActorKind.Fast, new Vector2(4.4f, 0)) { Health = 50 };
        ((List<Actor>)ranged.Enemies).Add(inbound);
        Vector2? shot = null;
        ranged.Fired += (_, at, _) => shot = at;
        ranged.Step(.05f, Vector2.Zero);
        report(inbound.Position.X < 4.3f && shot.HasValue && shot.Value == inbound.Position,
            "Autofire sees hostiles that cross into range during the same step");
    }
}
