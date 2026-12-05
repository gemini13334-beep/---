using System;
using System.IO;
using System.Linq;
using System.Numerics;
using System.Text.Json;
using OneMore.Core;

internal static class RunCheckpointRegression
{
    private static readonly JsonSerializerOptions Json = new JsonSerializerOptions { IncludeFields = true };

    public static void Check(Catalog catalog, ArenaLayout city, Action<bool, string> report)
    {
        var profile = Profile.New(catalog);
        profile.Stats[0] = 50;
        profile.Stats[1] = 100;
        var original = new RunSimulation(catalog, profile, RunMode.Sprint, 1, 7632, arena: city);
        original.Loadout.AddAbility(0);
        original.Loadout.AddAbility(3);
        original.Loadout.EarnCharge(9);
        original.Step(.05f, Vector2.UnitY);
        original.Paused = true;
        var saved = RoundTrip(original.CaptureCheckpoint());
        bool ok = RunSimulation.TryRestore(saved, catalog, profile, city, city, out var restored);
        report(ok && restored.Paused && restored.RunId == original.RunId && restored.Position == original.Position &&
            restored.Elapsed == original.Elapsed && restored.Loadout.SynthesisCharge == 21 &&
            restored.Loadout.Rank(100) == 1 && restored.IncomingWave.HasValue &&
            restored.IncomingWave == original.IncomingWave && restored.Items.Count == original.Items.Count,
            "Checkpoint round-trips the paused run, position, inventory, cooldowns and announced wave");
        if (ok)
        {
            original.Paused = false;
            restored.Paused = false;
            for (int i = 0; i < 540; i++)
            {
                Vector2 direction = i % 120 < 60 ? Vector2.UnitY : -Vector2.UnitY;
                original.Step(.05f, direction);
                restored.Step(.05f, direction);
                if (original.Choosing) original.Choose(0);
                if (restored.Choosing) restored.Choose(0);
            }
            string a = JsonSerializer.Serialize(original.CaptureCheckpoint(), Json);
            string b = JsonSerializer.Serialize(restored.CaptureCheckpoint(), Json);
            report(a == b && restored.Elapsed > 20 && restored.Kills > 0,
                "Restored RNG and run state generate identical waves, drops, offers and movement after continuation");
        }

        var pausedChoice = RoundTrip(saved);
        pausedChoice.choosing = true;
        pausedChoice.paused = false;
        pausedChoice.elapsed = 13f;
        pausedChoice.offers = new[] { 4, 7, 1 };
        pausedChoice.growth.level = 2;
        pausedChoice.growth.nextUpgradeAt = 24f;
        bool choiceOk = RunSimulation.TryRestore(pausedChoice, catalog, profile, city, city, out var choosing);
        if (choiceOk)
        {
            choosing.Step(.2f,Vector2.UnitY);
            choiceOk = choosing.Choosing && choosing.Offers.SequenceEqual(pausedChoice.offers) && choosing.Elapsed == 13f;
            choosing.Choose(1);
            choiceOk &= !choosing.Choosing && choosing.Focus == RunFocus.Endurance && choosing.Loadout.Rank(7) == 1;
        }
        report(choiceOk, "Suspended upgrade choices keep their options and do not advance until the player chooses");

        var midAttack = RoundTrip(saved);
        var bossPosition = new Vector2(5f, 0f);
        BossTelegraph mark = BossRules.Telegraph(BossRules.ForBiome(1), bossPosition,
            new Vector2(midAttack.x, midAttack.z));
        midAttack.enemies = new[] { new RunActorSnapshot
        {
            id = ++midAttack.sequence, kind = (int)ActorKind.Overlord, x = bossPosition.X, z = bossPosition.Y,
            health = 22, maximum = 26, nextPulse = 7f, telegraphActive = true,
            telegraph = mark, telegraphUntil = midAttack.elapsed + .7f
        } };
        bool restoredAttack = RunSimulation.TryRestore(RoundTrip(midAttack), catalog, profile, city, city, out var withBoss) &&
            withBoss.Enemies[0].TelegraphActive && withBoss.Enemies[0].Telegraph.shape == mark.shape &&
            withBoss.Enemies[0].Telegraph.Center == mark.Center &&
            withBoss.Enemies[0].TelegraphUntil == midAttack.enemies[0].telegraphUntil;
        midAttack.enemies[0].telegraph.headingX = 0;
        midAttack.enemies[0].telegraph.headingZ = 0;
        report(restoredAttack && !RunSimulation.TryRestore(midAttack, catalog, profile, city, city, out _),
            "Boss windup survives resume with the same attack geometry; malformed telegraphs are rejected");

        bool Reject(Action<RunCheckpoint> change)
        {
            var bad = RoundTrip(saved);
            change(bad);
            return !RunSimulation.TryRestore(bad, catalog, profile, city, city, out _);
        }
        report(Reject(x => x.version++) && Reject(x => x.elapsed = float.NaN) &&
            Reject(x => x.items[0].id = x.items[1].id) && Reject(x => x.lootRandom = 0) &&
            Reject(x => { x.growth.level = RunGrowth.MaxLevel + 1; }) &&
            Reject(x => x.loadout.charge = EconomyRules.MaxCharge + 1) &&
            Reject(x => x.vehicleRemaining = 16f),
            "Restore rejects unsupported format, invalid time, duplicate actors, and corrupt RNG or progression");
        var mechRun = RoundTrip(saved);
        mechRun.vehicleKind = 3;
        mechRun.vehicleRemaining = 15f;
        report(RunSimulation.TryRestore(mechRun, catalog, profile, city, city, out var withMech) &&
            withMech.VehicleKind == 3 && MathF.Abs(withMech.VehicleRemaining - 15f) < .001f,
            "Mech vehicle checkpoint (15 seconds) restores cleanly without false rejection");
        report(!RunSimulation.TryRestore(saved, catalog, profile, null, null, out _),
            "Restore cannot silently switch to a different arena configuration");

        var completed = new RunSimulation(catalog, profile, RunMode.Sprint, 1, 412);
        for (int i = 0; i < 1400 && !completed.Finished; i++)
        {
            completed.Step(.05f, Vector2.Zero);
            if (completed.Choosing) completed.Choose(0);
        }
        bool completeOk = completed.Finished && RunSimulation.TryRestore(RoundTrip(completed.CaptureCheckpoint()), catalog,
            profile, null, null, out var pendingResult) && pendingResult.Finished &&
            pendingResult.RunId == completed.RunId && pendingResult.QuoteReward(profile).Credits == completed.QuoteReward(profile).Credits;
        report(completeOk, "A finished checkpoint keeps the exact run ID and pending settlement across relaunch");
        // The prior active file can survive an app crash immediately after a successful payout.
        var oldCompletion = RoundTrip(completed.CaptureCheckpoint());
        string dir = Path.Combine(Path.GetTempPath(),"one-more-checkpoints-" + Guid.NewGuid().ToString("N"));
        try
        {
            Directory.CreateDirectory(dir);
            string profilePath = Path.Combine(dir,"records.cfg");
            profile.CheckpointOwner = Guid.NewGuid().ToString("N");
            bool recorded = completed.TryRecordResult(profile,() => profile.TrySave(profilePath,catalog),out _);
            Profile reloaded = Profile.Load(profilePath,catalog);
            long before = reloaded.Runs;
            report(recorded && reloaded.CheckpointOwner == profile.CheckpointOwner &&
                reloaded.LastSettledRunId == completed.RunId &&
                RunSimulation.TryRestore(oldCompletion,catalog,reloaded,null,null,out var stale) &&
                stale.TryRecordResult(reloaded,() => throw new Exception("Duplicate save"),out var duplicate) &&
                duplicate.Credits == 0 && reloaded.Runs == before,
                "An old checkpoint after completed payout cannot pay again across process restart");

            string activePath = Path.Combine(dir,"active-run.save");
            var store = new RunCheckpointStore(activePath);
            bool writes = store.Write("прошлая точка") && store.Write("новая точка");
            report(writes && store.ReadCandidates().SequenceEqual(new[] { "новая точка", "прошлая точка" }),
                "Checkpoint store keeps the current file and the prior validated fallback");
            File.AppendAllText(activePath,"corrupted");
            bool oldPreserved = store.ReadCandidates().SequenceEqual(new[] { "прошлая точка" }) &&
                store.Write("восстановленная точка") &&
                store.ReadCandidates().SequenceEqual(new[] { "восстановленная точка", "прошлая точка" });
            report(oldPreserved && store.Clear() && !store.ReadCandidates().Any(),
                "A corrupted primary falls back and does not overwrite the valid recovery while saving again");
            bool afterInvalidCheckpoint = store.Write("проверенная точка") && store.Write("непригодный JSON") &&
                store.Write("новая проверенная точка", preserveBackup: true);
            File.AppendAllText(activePath, "corrupted");
            report(afterInvalidCheckpoint && store.ReadCandidates().SequenceEqual(new[] { "проверенная точка" }),
                "A primary rejected by the caller cannot overwrite the usable backup on the first new save");
        }
        finally
        {
            Directory.Delete(dir,true);
        }
    }

    private static RunCheckpoint RoundTrip(RunCheckpoint checkpoint) =>
        JsonSerializer.Deserialize<RunCheckpoint>(JsonSerializer.Serialize(checkpoint, Json), Json);
}
