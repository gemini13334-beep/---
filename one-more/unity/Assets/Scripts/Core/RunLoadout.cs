using System;
using System.Collections.Generic;
using System.Linq;

namespace OneMore.Core
{
    public sealed class RunLoadout
    {
        private readonly Catalog catalog;
        private readonly int baseDamage, basePower, baseBlast;
        private readonly float baseHealth, baseSpeed, baseMagnet, baseArmor;
        private readonly int[] startingStats;
        public float AttackDamage => baseDamage + (Stats.damage - baseDamage) * .5f;
        public readonly Dictionary<int, int> Ranks = new Dictionary<int, int>();
        public readonly StatsDelta Stats = new StatsDelta { damage = 1 };
        public float Health { get; set; }
        public int ScoreBonus { get; private set; }
        public int SynthesisCharge { get; private set; } = EconomyRules.StartingCharge;

        public RunLoadout(Catalog catalog, HeroSpec hero, int[] hunterStats)
        {
            this.catalog = catalog;
            startingStats = (int[])hunterStats.Clone();
            Stats.health = hero.health + hunterStats[1] * 3;
            Health = Stats.health;
            Stats.damage += hunterStats[0] / 5;
            Stats.speed = hero.moveBonus + Math.Min(2f, hunterStats[2] * .025f);
            Stats.magnet = hero.magnet + Math.Min(3f, hunterStats[3] * .04f);
            Stats.power = hero.power;
            Stats.armor = Math.Min(.35f, hunterStats[4] * .005f);
            if (hero.id == 2) Stats.blast += 1;
            baseDamage = Stats.damage; basePower = Stats.power; baseBlast = Stats.blast;
            baseHealth = Stats.health; baseSpeed = Stats.speed;
            baseMagnet = Stats.magnet; baseArmor = Stats.armor;
        }

        public int Rank(int id) => Ranks.TryGetValue(id, out int rank) ? rank : 0;

        public bool CanAddAbility(int id) => id >= 0 && id < catalog.abilities.Length &&
            Rank(id) < RunGrowth.AbilityLimit(catalog.abilities[id].rarity);

        public void AddAbility(int id)
        {
            if (id < 0 || id >= catalog.abilities.Length)
                throw new ArgumentOutOfRangeException(nameof(id));
            if (!CanAddAbility(id)) return;
            Increase(id);
            ApplyAbility(id);
            if (Rank(0) > 0 && Rank(3) > 0 && Rank(100) == 0)
            {
                Increase(100);
                Stats.blast += 2;
            }
            if (Rank(1) > 0 && Rank(2) > 0 && Rank(101) == 0)
            {
                Increase(101);
                Stats.magnet += 2;
            }
            ClampRunBonuses();
        }

        public void EarnCharge(int amount)
        {
            SynthesisCharge = Math.Clamp(SynthesisCharge + Math.Clamp(amount, 0, EconomyRules.MaxCharge), 0, EconomyRules.MaxCharge);
        }

        public bool CanCraft(RecipeSpec recipe) => recipe != null &&
            Rank(recipe.id) < EconomyRules.PaidSynthesisRanks &&
            SynthesisCharge >= EconomyRules.CraftPrice(recipe, Rank(recipe.id)) &&
            !recipe.ingredients.Any(ingredient => Rank(ingredient) == 0);

        public bool Craft(int id)
        {
            RecipeSpec recipe = catalog.Recipe(id);
            if (!CanCraft(recipe)) return false;
            SynthesisCharge -= EconomyRules.CraftPrice(recipe, Rank(id));
            foreach (int ingredient in recipe.ingredients)
            {
                if (Ranks[ingredient] == 1) Ranks.Remove(ingredient);
                else Ranks[ingredient]--;
            }
            Increase(id);
            Apply(recipe.stats);
            return true;
        }

        public bool PickUpCell(int id)
        {
            RecipeSpec recipe = catalog.Recipe(id);
            if (recipe == null)
                throw new ArgumentOutOfRangeException(nameof(id));
            if (Rank(id) >= EconomyRules.PaidSynthesisRanks)
            {
                EarnCharge(6);
                return false;
            }
            foreach (int ingredient in recipe.ingredients)
                ApplyAbility(ingredient);
            Increase(id);
            Apply(recipe.stats);
            return true;
        }

        private static void CopyStats(StatsDelta source, StatsDelta destination)
        {
            destination.damage = source.damage;
            destination.power = source.power;
            destination.blast = source.blast;
            destination.reach = source.reach;
            destination.magnet = source.magnet;
            destination.speed = source.speed;
            destination.regen = source.regen;
            destination.armor = source.armor;
            destination.health = source.health;
        }

        internal RunLoadoutSnapshot CaptureCheckpoint()
        {
            var stats = new StatsDelta();
            CopyStats(Stats, stats);
            return new RunLoadoutSnapshot
            {
                startingStats = (int[])startingStats.Clone(), stats = stats, remainingHealth = Health,
                scoreBonus = ScoreBonus, charge = SynthesisCharge,
                abilities = Ranks.Keys.OrderBy(id => id).ToArray(),
                ranks = Ranks.OrderBy(pair => pair.Key).Select(pair => pair.Value).ToArray()
            };
        }

        internal static bool ValidStartingStats(RunLoadoutSnapshot saved)
        {
            if (saved?.startingStats == null || saved.startingStats.Length != 5) return false;
            foreach (int amount in saved.startingStats)
                if (amount < 0 || amount > EconomyRules.MaxStatPoints) return false;
            return true;
        }

        internal bool TryLoadCheckpoint(RunLoadoutSnapshot saved)
        {
            const float epsilon = .001f;
            static bool Within(float value, float min, float max) =>
                float.IsFinite(value) && value >= min - epsilon && value <= max + epsilon;
            StatsDelta s = saved?.stats;
            if (s == null || s.damage < baseDamage || s.damage > baseDamage + 12 ||
                s.power < basePower || s.power > basePower + 4 || s.blast < baseBlast || s.blast > baseBlast + 4 ||
                !Within(s.health, baseHealth, baseHealth + 100f) || !Within(saved.remainingHealth, 0f, s.health) ||
                !Within(s.speed, baseSpeed, baseSpeed + 3f) || !Within(s.magnet, baseMagnet, baseMagnet + 3f) ||
                !Within(s.armor, baseArmor, Math.Min(.60f, baseArmor + .25f)) || !Within(s.regen, 0f, 1.3f) ||
                !Within(s.reach, 0f, 3f) || saved.scoreBonus < 0 || saved.scoreBonus > 3 ||
                saved.charge < 0 || saved.charge > EconomyRules.MaxCharge ||
                saved.abilities == null || saved.ranks == null || saved.abilities.Length != saved.ranks.Length ||
                saved.abilities.Length > catalog.abilities.Length + catalog.recipes.Length + 2)
                return false;
            for (int i = 0; i < saved.abilities.Length; i++)
            {
                int id = saved.abilities[i], rank = saved.ranks[i], limit;
                if (id >= 0 && id < catalog.abilities.Length)
                    limit = RunGrowth.AbilityLimit(catalog.abilities[id].rarity);
                else if (id == 100 || id == 101)
                    limit = 1;
                else if (catalog.Recipe(id) != null)
                    limit = EconomyRules.PaidSynthesisRanks;
                else return false;
                if (Ranks.ContainsKey(id) || rank < 1 || rank > limit) return false;
                Ranks.Add(id, rank);
            }
            CopyStats(s, Stats);
            Health = Math.Clamp(saved.remainingHealth, 0f, s.health);
            ScoreBonus = saved.scoreBonus;
            SynthesisCharge = saved.charge;
            return true;
        }

        private void ClampRunBonuses()
        {
            Stats.damage = Math.Min(baseDamage + 12, Stats.damage);
            Stats.power = Math.Min(basePower + 4, Stats.power);
            Stats.blast = Math.Min(baseBlast + 4, Stats.blast);
            Stats.health = Math.Min(baseHealth + 100f, Stats.health);
            Stats.speed = Math.Min(baseSpeed + 3f, Stats.speed);
            Stats.magnet = Math.Min(baseMagnet + 3f, Stats.magnet);
            Stats.armor = Math.Min(Math.Min(.60f, baseArmor + .25f), Stats.armor);
            Stats.regen = Math.Min(1.3f, Stats.regen);
            Stats.reach = Math.Min(3f, Stats.reach);
            ScoreBonus = Math.Min(3, ScoreBonus);
            Health = Math.Min(Stats.health, Health);
        }

        private void Increase(int id) => Ranks[id] = Rank(id) + 1;
        private void Heal(float amount) => Health = Math.Min(Stats.health, Health + amount);
        private void Armor(float amount) => Stats.armor = Math.Min(.65f, Stats.armor + amount);

        private void Apply(StatsDelta delta)
        {
            Stats.damage += delta.damage;
            Stats.blast += delta.blast;
            Stats.power += delta.power;
            Stats.reach += delta.reach;
            Stats.speed += delta.speed;
            Stats.magnet += delta.magnet;
            Stats.regen += delta.regen;
            Stats.health += delta.health;
            Armor(delta.armor);
            Heal(delta.health);
            ClampRunBonuses();
        }

        private void ApplyAbility(int id)
        {
            switch (id)
            {
                case 0: Stats.power++; break;
                case 1: Stats.speed += .65f; break;
                case 2: Stats.magnet += .65f; Heal(20); break;
                case 3: Stats.blast++; break;
                case 4: Stats.damage++; break;
                case 5: Armor(.08f); break;
                case 6: Stats.reach += .7f; break;
                case 7: Stats.regen += .5f; break;
                case 8: Stats.health += 25; Heal(25); break;
                case 9: ScoreBonus++; break;
                case 10: Stats.damage++; Stats.blast++; break;
                case 11: Stats.speed += .7f; Armor(.1f); break;
                case 12: Stats.magnet += 1; Stats.reach += .8f; break;
                case 13: Stats.damage++; Stats.power++; break;
                case 14: Health = Stats.health; Stats.regen += 1; break;
                case 15: Stats.health += 35; Heal(35); Armor(.1f); break;
            }
        }
    }
}
