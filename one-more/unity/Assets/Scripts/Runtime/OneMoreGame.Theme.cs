using System.Collections.Generic;
using UnityEngine;
using UnityEngine.UI;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame
    {
        private static readonly Color Gold = new Color32(232, 198, 132, 255);
        private static readonly Color GoldSoft = new Color32(242, 224, 184, 255);
        private static readonly Color Obsidian = new Color32(10, 15, 23, 236);
        private static readonly Color GlassPanel = new Color32(16, 24, 36, 228);
        private static readonly Color GlassHover = new Color32(24, 36, 52, 238);
        private static readonly Color BorderSubtle = new Color32(58, 82, 108, 190);
        private static readonly Color Crimson = new Color32(255, 96, 114, 255);
        private static readonly Color RarityCommon = new Color32(98, 224, 220, 255);
        private static readonly Color RarityRare = new Color32(232, 198, 132, 255);
        private static readonly Color RarityEpic = new Color32(194, 158, 255, 255);

        private Sprite cardSprite;
        private Sprite pillSprite;
        private Texture2D cardSpriteTex;
        private Texture2D pillSpriteTex;
        private Texture2D stickDiamondArt;
        private Texture2D hangarArt;
        private Texture2D vegaPortrait;
        private readonly Dictionary<string, Texture2D> portraitCache = new Dictionary<string, Texture2D>();
        private readonly Dictionary<int, Texture2D> abilityIconCache = new Dictionary<int, Texture2D>();

        private void EnsureUiSprites()
        {
            if (!cardSprite)
            {
                cardSpriteTex = BuildRoundedTexture(64, 12);
                cardSprite = Sprite.Create(cardSpriteTex, new Rect(0, 0, 64, 64), new Vector2(.5f, .5f), 100f, 0,
                    SpriteMeshType.FullRect, new Vector4(16, 16, 16, 16));
            }
            if (!pillSprite)
            {
                pillSpriteTex = BuildRoundedTexture(32, 14);
                pillSprite = Sprite.Create(pillSpriteTex, new Rect(0, 0, 32, 32), new Vector2(.5f, .5f), 100f, 0,
                    SpriteMeshType.FullRect, new Vector4(14, 14, 14, 14));
            }
        }

        private static Texture2D BuildRoundedTexture(int size, float radius)
        {
            var tex = new Texture2D(size, size, TextureFormat.RGBA32, false)
            {
                name = "ONE MORE Rounded " + size,
                wrapMode = TextureWrapMode.Clamp,
                filterMode = FilterMode.Bilinear
            };
            var pixels = new Color32[size * size];
            float half = size * .5f;
            float inner = half - radius;
            for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
            {
                float px = Mathf.Abs(x + .5f - half) - inner;
                float py = Mathf.Abs(y + .5f - half) - inner;
                float dist = Mathf.Sqrt(Mathf.Max(px, 0f) * Mathf.Max(px, 0f) + Mathf.Max(py, 0f) * Mathf.Max(py, 0f))
                    + Mathf.Min(Mathf.Max(px, py), 0f) - radius;
                float alpha = Mathf.Clamp01(.5f - dist);
                // Subtle top highlight for glass depth without altering tint hue.
                float shade = Mathf.Lerp(.94f, 1f, (float)y / (size - 1));
                pixels[y * size + x] = new Color(shade, shade, shade, alpha);
            }
            tex.SetPixels32(pixels);
            tex.Apply(false, true);
            return tex;
        }

        private Texture2D HangarBackdrop()
        {
            if (!hangarArt) hangarArt = Resources.Load<Texture2D>("OneMore/UI/hangar-vega");
            return hangarArt;
        }

        private Texture2D HeroPortrait(string model)
        {
            if (string.IsNullOrEmpty(model)) return null;
            if (portraitCache.TryGetValue(model, out Texture2D cached)) return cached;
            Texture2D tex = null;
            if (model == "vega")
            {
                if (!vegaPortrait) vegaPortrait = Resources.Load<Texture2D>("OneMore/UI/vega-portrait");
                tex = vegaPortrait;
            }
            if (!tex) tex = Resources.Load<Texture2D>("OneMore/Imported/portraits/" + model);
            portraitCache[model] = tex;
            return tex;
        }

        private Texture2D AbilityIcon(int id)
        {
            if (abilityIconCache.TryGetValue(id, out Texture2D cached)) return cached;
            var tex = Resources.Load<Texture2D>("OneMore/Imported/hud/" + id.ToString("00"));
            abilityIconCache[id] = tex;
            return tex;
        }

        private static Texture2D MakeTacticalStickRing()
        {
            const int size = 128;
            var tex = new Texture2D(size, size, TextureFormat.RGBA32, false)
            {
                name = "ONE MORE Tactical Stick Ring",
                wrapMode = TextureWrapMode.Clamp,
                filterMode = FilterMode.Bilinear
            };
            var colors = new Color[size * size];
            for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
            {
                Vector2 p = new Vector2((x + .5f) / size - .5f, (y + .5f) / size - .5f) * 2f;
                float r = p.magnitude;
                float outerRing = Mathf.SmoothStep(0f, 1f, Mathf.InverseLerp(.84f, .90f, r)) *
                    (1f - Mathf.SmoothStep(0f, 1f, Mathf.InverseLerp(.93f, .99f, r)));
                float fill = (1f - Mathf.SmoothStep(0f, 1f, Mathf.InverseLerp(.88f, .96f, r))) * .16f;
                // Four amber compass ticks at cardinal axes matching Depot Nine HUD.
                bool tick = ((Mathf.Abs(p.x) < .055f && Mathf.Abs(p.y) > .70f && Mathf.Abs(p.y) < .92f) ||
                             (Mathf.Abs(p.y) < .055f && Mathf.Abs(p.x) > .70f && Mathf.Abs(p.x) < .92f));
                if (tick)
                    colors[y * size + x] = new Color(.95f, .76f, .42f, .92f);
                else
                    colors[y * size + x] = new Color(.36f, .88f, .92f, Mathf.Clamp01(outerRing * .72f + fill));
            }
            tex.SetPixels(colors);
            tex.Apply(false, true);
            return tex;
        }

        private static Texture2D MakeTacticalDiamond()
        {
            const int size = 72;
            var tex = new Texture2D(size, size, TextureFormat.RGBA32, false)
            {
                name = "ONE MORE Tactical Stick Diamond",
                wrapMode = TextureWrapMode.Clamp,
                filterMode = FilterMode.Bilinear
            };
            var colors = new Color[size * size];
            for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
            {
                float px = Mathf.Abs((x + .5f) / size - .5f) * 2f;
                float py = Mathf.Abs((y + .5f) / size - .5f) * 2f;
                float d = px + py;
                float alpha = 1f - Mathf.SmoothStep(0f, 1f, Mathf.InverseLerp(.78f, .90f, d));
                bool border = d > .64f && d < .86f;
                Color c = border ? new Color(.06f, .10f, .16f, alpha) : new Color(.44f, .91f, .98f, alpha * .95f);
                colors[y * size + x] = c;
            }
            tex.SetPixels(colors);
            tex.Apply(false, true);
            return tex;
        }

        private Image PaintRounded(RectTransform rect, Color tint, bool pill = false)
        {
            EnsureUiSprites();
            var graphic = rect.gameObject.AddComponent<Image>();
            graphic.sprite = pill ? pillSprite : cardSprite;
            graphic.type = Image.Type.Sliced;
            graphic.color = tint;
            graphic.raycastTarget = false;
            return graphic;
        }

        private void DisposeTheme()
        {
            if (cardSprite) Destroy(cardSprite);
            if (pillSprite) Destroy(pillSprite);
            if (cardSpriteTex) Destroy(cardSpriteTex);
            if (pillSpriteTex) Destroy(pillSpriteTex);
            if (stickDiamondArt) Destroy(stickDiamondArt);
            portraitCache.Clear();
            abilityIconCache.Clear();
        }
    }
}
