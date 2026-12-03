using System;
using System.Collections.Generic;
using System.IO;
using OneMore.Core;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;
using FieldPoint = System.Numerics.Vector2;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame : MonoBehaviour
    {
        private static readonly Color Ink = new Color(.065f, .09f, .12f, .97f);
        private static readonly Color Brass = new Color(.63f, .31f, .18f, 1f);
        private static readonly Color Type = new Color(.98f, .93f, .85f);
        private static readonly string[] Vehicles = { "buggy", "hovercraft", "tank", "mech" };
        private static readonly string[] Models = { "enemy", "enemy_fast", "enemy_armored", "boss_overlord", "boss_crystal", "boss_inferno", "crate" };
        private static readonly string[] GateNames = { "E", "D", "C", "B", "A", "S", "SS" };

        [SerializeField] private Shader surfaceShader;
        [SerializeField] private Shader tracerShader;

        private readonly Dictionary<int, GameObject> visibleActors = new Dictionary<int, GameObject>();
        private readonly HashSet<int> visibleIds = new HashSet<int>();
        private readonly List<int> removedIds = new List<int>();
        private Catalog catalog;
        private Profile profile;
        private RunSimulation run;
        private GameObject world;
        private GameObject hero;
        private Animation motion;
        private Camera view;
        private Light sun;
        private AudioSource music;
        private Canvas canvas;
        private RectTransform page;
        private Text hud;
        private Text notice;
        private Font font;
        private string profilePath;
        private int biome;
        private RunMode selectedMode;
        private string lastResult = "";
        private bool hasOfferPage;
        private bool fusionPage;
        private bool suspended;
        private float hudElapsed;
        private float stanceScale = 1f;
        private float noticeUntil;
        private float stickRadius = .12f;
        private FieldPoint stickOrigin;
        private int fingerId = -1;
        private string clipName = "";

        private void Awake()
        {
            Screen.orientation = ScreenOrientation.Portrait;
            Application.targetFrameRate = PlayerPrefs.GetInt("fps", 60);
            font = Resources.Load<Font>("OneMore/Imported/Exo2") ?? Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");
            InitInterface();
            var source = Resources.Load<TextAsset>("OneMore/catalog");
            if (source != null)
            {
                try { catalog = JsonUtility.FromJson<Catalog>(source.text); }
                catch (ArgumentException) { }
            }
            if (catalog == null || !catalog.IsPlayable() || !surfaceShader || !tracerShader)
            {
                NewPage(true);
                Header("ONE MORE\nНЕПОЛНАЯ СБОРКА ИГРЫ");
                enabled = false;
                return;
            }
            profilePath = Path.Combine(Application.persistentDataPath, "records.cfg");
            profile = Profile.Load(profilePath, catalog);
            InitWorld();
            music = gameObject.AddComponent<AudioSource>();
            music.clip = Resources.Load<AudioClip>("OneMore/Imported/vega-signal");
            music.loop = true;
            music.volume = PlayerPrefs.GetFloat("music-volume", .7f) * .5f;
            if (PlayerPrefs.GetInt("music-on") != 0 && music.clip != null) music.Play();
            ShowMenu();
            if (hero) Debug.Log("ONEMORE_MENU_READY");
        }

        private void InitInterface()
        {
            var root = new GameObject("Интерфейс", typeof(Canvas), typeof(CanvasScaler), typeof(GraphicRaycaster));
            canvas = root.GetComponent<Canvas>();
            canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            var scaler = root.GetComponent<CanvasScaler>();
            scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            scaler.referenceResolution = new Vector2(720, 1280);
            scaler.screenMatchMode = CanvasScaler.ScreenMatchMode.MatchWidthOrHeight;
            scaler.matchWidthOrHeight = .2f;
            if (EventSystem.current == null)
                new GameObject("Ввод", typeof(EventSystem), typeof(StandaloneInputModule));
        }

        private void InitWorld()
        {
            view = new GameObject("Камера", typeof(Camera), typeof(AudioListener)).GetComponent<Camera>();
            view.orthographic = true;
            view.orthographicSize = 9.8f;
            view.clearFlags = CameraClearFlags.SolidColor;
            view.backgroundColor = new Color(.081f, .12f, .16f);
            sun = new GameObject("Солнце", typeof(Light)).GetComponent<Light>();
            sun.type = LightType.Directional;
            sun.shadows = LightShadows.Soft;
            sun.intensity = 1.12f;
            sun.transform.rotation = Quaternion.Euler(43, -37, 0);
            RenderSettings.ambientLight = new Color(.54f, .56f, .61f);
        }

        private void ShowMenu()
        {
            run = null;
            ClearWorld();
            var modelSpec = catalog.heroes[profile.Selected];
            hero = Model(modelSpec.model, Vector3.zero);
            WorldEnvironment(0, false);
            view.orthographicSize = 3.9f;
            view.transform.position = new Vector3(3.2f, 2.8f, -9f);
            view.transform.LookAt(new Vector3(0, -.2f, 0));
            Play("Idle");
            NewPage(false);
            Header("ONE MORE");
            Label("РЕКОРД " + profile.Best + "  ·  КРЕДИТЫ " + profile.Credits + "\n" + lastResult, 135, 85, 23);
            Label(modelSpec.name, 540, 43, 26);
            Button("ИГРАТЬ", 598, () => StartRun(selectedMode), true);
            Button(selectedMode == RunMode.Endless ? "РЕЖИМ  ·  БЕСКОНЕЧНЫЙ" : "РЕЖИМ  ·  60 СЕКУНД", 670, () =>
            {
                selectedMode = selectedMode == RunMode.Endless ? RunMode.Sprint : RunMode.Endless;
                ShowMenu();
            });
            Button("КАРТА  ·  " + catalog.biomes[biome].name, 742, () => { biome = (biome + 1) % catalog.biomes.Length; ShowMenu(); });
            Button("КОЛЛЕКЦИЯ ГЕРОЕВ", 814, () => ShowHeroes(0));
            Button("ПРОБУЖДЕНИЕ", 886, ShowAwakening);
            Button("ВРАТА", 958, ShowGates);
            Button("НАСТРОЙКИ", 1030, ShowSettings);
        }

        private void ShowHeroes(int start)
        {
            NewPage(true);
            Header("КОЛЛЕКЦИЯ");
            for (int i = start; i < Math.Min(start + 5, catalog.heroes.Length); i++)
            {
                var entry = catalog.heroes[i];
                string state = profile.Owned.Contains(i) ? i == profile.Selected ? " · ВЫБРАН" : "" : " · " + entry.cost + " КР.";
                Button(entry.name + state, 216 + (i - start) * 81, () => Select(entry, start));
            }
            if (catalog.heroes.Length > 5)
                Button(start == 0 ? "ДАЛЬШЕ" : "ПРЕДЫДУЩИЕ", 650, () => ShowHeroes(start == 0 ? 5 : 0));
            Button("НАЗАД", 730, ShowMenu);
        }

        private void Select(HeroSpec entry, int pageIndex)
        {
            int before = profile.Selected;
            profile.Selected = entry.id;
            if (profile.Owned.Contains(entry.id))
            {
                if (!Save()) profile.Selected = before;
            }
            else
            {
                profile.Owned.Add(entry.id);
                if (!profile.TrySpend(entry.cost, Save))
                {
                    profile.Owned.Remove(entry.id);
                    profile.Selected = before;
                }
            }
            ShowHeroes(pageIndex);
        }

        private void ShowAwakening()
        {
            NewPage(true);
            Header("ПРОБУЖДЕНИЕ");
            Label("УРОВЕНЬ " + profile.HunterLevel + "  ·  ОЧКИ " + profile.Points + "\nОПЫТ " +
                profile.HunterXp + " / " + profile.HunterLevel * 100, 145, 90, 25);
            string[] attributes = { "СИЛА", "ЖИВУЧЕСТЬ", "ЛОВКОСТЬ", "ЧУТЬЁ", "БРОНЯ" };
            for (int i = 0; i < attributes.Length; i++)
            {
                int stat = i;
                Button(attributes[i] + "  ·  " + profile.Stats[i] + "  +", 247 + i * 75, () =>
                {
                    if (profile.Points <= 0 || profile.Stats[stat] >= 3000) return;
                    profile.Stats[stat]++;
                    profile.Points--;
                    if (!Save())
                    {
                        profile.Stats[stat]--;
                        profile.Points++;
                    }
                    ShowAwakening();
                });
            }
            Button("СИСТЕМНЫЕ ЗАДАНИЯ", 665, ShowQuests);
            Button("НАЗАД", 740, ShowMenu);
        }

        private void ShowQuests()
        {
            NewPage(true);
            Header("СИСТЕМНЫЕ ЗАДАНИЯ");
            string[] names = { "ПОБЕДИТЬ ВРАГОВ", "ЗАВЕРШИТЬ ЗАБЕГИ", "НАБРАТЬ ОЧКИ" };
            for (int i = 0; i < names.Length; i++)
            {
                int quest = i;
                long progress = profile.QuestProgress[i];
                long target = profile.QuestTarget(i);
                long tier = profile.QuestTiers[i] + 1;
                var button = Button(names[i] + "  ·  " + Math.Min(progress,target) + " / " + target +
                    "\n+" + 100 * tier + " ОПЫТА  ·  +" + 50 * tier + " КР.", 212 + i * 95, () =>
                    {
                        profile.TryClaimQuest(quest, Save);
                        ShowQuests();
                    });
                button.interactable = progress >= target && tier <= 1000;
            }
            Button("НАЗАД", 530, ShowAwakening);
        }

        private void ShowGates()
        {
            NewPage(true);
            Header("ВРАТА");
            for (int i = 0; i < catalog.gateLevels.Length; i++)
            {
                int rank = i;
                var button = Button("РАНГ " + GateNames[i] + "  ·  УРОВЕНЬ " + catalog.gateLevels[i] +
                    "  ·  ПОБЕДЫ " + profile.GateWins[i], 180 + i * 72, () => StartRun(RunMode.Gate, rank));
                button.interactable = profile.HunterLevel >= catalog.gateLevels[i];
            }
            Button("НАЗАД", 711, ShowMenu);
        }

        private void ShowSettings()
        {
            NewPage(true);
            Header("НАСТРОЙКИ");
            Button("ЛИМИТ КАДРОВ  ·  " + Application.targetFrameRate, 205, () =>
            {
                int[] limits = { 30, 60, 90, 120, 144 };
                int index = Array.IndexOf(limits, Application.targetFrameRate);
                Application.targetFrameRate = limits[(index + 1) % limits.Length];
                PlayerPrefs.SetInt("fps", Application.targetFrameRate);
                PlayerPrefs.Save();
                ShowSettings();
            });
            var audio = Button(music.isPlaying ? "ОСТАНОВИТЬ СИГНАЛ ВЕГИ" : "▶  СИГНАЛ ВЕГИ", 287, () =>
            {
                if (music.isPlaying) music.Stop();
                else music.Play();
                PlayerPrefs.SetInt("music-on", music.isPlaying ? 1 : 0);
                PlayerPrefs.Save();
                ShowSettings();
            });
            audio.interactable = music.clip != null;
            if (AndroidProfileDocuments.Available)
                Button("СОХРАНЕНИЯ", 395, () => ShowProfileTransfer());
            Button("НАЗАД", 477, ShowMenu);
        }

        private void StartRun(RunMode mode, int gate = 0)
        {
            ClearWorld();
            run = new RunSimulation(catalog, profile, mode, biome, Environment.TickCount, gate);
            run.Fired += DrawShot;
            run.CellCollected += id => ShowNotice("ЯЧЕЙКА · " + catalog.Recipe(id).name + " · РАНГ " + run.Loadout.Rank(id));
            WorldEnvironment(biome, true);
            hero = Model(run.Hero.model, Point(FieldPoint.Zero));
            if (!hero)
            {
                lastResult = "Нет модели " + run.Hero.model;
                ShowMenu();
                return;
            }
            stanceScale = 1f;
            Play("Idle");
            view.orthographicSize = 10.25f;
            Follow(true);
            ShowCombat();
        }

        private void ShowCombat()
        {
            fingerId = -1;
            hasOfferPage = false;
            fusionPage = false;
            NewPage(false);
            hud = Label("", 13, 135, 23);
            notice = Label("", 150, 70, 18);
            BottomButton("СИНТЕЗ", ShowFusion, 20, 200);
            BottomButton("ПАУЗА", Pause, 234, 200);
            BuildStick();
            RefreshHud();
        }

        private void ShowFusion()
        {
            run.Paused = true;
            fusionPage = true;
            DrawRecipes(0, "");
        }

        private void DrawRecipes(int start, string message)
        {
            NewPage(true);
            Header("СИНТЕЗ");
            Label("КРЕДИТЫ " + profile.Credits + "\n" + message, 150, 72, 22);
            for (int i = start; i < Math.Min(start + 5, catalog.recipes.Length); i++)
            {
                var recipe = catalog.recipes[i];
                string components = string.Join(" + ", Array.ConvertAll(recipe.ingredients, id => catalog.abilities[id].name));
                Button(recipe.name + " · " + recipe.cost + " КР.\n" + components, 231 + (i - start) * 77, () =>
                {
                    bool bought = run.Loadout.Buy(recipe.id, profile, Save);
                    DrawRecipes(start, bought ? "РАНГ " + run.Loadout.Rank(recipe.id) : "НУЖНЫ КОМПОНЕНТЫ И КРЕДИТЫ");
                });
            }
            Button(start == 0 ? "ДАЛЬШЕ" : "ПРЕДЫДУЩИЕ", 650, () => DrawRecipes(start == 0 ? 5 : 0, ""));
            Button("В БОЙ", 725, Resume);
        }

        private void Pause()
        {
            run.Paused = true;
            NewPage(true);
            Header("ПАУЗА");
            Button("ПРОДОЛЖИТЬ", 350, Resume, true);
            Button("В АНГАР", 430, ShowMenu);
        }

        private void Resume()
        {
            run.Paused = false;
            ShowCombat();
        }

        private void ShowOffers()
        {
            hasOfferPage = true;
            NewPage(true);
            Header("ПОВЫШЕНИЕ УРОВНЯ");
            for (int slot = 0; slot < run.Offers.Count; slot++)
            {
                int choice = slot;
                var offer = catalog.abilities[run.Offers[slot]];
                Button(offer.name + "\n" + offer.description, 360 + slot * 90, () => { run.Choose(choice); ShowCombat(); });
            }
        }

        private void Update()
        {
            if (suspended) return;
            PollProfileTransfer();
            if (run == null || !hero) return;
            if (Input.GetKeyDown(KeyCode.Escape))
            {
                if (run.Choosing) return;
                if (run.Paused || fusionPage) Resume();
                else Pause();
            }
            FieldPoint direction = run.Paused || run.Choosing ? FieldPoint.Zero : Direction();
            if (stick != null)
            {
                stick.gameObject.SetActive(fingerId >= 0 && !run.Paused && !run.Choosing);
                if (stick.gameObject.activeSelf)
                    PlaceStick(direction);
            }
            run.Step(Time.deltaTime, direction);
            if (run.Finished)
            {
                run.RecordResult(profile);
                bool saved = Save();
                lastResult = (run.Cleared ? "ВРАТА ПРОЙДЕНЫ" : "ПОСЛЕДНИЙ ЗАБЕГ") + "  " + run.Score +
                    (saved ? "" : "\nПРОФИЛЬ НЕ СОХРАНЁН");
                ShowMenu();
                return;
            }
            if (run.Choosing && !hasOfferPage)
                ShowOffers();
            stanceScale = Mathf.Lerp(stanceScale, RunSimulation.Growth(run.Level), 1f - Mathf.Exp(-3.2f * Time.deltaTime));
            hero.transform.position = Point(run.Position);
            hero.transform.localScale = Vector3.one * stanceScale;
            if (direction.LengthSquared() > .01f)
            {
                Quaternion rotation = Quaternion.LookRotation(new Vector3(direction.X, 0, direction.Y));
                hero.transform.rotation = Quaternion.Slerp(hero.transform.rotation, rotation, 1f - Mathf.Exp(-12f * Time.deltaTime));
            }
            Play(direction.LengthSquared() > .01f ? "Run" : "Idle");
            Follow();
            SyncActors();
            FadeTrails();
            if ((hudElapsed += Time.deltaTime) >= .1f)
            {
                hudElapsed = 0;
                RefreshHud();
            }
        }

        private void OnApplicationPause(bool paused)
        {
            suspended = paused;
            fingerId = -1;
            if (paused && stick != null) stick.gameObject.SetActive(false);
        }

        private FieldPoint Direction()
        {
            if (Input.touchCount == 0)
            {
                fingerId = -1;
                return new FieldPoint(
                    (Input.GetKey(KeyCode.RightArrow) || Input.GetKey(KeyCode.D) ? 1f : 0f) -
                        (Input.GetKey(KeyCode.LeftArrow) || Input.GetKey(KeyCode.A) ? 1f : 0f),
                    (Input.GetKey(KeyCode.UpArrow) || Input.GetKey(KeyCode.W) ? 1f : 0f) -
                        (Input.GetKey(KeyCode.DownArrow) || Input.GetKey(KeyCode.S) ? 1f : 0f));
            }
            for (int i = 0; i < Input.touchCount; i++)
            {
                var touch = Input.GetTouch(i);
                var cursor = new FieldPoint(touch.position.x / Screen.width, touch.position.y / Screen.width);
                if (touch.phase == TouchPhase.Began && fingerId < 0 && touch.position.y > Screen.height * .14f
                    && (EventSystem.current == null || !EventSystem.current.IsPointerOverGameObject(touch.fingerId)))
                {
                    fingerId = touch.fingerId;
                    stickOrigin = cursor;
                }
                if (touch.fingerId != fingerId) continue;
                if (touch.phase == TouchPhase.Canceled || touch.phase == TouchPhase.Ended)
                {
                    fingerId = -1;
                    return FieldPoint.Zero;
                }
                FieldPoint motion = (cursor - stickOrigin) / stickRadius;
                return motion.LengthSquared() < .0064f ? FieldPoint.Zero : motion;
            }
            fingerId = -1;
            return FieldPoint.Zero;
        }

        private RectTransform stick;
        private RectTransform knob;
        private Texture2D stickArt;

        private void BuildStick()
        {
            if (!stickArt)
            {
                const int size = 96;
                stickArt = new Texture2D(size, size, TextureFormat.RGBA32, false);
                var colors = new Color[size * size];
                for (int y = 0; y < size; y++)
                    for (int x = 0; x < size; x++)
                    {
                        Vector2 axis = new Vector2((x + .5f) / size - .5f, (y + .5f) / size - .5f);
                        float radius = axis.magnitude * 2f;
                        float alpha = 1f - Mathf.SmoothStep(0f,1f,Mathf.InverseLerp(.93f,1f,radius));
                        colors[y * size + x] = new Color(.32f,.42f,.51f,alpha);
                    }
                stickArt.SetPixels(colors);
                stickArt.Apply(false, true);
            }
            stick = TouchDisc("Джойстик", page, 176, .48f);
            knob = TouchDisc("Кнопка джойстика", stick, 70, .83f);
            stick.gameObject.SetActive(false);
        }

        private RectTransform TouchDisc(string label, RectTransform parent, float size, float opacity)
        {
            var image = new GameObject(label, typeof(RectTransform), typeof(RawImage)).GetComponent<RawImage>();
            image.texture = stickArt;
            image.color = new Color(1,1,1,opacity);
            image.raycastTarget = false;
            var rect = image.rectTransform;
            rect.SetParent(parent,false);
            rect.anchorMin = rect.anchorMax = new Vector2(.5f,.5f);
            rect.sizeDelta = new Vector2(size,size);
            return rect;
        }

        private void PlaceStick(FieldPoint direction)
        {
            var point = new Vector2(stickOrigin.X * Screen.width,stickOrigin.Y * Screen.width);
            if (RectTransformUtility.ScreenPointToLocalPointInRectangle(page,point,null,out Vector2 local))
                stick.anchoredPosition = local;
            knob.anchoredPosition = Vector2.ClampMagnitude(new Vector2(direction.X,direction.Y),1f) * 55f;
        }

        private void Follow(bool instant = false)
        {
            Vector3 focus = hero.transform.position;
            Vector3 goal = focus + new Vector3(0, 16, -18);
            view.transform.position = instant ? goal : Vector3.Lerp(view.transform.position, goal, 1f - Mathf.Exp(-10f * Time.deltaTime));
            view.transform.LookAt(focus);
        }

        private void SyncActors()
        {
            visibleIds.Clear();
            foreach (Actor actor in run.Enemies) Sync(actor);
            foreach (Actor actor in run.Items) Sync(actor);
            removedIds.Clear();
            foreach (var actor in visibleActors)
                if (!visibleIds.Contains(actor.Key))
                {
                    Destroy(actor.Value);
                    removedIds.Add(actor.Key);
                }
            foreach (int id in removedIds) visibleActors.Remove(id);
        }

        private void Sync(Actor actor)
        {
            if ((actor.Position - run.Position).LengthSquared() > 900) return;
            Vector3 location = Point(actor.Position);
            visibleIds.Add(actor.Id);
            if (!visibleActors.TryGetValue(actor.Id, out GameObject viewActor))
            {
                int kind = (int)actor.Kind;
                if (kind < Models.Length)
                    viewActor = Model(Models[kind], location);
                else if (actor.Kind == ActorKind.Vehicle)
                    viewActor = Model(Vehicles[actor.Variant], location);
                else
                    viewActor = Pickup(actor.Kind, location);
                if (viewActor == null) return;
                visibleActors.Add(actor.Id, viewActor);
            }
            viewActor.transform.position = location + (actor.Kind == ActorKind.FusionCell ? Vector3.up * (.55f + Mathf.Sin(Time.time * 4) * .09f) : Vector3.zero);
            if (actor.Kind == ActorKind.FusionCell || actor.Kind == ActorKind.Experience)
                viewActor.transform.Rotate(0, Time.deltaTime * 110f, 0);
            else if (actor.Kind <= ActorKind.Inferno)
            {
                Vector3 look = hero.transform.position - location;
                look.y = 0;
                if (look.sqrMagnitude > .01f) viewActor.transform.rotation = Quaternion.LookRotation(look);
            }
        }

        private void DrawShot(FieldPoint from, FieldPoint to, int style)
        {
            var origin = Point(from) + Vector3.up;
            var receiver = Point(to) + Vector3.up * .45f;
            ShotSpec spec = catalog.Shot(style);
            Color core = Html(spec.core,Type);
            Color halo = Html(spec.halo,Brass);
            float width = .04f * spec.recoil;
            DrawLine(origin, receiver, halo, width * 2.2f);
            DrawLine(origin, receiver, core, width);
            Vector3 cross = Vector3.Cross((receiver - origin).normalized,Vector3.up);
            switch (spec.shape)
            {
                case 1:
                    DrawLine(origin + cross * .13f, receiver, core, width * .59f);
                    break;
                case 2:
                    DrawLine(origin, receiver + cross * .55f, halo, width * .66f);
                    DrawLine(origin, receiver - cross * .55f, halo, width * .66f);
                    break;
                case 3:
                    for (int ray = 0; ray < 4; ray++)
                        DrawLine(receiver, receiver + Quaternion.Euler(0,ray * 90f,0) * Vector3.forward * .9f, halo, width * .62f);
                    break;
                case 4:
                    DrawLine(origin + Vector3.up * .24f, receiver - cross * .30f, halo, width * .57f);
                    DrawLine(origin - Vector3.up * .21f, receiver + cross * .30f, core, width * .57f);
                    break;
                case 5:
                    for (int ray = -2; ray <= 2; ray++)
                        DrawLine(origin, receiver + cross * (ray * .18f), ray % 2 == 0 ? core : halo, width * .50f);
                    break;
            }
        }

        private readonly List<LineRenderer> trails = new List<LineRenderer>();
        private readonly List<float> trailExpiry = new List<float>();
        private int trailCursor;

        private void DrawLine(Vector3 origin, Vector3 receiver, Color tint, float width)
        {
            if (trails.Count < 32)
            {
                var trail = new GameObject("Выстрел", typeof(LineRenderer)).GetComponent<LineRenderer>();
                trail.transform.SetParent(world.transform);
                trail.sharedMaterial = ShotMaterial();
                trail.positionCount = 2;
                trails.Add(trail);
                trailExpiry.Add(0);
            }
            LineRenderer line = trails[trailCursor];
            line.enabled = true;
            line.SetPosition(0,origin);
            line.SetPosition(1,receiver);
            line.startColor = tint;
            line.endColor = new Color(tint.r,tint.g,tint.b,.15f);
            line.startWidth = width;
            line.endWidth = width * .27f;
            trailExpiry[trailCursor] = Time.time + .095f;
            trailCursor = (trailCursor + 1) % 32;
        }

        private void FadeTrails()
        {
            for (int i = 0; i < trails.Count; i++)
                if (trails[i].enabled && Time.time > trailExpiry[i])
                    trails[i].enabled = false;
        }

        private Material tracer;
        private Material ShotMaterial()
        {
            if (!tracer) tracer = new Material(tracerShader);
            return tracer;
        }

        private GameObject Pickup(ActorKind kind, Vector3 location)
        {
            var pickup = GameObject.CreatePrimitive(PrimitiveType.Cube);
            pickup.name = kind.ToString();
            pickup.transform.SetParent(world.transform);
            pickup.transform.position = location;
            pickup.transform.localScale = Vector3.one * (kind == ActorKind.FusionCell ? .43f : .16f);
            pickup.transform.rotation = Quaternion.Euler(22, 32, 29);
            Destroy(pickup.GetComponent<Collider>());
            pickup.GetComponent<Renderer>().sharedMaterial = kind == ActorKind.FusionCell ? cellMaterial : xpMaterial;
            return pickup;
        }

        private Material cellMaterial;
        private Material xpMaterial;
        private Material groundMaterial;
        private Mesh groundMesh;
        private void WorldEnvironment(int index, bool arena)
        {
            sun.color = Html(catalog.biomes[index].sun, Type);
            RenderSettings.fog = arena;
            RenderSettings.fogColor = Html(catalog.biomes[index].fog, Color.gray);
            RenderSettings.fogDensity = .009f;
            if (cellMaterial == null) cellMaterial = Surface(new Color(.37f,.89f,1f));
            if (xpMaterial == null) xpMaterial = Surface(new Color(1f,.77f,.28f));
            var floor = new GameObject("Поверхность", typeof(MeshFilter), typeof(MeshRenderer));
            floor.transform.SetParent(world.transform);
            groundMesh = CreateGround(index, arena ? catalog.bounds + 39 : 8, arena ? 144 : 8, arena);
            floor.GetComponent<MeshFilter>().sharedMesh = groundMesh;
            groundMaterial = Surface(arena ? Html(catalog.biomes[index].surface, Color.grey) : new Color(.18f,.18f,.2f));
            var texture = Resources.Load<Texture2D>("OneMore/Imported/ground-" + index);
            if (arena && texture != null)
            {
                groundMaterial.mainTexture = texture;
                groundMaterial.mainTextureScale = new Vector2(46f,46f);
                groundMaterial.color = Color.Lerp(Color.white, groundMaterial.color, .28f);
            }
            floor.GetComponent<MeshRenderer>().sharedMaterial = groundMaterial;
        }

        private Mesh CreateGround(int index, float half, int grid, bool height)
        {
            var vertices = new Vector3[(grid + 1) * (grid + 1)];
            var uv = new Vector2[vertices.Length];
            var indices = new int[grid * grid * 6];
            int offset = 0;
            for (int row = 0; row <= grid; row++)
            {
                for (int col = 0; col <= grid; col++)
                {
                    int i = row * (grid + 1) + col;
                    float x = Mathf.Lerp(-half, half, (float)col / grid);
                    float z = Mathf.Lerp(-half, half, (float)row / grid);
                    vertices[i] = new Vector3(x, height ? TerrainHeight.Sample(index,x,z,catalog.bounds) : -.02f, z);
                    uv[i] = new Vector2((float)col / grid, (float)row / grid);
                    if (row >= grid || col >= grid) continue;
                    int next = i + grid + 1;
                    indices[offset++] = i; indices[offset++] = next; indices[offset++] = i + 1;
                    indices[offset++] = i + 1; indices[offset++] = next; indices[offset++] = next + 1;
                }
            }
            var mesh = new Mesh { name = "ONE MORE Ground", vertices = vertices, uv = uv, triangles = indices };
            mesh.RecalculateNormals();
            return mesh;
        }

        private GameObject Model(string name, Vector3 position)
        {
            var prefab = Resources.Load<GameObject>("OneMore/Models/" + name);
            if (!prefab) return null;
            var model = Instantiate(prefab, position, Quaternion.identity, world.transform);
            if (name == catalog.heroes[profile.Selected].model)
            {
                motion = model.GetComponentInChildren<Animation>();
                clipName = "";
            }
            return model;
        }

        private void Play(string clip)
        {
            if (!motion || clip == clipName || motion[clip] == null) return;
            clipName = clip;
            motion.CrossFade(clip, .13f);
        }

        private Vector3 Point(FieldPoint point)
        {
            return new Vector3(point.X, TerrainHeight.Sample(run.Biome,point.X,point.Y,catalog.bounds), point.Y);
        }

        private void ClearWorld()
        {
            if (world) Destroy(world);
            if (groundMaterial) Destroy(groundMaterial);
            if (groundMesh) Destroy(groundMesh);
            world = new GameObject("Локация ONE MORE");
            motion = null;
            clipName = "";
            visibleActors.Clear();
            trails.Clear();
            trailExpiry.Clear();
            trailCursor = 0;
        }

        private Material Surface(Color color)
        {
            return new Material(surfaceShader) { color = color, enableInstancing = true };
        }

        private static Color Html(string value, Color fallback) => ColorUtility.TryParseHtmlString(value, out Color color) ? color : fallback;
        private bool Save() => profile.TrySave(profilePath, catalog);

        private void ShowNotice(string message)
        {
            if (!notice) return;
            notice.text = message;
            noticeUntil = Time.unscaledTime + 2.7f;
        }

        private void RefreshHud()
        {
            if (!hud) return;
            var loadout = run.Loadout;
            int time = (int)run.Elapsed;
            hud.text = $"ONE MORE  ·  {time / 60:00}:{time % 60:00}  ·  УР. {run.Level}\n" +
                $"ОЧКИ {run.Score}  ·  ОСКОЛКИ {run.Collected}  ·  КОМБО ×{run.Combo}\n" +
                $"ЗДОРОВЬЕ {Mathf.CeilToInt(loadout.Health)} / {loadout.Stats.health:0}  ·  ОПЫТ {run.Experience} / {run.Level * 3}";
            if (notice && Time.unscaledTime > noticeUntil) notice.text = "";
        }

        private void NewPage(bool dark)
        {
            if (page)
            {
                page.gameObject.SetActive(false);
                Destroy(page.gameObject);
            }
            hud = null;
            notice = null;
            stick = null;
            knob = null;
            profileTransferOpen = false;
            page = new GameObject("Панель", typeof(RectTransform), typeof(Image)).GetComponent<RectTransform>();
            page.SetParent(canvas.transform, false);
            Rect safe = Screen.safeArea;
            page.anchorMin = new Vector2(safe.xMin / Screen.width, safe.yMin / Screen.height);
            page.anchorMax = new Vector2(safe.xMax / Screen.width, safe.yMax / Screen.height);
            page.offsetMin = Vector2.zero;
            page.offsetMax = Vector2.zero;
            var background = page.GetComponent<Image>();
            background.color = dark ? Ink : Color.clear;
            background.raycastTarget = dark;
        }

        private void Header(string title) => Label(title, 38, 96, 46);

        private Text Label(string title, float y, float height, int size)
        {
            RectTransform rect = UiRect("Надпись", 25, y, -25, height, false);
            var label = rect.gameObject.AddComponent<Text>();
            label.font = font;
            label.fontSize = size;
            label.alignment = TextAnchor.MiddleCenter;
            label.color = Type;
            label.text = title;
            label.raycastTarget = false;
            return label;
        }

        private Button Button(string title, float y, Action action, bool primary = false)
        {
            return MakeButton(UiRect(title, 32, y, -32, 60, false), title, action, primary);
        }

        private void BottomButton(string title, Action action, float x, float width)
        {
            MakeButton(UiRect(title, x, 20f, width, 60f, true), title, action, false);
        }

        private Button MakeButton(RectTransform rect, string title, Action action, bool primary)
        {
            var button = rect.gameObject.AddComponent<Button>();
            var image = rect.gameObject.AddComponent<Image>();
            image.color = primary ? Brass : Ink;
            button.targetGraphic = image;
            button.onClick.AddListener(() => action());
            var text = new GameObject("Текст", typeof(RectTransform), typeof(Text)).GetComponent<Text>();
            text.rectTransform.SetParent(rect, false);
            text.rectTransform.anchorMin = Vector2.zero;
            text.rectTransform.anchorMax = Vector2.one;
            text.rectTransform.offsetMin = new Vector2(6, 2);
            text.rectTransform.offsetMax = new Vector2(-6, -2);
            text.font = font;
            text.fontSize = 23;
            text.alignment = TextAnchor.MiddleCenter;
            text.color = Type;
            text.text = title;
            text.raycastTarget = false;
            return button;
        }

        private RectTransform UiRect(string title, float x, float y, float width, float height, bool bottom)
        {
            var rect = new GameObject(title, typeof(RectTransform)).GetComponent<RectTransform>();
            rect.SetParent(page, false);
            if (bottom)
            {
                rect.anchorMin = rect.anchorMax = Vector2.zero;
                rect.pivot = Vector2.zero;
                rect.anchoredPosition = new Vector2(x, y);
                rect.sizeDelta = new Vector2(width, height);
            }
            else
            {
                rect.anchorMin = new Vector2(0, 1);
                rect.anchorMax = Vector2.one;
                rect.offsetMin = new Vector2(x, -y - height);
                rect.offsetMax = new Vector2(width, -y);
            }
            return rect;
        }
    }
}
