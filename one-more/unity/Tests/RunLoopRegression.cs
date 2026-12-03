using System;
using System.Collections.Generic;
using System.Numerics;
using OneMore.Core;

internal static class RunLoopRegression
{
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
        for (int i = 0; i < 40; i++) echo.Step(.05f,new Vector2(14+i*.05f,0));
        for (int i = 0; i < RunEcho.KillsRequired; i++) echo.AddKill();
        bool secondEcho = echo.Trigger(new Vector2(16,0));
        for (int i = 0; i < 62; i++) echo.Step(.05f,new Vector2(16+i*.09f,0));
        for (int i = 0; i < RunEcho.KillsRequired; i++) echo.AddKill();
        report(secondEcho && echo.Used == 2 && !echo.Trigger(new Vector2(22,0)),
            "Two tactical uses per run cap Echo without adding a permanent stat");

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
