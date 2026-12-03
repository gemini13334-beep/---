using System;
using System.Collections.Generic;
using System.Linq;

namespace OneMore.Core
{
    public sealed class RunLoadout
    {
        private readonly Catalog catalog;
        public readonly Dictionary<int, int> Ranks = new Dictionary<int, int>();
        public readonly StatsDelta Stats = new StatsDelta { damage = 1 };
        public float Health { get; set; }
        public int ScoreBonus { get; private set; }
        public int SynthesisCharge { get; private set; } = EconomyRules.StartingCharge;

        public RunLoadout(Catalog catalog, HeroSpec hero, int[] hunterStats)
        {
            this.catalog = catalog;
            Stats.health = hero.health + hunterStats[1] * 3;
            Health = Stats.health;
            Stats.damage += hunterStats[0] / 5;
            Stats.speed = hero.moveBonus + Math.Min(2f, hunterStats[2] * .025f);
            Stats.magnet = hero.magnet + Math.Min(3f, hunterStats[3] * .04f);
            Stats.power = hero.power;
            Stats.armor = Math.Min(.35f, hunterStats[4] * .005f);
            if (hero.id == 2) Stats.blast += 1;
        }

        public int Rank(int id) => Ranks.TryGetValue(id, out int rank) ? rank : 0;

        public void AddAbility(int id)
        {
            if (id < 0 || id >= catalog.abilities.Length)
                throw new ArgumentOutOfRangeException(nameof(id));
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

        public void PickUpCell(int id)
        {
            RecipeSpec recipe = catalog.Recipe(id);
            if (recipe == null)
                throw new ArgumentOutOfRangeException(nameof(id));
            foreach (int ingredient in recipe.ingredients)
                ApplyAbility(ingredient);
            Increase(id);
            Apply(recipe.stats);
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
