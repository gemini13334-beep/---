using System;
using System.IO;
using System.Linq;
using System.Numerics;
using System.Text.Json;
using OneMore.Core;

internal static class SpawnNetworkRegression
{
    public static void Check(Catalog catalog, Action<bool, string> report)
    {
        string[] names = { "forest", "city", "desert", "glacier", "volcano" };
        for (int biome = 0; biome < names.Length; biome++)
        {
            var map = JsonSerializer.Deserialize<ArenaLayout>(File.ReadAllText(
                Path.Combine(AppContext.BaseDirectory,names[biome]+"-layout.json")),
                new JsonSerializerOptions { IncludeFields = true });
            report(map.SpawnsValid(catalog.bounds) && map.spawns.Length >= 90,
                $"{names[biome]}: fixed entries have wall clearance and role coverage");
            Vector2[] samples = { Vector2.Zero, new Vector2(35,38), new Vector2(-48,63),
                new Vector2(70,-70), new Vector2(-70,-70) };
            foreach (var focus in new[] { RunFocus.Assault, RunFocus.Endurance, RunFocus.Scavenge })
            {
                int matching = 0;
                bool distances = true;
                foreach (var p in samples)
                {
                    var entry = SpawnNetwork.Pick(map,p,Vector2.UnitY,focus,null,new Random(137));
                    distances &= entry != null && Vector2.DistanceSquared(entry.Point,p) >= 81 &&
                        Vector2.DistanceSquared(entry.Point,p) <= 900 && map.IsFree(entry.Point,1.2f);
                    if (entry != null && entry.role == SpawnNetwork.PreferredRole(focus)) matching++;
                }
                report(distances && matching >= 3,
                    $"{names[biome]}: {focus} steers entries, keeping space from the player");
            }
            var run = new RunSimulation(catalog,Profile.New(catalog),RunMode.Sprint,biome,59,arena:map);
            run.Step(.05f,Vector2.Zero);
            var scheduled = run.IncomingWave;
            report(scheduled.HasValue && run.Enemies.Count == 0 && run.IncomingWaveTime > 0,
                $"{names[biome]}: wave is marked before the actors appear");
            for (int tick = 0; tick < 16; tick++) run.Step(.05f,Vector2.Zero);
            report(run.LastWavePoint == scheduled && run.Enemies.Count > 0 &&
                run.Enemies.All(e => map.IsFree(e.Position,.36f) && e.Position.LengthSquared() >= 36),
                $"{names[biome]}: first wave arrives at its clear marked entry");
        }
    }
}
