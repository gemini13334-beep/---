using System;
using System.Collections.Generic;
using System.IO;
using OneMore.Core;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.Rendering;
using UnityEngine.UI;
using FieldPoint = System.Numerics.Vector2;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame : MonoBehaviour
    {
        private static readonly string[] Vehicles = { "buggy", "hovercraft", "tank", "mech" };
        private static readonly string[] Models = { "enemy", "enemy_fast", "enemy_armored", "boss_overlord", "boss_crystal", "boss_inferno", "crate" };
        private static readonly string[] GateNames = { "E", "D", "C", "B", "A", "S", "SS" };

        [SerializeField] private Shader surfaceShader = null;
        [SerializeField] private Shader tracerShader = null;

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
        private Font font;
        private string profilePath;
        private int biome;
        private RunMode selectedMode;
        private string lastResult = "";
        private bool hasOfferPage;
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
            string saveDirectory = Application.persistentDataPath;
#if UNITY_EDITOR
            string testDirectory = Environment.GetEnvironmentVariable("ONE_MORE_PLAYMODE_SAVE_DIR");
            if (!string.IsNullOrEmpty(testDirectory)) saveDirectory = testDirectory;
#endif
            profilePath = Path.Combine(saveDirectory, "records.cfg");
            profile = Profile.Load(profilePath, catalog);
            OpenCheckpointStore();
            InitWorld();
            InitVisuals();
            music = gameObject.AddComponent<AudioSource>();
            music.clip = Resources.Load<AudioClip>("OneMore/Imported/vega-signal");
            music.loop = true;
            music.volume = PlayerPrefs.GetFloat("music-volume", .7f) * .5f;
            if (PlayerPrefs.GetInt("music-on", 1) != 0 && music.clip != null) music.Play();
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
            scaler.screenMatchMode = CanvasScaler.ScreenMatchMode.Expand;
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
            hero = Model(modelSpec.model, Vector3.zero, true);
            WorldEnvironment(biome, false);
            view.orthographicSize = 3.65f;
            view.transform.position = new Vector3(2.8f, 2.4f, -8.8f);
            view.transform.LookAt(new Vector3(0, .35f, 0));
            Play("Idle");
            DrawHub(modelSpec);
        }

        private void ShowHeroes(float position = 1f, string feedback = "")
        {
            NewPage(true);
            Section("02  /  СОСТАВ", "Коллекция", $"Кредиты   {profile.Credits}     /     Героев   {profile.Owned.Count} из {catalog.heroes.Length}");
            ScrollBody(290 + catalog.heroes.Length * 118, position);
            Label(feedback.Length > 0 ? feedback : "Герои открываются навсегда · Выбери бойца", 226, 31, 18);
            for (int i = 0; i < catalog.heroes.Length; i++)
            {
                var entry = catalog.heroes[i];
                bool owned = profile.Owned.Contains(i);
                bool selected = i == profile.Selected;
                int cost = EconomyRules.HeroPrice(entry);
                string state = selected ? "В СОСТАВЕ" : owned ? "ВЫБРАТЬ" :
                    profile.Credits >= cost ? $"ОТКРЫТЬ · {cost} КР." : $"{cost} КР. · НЕ ХВАТАЕТ {cost - profile.Credits}";
                var card = HeroRow(entry, state, 265 + i * 118, () =>
                {
                    float scroll = ScrollPosition();
                    if (owned) Select(entry, scroll);
                    else ConfirmHeroPurchase(entry, scroll);
                }, selected);
                card.interactable = !selected && (owned || profile.Credits >= cost);
            }
            Back("В штаб", ShowMenu);
        }

        private void ConfirmHeroPurchase(HeroSpec entry, float position)
        {
            NewPage(true);
            int price = EconomyRules.HeroPrice(entry);
            Section("СОСТАВ / ПОКУПКА", entry.name, "Герой останется в коллекции");
            Metric(Top(page,"Стоимость",0,.5f,248,112,36,6),"СТОИМОСТЬ",price.ToString());
            Metric(Top(page,"Остаток",.5f,1,248,112,6,36),"ОСТАНЕТСЯ",(profile.Credits - price).ToString());
            Button("Открыть и выбрать", 395, () => Select(entry, position), true);
            Back("К коллекции", () => ShowHeroes(position));
        }

        private void Select(HeroSpec entry, float position)
        {
            bool success = profile.TrySelectHero(entry, Save);
            ShowHeroes(position, success ? "" : "Не удалось сохранить выбор");
        }

        private void ShowAwakening()
        {
            NewPage(true);
            Section("03  /  РАЗВИТИЕ", "Пробуждение", $"Уровень {profile.HunterLevel}   /   Свободные очки: {profile.Points}");
            ScrollBody(872);
            var meter = Top(Content, "Опыт охотника", 0, 1, ContentY(237), 13, 36, 36);
            var fill = Meter(meter, Ion);
            int threshold = EconomyRules.HunterThreshold(profile.HunterLevel);
            SetMeter(fill, profile.HunterXp, threshold);
            Label(profile.HunterLevel >= EconomyRules.MaxHunterLevel ? "Максимальный уровень" :
                $"Опыт охотника: {profile.HunterXp} / {threshold}", 253, 28, 17);
            string[] attributes = { "Сила", "Живучесть", "Ловкость", "Чутьё", "Броня" };
            string[] effects = { "+1 К УРОНУ ЗА 5", "+3 ЗДОРОВЬЯ ЗА 1", "СКОРОСТЬ", "РАДИУС СБОРА", "+0,5% ЗА 1" };
            for (int i = 0; i < attributes.Length; i++)
            {
                int stat = i;
                int cap = EconomyRules.StatCap(stat);
                bool maxed = profile.Stats[i] >= cap;
                var card = Row($"{i + 1:00}", attributes[i],
                    $"{profile.Stats[i]} / {cap}   ·   {(maxed ? "ПРЕДЕЛ" : effects[i])}", 285 + i * 95, () =>
                {
                    profile.TryRaiseStat(stat, Save);
                    ShowAwakening();
                }, height: 83);
                card.interactable = profile.Points > 0 && !maxed;
            }
            Button("Системные задания  ›", 777, ShowQuests, true);
            Back("В штаб", ShowMenu);
        }

        private void ShowQuests()
        {
            NewPage(true);
            Section("03.1  /  РАЗВИТИЕ", "Задания", "Награды выдаются за завершённые цели");
            ScrollBody(602);
            string[] names = { "Победить врагов", "Завершить забеги", "Набрать очки" };
            for (int i = 0; i < names.Length; i++)
            {
                int quest = i;
                long progress = profile.QuestProgress[i];
                long target = profile.QuestTarget(i);
                long tier = profile.QuestTiers[i] + 1;
                bool ready = progress >= target && tier <= EconomyRules.MaxQuestTier;
                var card = Row($"{i + 1:00}", names[i],
                    $"{Math.Min(progress, target)} / {target}   ·   {(ready ? "ЗАБРАТЬ" : "НАГРАДА")}: +{profile.QuestXp(i)} ОП   +{profile.QuestCredits(i)} КР.", 237 + i * 118, () =>
                    {
                        profile.TryClaimQuest(quest, Save);
                        ShowQuests();
                    }, ready);
                card.interactable = ready;
                var track = Top(card.GetComponent<RectTransform>(), "Прогресс", 0, 1, 84, 5, 88, 18);
                SetMeter(Meter(track, Ion), progress, target);
            }
            Back("К пробуждению", ShowAwakening);
        }

        private void ShowGates()
        {
            NewPage(true);
            Section("04  /  ИСПЫТАНИЯ", "Врата", $"Уровень охотника   {profile.HunterLevel}");
            ScrollBody(250 + catalog.gateLevels.Length * 103);
            for (int i = 0; i < catalog.gateLevels.Length; i++)
            {
                int rank = i;
                bool open = profile.HunterLevel >= catalog.gateLevels[i];
                bool first = profile.GateWins[i] == 0;
                int bonus = EconomyRules.GateWinBonus(i) + (first ? EconomyRules.GateFirstClearBonus(i) : 0);
                var card = Row(GateNames[i], open ? "Войти во врата" : "Врата закрыты",
                    $"УР. {catalog.gateLevels[i]}  ·  ПОБЕДЫ {profile.GateWins[i]}  ·  +{bonus} КР. {(first ? "ПЕРВЫЙ ПРОХОД" : "ЗА ПОБЕДУ")}",
                    237 + i * 103, () => StartRun(RunMode.Gate, rank), height: 93);
                card.interactable = open;
            }
            Back("В штаб", ShowMenu);
        }

        private void ShowSettings()
        {
            NewPage(true);
            Section("05  /  СИСТЕМА", "Настройки", "Графика URP, звук, экран и сохранения");
            int rows = AndroidProfileDocuments.Available ? 6 : 5;
            ScrollBody(260 + rows * 114);
            Row("01", "Качество графики", $"{QualityLabel}   ·   ТЕНИ URP, BLOOM И СГЛАЖИВАНИЕ", 237, () =>
            {
                CycleGraphicsQuality();
                ShowSettings();
            }, graphicsQuality == 2);
            Row("02", "Лимит кадров", $"{Application.targetFrameRate} КАДР/С   ·   НАЖМИ, ЧТОБЫ СМЕНИТЬ", 351, () =>
            {
                int[] limits = { 30, 60, 90, 120, 144 };
                int index = Array.IndexOf(limits, Application.targetFrameRate);
                Application.targetFrameRate = limits[(index + 1) % limits.Length];
                PlayerPrefs.SetInt("fps", Application.targetFrameRate);
                PlayerPrefs.Save();
                ShowSettings();
            });
            var audio = Row("03", "Сигнал Веги", music.clip == null ? "ТРЕК НЕДОСТУПЕН" :
                music.isPlaying ? "МУЗЫКА ВКЛЮЧЕНА" : "МУЗЫКА ВЫКЛЮЧЕНА", 465, () =>
            {
                if (music.isPlaying) music.Stop();
                else music.Play();
                PlayerPrefs.SetInt("music-on", music.isPlaying ? 1 : 0);
                PlayerPrefs.Save();
                ShowSettings();
            }, music.isPlaying);
            audio.interactable = music.clip != null;
            Row("04", "Звуковые эффекты", sfxEnabled ? "ВКЛЮЧЕНЫ   ·   ВЫСТРЕЛЫ, ОСКОЛКИ И БОСС" : "ВЫКЛЮЧЕНЫ", 579, () =>
            {
                sfxEnabled = !sfxEnabled;
                PlayerPrefs.SetInt(SfxPref, sfxEnabled ? 1 : 0);
                PlayerPrefs.Save();
                ShowSettings();
            }, sfxEnabled);
            bool newEnvironment = UsesBlenderArenas;
            Row("05", "Окружение арен", newEnvironment ? "BLENDER  ·  С ОБЪЕКТАМИ И КОЛЛИЗИЯМИ" :
                "ОРИГИНАЛ  ·  БЕЗ ДОБАВЛЕННЫХ ОБЪЕКТОВ", 693, () =>
            {
                PlayerPrefs.SetInt(ArenaArtPreference, newEnvironment ? 0 : 1);
                PlayerPrefs.Save();
                ShowSettings();
            }, newEnvironment);
            if (AndroidProfileDocuments.Available)
                Row("06", "Сохранения", "ИМПОРТ, ЭКСПОРТ И ВОССТАНОВЛЕНИЕ", 807, () => ShowProfileTransfer());
            Back("В штаб", ShowMenu);
        }

        private void StartRun(RunMode mode, int gate = 0)
        {
            if (pendingCheckpoint != null)
            {
                ConfirmReplaceCheckpoint(mode,gate);
                return;
            }
            var arena = MapLayout(biome);
            var next = new RunSimulation(catalog,profile,mode,biome,Environment.TickCount,gate,arena,MapLayout(biome,true));
            InitRunWorld(next,arena,false);
        }

        private void InitRunWorld(RunSimulation next, ArenaLayout arena, bool restored)
        {
            ClearWorld();
            activeArena = arena;
            run = next;
            run.Fired += DrawShot;
            run.EnemyDefeated += OnEnemyDefeated;
            run.PlayerDamaged += OnPlayerDamaged;
            run.LeveledUp += OnLeveledUp;
            run.ItemPickedUp += OnItemPickedUp;
            run.BossSlammed += OnBossSlammed;
            run.CellCollected += (id, upgraded) => ShowNotice(upgraded
                ? "ЯЧЕЙКА · " + catalog.Recipe(id).name + " · РАНГ " + run.Loadout.Rank(id)
                : "ЯЧЕЙКА МАКСИМАЛЬНОГО РАНГА · ЗАРЯД СИНТЕЗА");
            WorldEnvironment(run.Biome, true, arena);
            hero = Model(run.Hero.model, Point(run.Position), true);
            if (!hero)
            {
                lastResult = "Нет модели " + run.Hero.model;
                ShowMenu();
                return;
            }
            fireUntil = hurtUntil = hurtFlash = shakeMagnitude = 0f;
            stanceScale = RunSimulation.Growth(run.Level);
            hero.transform.localScale = Vector3.one * stanceScale;
            hasMoved = restored;
            Play("Idle");
            view.orthographicSize = 9.4f;
            Follow(true);
            SyncActors();
            UpdateHeroRing();
            checkpointWarning = false;
            if (restored && run.Choosing) ShowOffers();
            else if (restored)
            {
                Pause(); // Pause has its own immediate checkpoint.
                return;
            }
            else ShowCombat();
            SaveCheckpoint(run);
        }

        private void ShowCombat()
        {
            fingerId = -1;
            hasOfferPage = false;
            NewPage(false);
            DrawCombatHud();
            BuildStick();
            RefreshHud();
        }

        private void ShowFusion()
        {
            run.Paused = true;
            DrawRecipes("");
        }

        private void DrawRecipes(string message, float position = 1f)
        {
            NewPage(true);
            Section("ПОЛЕВАЯ ЛАБОРАТОРИЯ", "Синтез", $"Заряд   {run.Loadout.SynthesisCharge} / {EconomyRules.MaxCharge}");
            ScrollBody(287 + catalog.recipes.Length * 110, position);
            Label(message.Length > 0 ? message : "Заряд дают победы и осколки. Кредиты не тратятся.", 228, 37, 19);
            for (int i = 0; i < catalog.recipes.Length; i++)
            {
                var recipe = catalog.recipes[i];
                int rank = run.Loadout.Rank(recipe.id);
                bool maxed = rank >= EconomyRules.PaidSynthesisRanks;
                int charge = EconomyRules.CraftPrice(recipe, rank);
                string components = string.Join(" + ", Array.ConvertAll(recipe.ingredients, id =>
                    catalog.abilities[id].name + (run.Loadout.Rank(id) > 0 ? " ✓" : " —")));
                var card = Row($"{i + 1:00}", $"{recipe.name}   /   {(maxed ? "ПРЕДЕЛ" : charge + " зар.")}",
                    components, 274 + i * 110, () =>
                    {
                        bool bought = run.Loadout.Craft(recipe.id);
                        DrawRecipes(bought ? "Новый ранг: " + run.Loadout.Rank(recipe.id) :
                            "Нужны компоненты и заряд", ScrollPosition());
                    }, height: 96);
                card.interactable = run.Loadout.CanCraft(recipe);
            }
            Back("К забегу", Resume);
        }

        private void Pause() => Pause(null);

        private void Pause(string warning)
        {
            run.Paused = true;
            NewPage(true);
            Section(warning == null ? "ЗАБЕГ ПРИОСТАНОВЛЕН" : "ПАУЗА  /  СОХРАНЕНИЕ",
                warning ?? "Пауза",
                warning != null ? "Забег не прерван" : $"Очки   {run.Score}     /     Уровень   {run.Level}");
            Row("01", "Продолжить", "ВЕРНУТЬСЯ В ЗАБЕГ", 340, Resume, true);
            Row("02", "Выйти в штаб", "ТЕКУЩИЙ ЗАБЕГ ПРЕРВЁТСЯ", 460, ConfirmLeaveRun);
            pageBack = Resume;
            SaveCheckpoint(run);
        }

        private void ConfirmLeaveRun()
        {
            NewPage(true);
            Section("ПАУЗА  /  ПОДТВЕРЖДЕНИЕ", "Прервать забег?", "Результат этого забега не будет записан");
            Button("Остаться в забеге", 343, Resume, true);
            Button("Выйти без результата", 435, () =>
            {
                if (DiscardCheckpoint()) ShowMenu();
                else Pause("Не удалось удалить точку");
            });
            Back("К паузе", Pause);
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
            Section("ЗАБЕГ  /  УСИЛЕНИЕ", $"Уровень {run.Level}", "Выбери усиление и тактику набора опыта");
            for (int slot = 0; slot < run.Offers.Count; slot++)
            {
                int choice = slot;
                var offer = catalog.abilities[run.Offers[slot]];
                RunFocus focus = RunGrowth.AbilityFocus(offer.id);
                OfferCard(offer, focus, 248 + slot * 164, () => { run.Choose(choice); ShowCombat(); }, focus == run.Focus);
            }
        }

        private void Update()
        {
            if (suspended) return;
            if (Time.unscaledDeltaTime > .0001f)
                smoothedFps = Mathf.Lerp(smoothedFps, Mathf.Clamp(1f / Time.unscaledDeltaTime, 1f, 240f), .08f);
            UpdateSafeArea();
            PollProfileTransfer();
            UpdatePostFeedback();
            UpdateBursts();
            if (Input.GetKeyDown(KeyCode.Escape))
            {
                if (pageBack != null)
                {
                    pageBack();
                    return;
                }
                if (run != null && hero && !run.Paused && !run.Choosing)
                {
                    Pause();
                    return;
                }
            }
            if (run == null || !hero) return;
            FieldPoint screenInput = run.Paused || run.Choosing ? FieldPoint.Zero : RawScreenDirection();
            FieldPoint direction = ScreenToWorldDirection(screenInput);
            if (!hasMoved && direction.LengthSquared() > .01f)
            {
                hasMoved = true;
                if (stickHint) stickHint.transform.parent.gameObject.SetActive(false);
            }
            if (stick != null)
            {
                stick.gameObject.SetActive(fingerId >= 0 && !run.Paused && !run.Choosing);
                if (stick.gameObject.activeSelf)
                    PlaceStick(screenInput);
            }
            run.Step(Time.deltaTime, direction);
            if (run.Finished)
            {
                var finished = run;
                if (finished.Loadout.Health <= 0f) Play("Fall", true);
                SaveCheckpoint(finished);
                run = null;
                if (waveMarker) waveMarker.enabled = false;
                if (echoMarker) echoMarker.enabled = false;
                if (bossFillObject) bossFillObject.SetActive(false);
                foreach (var line in bossLines) if (line) line.enabled = false;
                SaveFinishedRun(finished);
                return;
            }
            if (run.Choosing && !hasOfferPage)
                ShowOffers();
            stanceScale = Mathf.Lerp(stanceScale, RunSimulation.Growth(run.Level), 1f - Mathf.Exp(-3.2f * Time.deltaTime));
            hero.transform.position = Point(run.Position);
            hero.transform.localScale = Vector3.one * stanceScale;
            if (Time.time >= fireUntil && direction.LengthSquared() > .01f)
            {
                Quaternion rotation = Quaternion.LookRotation(new Vector3(direction.X, 0, direction.Y));
                hero.transform.rotation = Quaternion.Slerp(hero.transform.rotation, rotation, 1f - Mathf.Exp(-14f * Time.deltaTime));
            }
            if (Time.time >= Mathf.Max(fireUntil, hurtUntil))
                Play(direction.LengthSquared() > .01f ? "Run" : "Idle");
            UpdateHeroRing();
            Follow();
            SyncActors();
            if (!run.Paused && Time.realtimeSinceStartup >= nextCheckpointAt) SaveCheckpoint(run);
            UpdateWaveMarker();
            UpdateBossTelegraph();
            UpdateEchoMarker();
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
            if (!paused) return;
            if (stick != null) stick.gameObject.SetActive(false);
            if (run != null && !run.Finished && !run.Paused && !run.Choosing) Pause();
            else if (run != null) SaveCheckpoint(run);
        }

        private FieldPoint RawScreenDirection()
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
                if (touch.phase == TouchPhase.Began && fingerId < 0 && Screen.safeArea.Contains(touch.position)
                    && touch.position.y > Screen.safeArea.yMin + Screen.dpi * .08f
                    && !OnCombatControls(touch.position)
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
                FieldPoint input = (cursor - stickOrigin) / stickRadius;
                return input.LengthSquared() < .0064f ? FieldPoint.Zero : input;
            }
            fingerId = -1;
            return FieldPoint.Zero;
        }

        private FieldPoint ScreenToWorldDirection(FieldPoint screen)
        {
            if (screen.LengthSquared() < .0001f || !view) return screen;
            Vector3 right = Vector3.ProjectOnPlane(view.transform.right, Vector3.up).normalized;
            Vector3 forward = Vector3.ProjectOnPlane(view.transform.forward, Vector3.up).normalized;
            Vector3 worldDir = right * screen.X + forward * screen.Y;
            return new FieldPoint(worldDir.x, worldDir.z);
        }

        private RectTransform stick;
        private RectTransform knob;
        private Texture2D stickArt;

        private void BuildStick()
        {
            if (!stickArt) stickArt = MakeTacticalStickRing();
            if (!stickDiamondArt) stickDiamondArt = MakeTacticalDiamond();
            stick = TouchDisc("Джойстик", page, 186, .92f, stickArt);
            knob = TouchDisc("Кнопка джойстика", stick, 62, .96f, stickDiamondArt);
            stick.gameObject.SetActive(false);
        }

        private RectTransform TouchDisc(string label, RectTransform parent, float size, float opacity, Texture2D tex)
        {
            var image = new GameObject(label, typeof(RectTransform), typeof(RawImage)).GetComponent<RawImage>();
            image.texture = tex;
            image.color = new Color(1, 1, 1, opacity);
            image.raycastTarget = false;
            var rect = image.rectTransform;
            rect.SetParent(parent, false);
            rect.anchorMin = rect.anchorMax = new Vector2(.5f, .5f);
            rect.sizeDelta = new Vector2(size, size);
            return rect;
        }

        private void PlaceStick(FieldPoint direction)
        {
            var point = new Vector2(stickOrigin.X * Screen.width, stickOrigin.Y * Screen.width);
            if (RectTransformUtility.ScreenPointToLocalPointInRectangle(page, point, null, out Vector2 local))
                stick.anchoredPosition = local;
            knob.anchoredPosition = Vector2.ClampMagnitude(new Vector2(direction.X, direction.Y), 1f) * 58f;
        }

        private void Follow(bool instant = false)
        {
            Vector3 focus = hero.transform.position + new Vector3(0f, .55f, 0f);
            // Cinematic diagonal isometric orbit matching Defold Depot Nine composition.
            Vector3 orbit = new Vector3(9.2f, 13.4f, -15.4f);
            Vector3 goal = focus + orbit;
            Vector3 basePos = instant ? goal : Vector3.Lerp(view.transform.position, goal, 1f - Mathf.Exp(-8.5f * Time.deltaTime));
            if (shakeMagnitude > .001f && !instant)
            {
                Vector3 jitter = new Vector3(
                    Mathf.Sin(Time.time * 57f) * shakeMagnitude,
                    Mathf.Cos(Time.time * 63f) * shakeMagnitude * .5f,
                    Mathf.Sin(Time.time * 49f + 1.3f) * shakeMagnitude);
                view.transform.position = basePos + jitter;
            }
            else
                view.transform.position = basePos;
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
                    viewActor = Model(Vehicles[Mathf.Clamp(actor.Variant, 0, Vehicles.Length - 1)], location);
                else
                    viewActor = Pickup(actor.Kind, location);
                if (viewActor == null) return;
                visibleActors.Add(actor.Id, viewActor);
            }
            if (actor.Kind == ActorKind.FusionCell || actor.Kind == ActorKind.Experience)
            {
                float lift = actor.Kind == ActorKind.FusionCell ? .55f + Mathf.Sin(Time.time * 4.2f + actor.Id) * .11f
                    : .26f + Mathf.Sin(Time.time * 3.4f + actor.Id) * .08f;
                viewActor.transform.position = location + Vector3.up * lift;
                viewActor.transform.Rotate(0, Time.deltaTime * (actor.Kind == ActorKind.FusionCell ? 120f : 145f), 0);
            }
            else if (actor.Kind <= ActorKind.Inferno)
            {
                float bob = .03f + Mathf.Sin(Time.time * 5.8f + actor.Id) * .04f;
                viewActor.transform.position = location + Vector3.up * bob;
                if (actor.Boss)
                {
                    float s = actor.TelegraphActive ? 1.20f + Mathf.Sin(Time.time * 18f) * .06f : 1.15f;
                    viewActor.transform.localScale = Vector3.one * s;
                }
                Vector3 look = hero.transform.position - location;
                look.y = 0;
                if (look.sqrMagnitude > .01f)
                    viewActor.transform.rotation = Quaternion.Slerp(viewActor.transform.rotation, Quaternion.LookRotation(look), 1f - Mathf.Exp(-12f * Time.deltaTime));
            }
            else
            {
                viewActor.transform.position = location;
            }
        }

        private void DrawShot(FieldPoint from, FieldPoint to, int style)
        {
            var origin = Point(from) + Vector3.up * .95f;
            var receiver = Point(to) + Vector3.up * .48f;
            Vector3 aim = receiver - origin;
            aim.y = 0f;
            if (aim.sqrMagnitude > .01f && hero)
            {
                hero.transform.rotation = Quaternion.LookRotation(aim);
                origin += aim.normalized * .48f;
            }
            ShotSpec spec = catalog.Shot(style);
            Color core = Html(spec.core, Paper);
            Color halo = Html(spec.halo, Gold);
            float width = .052f * spec.recoil;
            DrawLine(origin, receiver, halo, width * 2.4f);
            DrawLine(origin, receiver, core, width);
            Vector3 cross = Vector3.Cross((receiver - origin).normalized, Vector3.up);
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
                        DrawLine(receiver, receiver + Quaternion.Euler(0, ray * 90f, 0) * Vector3.forward * .9f, halo, width * .62f);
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
            SpawnBurst(origin, new Color(core.r, core.g, core.b, .92f), .24f, .04f, .09f, false);
            SpawnBurst(receiver, new Color(halo.r, halo.g, halo.b, .85f), .18f, .62f, .14f, true);
            fireUntil = Time.time + .13f;
            if (Time.time >= hurtUntil) Play("Fire", true);
            PlaySfx(sfxShot, .42f, .94f + (Mathf.Abs(style) % 5) * .03f);
        }

        private void OnEnemyDefeated(FieldPoint at, bool boss, bool armored)
        {
            Vector3 pos = Point(at) + Vector3.up * .12f;
            Color color = boss ? new Color(1f, .42f, .24f, .95f) : armored ? new Color(1f, .76f, .36f, .88f) : new Color(.45f, .94f, .92f, .82f);
            SpawnBurst(pos, color, .28f, boss ? 3.8f : armored ? 1.65f : 1.15f, boss ? .45f : .22f, true);
            SpawnBurst(pos + Vector3.up * .35f, Paper, boss ? .85f : .35f, .05f, .18f, false);
            if (boss) AddShake(.38f);
            PlaySfx(boss ? sfxBoss : sfxKill, boss ? .85f : .48f, boss ? .82f : 1.05f);
        }

        private void OnPlayerDamaged(float amount)
        {
            hurtFlash = Mathf.Clamp01(hurtFlash + Mathf.Clamp(amount / 18f, .35f, .95f));
            AddShake(amount > 12f ? .28f : .12f);
            hurtUntil = Time.time + .20f;
            Play("Hit", true);
            PlaySfx(sfxHurt, .58f, .95f);
        }

        private void OnLeveledUp(int newLevel)
        {
            if (run != null)
                SpawnBurst(Point(run.Position) + Vector3.up * .14f, new Color(.38f, .95f, .92f, .95f), .4f, 3.2f, .38f, true);
            PlaySfx(sfxLevel, .62f, 1f);
        }

        private void OnItemPickedUp(ActorKind kind, FieldPoint at)
        {
            Vector3 pos = Point(at) + Vector3.up * .16f;
            if (kind == ActorKind.Experience)
            {
                SpawnBurst(pos, new Color(1f, .82f, .38f, .75f), .16f, .62f, .16f, true);
                PlaySfx(sfxPickup, .30f, .96f + (run != null ? (run.Collected % 6) * .03f : 0f));
            }
            else if (kind == ActorKind.FusionCell)
            {
                SpawnBurst(pos, new Color(.38f, .94f, 1f, .92f), .25f, 1.85f, .32f, true);
                PlaySfx(sfxCell, .58f, 1f);
            }
            else if (kind == ActorKind.Crate)
            {
                SpawnBurst(pos, new Color(1f, .68f, .28f, .92f), .35f, 2.4f, .28f, true);
                AddShake(.18f);
                PlaySfx(sfxKill, .55f, .85f);
            }
            else if (kind == ActorKind.Vehicle)
            {
                SpawnBurst(pos, new Color(1f, .84f, .36f, .95f), .35f, 2.1f, .32f, true);
                PlaySfx(sfxCell, .64f, 1.15f);
            }
        }

        private void OnBossSlammed(FieldPoint center)
        {
            SpawnBurst(Point(center) + Vector3.up * .14f, new Color(1f, .26f, .18f, .92f), .5f, 4.2f, .36f, true);
            AddShake(.32f);
            PlaySfx(sfxBoss, .65f, .92f);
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
            var pickup = new GameObject(kind.ToString(), typeof(MeshFilter), typeof(MeshRenderer));
            pickup.transform.SetParent(world.transform, false);
            pickup.transform.position = location;
            pickup.GetComponent<MeshFilter>().sharedMesh = crystalMesh;
            var renderer = pickup.GetComponent<MeshRenderer>();
            renderer.sharedMaterial = kind == ActorKind.FusionCell ? cellMaterial : xpMaterial;
            renderer.shadowCastingMode = ShadowCastingMode.Off;
            if (kind == ActorKind.FusionCell)
            {
                pickup.transform.localScale = Vector3.one * .58f;
                var halo = new GameObject("Оправа ячейки", typeof(MeshFilter), typeof(MeshRenderer));
                halo.transform.SetParent(pickup.transform, false);
                halo.transform.localRotation = Quaternion.Euler(35f, 0f, 0f);
                halo.transform.localScale = Vector3.one * .82f;
                halo.GetComponent<MeshFilter>().sharedMesh = ringMesh;
                var hmr = halo.GetComponent<MeshRenderer>();
                hmr.sharedMaterial = cellFrameMaterial;
                hmr.shadowCastingMode = ShadowCastingMode.Off;
            }
            else
            {
                pickup.transform.localScale = Vector3.one * .26f;
            }
            return pickup;
        }

        private Material cellMaterial;
        private Material xpMaterial;
        private Material groundMaterial;
        private Mesh groundMesh;
        private void WorldEnvironment(int index, bool arena, ArenaLayout layout = null)
        {
            ConfigureBiomeLighting(index, arena);
            if (cellMaterial == null)
                cellMaterial = EmissiveSurface(new Color(.34f, .92f, 1f), new Color(.35f, 1.35f, 1.55f), .85f, .2f);
            if (cellFrameMaterial == null)
                cellFrameMaterial = EmissiveSurface(new Color(.92f, .76f, .42f), new Color(.65f, .48f, .18f), .75f, .65f);
            if (xpMaterial == null)
                xpMaterial = EmissiveSurface(new Color(1f, .80f, .32f), new Color(1.15f, .74f, .16f), .78f, .15f);
            var floor = new GameObject("Поверхность", typeof(MeshFilter), typeof(MeshRenderer));
            floor.transform.SetParent(world.transform);
            groundMesh = CreateGround(index, arena ? catalog.bounds + 39 : 8, arena ? 144 : 8, arena);
            floor.GetComponent<MeshFilter>().sharedMesh = groundMesh;
            groundMaterial = Surface(arena ? Html(catalog.biomes[index].surface, Color.grey) : new Color(.14f, .17f, .22f));
            var texture = Resources.Load<Texture2D>("OneMore/Imported/ground-" + index);
            if (arena && texture != null)
            {
                groundMaterial.mainTexture = texture;
                groundMaterial.mainTextureScale = new Vector2(46f, 46f);
                groundMaterial.color = Color.Lerp(Color.white, groundMaterial.color, .22f);
            }
            ConfigureGroundPbr(groundMaterial, index, arena);
            floor.GetComponent<MeshRenderer>().sharedMaterial = groundMaterial;
            if (arena && layout != null) BuildArena(layout);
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
                    vertices[i] = new Vector3(x, height ? ArenaHeight(index,x,z) : -.02f, z);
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

        private GameObject Model(string name, Vector3 position, bool isHero = false)
        {
            var prefab = Resources.Load<GameObject>("OneMore/Models/" + name);
            if (!prefab) return null;
            var model = Instantiate(prefab, position, Quaternion.identity, world.transform);
            if (isHero)
            {
                motion = model.GetComponentInChildren<Animation>();
                clipName = "";
            }
            return model;
        }

        private void Play(string clip, bool forced = false)
        {
            if (!motion || (!forced && clip == clipName) || motion[clip] == null) return;
            clipName = clip;
            motion.CrossFade(clip, forced ? .06f : .13f);
        }

        private Vector3 Point(FieldPoint point)
        {
            return new Vector3(point.X, ArenaHeight(run.Biome, point.X, point.Y), point.Y);
        }

        private void ClearWorld()
        {
            ClearBursts();
            if (world) Destroy(world);
            if (groundMaterial) Destroy(groundMaterial);
            if (groundMesh) Destroy(groundMesh);
            ClearDepot();
            world = new GameObject("Локация ONE MORE");
            motion = null;
            clipName = "";
            visibleActors.Clear();
            trails.Clear();
            waveMarker = null;
            echoMarker = null;
            markedWave = null;
            ClearBossMarkers();
            trailExpiry.Clear();
            trailCursor = 0;
        }

        private Material Surface(Color color)
        {
            return new Material(surfaceShader) { color = color, enableInstancing = true };
        }

        private static Color Html(string value, Color fallback) => ColorUtility.TryParseHtmlString(value, out Color color) ? color : fallback;
        private bool Save() => profile.TrySave(profilePath, catalog);

    }
}
