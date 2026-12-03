using System;
using System.Collections.Generic;
using System.Numerics;
using OneMore.Core;

internal static class BossRulesRegression
{
    public static void Check(Action<bool, string> report)
    {
        var kinds = new HashSet<ActorKind>();
        var shapes = new HashSet<BossAttackShape>();
        var names = new HashSet<string>();
        var boss = new Vector2(0, 0);
        var aim = new Vector2(0, 4);
        bool data = true, outlines = true;
        for (int i = 0; i < 5; i++)
        {
            var profile = BossRules.ForBiome(i);
            kinds.Add(profile.Kind);
            shapes.Add(profile.Shape);
            names.Add(profile.Name);
            data &= profile.Windup >= .85f && profile.Cooldown > profile.Windup &&
                profile.TriggerRadius > 0 && profile.MoveSpeed > 0 && profile.Damage > 0 &&
                profile.Health(3) > profile.Health(0) && profile.Health(3, 2) > profile.Health(3);
            var warning = BossRules.Telegraph(profile, boss, aim);
            outlines &= warning.IsValid() && warning.OutlineCount == (i == 3 ? 2 : 1);
            for (int loop = 0; loop < warning.OutlineCount; loop++)
            {
                int count = warning.PointCount(loop);
                outlines &= count >= 4;
                for (int vertex = 0; vertex < count; vertex++)
                {
                    Vector2 p = warning.Point(loop, vertex);
                    Vector2 n = warning.Point(loop, (vertex + 1) % count);
                    outlines &= float.IsFinite(p.X) && float.IsFinite(p.Y) && Vector2.DistanceSquared(p, n) > .00001f;
                }
            }
        }

        report(data && kinds.Count == 3 && shapes.Count == 5 && names.Count == 5,
            "Five named biome bosses have distinct attack patterns while reusing three models");
        report(outlines, "Boss telegraphs have finite closed-outline geometry with no duplicate neighboring points");

        var forest = BossRules.Telegraph(BossRules.ForBiome(0), boss, aim);
        report(forest.Contains(boss) && forest.Contains(new Vector2(-2, 1)) && !forest.Contains(aim),
            "Forest pulse is centered on the boss and dodgeable outside its radius");
        var city = BossRules.Telegraph(BossRules.ForBiome(1), boss, new Vector2(4, 0));
        report(city.Contains(new Vector2(6, 0)) && !city.Contains(new Vector2(-2, 0)) &&
            !city.Contains(new Vector2(6, 1.7f)), "City attack faces its locked heading with safe flanks and rear");
        var desert = BossRules.Telegraph(BossRules.ForBiome(2), boss, aim);
        report(desert.Center == aim && desert.Contains(aim) && !desert.Contains(boss) &&
            !desert.Contains(new Vector2(2.5f, 4)), "Desert attack stays where the player stood when warned");
        var ice = BossRules.Telegraph(BossRules.ForBiome(3), boss, aim);
        report(!ice.Contains(boss) && !ice.Contains(new Vector2(1, 0)) &&
            ice.Contains(aim) && !ice.Contains(new Vector2(6, 0)),
            "Glacier ring leaves both a safe center and a safe area past its perimeter");
        var volcano = BossRules.Telegraph(BossRules.ForBiome(4), boss, aim);
        report(volcano.Contains(aim) && volcano.Contains(new Vector2(-4, 0)) &&
            !volcano.Contains(new Vector2(3, 3)) && !volcano.Contains(new Vector2(7, 0)),
            "Volcano cross has four danger arms but leaves the diagonals safe");
        report(BossRules.Telegraph(BossRules.ForBiome(1), boss, boss).Heading == Vector2.UnitY &&
            !volcano.Contains(new Vector2(float.NaN, 0)),
            "Boss warning handles coincident aim and rejects non-finite hit coordinates");
    }
}
