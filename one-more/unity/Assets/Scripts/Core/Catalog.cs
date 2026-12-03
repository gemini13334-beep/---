using System;
using System.Collections.Generic;

namespace OneMore.Core
{
    [Serializable]
    public sealed class Catalog
    {
        public HeroSpec[] heroes;
        public AbilitySpec[] abilities;
        public RecipeSpec[] recipes;
        public BiomeSpec[] biomes;
        public TerrainSample[] terrainChecks;
        public ShotSpec[] shotStyles;
        public int[] gateLevels;
        public int defaultHero;
        public float bounds;

        public RecipeSpec Recipe(int id) => Array.Find(recipes, recipe => recipe.id == id);
        public ShotSpec Shot(int id) => Array.Find(shotStyles, style => style.id == id) ?? shotStyles[0];

        public bool IsPlayable()
        {
            if (heroes == null || heroes.Length == 0 || defaultHero < 0 || defaultHero >= heroes.Length ||
                abilities == null || abilities.Length < 16 || recipes == null || recipes.Length == 0 ||
                biomes == null || biomes.Length != 5 || gateLevels == null || gateLevels.Length != 7 ||
                shotStyles == null || shotStyles.Length == 0 || !float.IsFinite(bounds) || bounds < 16)
                return false;
            for (int i = 0; i < heroes.Length; i++)
                if (heroes[i] == null || heroes[i].id != i || string.IsNullOrEmpty(heroes[i].model))
                    return false;
            for (int i = 0; i < abilities.Length; i++)
                if (abilities[i] == null || abilities[i].id != i)
                    return false;
            foreach (var biome in biomes)
                if (biome == null) return false;
            var ids = new HashSet<int>();
            foreach (var recipe in recipes)
            {
                if (recipe == null || !ids.Add(recipe.id) || recipe.cost < 0 || recipe.stats == null ||
                    recipe.ingredients == null || recipe.ingredients.Length < 2)
                    return false;
                var ingredients = new HashSet<int>();
                foreach (int id in recipe.ingredients)
                    if (id < 0 || id >= abilities.Length || !ingredients.Add(id))
                        return false;
            }
            foreach (var shot in shotStyles)
                if (shot == null) return false;
            return true;
        }
    }

    [Serializable]
    public sealed class HeroSpec
    {
        public int id;
        public string name;
        public string model;
        public string color;
        public int cost;
        public float health;
        public float moveBonus;
        public float magnet;
        public int power;
    }

    [Serializable]
    public sealed class AbilitySpec
    {
        public int id;
        public string name;
        public string description;
        public int rarity;
    }

    [Serializable]
    public sealed class RecipeSpec
    {
        public int id;
        public string name;
        public string description;
        public int cost;
        public int[] ingredients;
        public StatsDelta stats;
    }

    [Serializable]
    public sealed class StatsDelta
    {
        public int damage;
        public int blast;
        public int power;
        public float reach;
        public float magnet;
        public float speed;
        public float regen;
        public float armor;
        public float health;
    }

    [Serializable]
    public sealed class BiomeSpec
    {
        public int id;
        public string name;
        public string sun;
        public string surface;
        public string fog;
    }

    [Serializable]
    public sealed class TerrainSample
    {
        public int biome;
        public float x;
        public float z;
        public float height;
    }

    [Serializable]
    public sealed class ShotSpec
    {
        public int id;
        public string core;
        public string halo;
        public int shape;
        public float recoil;
    }
}
