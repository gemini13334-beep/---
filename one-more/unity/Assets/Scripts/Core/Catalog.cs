using System;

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
