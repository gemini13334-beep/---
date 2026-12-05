using System;
using System.Collections.Generic;
using OneMore.Core;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;
using FieldPoint = System.Numerics.Vector2;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame
    {
        private const string QualityPref = "graphics-quality";
        private const string SfxPref = "sfx-on";
        private static readonly string[] QualityLabels = { "НИЗКАЯ", "ВЫСОКАЯ", "МАКСИМУМ" };

        private sealed class BurstEffect
        {
            public GameObject root;
            public MeshRenderer renderer;
            public Material material;
            public float started;
            public float duration;
            public float startScale;
            public float endScale;
            public Color baseColor;
            public bool flatRing;
        }

        private Light rimLight;
        private Volume postVolume;
        private VolumeProfile postProfile;
        private Bloom postBloom;
        private Vignette postVignette;
        private ColorAdjustments postColor;
        private int graphicsQuality = 2;
        private bool sfxEnabled = true;
        private float shakeMagnitude;
        private float hurtFlash;
        private float fireUntil;
        private float hurtUntil;
        private float smoothedFps = 60f;

        private Mesh crystalMesh;
        private Mesh ringMesh;
        private Mesh bossFillMesh;
        private GameObject bossFillObject;
        private Material bossFillMaterial;
        private Material cellFrameMaterial;
        private Material heroRingMaterial;
        private GameObject heroRing;
        private readonly List<BurstEffect> bursts = new List<BurstEffect>(24);
        private int burstCursor;

        private AudioSource sfxSource;
        private AudioClip sfxShot, sfxPickup, sfxCell, sfxKill, sfxHurt, sfxLevel, sfxBoss;

        private string QualityLabel => QualityLabels[Mathf.Clamp(graphicsQuality, 0, QualityLabels.Length - 1)];

        private void InitVisuals()
        {
            graphicsQuality = Mathf.Clamp(PlayerPrefs.GetInt(QualityPref, 2), 0, 2);
            sfxEnabled = PlayerPrefs.GetInt(SfxPref, 1) != 0;

            rimLight = new GameObject("Контровой свет", typeof(Light)).GetComponent<Light>();
            rimLight.type = LightType.Directional;
            rimLight.shadows = LightShadows.None;
            rimLight.intensity = .36f;
            rimLight.color = new Color(.55f, .82f, 1f);
            rimLight.transform.rotation = Quaternion.Euler(28f, 44f, 0f);

            var cameraData = view.gameObject.GetComponent<UniversalAdditionalCameraData>();
            if (!cameraData) cameraData = view.gameObject.AddComponent<UniversalAdditionalCameraData>();
            cameraData.renderPostProcessing = true;
            cameraData.antialiasing = AntialiasingMode.FastApproximateAntialiasing;

            var volumeGo = new GameObject("Постобработка");
            postVolume = volumeGo.AddComponent<Volume>();
            postVolume.isGlobal = true;
            postVolume.priority = 1f;
            postProfile = ScriptableObject.CreateInstance<VolumeProfile>();
            postProfile.name = "ONE MORE Runtime Post";
            var tonemapping = postProfile.Add<Tonemapping>(true);
            tonemapping.mode.overrideState = true;
            tonemapping.mode.value = TonemappingMode.ACES;
            postBloom = postProfile.Add<Bloom>(true);
            postBloom.threshold.overrideState = true;
            postBloom.threshold.value = .92f;
            postBloom.intensity.overrideState = true;
            postBloom.intensity.value = .36f;
            postBloom.scatter.overrideState = true;
            postBloom.scatter.value = .62f;
            postColor = postProfile.Add<ColorAdjustments>(true);
            postColor.postExposure.overrideState = true;
            postColor.postExposure.value = .08f;
            postColor.contrast.overrideState = true;
            postColor.contrast.value = 10f;
            postColor.saturation.overrideState = true;
            postColor.saturation.value = 9f;
            postVignette = postProfile.Add<Vignette>(true);
            postVignette.intensity.overrideState = true;
            postVignette.intensity.value = .22f;
            postVignette.smoothness.overrideState = true;
            postVignette.smoothness.value = .45f;
            postVignette.color.overrideState = true;
            postVignette.color.value = new Color(.03f, .05f, .09f);
            postVolume.profile = postProfile;

            crystalMesh = CreateCrystalMesh();
            ringMesh = CreateRingMesh(.72f, 1f, 28);
            ApplyGraphicsQuality();
            InitSfx();
        }

        private void CycleGraphicsQuality()
        {
            graphicsQuality = (graphicsQuality + 1) % QualityLabels.Length;
            PlayerPrefs.SetInt(QualityPref, graphicsQuality);
            PlayerPrefs.Save();
            ApplyGraphicsQuality();
        }

        private void ApplyGraphicsQuality()
        {
            var pipeline = QualitySettings.renderPipeline as UniversalRenderPipelineAsset
                ?? GraphicsSettings.defaultRenderPipeline as UniversalRenderPipelineAsset;
            if (pipeline != null)
            {
                pipeline.renderScale = graphicsQuality == 0 ? .80f : graphicsQuality == 1 ? .92f : 1f;
                pipeline.msaaSampleCount = graphicsQuality == 0 ? 1 : graphicsQuality == 1 ? 2 : 4;
                pipeline.shadowDistance = graphicsQuality == 0 ? 34f : graphicsQuality == 1 ? 48f : 62f;
                pipeline.shadowCascadeCount = graphicsQuality == 0 ? 1 : 2;
            }
            if (sun)
            {
                sun.shadows = graphicsQuality == 0 ? LightShadows.Hard : LightShadows.Soft;
                sun.shadowStrength = graphicsQuality == 0 ? .66f : .78f;
                sun.shadowBias = .045f;
                sun.shadowNormalBias = .36f;
            }
            if (rimLight) rimLight.enabled = graphicsQuality >= 1;
            if (postBloom) postBloom.active = graphicsQuality >= 1;
            if (postVignette) postVignette.active = graphicsQuality >= 1;
            if (postVolume) postVolume.enabled = graphicsQuality >= 1;
        }

        private void ConfigureBiomeLighting(int index, bool arena)
        {
            RenderSettings.ambientMode = AmbientMode.Trilight;
            if (!arena)
            {
                // Warm-cool hangar studio 3-point lighting for 3D character showcase.
                sun.color = new Color(1f, .92f, .80f);
                sun.intensity = 1.32f;
                sun.transform.rotation = Quaternion.Euler(34f, -34f, 0f);
                if (rimLight)
                {
                    rimLight.color = new Color(.45f, .84f, 1f);
                    rimLight.intensity = .55f;
                    rimLight.transform.rotation = Quaternion.Euler(22f, 145f, 0f);
                }
                RenderSettings.ambientSkyColor = new Color(.34f, .42f, .52f);
                RenderSettings.ambientEquatorColor = new Color(.24f, .27f, .32f);
                RenderSettings.ambientGroundColor = new Color(.14f, .13f, .15f);
                RenderSettings.fog = false;
                view.backgroundColor = new Color(.06f, .09f, .14f);
                if (postColor) postColor.postExposure.value = .10f;
                return;
            }

            // Diagonal dramatic sunlight matching Defold's Depot Nine composition.
            sun.transform.rotation = Quaternion.Euler(46f, -138f, 0f);
            sun.intensity = index == 2 ? 1.38f : index == 3 ? 1.24f : 1.28f;
            sun.color = Html(catalog.biomes[index].sun, Paper);
            Color fog = Html(catalog.biomes[index].fog, new Color(.34f, .40f, .47f));
            view.backgroundColor = Color.Lerp(fog, Void, .42f);
            RenderSettings.fog = true;
            RenderSettings.fogMode = FogMode.ExponentialSquared;
            RenderSettings.fogColor = fog;
            RenderSettings.fogDensity = index == 4 ? .011f : index == 0 ? .0095f : .008f;

            switch (index)
            {
                case 0: // Forest / Cordon
                    RenderSettings.ambientSkyColor = new Color(.46f, .58f, .54f);
                    RenderSettings.ambientEquatorColor = new Color(.30f, .39f, .35f);
                    RenderSettings.ambientGroundColor = new Color(.16f, .21f, .17f);
                    if (rimLight) { rimLight.color = new Color(.55f, .92f, .78f); rimLight.intensity = .35f; }
                    if (postColor) postColor.postExposure.value = .08f;
                    break;
                case 1: // City / Depot Nine
                    RenderSettings.ambientSkyColor = new Color(.48f, .56f, .66f);
                    RenderSettings.ambientEquatorColor = new Color(.34f, .38f, .42f);
                    RenderSettings.ambientGroundColor = new Color(.21f, .20f, .19f);
                    if (rimLight) { rimLight.color = new Color(.52f, .82f, 1f); rimLight.intensity = .40f; }
                    if (postColor) postColor.postExposure.value = .12f;
                    break;
                case 2: // Desert / Solar Frontier
                    RenderSettings.ambientSkyColor = new Color(.64f, .58f, .49f);
                    RenderSettings.ambientEquatorColor = new Color(.48f, .39f, .31f);
                    RenderSettings.ambientGroundColor = new Color(.28f, .20f, .14f);
                    if (rimLight) { rimLight.color = new Color(1f, .86f, .62f); rimLight.intensity = .34f; }
                    if (postColor) postColor.postExposure.value = .06f;
                    break;
                case 3: // Glacier / Polar Station
                    RenderSettings.ambientSkyColor = new Color(.58f, .72f, .84f);
                    RenderSettings.ambientEquatorColor = new Color(.40f, .52f, .63f);
                    RenderSettings.ambientGroundColor = new Color(.20f, .28f, .38f);
                    if (rimLight) { rimLight.color = new Color(.64f, .92f, 1f); rimLight.intensity = .42f; }
                    if (postColor) postColor.postExposure.value = .04f;
                    break;
                default: // Volcano / Basalt Node
                    RenderSettings.ambientSkyColor = new Color(.45f, .36f, .38f);
                    RenderSettings.ambientEquatorColor = new Color(.36f, .24f, .22f);
                    RenderSettings.ambientGroundColor = new Color(.34f, .14f, .09f);
                    if (rimLight) { rimLight.color = new Color(1f, .54f, .28f); rimLight.intensity = .48f; }
                    if (postColor) postColor.postExposure.value = .14f;
                    break;
            }
        }

        private void ConfigurePbrMaterial(Material material, string key)
        {
            float metallic = .05f;
            float smoothness = .22f;
            Color emission = Color.black;

            if (key.Contains("glass"))
            {
                metallic = .15f; smoothness = .84f;
                emission = material.color * .48f;
            }
            else if (key == "v_heat")
            {
                metallic = .1f; smoothness = .55f;
                emission = new Color(1.75f, .62f, .14f);
            }
            else if (key == "amber" || key == "g_orange" || key == "d_mark" || key == "v_mark")
            {
                metallic = .12f; smoothness = .44f;
                emission = material.color * .22f;
            }
            else if (key == "g_ice" || key == "g_frost")
            {
                metallic = .08f; smoothness = .78f;
                emission = material.color * .12f;
            }
            else if (key.Contains("steel") || key.Contains("iron") || key.Contains("frame") || key.Contains("copper") || key == "dark" || key == "g_dark" || key == "v_dark")
            {
                metallic = .62f; smoothness = .48f;
            }
            else if (key.Contains("rust") || key.Contains("sage") || key.Contains("solar"))
            {
                metallic = .35f; smoothness = .36f;
            }
            else if (key.Contains("concrete") || key.Contains("sand") || key.Contains("stone") || key.Contains("basalt") || key.Contains("ash") || key.Contains("bark") || key.Contains("wood"))
            {
                metallic = 0f; smoothness = .14f;
            }

            material.SetFloat("_Metallic", metallic);
            material.SetFloat("_Smoothness", smoothness);
            if (emission.maxColorComponent > .001f)
            {
                material.SetColor("_EmissionColor", emission);
                material.EnableKeyword("_EMISSION");
            }
        }

        private void ConfigureGroundPbr(Material mat, int index, bool arena)
        {
            if (!arena)
            {
                mat.SetFloat("_Metallic", .22f);
                mat.SetFloat("_Smoothness", .48f);
                return;
            }
            float smoothness = index == 1 ? .36f : index == 3 ? .54f : index == 2 ? .11f : index == 4 ? .24f : .18f;
            float metallic = index == 1 ? .06f : index == 4 ? .12f : 0f;
            mat.SetFloat("_Metallic", metallic);
            mat.SetFloat("_Smoothness", smoothness);
        }

        private Material EmissiveSurface(Color baseColor, Color emission, float smoothness = .68f, float metallic = .18f)
        {
            var mat = Surface(baseColor);
            mat.SetFloat("_Metallic", metallic);
            mat.SetFloat("_Smoothness", smoothness);
            mat.SetColor("_EmissionColor", emission);
            mat.EnableKeyword("_EMISSION");
            return mat;
        }

        private GameObject CreateHeroRing()
        {
            if (!heroRingMaterial)
            {
                heroRingMaterial = new Material(tracerShader);
                heroRingMaterial.color = new Color(.38f, .92f, .86f, .46f);
            }
            var go = new GameObject("Тактическое кольцо", typeof(MeshFilter), typeof(MeshRenderer));
            go.transform.SetParent(world.transform, false);
            go.GetComponent<MeshFilter>().sharedMesh = ringMesh;
            var mr = go.GetComponent<MeshRenderer>();
            mr.sharedMaterial = heroRingMaterial;
            mr.shadowCastingMode = ShadowCastingMode.Off;
            mr.receiveShadows = false;
            go.transform.localScale = Vector3.one * .78f;
            return go;
        }

        private void UpdateHeroRing()
        {
            if (!hero || run == null) return;
            if (!heroRing) heroRing = CreateHeroRing();
            heroRing.transform.position = Point(run.Position) + Vector3.up * .06f;
            float pulse = 1f + Mathf.Sin(Time.time * 5.2f) * .05f;
            bool boosted = run.VehicleRemaining > 0f;
            bool lowHp = run.Loadout.Health <= run.Loadout.Stats.health * .25f;
            heroRing.transform.localScale = Vector3.one * ((boosted ? 1.05f : .78f) * pulse);
            if (heroRingMaterial)
            {
                heroRingMaterial.color = lowHp
                    ? new Color(1f, .32f, .40f, .55f + Mathf.Sin(Time.time * 12f) * .20f)
                    : boosted
                        ? new Color(1f, .78f, .32f, .65f)
                        : new Color(.36f, .91f, .85f, .42f);
            }
        }

        private void SpawnBurst(Vector3 position, Color color, float startScale, float endScale, float duration, bool flatRing = true)
        {
            if (!world) return;
            BurstEffect slot;
            if (bursts.Count < 24)
            {
                var go = new GameObject("Эффект", typeof(MeshFilter), typeof(MeshRenderer));
                go.transform.SetParent(world.transform, false);
                var mat = new Material(tracerShader);
                var mr = go.GetComponent<MeshRenderer>();
                mr.sharedMaterial = mat;
                mr.shadowCastingMode = ShadowCastingMode.Off;
                mr.receiveShadows = false;
                slot = new BurstEffect { root = go, renderer = mr, material = mat };
                bursts.Add(slot);
            }
            else
            {
                slot = bursts[burstCursor];
                burstCursor = (burstCursor + 1) % bursts.Count;
            }
            if (!slot.root) return;
            slot.flatRing = flatRing;
            slot.root.GetComponent<MeshFilter>().sharedMesh = flatRing ? ringMesh : crystalMesh;
            slot.root.transform.position = position;
            slot.root.transform.rotation = flatRing ? Quaternion.identity : Quaternion.Euler(0, UnityEngine.Random.Range(0f, 360f), 0);
            slot.root.transform.localScale = Vector3.one * startScale;
            slot.started = Time.time;
            slot.duration = Mathf.Max(.04f, duration);
            slot.startScale = startScale;
            slot.endScale = endScale;
            slot.baseColor = color;
            slot.material.color = color;
            slot.root.SetActive(true);
        }

        private void UpdateBursts()
        {
            float now = Time.time;
            for (int i = 0; i < bursts.Count; i++)
            {
                var b = bursts[i];
                if (!b.root || !b.root.activeSelf) continue;
                float t = (now - b.started) / b.duration;
                if (t >= 1f)
                {
                    b.root.SetActive(false);
                    continue;
                }
                float eased = 1f - (1f - t) * (1f - t);
                float scale = Mathf.Lerp(b.startScale, b.endScale, eased);
                b.root.transform.localScale = b.flatRing ? new Vector3(scale, 1f, scale) : Vector3.one * scale;
                Color c = b.baseColor;
                c.a = b.baseColor.a * (1f - eased);
                b.material.color = c;
            }
        }

        private void ClearBursts()
        {
            for (int i = 0; i < bursts.Count; i++)
                if (bursts[i].material) Destroy(bursts[i].material);
            bursts.Clear();
            burstCursor = 0;
            heroRing = null;
            if (bossFillMesh) Destroy(bossFillMesh);
            bossFillMesh = null;
            bossFillObject = null;
        }

        private void UpdateBossDangerFill(Actor boss, bool refreshVertices, float remaining)
        {
            if (boss == null || !boss.TelegraphActive)
            {
                if (bossFillObject) bossFillObject.SetActive(false);
                return;
            }
            if (!bossFillObject)
            {
                if (!bossFillMaterial) bossFillMaterial = new Material(tracerShader);
                bossFillMesh = new Mesh { name = "ONE MORE Boss Fill" };
                bossFillObject = new GameObject("Заливка зоны босса", typeof(MeshFilter), typeof(MeshRenderer));
                bossFillObject.transform.SetParent(world.transform, false);
                bossFillObject.GetComponent<MeshFilter>().sharedMesh = bossFillMesh;
                var mr = bossFillObject.GetComponent<MeshRenderer>();
                mr.sharedMaterial = bossFillMaterial;
                mr.shadowCastingMode = ShadowCastingMode.Off;
                mr.receiveShadows = false;
            }
            bossFillObject.SetActive(true);
            if (refreshVertices || bossFillMesh.vertexCount == 0)
                RebuildBossFillMesh(boss.Telegraph);
            float progress = 1f - remaining;
            float pulse = .5f + .5f * Mathf.Sin(Time.time * (10f + progress * 14f));
            bossFillMaterial.color = new Color(1f, .20f, .14f, Mathf.Lerp(.14f, .34f, progress) + pulse * .07f);
        }

        private void RebuildBossFillMesh(BossTelegraph telegraph)
        {
            var verts = new List<Vector3>(68);
            var tris = new List<int>(192);
            if (telegraph.shape == BossAttackShape.Ring)
            {
                int count = telegraph.PointCount(0);
                for (int i = 0; i < count; i++)
                {
                    verts.Add(Point(telegraph.Point(0, i)) + Vector3.up * .09f);
                    verts.Add(Point(telegraph.Point(1, i)) + Vector3.up * .09f);
                }
                for (int i = 0; i < count; i++)
                {
                    int n = (i + 1) % count;
                    int o0 = i * 2, i0 = i * 2 + 1, o1 = n * 2, i1 = n * 2 + 1;
                    tris.Add(o0); tris.Add(o1); tris.Add(i0);
                    tris.Add(i0); tris.Add(o1); tris.Add(i1);
                }
            }
            else if (telegraph.shape == BossAttackShape.Corridor)
            {
                for (int i = 0; i < 4; i++)
                    verts.Add(Point(telegraph.Point(0, i)) + Vector3.up * .09f);
                tris.Add(0); tris.Add(2); tris.Add(1);
                tris.Add(0); tris.Add(3); tris.Add(2);
            }
            else
            {
                int count = telegraph.PointCount(0);
                verts.Add(Point(telegraph.Center) + Vector3.up * .09f);
                for (int i = 0; i < count; i++)
                    verts.Add(Point(telegraph.Point(0, i)) + Vector3.up * .09f);
                for (int i = 0; i < count; i++)
                {
                    int next = i + 1 == count ? 1 : i + 2;
                    tris.Add(0); tris.Add(next); tris.Add(i + 1);
                }
            }
            bossFillMesh.Clear();
            bossFillMesh.SetVertices(verts);
            bossFillMesh.SetTriangles(tris, 0);
            bossFillMesh.RecalculateNormals();
        }

        private void UpdatePostFeedback()
        {
            if (hurtFlash > 0f) hurtFlash = Mathf.Max(0f, hurtFlash - Time.deltaTime * 2.8f);
            if (shakeMagnitude > 0f) shakeMagnitude = Mathf.Max(0f, shakeMagnitude - Time.deltaTime * 3.5f);
            if (postVignette && postVignette.active)
            {
                bool lowHp = run != null && run.Loadout.Health <= run.Loadout.Stats.health * .25f;
                float danger = Mathf.Max(hurtFlash, lowHp ? .35f + Mathf.Sin(Time.time * 6f) * .12f : 0f);
                postVignette.intensity.value = Mathf.Lerp(.22f, .44f, danger);
                postVignette.color.value = Color.Lerp(new Color(.03f, .05f, .09f), new Color(.65f, .07f, .10f), danger);
            }
            if (damageOverlay)
            {
                float alpha = hurtFlash * .36f;
                if (damageOverlay.color.a != alpha)
                    damageOverlay.color = new Color(.92f, .14f, .20f, alpha);
            }
        }

        private void AddShake(float amount) => shakeMagnitude = Mathf.Clamp(shakeMagnitude + amount, 0f, .55f);

        private void InitSfx()
        {
            sfxSource = gameObject.AddComponent<AudioSource>();
            sfxSource.playOnAwake = false;
            sfxSource.spatialBlend = 0f;
            sfxShot = SynthTone("sfx-shot", .075f, 880f, 240f, .22f, true);
            sfxPickup = SynthTone("sfx-pickup", .09f, 740f, 1280f, .20f, false);
            sfxCell = SynthTone("sfx-cell", .18f, 520f, 1040f, .28f, false);
            sfxKill = SynthTone("sfx-kill", .11f, 320f, 110f, .24f, true);
            sfxHurt = SynthTone("sfx-hurt", .16f, 190f, 72f, .34f, true);
            sfxLevel = SynthTone("sfx-level", .24f, 440f, 1320f, .26f, false);
            sfxBoss = SynthTone("sfx-boss", .28f, 160f, 90f, .34f, true);
        }

        private void PlaySfx(AudioClip clip, float volume = 1f, float pitch = 1f)
        {
            if (!sfxEnabled || !sfxSource || !clip) return;
            sfxSource.pitch = pitch;
            sfxSource.PlayOneShot(clip, volume);
        }

        private static AudioClip SynthTone(string name, float duration, float fStart, float fEnd, float gain, bool noise)
        {
            const int rate = 22050;
            int count = Mathf.Max(256, Mathf.RoundToInt(duration * rate));
            var samples = new float[count];
            float phase = 0f;
            uint rng = (uint)name.GetHashCode() | 1u;
            for (int i = 0; i < count; i++)
            {
                float t = (float)i / count;
                float freq = Mathf.Lerp(fStart, fEnd, t);
                phase += 2f * Mathf.PI * freq / rate;
                float env = Mathf.Min(1f, t * 28f) * (1f - t) * (1f - t);
                float wave = Mathf.Sin(phase);
                if (noise)
                {
                    rng ^= rng << 13; rng ^= rng >> 17; rng ^= rng << 5;
                    float n = (rng / (float)uint.MaxValue) * 2f - 1f;
                    wave = wave * .65f + n * .35f;
                }
                samples[i] = wave * env * gain;
            }
            var clip = AudioClip.Create(name, count, 1, rate, false);
            clip.SetData(samples, 0);
            return clip;
        }

        private static Mesh CreateCrystalMesh()
        {
            var mesh = new Mesh { name = "ONE MORE Crystal" };
            mesh.vertices = new[]
            {
                new Vector3(0f, .62f, 0f),
                new Vector3(.34f, 0f, 0f),
                new Vector3(0f, 0f, .34f),
                new Vector3(-.34f, 0f, 0f),
                new Vector3(0f, 0f, -.34f),
                new Vector3(0f, -.62f, 0f)
            };
            mesh.triangles = new[]
            {
                0, 2, 1, 0, 3, 2, 0, 4, 3, 0, 1, 4,
                5, 1, 2, 5, 2, 3, 5, 3, 4, 5, 4, 1
            };
            mesh.RecalculateNormals();
            return mesh;
        }

        private static Mesh CreateRingMesh(float inner, float outer, int segments)
        {
            var mesh = new Mesh { name = "ONE MORE Ring" };
            var verts = new Vector3[segments * 2];
            var tris = new int[segments * 6];
            for (int i = 0; i < segments; i++)
            {
                float a = 2f * Mathf.PI * i / segments;
                float c = Mathf.Cos(a), s = Mathf.Sin(a);
                verts[i * 2] = new Vector3(c * outer, 0f, s * outer);
                verts[i * 2 + 1] = new Vector3(c * inner, 0f, s * inner);
                int next = (i + 1) % segments;
                int t = i * 6;
                tris[t] = i * 2; tris[t + 1] = next * 2; tris[t + 2] = i * 2 + 1;
                tris[t + 3] = i * 2 + 1; tris[t + 4] = next * 2; tris[t + 5] = next * 2 + 1;
            }
            mesh.vertices = verts;
            mesh.triangles = tris;
            mesh.RecalculateNormals();
            return mesh;
        }

        private void DisposeVisuals()
        {
            ClearBursts();
            if (crystalMesh) Destroy(crystalMesh);
            if (ringMesh) Destroy(ringMesh);
            if (cellMaterial) Destroy(cellMaterial);
            if (cellFrameMaterial) Destroy(cellFrameMaterial);
            if (xpMaterial) Destroy(xpMaterial);
            if (bossFillMaterial) Destroy(bossFillMaterial);
            if (heroRingMaterial) Destroy(heroRingMaterial);
            if (postProfile) Destroy(postProfile);
            if (sfxShot) Destroy(sfxShot);
            if (sfxPickup) Destroy(sfxPickup);
            if (sfxCell) Destroy(sfxCell);
            if (sfxKill) Destroy(sfxKill);
            if (sfxHurt) Destroy(sfxHurt);
            if (sfxLevel) Destroy(sfxLevel);
            if (sfxBoss) Destroy(sfxBoss);
        }
    }
}
