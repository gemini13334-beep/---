using System;
using System.Numerics;
using System.Collections.Generic;
using System.IO;
using System.Text.Json;
using OneMore.Core;

internal static class ArenaCollisionRegression
{
    private static ArenaObstacle Block(float x, float z, float width, float depth) =>
        new ArenaObstacle { kit = "barrier", x = x, z = z, width = width, depth = depth, height = 1 };

    private static ArenaLayout Layout(params ArenaObstacle[] obstacles) =>
        new ArenaLayout { biome = 1, obstacles = obstacles };

    public static void Check(ArenaLayout city, Action<bool, string> report)
    {
        var single = Layout(Block(5, 5, 2, 2));
        var start = new Vector2(2, 6);
        var end = new Vector2(6, 2);
        report(!single.Blocks(start, end) &&
            Vector2.DistanceSquared(single.Move(start, end - start, 0), end) < .00001f,
            "An exact corner graze does not obstruct visibility or deflect motion");
        // Offset the line on either side of the inflated skin to distinguish a miss from a true entry.
        const float radius = .43f;
        Vector2 outer = new Vector2(2, 5.13f), inner = new Vector2(2, 5.15f);
        Vector2 diagonal = new Vector2(4, -4);
        report(!single.Blocks(outer, outer + diagonal, radius) && single.Blocks(inner, inner + diagonal, radius),
            "Expanded collider distinguishes clearance from a near-corner entry");

        var two = Layout(Block(2.5f, 2, 1, 4), Block(1.3f, 5.6f, 1, 1));
        var corner = two.Move(Vector2.Zero, new Vector2(9, 9), radius);
        report(two.IsValid(1, 72) && two.IsFree(corner, radius) &&
            corner.X > 1.55f && corner.X < 1.58f && corner.Y > 4.65f && corner.Y < 4.68f,
            "One large displacement resolves a wall slide and then a second obstacle");

        var turned = Block(16, 20, 6, 1);
        turned.yaw = 30;
        var oriented = Layout(turned);
        Vector2 axis = turned.ToWorldDirection(Vector2.UnitY);
        Vector2 a30 = turned.ToWorld(new Vector2(0, -4));
        Vector2 b30 = turned.ToWorld(new Vector2(0, 4));
        Vector2 stop30 = oriented.Move(a30, b30 - a30, radius);
        report(oriented.IsValid(1,72) && oriented.Blocks(a30,b30,radius) &&
            Math.Abs(Vector2.Dot(stop30 - new Vector2(turned.x,turned.z), axis) + .933f) < .003f,
            "A fast crossing stops on the rotated face, not on the world-axis bounding box");
        Vector2 cornerClear = turned.ToWorld(new Vector2(0, 1.1f));
        report(cornerClear.X > turned.Min(0).X && cornerClear.X < turned.Max(0).X &&
            cornerClear.Y > turned.Min(0).Y && cornerClear.Y < turned.Max(0).Y &&
            oriented.IsFree(cornerClear, radius),
            "Empty space inside the broad-phase bounds does not become an invisible wall");
        Vector2 slideStart = turned.ToWorld(new Vector2(-1, -3));
        Vector2 slideResult = oriented.Move(slideStart, turned.ToWorldDirection(new Vector2(2, 4)), radius);
        Vector2 slideLocal = turned.ToLocal(slideResult);
        report(slideLocal.X > .9f && slideLocal.Y < -.93f && oriented.IsFree(slideResult,radius),
            "Diagonal movement slides parallel to the rotated face");

        bool clearSpawns = true;
        bool clearRoutes = true;
        int routes = 0;
        var random = new Random(805);
        for (int i = 0; i < 160; i++)
        {
            Vector2 p = new Vector2(random.Next(-3500,3501) * .01f, random.Next(-3500,3501) * .01f);
            Vector2 q = new Vector2(random.Next(-3500,3501) * .01f, random.Next(-3500,3501) * .01f);
            p = city.FindFree(p, .36f, 72);
            q = city.FindFree(q, .43f, 72);
            clearSpawns &= city.IsFree(p, .36f) && city.IsFree(q, .43f) &&
                Math.Abs(p.X) <= 72 && Math.Abs(p.Y) <= 72 && Math.Abs(q.X) <= 72 && Math.Abs(q.Y) <= 72;
            if (city.Blocks(p, q, .36f)) routes++;
            for (int j = 0; j < 800 && Vector2.DistanceSquared(p, q) > .16f; j++)
            {
                p = city.Steer(p, q, .17f, .36f);
                clearRoutes &= city.IsFree(p, .36f);
            }
            clearRoutes &= Vector2.DistanceSquared(p, q) <= .16f;
        }
        report(clearSpawns, "Generated starting points stay in bounds and clear of arena props");
        report(clearRoutes && routes > 30, "Deterministic enemy routes get around compound city obstacles without stalling");
    }

    private static readonly string[] BiomeNames = { "Forest", "City", "Desert", "Glacier", "Volcano" };
    private static readonly Vector2[] Directions = { Vector2.UnitX, -Vector2.UnitX, Vector2.UnitY, -Vector2.UnitY };
    private const float PlayerRadius = .43f;

    public static void CheckBiomes(ArenaLayout city, float limit, Action<bool, string> report)
    {
        for (int biome = 0; biome < BiomeNames.Length; biome++)
        {
            string name = BiomeNames[biome];
            string path = Path.Combine(AppContext.BaseDirectory, name.ToLowerInvariant() + "-layout.json");
            var arena = biome == 1 ? city : File.Exists(path) ? JsonSerializer.Deserialize<ArenaLayout>(
                File.ReadAllText(path), new JsonSerializerOptions { IncludeFields = true }) : null;
            bool valid = arena != null && arena.IsValid(biome, limit) && arena.IsFree(Vector2.Zero, 1f);
            report(valid, $"{name}: layout fits playable bounds with a clear spawn");
            if (!valid)
                continue;
            report(arena.obstacles.Any(o => o.yaw != 0) && arena.obstacles.Any(o => o.yaw == 0),
                $"{name}: blend of rotated and aligned props");
            report(SweepsHitAll(arena), $"{name}: every obstacle blocks a full swept crossing from each face");
            report(ReachesEdges(arena, limit), $"{name}: spawn connects to all four arena edges");
            report(FoundationsAreFlat(arena, limit), $"{name}: obstacle surfaces stay flat within each footprint");
            var seam = WorstFoundationSeam(arena, limit);
            report(seam.jump <= .016f, $"{name}: foundation blends are continuous (max jump {seam.jump:0.0000} m over 0.002 m at {seam.point})");
        }
    }

    private static bool SweepsHitAll(ArenaLayout arena)
    {
        foreach (ArenaObstacle obstacle in arena.obstacles)
        {
            var isolated = Layout(obstacle);
            var center = new Vector2(obstacle.x, obstacle.z);
            foreach (Vector2 localAxis in Directions)
            {
                Vector2 axis = obstacle.ToWorldDirection(localAxis);
                float halfSize = localAxis.X == 0 ? obstacle.depth / 2f : obstacle.width / 2f;
                Vector2 outside = center + axis * (halfSize + PlayerRadius + 2.5f);
                Vector2 far = center - axis * (halfSize + PlayerRadius + 2.5f);
                Vector2 hit = isolated.Move(outside, far - outside, PlayerRadius);
                float fromCenter = Vector2.Dot(hit - center, axis);
                if (!isolated.Blocks(outside, far, PlayerRadius) || !isolated.IsFree(hit, PlayerRadius) ||
                    fromCenter < halfSize + PlayerRadius || fromCenter > halfSize + PlayerRadius + .01f)
                    return false;
            }
        }
        return true;
    }

    private static bool ReachesEdges(ArenaLayout arena, float limit)
    {
        // Unit-spaced BFS is more conservative than the game's continuous swept mover.
        int max = (int)Math.Floor(limit - PlayerRadius);
        int size = max * 2 + 1;
        var seen = new bool[size,size];
        var todo = new Queue<(int x, int z)>();
        seen[max,max] = true;
        todo.Enqueue((0,0));
        int reached = 0;
        while (todo.Count > 0)
        {
            var (x,z) = todo.Dequeue();
            if (x == -max) reached |= 1;
            if (x == max) reached |= 2;
            if (z == -max) reached |= 4;
            if (z == max) reached |= 8;
            if (reached == 15) return true;
            var point = new Vector2(x,z);
            foreach (Vector2 direction in Directions)
            {
                int nx = x + (int)direction.X, nz = z + (int)direction.Y;
                if (Math.Abs(nx) > max || Math.Abs(nz) > max || seen[nx+max,nz+max])
                    continue;
                var next = new Vector2(nx, nz);
                if (!arena.IsFree(next, PlayerRadius) || arena.Blocks(point, next, PlayerRadius))
                    continue;
                seen[nx+max,nz+max] = true;
                todo.Enqueue((nx,nz));
            }
        }
        return false;
    }

    private static bool FoundationsAreFlat(ArenaLayout arena, float limit)
    {
        foreach (ArenaObstacle o in arena.obstacles)
        {
            float center = arena.SurfaceHeight(o.x, o.z, limit);
            if (!float.IsFinite(center)) return false;
            for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++)
            {
                Vector2 p = o.ToWorld(new Vector2(x * o.width / 2f, z * o.depth / 2f));
                float corner = arena.SurfaceHeight(p.X,p.Y,limit);
                if (!float.IsFinite(corner) || Math.Abs(corner - center) > .0001f) return false;
            }
        }
        return true;
    }

    private static (float jump, Vector2 point) WorstFoundationSeam(ArenaLayout arena, float limit)
    {
        float worst = 0;
        Vector2 position = default;
        void Observe(Vector2 point, Vector2 normal)
        {
            Vector2 a = point + normal * .001f, b = point - normal * .001f;
            float diff = Math.Abs(arena.SurfaceHeight(a.X, a.Y, limit) - arena.SurfaceHeight(b.X, b.Y, limit));
            if (!float.IsFinite(diff)) diff = float.PositiveInfinity;
            if (diff > worst) { worst = diff; position = point; }
        }

        for (int i = 0; i < arena.obstacles.Length; i++)
        {
            var o = arena.obstacles[i];
            var midpoint = new Vector2(o.x,o.z);
            foreach (Vector2 localNormal in Directions)
            {
                Vector2 normal = o.ToWorldDirection(localNormal);
                float halfSize = localNormal.X == 0 ? o.depth * .5f : o.width * .5f;
                for (int sample = 0; sample <= 32; sample++)
                    Observe(midpoint + normal * (halfSize + sample * .075f), normal);
            }
            Vector2 lo = o.Min(0), hi = o.Max(0);
            for (int j = 0; j < i; j++)
            {
                Vector2 qlo = arena.obstacles[j].Min(0), qhi = arena.obstacles[j].Max(0);
                static (float a, float b) Closest(float alo, float ahi, float blo, float bhi)
                {
                    if (ahi < blo) return (ahi,blo);
                    if (bhi < alo) return (alo,bhi);
                    float mid = (Math.Max(alo,blo) + Math.Min(ahi,bhi)) * .5f;
                    return (mid,mid);
                }
                var x = Closest(lo.X,hi.X,qlo.X,qhi.X);
                var z = Closest(lo.Y,hi.Y,qlo.Y,qhi.Y);
                var p = new Vector2(x.a,z.a);
                var q = new Vector2(x.b,z.b);
                if (Vector2.DistanceSquared(p,q) <= 16 && p != q)
                    Observe((p + q) * .5f, Vector2.Normalize(q - p));
            }
        }
        return (worst, position);
    }
}
