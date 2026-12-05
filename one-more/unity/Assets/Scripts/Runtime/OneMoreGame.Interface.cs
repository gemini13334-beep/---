using System;
using OneMore.Core;
using UnityEngine;
using UnityEngine.UI;
using FieldPoint = System.Numerics.Vector2;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame
    {
        private static readonly Color Paper = new Color32(242, 248, 252, 255);
        private static readonly Color Mist = new Color32(162, 184, 204, 255);
        private static readonly Color Ion = new Color32(94, 228, 232, 255);
        private static readonly Color Pulse = new Color32(196, 166, 255, 255);
        private static readonly Color Warning = new Color32(255, 110, 126, 255);
        private static readonly Color Void = new Color32(9, 14, 22, 255);
        private static readonly Color SurfaceColor = new Color32(16, 25, 38, 234);
        private static readonly Color Frame = new Color32(56, 80, 106, 210);
        private static readonly Color Amber = new Color32(236, 198, 126, 255);

        private Texture2D signalBackdrop;
        private Texture2D stationArt;
        private ScrollRect menuScroll;
        private RectTransform menuContent;
        private float desiredContentHeight;
        private Text stickHint;
        private Action pageBack;
        private Text synthesisText;
        private Image synthesisPanel;
        private LineRenderer waveMarker;
        private LineRenderer echoMarker;
        private Button echoButton;
        private Text echoText;
        private readonly LineRenderer[] bossLines = new LineRenderer[2];
        private float markedTelegraphUntil = -1;
        private GameObject bossHudRoot;
        private Text bossLabel;
        private RectTransform bossHealthFill;
        private FieldPoint? markedWave;
        private int displayedCharge;
        private bool displayedCraftable;
        private bool hasMoved;
        private Texture2D heroShade;
        private Image damageOverlay;
        private Text combatTime, combatScore, combatCombo, combatHero, combatFocus, combatFps, combatHealth, combatXp, notice, musicToggleText;
        private RectTransform healthFill, xpFill, pauseControl, musicControl, fusionControl, echoControl;

        private enum Pin { Top, Bottom }

        private void NewPage(bool opaque)
        {
            var previous = opaqueRoot ? opaqueRoot : page;
            if (previous)
            {
                previous.gameObject.SetActive(false);
                Destroy(previous.gameObject);
            }
            combatTime = combatScore = combatCombo = combatHero = combatFocus = combatFps = combatHealth = combatXp = notice = musicToggleText = null;
            healthFill = xpFill = stick = knob = pauseControl = musicControl = fusionControl = echoControl = null;
            echoButton = null;
            echoText = null;
            damageOverlay = null;
            synthesisPanel = null;
            noticeUntil = 0;
            stickHint = null;
            synthesisText = null;
            displayedCharge = -1;
            displayedCraftable = false;
            bossHudRoot = null;
            bossLabel = null;
            bossHealthFill = null;
            menuContent = null;
            menuScroll = null;
            pageBack = null;
            profileTransferOpen = false;
            EnsureUiSprites();

            var canvasRoot = (RectTransform)canvas.transform;
            if (opaque)
            {
                page = MakeRect(canvasRoot, "Экран", Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
                if (!stationArt) stationArt = Resources.Load<Texture2D>("OneMore/UI/signal-station");
                if (!stationArt && !signalBackdrop) signalBackdrop = MakeSignalTexture(false);
                var background = page.gameObject.AddComponent<RawImage>();
                background.texture = stationArt ? stationArt : signalBackdrop;
                background.raycastTarget = false;
                Paint(Stretch(page, "Подложка для текста", 0, 0, 0, 0), new Color(.032f, .052f, .088f, .62f));
            }
            RectTransform outer = opaque ? page : canvasRoot;
            page = MakeRect(outer, "Безопасная зона", Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            safeApplied = false;
            UpdateSafeArea();
            if (opaque)
            {
                opaqueRoot = outer;
                Paint(Top(page, "Шкала сигнала", 0, 1, 0, 3), Gold);
            }
            else opaqueRoot = null;
        }

        private RectTransform opaqueRoot;
        private Rect lastSafeArea;
        private Vector2Int lastScreenSize;
        private bool safeApplied;

        private void UpdateSafeArea()
        {
            if (!page || Screen.width <= 0 || Screen.height <= 0) return;
            Rect safe = Screen.safeArea;
            var size = new Vector2Int(Screen.width, Screen.height);
            if (safeApplied && safe == lastSafeArea && size == lastScreenSize) return;
            page.anchorMin = new Vector2(safe.xMin / size.x, safe.yMin / size.y);
            page.anchorMax = new Vector2(safe.xMax / size.x, safe.yMax / size.y);
            lastSafeArea = safe;
            lastScreenSize = size;
            safeApplied = true;
            if (menuScroll) ResizeScroll();
        }

        private void ScrollBody(float endY, float position = 1f)
        {
            var viewport = Stretch(page, "Область прокрутки", 0, 224, 0, 114);
            Paint(viewport, Color.clear).raycastTarget = true;
            viewport.gameObject.AddComponent<RectMask2D>();
            var scroll = viewport.gameObject.AddComponent<ScrollRect>();
            var body = MakeRect(viewport, "Список", new Vector2(0, 1), Vector2.one, Vector2.zero, Vector2.zero);
            body.pivot = new Vector2(.5f, 1);
            body.anchoredPosition = Vector2.zero;
            scroll.viewport = viewport;
            scroll.content = body;
            scroll.horizontal = false;
            scroll.vertical = true;
            scroll.movementType = ScrollRect.MovementType.Clamped;
            scroll.decelerationRate = .14f;
            scroll.scrollSensitivity = 64f;
            menuScroll = scroll;
            menuContent = body;
            desiredContentHeight = endY - 224;
            Canvas.ForceUpdateCanvases();
            ResizeScroll();
            scroll.verticalNormalizedPosition = Mathf.Clamp01(position);
        }

        private void ResizeScroll()
        {
            if (!menuScroll || !menuContent) return;
            menuContent.SetSizeWithCurrentAnchors(RectTransform.Axis.Vertical,
                InterfaceRules.ScrollHeight(menuScroll.viewport.rect.height, desiredContentHeight));
        }

        private float ScrollPosition() => menuScroll ? Mathf.Clamp01(menuScroll.verticalNormalizedPosition) : 1f;
        private RectTransform Content => menuContent ? menuContent : page;
        private float ContentY(float y) => menuContent ? y - 224 : y;

        private bool OnCombatControls(Vector2 screenPoint) =>
            (pauseControl && RectTransformUtility.RectangleContainsScreenPoint(pauseControl, screenPoint)) ||
            (musicControl && RectTransformUtility.RectangleContainsScreenPoint(musicControl, screenPoint)) ||
            (fusionControl && RectTransformUtility.RectangleContainsScreenPoint(fusionControl, screenPoint)) ||
            (echoControl && echoButton && echoButton.interactable && RectTransformUtility.RectangleContainsScreenPoint(echoControl, screenPoint));

        private static Texture2D MakeSignalTexture(bool transparent)
        {
            const int w = 96, h = 192;
            var texture = new Texture2D(w, h, TextureFormat.RGBA32, false)
            {
                name = transparent ? "Hero vignette" : "Signal background",
                wrapMode = TextureWrapMode.Clamp,
                filterMode = FilterMode.Bilinear
            };
            var pixels = new Color32[w * h];
            for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
            {
                float u = (float)x / (w - 1), v = (float)y / (h - 1);
                if (transparent)
                {
                    float bottomFade = Mathf.SmoothStep(.96f, 0f, Mathf.InverseLerp(.14f, .52f, v));
                    float topFade = Mathf.SmoothStep(0f, .88f, Mathf.InverseLerp(.72f, 1f, v));
                    pixels[y * w + x] = new Color(.03f, .05f, .085f, Mathf.Max(bottomFade, topFade));
                }
                else
                {
                    float glow = Mathf.Max(0, 1f - Vector2.Distance(new Vector2(u, v), new Vector2(.86f, .86f)) * 1.32f);
                    float grid = x % 8 == 0 || y % 8 == 0 ? .018f * v : 0;
                    pixels[y * w + x] = new Color(.032f + glow * .055f + grid, .052f + glow * .078f + grid,
                        .092f + glow * .115f + grid, 1);
                }
            }
            texture.SetPixels32(pixels);
            texture.Apply(false, true);
            return texture;
        }

        private void OnDestroy()
        {
            if (signalBackdrop) Destroy(signalBackdrop);
            if (heroShade) Destroy(heroShade);
            if (stickArt) Destroy(stickArt);
            if (tracer) Destroy(tracer);
            ClearDepot();
            foreach (var material in depotMaterials.Values) Destroy(material);
            DisposeVisuals();
            DisposeTheme();
        }

        private void DrawHub(HeroSpec selected)
        {
            NewPage(false);
            var canvasRoot = (RectTransform)canvas.transform;

            // Full-bleed approved Hangar artwork for Vega (matching Depot Nine visual target).
            Texture2D hangar = selected.model == "vega" ? HangarBackdrop() : null;
            if (hangar)
            {
                var bgRoot = MakeRect(canvasRoot, "Контейнер ангара", Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
                bgRoot.SetAsFirstSibling();
                bgRoot.gameObject.AddComponent<RectMask2D>();
                var bgArt = MakeRect(bgRoot, "Фон ангара", Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
                var raw = bgArt.gameObject.AddComponent<RawImage>();
                raw.texture = hangar;
                raw.raycastTarget = false;
                var fitter = bgArt.gameObject.AddComponent<AspectRatioFitter>();
                fitter.aspectMode = AspectRatioFitter.AspectMode.EnvelopeParent;
                fitter.aspectRatio = (float)hangar.width / Mathf.Max(1, hangar.height);
                // Keep page directly under full-viewport bgRoot so Screen.safeArea anchors stay exact on 20:9 displays.
                page.SetParent(bgRoot, false);
                opaqueRoot = bgRoot;
                safeApplied = false;
                UpdateSafeArea();
            }
            else
            {
                if (!heroShade) heroShade = MakeSignalTexture(true);
                var shade = Stretch(page, "Виньетка", 0, 0, 0, 0).gameObject.AddComponent<RawImage>();
                shade.texture = heroShade;
                shade.raycastTarget = false;
            }

            // Sleek top cinematic header bar (covers any top art text cleanly on both 16:9 and 20:9).
            var topBar = Top(page, "Шапка штаба", 0, 1, 0, 184);
            Paint(Stretch(topBar, "Подложка шапки", 0, 0, 0, 0), new Color(.035f, .052f, .082f, hangar ? .93f : .84f));
            Paint(Top(topBar, "Золотая линия", 0, 1, 0, 3), Gold);
            Paint(Bottom(topBar, "Нижняя линия", 0, 1, 0, 1), new Color(Ion.r, Ion.g, Ion.b, .32f));

            string arenaShort = (ArenaName(biome) ?? catalog.biomes[biome].name).ToUpperInvariant();
            Caption(Top(topBar, "Локация", 0, 1, 14, 24, 24, 24), arenaShort, 18, Gold, TextAnchor.MiddleCenter, true);
            Caption(Top(topBar, "Заголовок", 0, 1, 38, 62, 24, 24), "ONE MORE", 54, Paper, TextAnchor.MiddleCenter, true);
            string modeSub = selectedMode == RunMode.Sprint ? "СПРИНТ  ·  60 СЕКУНД" : "БЕСКОНЕЧНЫЙ  ·  ВЫЖИВАНИЕ";
            Caption(Top(topBar, "Подзаголовок", 0, 1, 98, 24, 24, 24), modeSub, 18, Ion, TextAnchor.MiddleCenter, true);

            // Compact Record & Credits chips inside the top bar.
            var recChip = Top(topBar, "Рекорд", 0, .5f, 130, 42, 24, 6);
            PaintRounded(recChip, GlassPanel, true);
            Caption(Stretch(recChip, "Текст рекорда", 14, 2, 14, 2),
                $"РЕКОРД  {(selectedMode == RunMode.Sprint ? profile.SprintBest : profile.Best)}",
                18, GoldSoft, TextAnchor.MiddleCenter, true);

            var credChip = Top(topBar, "Кредиты", .5f, 1, 130, 42, 6, 24);
            PaintRounded(credChip, GlassPanel, true);
            Caption(Stretch(credChip, "Текст кредитов", 14, 2, 14, 2),
                $"КРЕДИТЫ  {profile.Credits}",
                18, Ion, TextAnchor.MiddleCenter, true);

            if (!string.IsNullOrEmpty(lastResult))
            {
                var banner = Top(page, "Последний результат", 0, 1, 194, 34, 28, 28);
                PaintRounded(banner, new Color(.05f, .08f, .13f, .86f), true);
                Caption(Stretch(banner, "Текст результата", 14, 2, 14, 2), lastResult, 17, Paper, TextAnchor.MiddleCenter);
            }

            // Bottom floating tactical operation dock (never covers Vega's torso or face).
            var dock = Bottom(page, "Операционный пульт", 0, 1, 12, 376, 20, 20);
            Card(dock, true);
            Paint(Top(dock, "Верхняя грань пульта", 0, 1, 0, 3, 14, 14), Gold);

            // Hero identity strip with portrait + quick graphics quality toggle.
            var heroStrip = Top(dock, "Боец", 0, 1, 12, 58, 16, 16);
            DrawPortraitBadge(MakeRect(heroStrip, "Портрет героя", new Vector2(0, .5f), new Vector2(0, .5f),
                new Vector2(0, -27), new Vector2(54, 27)), selected);
            Caption(Top(heroStrip, "Выбранный герой", 0, .62f, 2, 32, 66, 4), selected.name, 26, Paper, bold: true);
            Caption(Top(heroStrip, "Параметры героя", 0, .62f, 34, 22, 66, 4),
                $"УР. ОХОТНИКА {profile.HunterLevel}  ·  ОЗ {selected.health:0}", 15, Mist);
            var qualityBtn = Top(heroStrip, "Графика", .62f, 1, 8, 42, 4, 0);
            Control(qualityBtn, $"ГРАФИКА · {QualityLabel}", () => { CycleGraphicsQuality(); DrawHub(selected); }, size: 15);

            // Mode & Arena pickers.
            var mode = Top(dock, "Режим", 0, .5f, 80, 66, 16, 6);
            var map = Top(dock, "Арена", .5f, 1, 80, 66, 6, 16);
            Control(mode, ModeName(selectedMode) + "  ›", () => ShowModePicker(selected), kicker: "РЕЖИМ", size: 22);
            Control(map, catalog.biomes[biome].name + "  ›", () => ShowArenaPicker(selected), kicker: "АРЕНА", size: 22);

            // Primary Gold CTA (or Resume + New Run).
            if (pendingCheckpoint == null)
                Control(Top(dock, "Начать забег", 0, 1, 158, 76, 16, 16), "НАЧАТЬ ЗАБЕГ", () => StartRun(selectedMode), true, size: 28);
            else
            {
                Control(Top(dock, "Продолжить", 0, .62f, 158, 76, 16, 5),
                    pendingCheckpoint.checkpoint.finished ? "К ИТОГАМ  ›" : "ПРОДОЛЖИТЬ  ›", ResumeCheckpoint, true, size: 25);
                Control(Top(dock, "Новый забег", .62f, 1, 158, 76, 5, 16),
                    "НОВЫЙ", () => StartRun(selectedMode), size: 21);
            }

            // Clean 4-item tactical bottom nav row inside dock.
            Control(Top(dock, "Герои", 0, .5f, 246, 56, 16, 5), "Герои", () => ShowHeroes(), size: 21);
            Control(Top(dock, "Пробуждение", .5f, 1, 246, 56, 5, 16), "Пробуждение", ShowAwakening, size: 21);
            Control(Top(dock, "Врата", 0, .5f, 310, 54, 16, 5), "Врата", ShowGates, size: 21);
            Control(Top(dock, "Настройки", .5f, 1, 310, 54, 5, 16), "Настройки", ShowSettings, size: 21);
        }

        private void DrawPortraitBadge(RectTransform rect, HeroSpec heroSpec)
        {
            Color accent = Html(heroSpec.color, Gold);
            PaintRounded(rect, accent);
            var inner = Stretch(rect, "Рамка портрета", 2, 2, 2, 2);
            PaintRounded(inner, Void);
            var tex = HeroPortrait(heroSpec.model);
            if (tex)
            {
                var img = Stretch(inner, "Фото", 1, 1, 1, 1).gameObject.AddComponent<RawImage>();
                img.texture = tex;
                img.raycastTarget = false;
            }
            else
            {
                Caption(Stretch(inner, "Инициал", 2, 2, 2, 2),
                    string.IsNullOrEmpty(heroSpec.name) ? "?" : heroSpec.name.Substring(0, 1),
                    24, accent, TextAnchor.MiddleCenter, true);
            }
        }

        private Button HeroRow(HeroSpec entry, string state, float y, Action action, bool selected)
        {
            var rect = Top(Content, entry.name, 0, 1, ContentY(y), 104, 30, 30);
            var button = Control(rect, null, action, accented: selected);
            var portrait = MakeRect(rect, "Портрет", new Vector2(0, .5f), new Vector2(0, .5f),
                new Vector2(14, -36), new Vector2(86, 36));
            DrawPortraitBadge(portrait, entry);
            Caption(Top(rect, "Название", 0, 1, 10, 36, 102, 34), entry.name, 28, selected ? GoldSoft : Paper, bold: true);
            Caption(Top(rect, "Статус", 0, 1, 46, 26, 102, 34), state, 18, selected ? Ion : Gold, bold: selected);
            Caption(Top(rect, "Характеристики", 0, 1, 72, 24, 102, 34),
                $"ОЗ {entry.health:0}   ·   СИЛА {entry.power}   ·   МАГНИТ {entry.magnet:0.0}", 16, Mist);
            Caption(Top(rect, "Переход", 1, 1, 30, 40, -30, 8), "›", 26, selected ? Gold : Ion, TextAnchor.MiddleCenter, true);
            return button;
        }

        private Button OfferCard(AbilitySpec offer, RunFocus focus, float y, Action action, bool matchesFocus)
        {
            var rect = Top(Content, offer.name, 0, 1, ContentY(y), 148, 30, 30);
            Color rarityColor = offer.rarity == 2 ? RarityEpic : offer.rarity == 1 ? RarityRare : RarityCommon;
            string rarityLabel = offer.rarity == 2 ? "ЭПИЧЕСКОЕ" : offer.rarity == 1 ? "РЕДКОЕ" : "ОБЫЧНОЕ";
            var button = Control(rect, null, action, accented: matchesFocus);
            Paint(Top(rect, "Полоса редкости", 0, 1, 0, 3, 12, 12), rarityColor);

            var iconBox = MakeRect(rect, "Иконка способности", new Vector2(0, .5f), new Vector2(0, .5f),
                new Vector2(16, -38), new Vector2(92, 38));
            PaintRounded(iconBox, rarityColor);
            var iconInner = Stretch(iconBox, "Фон иконки", 2, 2, 2, 2);
            PaintRounded(iconInner, Void);
            var tex = AbilityIcon(offer.id);
            if (tex)
            {
                var img = Stretch(iconInner, "Графика", 4, 4, 4, 4).gameObject.AddComponent<RawImage>();
                img.texture = tex;
                img.raycastTarget = false;
            }
            else
            {
                Caption(Stretch(iconInner, "Код", 2, 2, 2, 2), $"{offer.id + 1:00}", 24, rarityColor, TextAnchor.MiddleCenter, true);
            }

            Caption(Top(rect, "Редкость", 0, 1, 12, 22, 108, 22),
                $"{rarityLabel}   ·   {FocusName(focus)}", 15, rarityColor, bold: true);
            Caption(Top(rect, "Название", 0, 1, 36, 36, 108, 22), offer.name, 28, Paper, bold: true);
            Caption(Top(rect, "Описание", 0, 1, 74, 28, 108, 22), offer.description, 20, GoldSoft);
            Caption(Top(rect, "Тактика", 0, 1, 104, 34, 108, 22), FocusRule(focus), 15, Mist);
            return button;
        }

        private void ShowModePicker(HeroSpec selected)
        {
            NewPage(true);
            Section("01.1  /  ВЫЛАЗКА", "Режим", "Выбери правила следующего забега");
            Row("01", "Бесконечный", "ВЫЖИВАЙ КАК МОЖНО ДОЛЬШЕ", 242, () =>
            {
                selectedMode = RunMode.Endless;
                ShowMenu();
            }, selectedMode == RunMode.Endless);
            Row("02", "60 секунд", "НАБЕРИ МАКСИМУМ ОЧКОВ ЗА МИНУТУ", 357, () =>
            {
                selectedMode = RunMode.Sprint;
                ShowMenu();
            }, selectedMode == RunMode.Sprint);
            Back("В штаб", ShowMenu);
        }

        private void ShowArenaPicker(HeroSpec selected)
        {
            NewPage(true);
            Section("01.2  /  ВЫЛАЗКА", "Арена", "Выбери локацию следующего забега");
            ScrollBody(251 + catalog.biomes.Length * 107);
            for (int i = 0; i < catalog.biomes.Length; i++)
            {
                int index = i;
                bool active = i == biome;
                string title = ArenaName(i) ?? catalog.biomes[i].name;
                Row($"{i + 1:00}", title, active ? "ВЫБРАНА" : "ВЫБРАТЬ АРЕНУ",
                    240 + i * 107, () => { biome = index; ShowMenu(); }, active, 94);
            }
            Back("В штаб", ShowMenu);
        }

        private static string ModeName(RunMode mode) =>
            mode == RunMode.Endless ? "Бесконечный" : mode == RunMode.Gate ? "Врата" : "60 секунд";

        private void DrawCombatHud()
        {
            // Full-screen damage flash overlay (alpha 0 normally).
            damageOverlay = Paint(Stretch(page, "Вспышка урона", 0, 0, 0, 0), new Color(.92f, .14f, .20f, 0f));

            // 1. Sleek Top Tactical Bar (1:1 Depot Nine style: ONE MORE | 00:56 | M | 60 FPS | ||).
            var topBar = Top(page, "Боевой HUD", 0, 1, 6, 58, 12, 12);
            PaintRounded(topBar, Obsidian);
            Paint(Top(topBar, "Золотой акцент", 0, 1, 0, 2, 10, 10), Gold);
            Caption(Top(topBar, "Лого", 0, .34f, 6, 46, 16, 4), "ONE MORE", 24, Paper, bold: true);
            combatTime = Caption(Top(topBar, "Таймер", .34f, .62f, 4, 50, 4, 4), "", 32, Gold, TextAnchor.MiddleCenter, true);

            musicControl = Top(topBar, "Музыка", .62f, .72f, 9, 40, 2, 2);
            Control(musicControl, null, () =>
            {
                if (music && music.clip)
                {
                    if (music.isPlaying) music.Stop(); else music.Play();
                    PlayerPrefs.SetInt("music-on", music.isPlaying ? 1 : 0);
                    PlayerPrefs.Save();
                }
                RefreshHud();
            });
            musicToggleText = Caption(Stretch(musicControl, "Знак музыки", 2, 2, 2, 2), "M", 19, Ion, TextAnchor.MiddleCenter, true);

            combatFps = Caption(Top(topBar, "FPS", .72f, .86f, 8, 42, 2, 2), "60 FPS", 15, Ion, TextAnchor.MiddleCenter, true);

            pauseControl = Top(topBar, "Пауза", .86f, 1, 9, 40, 2, 8);
            Control(pauseControl, "II", Pause, size: 20);

            // 2. Twin Floating Tactical Corner Badges (Hero Portrait left, Score/Combo right).
            var heroBadge = Top(page, "Карточка бойца", 0, .48f, 72, 66, 12, 4);
            PaintRounded(heroBadge, Obsidian);
            Paint(Stretch(heroBadge, "Линия бойца", 0, 10, 0, 10, .016f), Gold);
            DrawPortraitBadge(MakeRect(heroBadge, "Портрет HUD", new Vector2(0, .5f), new Vector2(0, .5f),
                new Vector2(12, -24), new Vector2(60, 24)), run.Hero);
            combatHero = Caption(Top(heroBadge, "Имя и уровень", 0, 1, 8, 28, 70, 8), "", 20, Paper, bold: true);
            combatFocus = Caption(Top(heroBadge, "Тактика", 0, 1, 36, 22, 70, 8), "", 15, Mist, bold: true);

            var scoreBadge = Top(page, "Карточка счёта", .52f, 1, 72, 66, 4, 12);
            PaintRounded(scoreBadge, Obsidian);
            Paint(MakeRect(scoreBadge, "Линия счёта", new Vector2(1, 0), new Vector2(1, 1), new Vector2(-4, 10), new Vector2(0, -10)), Ion);
            combatScore = Caption(Top(scoreBadge, "Счёт", 0, 1, 8, 28, 12, 16), "", 21, Paper, TextAnchor.MiddleRight, true);
            combatCombo = Caption(Top(scoreBadge, "Комбо", 0, 1, 36, 22, 12, 16), "", 16, Gold, TextAnchor.MiddleRight, true);

            // Center floating notice.
            notice = Caption(Top(page, "Полученная ячейка", .06f, .94f, 146, 42), "", 19, Ion,
                TextAnchor.MiddleCenter, true);

            // 3. Bottom Full-Width Health + XP Telemetry Strip (matching Depot Nine screenshot).
            var footer = Bottom(page, "Нижняя панель", 0, 1, 10, 84, 12, 12);
            PaintRounded(footer, Obsidian);
            Paint(Top(footer, "Линия панели", 0, 1, 0, 2, 10, 10), Gold);
            combatHealth = Caption(Top(footer, "Здоровье", 0, .50f, 8, 26, 14, 4), "", 17, Paper, bold: true);
            combatXp = Caption(Top(footer, "Опыт", .50f, 1, 8, 26, 4, 14), "", 16, Ion, TextAnchor.MiddleRight, true);
            healthFill = Meter(Top(footer, "Шкала здоровья", 0, 1, 39, 14, 14, 14), Gold);
            xpFill = Meter(Top(footer, "Шкала опыта", 0, 1, 61, 8, 14, 14), Ion);

            // 4. Floating Right-Side Action Pills (Synthesis & Echo).
            fusionControl = Bottom(page, "Синтез", .62f, 1, 106, 62, 4, 12);
            var fusionBtn = Control(fusionControl, null, ShowFusion, true);
            synthesisPanel = fusionBtn.targetGraphic as Image;
            synthesisText = Caption(Stretch(fusionControl, "Заряд синтеза", 8, 3, 8, 3),
                "", 21, Void, TextAnchor.MiddleCenter, true);

            echoControl = Bottom(page, "Эхо маршрута", .62f, 1, 178, 56, 4, 12);
            echoButton = Control(echoControl, null, () =>
            {
                if (!run.TriggerEcho()) return;
                SaveCheckpoint(run);
                ShowNotice("ЭХО ИДЁТ НАЗАД ПО ТВОЕМУ СЛЕДУ");
                RefreshHud();
            }, accented: true);
            echoText = Caption(Stretch(echoControl, "Заряд эха", 8, 3, 8, 3), "", 18, Ion, TextAnchor.MiddleCenter, true);

            if (!hasMoved)
            {
                var hint = Bottom(page, "Подсказка движения", 0, .58f, 108, 54, 12, 6);
                Card(hint);
                stickHint = Caption(Stretch(hint, "Текст подсказки", 12, 3, 10, 3),
                    "Потяни пальцем, чтобы двигаться", 17, Mist, TextAnchor.MiddleCenter);
            }
        }

        private void ShowNotice(string message)
        {
            if (!notice) return;
            notice.text = message;
            noticeUntil = Time.unscaledTime + 2.7f;
        }

        private static string FocusName(RunFocus focus) =>
            focus == RunFocus.Assault ? "ШТУРМ" : focus == RunFocus.Endurance ? "СТОЙКОСТЬ" :
            focus == RunFocus.Scavenge ? "ПОИСК" : "БЕЗ СТИЛЯ";

        private static string FocusRule(RunFocus focus) =>
            focus == RunFocus.Assault ? "ШТУРМ: +1 ОПЫТ ЗА 4 УБИЙСТВА · ВОЛНЫ ИЗ ПРОХОДОВ" :
            focus == RunFocus.Endurance ? "СТОЙКОСТЬ: ЗАЩИТА СЕЙЧАС · ВОЛНЫ С ФЛАНГОВ" :
            focus == RunFocus.Scavenge ? "ПОИСК: БОЛЬШЕ ОПЫТА ЗА ОСКОЛКИ · ВОЛНЫ У ДОБЫЧИ" : "ОБЫЧНЫЙ ОПЫТ";

        private void UpdateWaveMarker()
        {
            FieldPoint? incoming = run.IncomingWave;
            if (!incoming.HasValue)
            {
                if (waveMarker) waveMarker.enabled = false;
                return;
            }
            if (!waveMarker)
            {
                var marker = new GameObject("Предупреждение о волне");
                marker.transform.SetParent(world.transform, false);
                waveMarker = marker.AddComponent<LineRenderer>();
                waveMarker.sharedMaterial = ShotMaterial();
                waveMarker.positionCount = 24;
                waveMarker.loop = true;
                waveMarker.useWorldSpace = true;
                waveMarker.alignment = LineAlignment.View;
            }
            var spawn = incoming.Value;
            if (!markedWave.HasValue || markedWave.Value != spawn)
            {
                markedWave = spawn;
                for (int i = 0; i < waveMarker.positionCount; i++)
                {
                    float angle = 2f * Mathf.PI * i / waveMarker.positionCount;
                    waveMarker.SetPosition(i, Point(spawn + new FieldPoint(Mathf.Cos(angle), Mathf.Sin(angle)) * .95f)
                        + Vector3.up * .11f);
                }
            }
            waveMarker.enabled = true;
            float t = 1f - Mathf.Clamp01(run.IncomingWaveTime / .65f);
            waveMarker.startWidth = waveMarker.endWidth = Mathf.Lerp(.07f, .16f, t);
            waveMarker.startColor = waveMarker.endColor = new Color(1f, .64f, .30f, Mathf.Lerp(.55f, .95f, t));
        }

        private void ClearBossMarkers()
        {
            for (int i = 0; i < bossLines.Length; i++) bossLines[i] = null;
            markedTelegraphUntil = -1;
            if (bossFillObject) bossFillObject.SetActive(false);
        }

        private void UpdateBossTelegraph()
        {
            Actor boss = run.ActiveBoss;
            if (boss == null || !boss.TelegraphActive)
            {
                foreach (var line in bossLines) if (line) line.enabled = false;
                UpdateBossDangerFill(null, false, 1f);
                return;
            }
            bool refreshVertices = markedTelegraphUntil != boss.TelegraphUntil;
            float remaining = Mathf.Clamp01((boss.TelegraphUntil - run.Elapsed) / BossRules.ForBiome(run.Biome).Windup);
            UpdateBossDangerFill(boss, refreshVertices, remaining);
            for (int loop = 0; loop < bossLines.Length; loop++)
            {
                int count = boss.Telegraph.PointCount(loop);
                if (count == 0)
                {
                    if (bossLines[loop]) bossLines[loop].enabled = false;
                    continue;
                }
                var line = bossLines[loop];
                if (!line)
                {
                    var go = new GameObject("Опасная зона босса");
                    go.transform.SetParent(world.transform, false);
                    line = go.AddComponent<LineRenderer>();
                    line.sharedMaterial = ShotMaterial();
                    line.useWorldSpace = true;
                    line.loop = true;
                    line.alignment = LineAlignment.View;
                    bossLines[loop] = line;
                }
                line.enabled = true;
                if (refreshVertices || line.positionCount != count)
                {
                    line.positionCount = count;
                    for (int i = 0; i < count; i++)
                        line.SetPosition(i, Point(boss.Telegraph.Point(loop, i)) + Vector3.up * .14f);
                }
                line.startWidth = line.endWidth = Mathf.Lerp(.16f, .08f, remaining);
                line.startColor = line.endColor = new Color(1f, .22f, .14f, Mathf.Lerp(.98f, .55f, remaining));
            }
            markedTelegraphUntil = boss.TelegraphUntil;
        }

        private void UpdateBossHud()
        {
            Actor boss = run.ActiveBoss;
            if (boss == null)
            {
                if (bossHudRoot) bossHudRoot.SetActive(false);
                return;
            }
            if (!bossHudRoot)
            {
                var card = Top(page, "Босс", .12f, .88f, 194, 54, 8, 8);
                bossHudRoot = card.gameObject;
                PaintRounded(card, Obsidian);
                Paint(Top(card, "Полоса босса", 0, 1, 0, 2, 10, 10), Crimson);
                bossLabel = Caption(Top(card, "Имя босса", 0, 1, 4, 28, 12, 12), "", 18, Paper, TextAnchor.MiddleCenter, true);
                bossHealthFill = Meter(Top(card, "Здоровье босса", 0, 1, 36, 9, 12, 12), Crimson);
            }
            bossHudRoot.SetActive(true);
            bossLabel.text = BossRules.ForBiome(run.Biome).Name.ToUpperInvariant() + (boss.TelegraphActive ? "   ·   АТАКА!" : "");
            bossLabel.color = boss.TelegraphActive ? Crimson : Paper;
            SetMeter(bossHealthFill, boss.Health, boss.Maximum);
        }

        private void UpdateEchoMarker()
        {
            if (!run.Echo.IsActive)
            {
                if (echoMarker) echoMarker.enabled = false;
                return;
            }
            if (!echoMarker)
            {
                var go = new GameObject("Эхо маршрута");
                go.transform.SetParent(world.transform, false);
                echoMarker = go.AddComponent<LineRenderer>();
                echoMarker.sharedMaterial = ShotMaterial();
                echoMarker.positionCount = 20;
                echoMarker.loop = true;
                echoMarker.useWorldSpace = true;
                echoMarker.alignment = LineAlignment.View;
            }
            echoMarker.enabled = true;
            float ratio = Mathf.Clamp01(run.Echo.Remaining / RunEcho.ReplaySeconds);
            var center = run.Echo.Position;
            float radius = .65f + (1f - ratio) * .30f;
            for (int i = 0; i < echoMarker.positionCount; i++)
            {
                float angle = 2f * Mathf.PI * i / echoMarker.positionCount;
                echoMarker.SetPosition(i, Point(center + new FieldPoint(Mathf.Cos(angle), Mathf.Sin(angle)) * radius) + Vector3.up * .25f);
            }
            echoMarker.startWidth = echoMarker.endWidth = .13f;
            echoMarker.startColor = echoMarker.endColor = new Color(.32f, .94f, .92f, Mathf.Lerp(.35f, .92f, ratio));
        }

        private void UpdateEchoHud()
        {
            if (!echoButton || !echoText) return;
            var echo = run.Echo;
            bool can = echo.CanTrigger(run.Position);
            echoButton.interactable = can;
            echoButton.targetGraphic.raycastTarget = can;
            echoText.color = can ? Ion : Mist;
            string caption = echo.IsActive ? $"ЭХО  {Mathf.CeilToInt(echo.Remaining)} с" :
                echo.Used >= RunEcho.UsesPerRun ? "Эхо исчерпано" :
                can ? "ВЫПУСТИТЬ ЭХО" : echo.IsCharged ? "Эхо: пройди дальше" : $"Эхо  {echo.Earned}/{RunEcho.KillsRequired}";
            if (caption != echoText.text) echoText.text = caption;
        }

        private bool AnyRecipeCraftable()
        {
            if (run == null) return false;
            foreach (var recipe in catalog.recipes)
                if (run.Loadout.CanCraft(recipe)) return true;
            return false;
        }

        private void RefreshHud()
        {
            if (!combatTime || run == null) return;
            var loadout = run.Loadout;
            int time = InterfaceRules.ClockSeconds(run.Mode, run.Elapsed);
            combatTime.color = InterfaceRules.TimerWarning(run.Mode, time) ? Crimson : Gold;
            combatTime.text = $"{time / 60:00}:{time % 60:00}";
            if (combatFps) combatFps.text = $"{Mathf.RoundToInt(smoothedFps)} FPS";
            if (musicToggleText) musicToggleText.color = music && music.isPlaying ? Ion : Mist;
            if (combatHero) combatHero.text = $"{run.Hero.name} · {run.Level}";
            if (combatFocus)
            {
                string modeLabel = run.Focus != RunFocus.Neutral ? FocusName(run.Focus) : ModeName(run.Mode).ToUpperInvariant();
                if (run.VehicleRemaining > 0f) modeLabel = $"ТЕХНИКА · {Mathf.CeilToInt(run.VehicleRemaining)} С";
                combatFocus.text = modeLabel;
                combatFocus.color = run.VehicleRemaining > 0f ? Gold : Mist;
            }
            if (combatScore) combatScore.text = $"СЧЁТ {run.Score}";
            if (combatCombo) combatCombo.text = $"КОМБО ×{Mathf.Max(1, run.Combo)}";
            combatHealth.text = $"{Mathf.CeilToInt(loadout.Health)} / {loadout.Stats.health:0} ОЗ";
            int wait = Mathf.Max(0, Mathf.CeilToInt(run.NextUpgradeAt - run.Elapsed));
            string xp = run.ExperienceTarget == 0 ? "МАКС. УРОВЕНЬ" : run.Experience >= run.ExperienceTarget && wait > 0
                ? $"УСИЛЕНИЕ {wait} С" : $"{run.Experience} / {run.ExperienceTarget} ОПЫТ";
            combatXp.text = xp;
            SetMeter(healthFill, loadout.Health, loadout.Stats.health);
            healthFill.GetComponent<Graphic>().color = loadout.Health <= loadout.Stats.health * .25f ? Crimson : Gold;
            if (run.ExperienceTarget == 0) SetMeter(xpFill, 1, 1);
            else SetMeter(xpFill, run.Experience, run.ExperienceTarget);

            bool craftable = AnyRecipeCraftable();
            if (synthesisText && (displayedCharge != loadout.SynthesisCharge || displayedCraftable != craftable))
            {
                displayedCharge = loadout.SynthesisCharge;
                displayedCraftable = craftable;
                synthesisText.text = craftable ? $"СИНТЕЗ ★ {displayedCharge}" : $"Синтез  {displayedCharge}  ›";
                if (synthesisPanel) synthesisPanel.color = craftable ? Gold : Ion;
            }
            UpdateBossHud();
            UpdateEchoHud();
            if (notice && Time.unscaledTime > noticeUntil && notice.text.Length != 0) notice.text = "";
        }

        private void SaveFinishedRun(RunSimulation finished)
        {
            bool saved = finished.TryRecordResult(profile, Save, out RunReward reward);
            if (saved)
            {
                DiscardCheckpoint();
                pendingCheckpoint = null;
            }
            lastResult = saved ? $"Последний забег  ·  +{reward.Credits} кр.  ·  {finished.Score} очк." : "Профиль не сохранён";
            ShowResults(finished, saved, reward);
        }

        private void ShowResults(RunSimulation finished, bool saved, RunReward reward)
        {
            NewPage(true);
            Section("СВОДКА  /  " + ModeName(finished.Mode), finished.Cleared ? "Врата пройдены" : "Забег окончен",
                saved ? "Результат сохранён в профиль" : "Не сохранено. Награда пока не начислена");
            ScrollBody(951);
            Metric(Top(Content, "Очки", 0, 1, ContentY(233), 133, 36, 36), "ИТОГОВЫЙ СЧЁТ", finished.Score.ToString(), 55);
            Metric(Top(Content, "Кредиты", 0, .5f, ContentY(383), 97, 36, 7), saved ? "НАЧИСЛЕНО КР." : "ОЖИДАЕТ КР.", $"+{reward.Credits}");
            Metric(Top(Content, "Опыт охотника", .5f, 1, ContentY(383), 97, 7, 36), "ОПЫТ ОХОТНИКА", $"+{reward.HunterXp}");
            Label(reward.CountsForQuests
                ? $"Бой +{reward.Combat}   ·   Время +{reward.Survival}   ·   Цель +{reward.Objective}" +
                    (reward.FirstGate > 0 ? $"   ·   Первые врата +{reward.FirstGate}" : "")
                : "Нужно 12 сек. и победа над врагом или 3 осколка. За победу во вратах награда сразу.", 495, 60, 21);
            var duration = TimeSpan.FromSeconds(finished.Elapsed);
            Label($"Уровень {finished.Level}    ·    Повержено {finished.Kills}    ·    Осколки {finished.Collected}", 571, 56, 22);
            Label($"Время в забеге: {(int)duration.TotalMinutes:00}:{duration.Seconds:00}", 638, 38, 20);
            if (saved)
                Button("Повторить забег   ›", 710, () => StartRun(finished.Mode, finished.GateRank), true);
            else
                Button("Повторить сохранение", 710, () => SaveFinishedRun(finished), true);
            Back(saved ? "В штаб" : "В штаб без награды", ShowMenu);
            if (!saved) pageBack = null;
        }

        private void Section(string kicker, string title, string detail)
        {
            Caption(Top(page, "Раздел", 0, 1, 36, 28, 34, 34), kicker, 18, Gold, bold: true);
            Header(title);
            Caption(Top(page, "Описание", 0, 1, 162, 42, 34, 34), detail, 22, Mist);
            Paint(Top(page, "Разделитель", 0, 1, 212, 2, 34, 34), new Color(Ion.r, Ion.g, Ion.b, .35f));
        }

        private void Header(string title) =>
            Caption(Top(page, "Заголовок", 0, 1, 68, 90, 32, 32), title, 60, Paper, bold: true);

        private Text Label(string title, float y, float height, int size) =>
            Caption(Top(Content, "Сообщение", 0, 1, ContentY(y), height, 36, 36), title, size, Mist);

        private Button Button(string title, float y, Action action, bool primary = false) =>
            Control(Top(Content, title, 0, 1, ContentY(y), 74, 34, 34), title, action, primary);

        private void Back(string title, Action action)
        {
            pageBack = action;
            Control(Bottom(page, title, 0, 1, 22, 72, 34, 34), "‹   " + title, action);
        }

        private Button Row(string tag, string title, string detail, float y, Action action, bool featured = false, float height = 100)
        {
            var rect = Top(Content, title, 0, 1, ContentY(y), height, 32, 32);
            var button = Control(rect, null, action, accented: featured);
            var badge = MakeRect(rect, "Индекс", new Vector2(0, .5f), new Vector2(0, .5f),
                new Vector2(14, -26), new Vector2(70, 26));
            PaintRounded(badge, Void);
            Caption(Stretch(badge, "Ранг", 2, 0, 2, 0), tag, 20, featured ? Gold : Ion, TextAnchor.MiddleCenter, true);
            Caption(Top(rect, "Название", 0, 1, 10, 36, 86, 32), title, 27, featured ? GoldSoft : Paper, bold: true);
            Caption(Top(rect, "Подробности", 0, 1, 48, height - 54, 86, 32), detail, 19, Mist);
            Caption(Top(rect, "Переход", 1, 1, (height - 38) * .5f, 38, -28, 8), "›", 25, featured ? Gold : Ion, TextAnchor.MiddleCenter, true);
            return button;
        }

        private void Metric(RectTransform rect, string title, string value, int size = 33)
        {
            Card(rect);
            Caption(Top(rect, "Единица", 0, 1, 8, 24, 16, 16), title, 16, Gold, bold: true);
            Caption(Stretch(rect, "Значение", 16, 32, 16, 8), value, size, Paper, bold: true);
        }

        private Button Control(RectTransform rect, string title, Action action, bool primary = false,
            string kicker = null, bool accented = false, int size = 25)
        {
            var panel = Card(rect, accented, primary);
            panel.raycastTarget = true;
            var button = rect.gameObject.AddComponent<Button>();
            button.targetGraphic = panel;
            var states = button.colors;
            states.normalColor = Color.white;
            states.highlightedColor = new Color(.98f, .99f, 1f);
            states.pressedColor = new Color(.78f, .86f, .90f);
            states.selectedColor = Color.white;
            states.disabledColor = new Color(.52f, .58f, .64f, .72f);
            states.fadeDuration = .08f;
            button.colors = states;
            button.onClick.AddListener(() => action());
            if (title != null)
            {
                Color color = primary ? Void : Paper;
                if (kicker != null)
                    Caption(Top(rect, "Тип", 0, 1, 5, 22, 14, 14), kicker, 14, Gold, bold: true);
                Caption(Stretch(rect, "Действие", 14, kicker != null ? 26 : 4, 14, 4), title, size,
                    color, kicker != null ? TextAnchor.MiddleLeft : TextAnchor.MiddleCenter, true);
            }
            return button;
        }

        private Image Card(RectTransform rect, bool accent = false, bool primary = false)
        {
            Color borderColor = primary ? GoldSoft : accent ? Gold : BorderSubtle;
            Color fillColor = primary ? Gold : accent ? GlassHover : GlassPanel;
            PaintRounded(Stretch(rect, "Контур", 0, 0, 0, 0), borderColor);
            var surface = PaintRounded(Stretch(rect, "Поверхность", 2, 2, 2, 2), fillColor);
            if (!primary)
                Paint(Stretch(rect, "Маркер", 2, 12, 0, 12, .012f), accent ? Gold : new Color(Ion.r, Ion.g, Ion.b, .45f));
            return surface;
        }

        private RectTransform Meter(RectTransform rect, Color tint)
        {
            PaintRounded(rect, new Color(.14f, .20f, .28f, .92f), true);
            var fill = Stretch(rect, "Заполнение", 0, 0, 0, 0);
            PaintRounded(fill, tint, true);
            return fill;
        }

        private static void SetMeter(RectTransform fill, double value, double maximum)
        {
            fill.anchorMax = new Vector2(maximum > 0 ? Mathf.Clamp01((float)(value / maximum)) : 0, 1);
        }

        private Text Caption(RectTransform rect, string value, int size, Color tint,
            TextAnchor alignment = TextAnchor.MiddleLeft, bool bold = false)
        {
            var text = rect.gameObject.AddComponent<Text>();
            text.font = font;
            text.fontSize = size;
            text.fontStyle = bold ? FontStyle.Bold : FontStyle.Normal;
            text.alignment = alignment;
            text.color = tint;
            text.text = value;
            text.resizeTextForBestFit = true;
            text.resizeTextMinSize = Mathf.Min(size, Mathf.Clamp(size - 9, 12, 20));
            text.resizeTextMaxSize = size;
            text.raycastTarget = false;
            return text;
        }

        private static Image Paint(RectTransform rect, Color tint)
        {
            var graphic = rect.gameObject.AddComponent<Image>();
            graphic.color = tint;
            graphic.raycastTarget = false;
            return graphic;
        }

        private static RectTransform Top(RectTransform parent, string name, float a, float b, float offset,
            float height, float left = 0, float right = 0) =>
            Edge(parent, name, a, b, offset, height, left, right, Pin.Top);

        private static RectTransform Bottom(RectTransform parent, string name, float a, float b, float offset,
            float height, float left = 0, float right = 0) =>
            Edge(parent, name, a, b, offset, height, left, right, Pin.Bottom);

        private static RectTransform Edge(RectTransform parent, string name, float a, float b, float offset,
            float height, float left, float right, Pin pin)
        {
            float y = pin == Pin.Top ? 1 : 0;
            return MakeRect(parent, name, new Vector2(a, y), new Vector2(b, y),
                new Vector2(left, pin == Pin.Top ? -offset - height : offset),
                new Vector2(-right, pin == Pin.Top ? -offset : offset + height));
        }

        private static RectTransform Stretch(RectTransform parent, string name, float left, float top,
            float right, float bottom, float maxX = 1) =>
            MakeRect(parent, name, Vector2.zero, new Vector2(maxX, 1), new Vector2(left, bottom), new Vector2(-right, -top));

        private static RectTransform MakeRect(RectTransform parent, string name, Vector2 min, Vector2 max,
            Vector2 offsetMin, Vector2 offsetMax)
        {
            var rect = new GameObject(name, typeof(RectTransform)).GetComponent<RectTransform>();
            rect.SetParent(parent, false);
            rect.anchorMin = min;
            rect.anchorMax = max;
            rect.offsetMin = offsetMin;
            rect.offsetMax = offsetMax;
            return rect;
        }
    }
}
