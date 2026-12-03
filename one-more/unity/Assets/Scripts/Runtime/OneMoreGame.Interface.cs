using System;
using OneMore.Core;
using UnityEngine;
using UnityEngine.UI;
using FieldPoint = System.Numerics.Vector2;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame
    {
        private static readonly Color Paper = new Color32(242, 248, 250, 255);
        private static readonly Color Mist = new Color32(174, 193, 209, 255);
        private static readonly Color Ion = new Color32(98, 235, 208, 255);
        private static readonly Color Pulse = new Color32(198, 185, 255, 255);
        private static readonly Color Warning = new Color32(255, 141, 156, 255);
        private static readonly Color Void = new Color32(9, 15, 27, 255);
        private static readonly Color SurfaceColor = new Color32(20, 33, 51, 255);
        private static readonly Color Frame = new Color32(65, 92, 116, 255);

        private static readonly Color Amber = new Color32(255, 210, 135, 255);
        private Texture2D signalBackdrop;
        private Texture2D stationArt;
        private ScrollRect menuScroll;
        private RectTransform menuContent;
        private float desiredContentHeight;
        private Text stickHint;
        private Action pageBack;
        private Text synthesisText;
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
        private bool hasMoved;
        private Texture2D heroShade;
        private Text combatTime, combatScore, combatHealth, combatXp, notice;
        private RectTransform healthFill, xpFill, pauseControl, fusionControl, echoControl;

        private enum Pin { Top, Bottom }

        private void NewPage(bool opaque)
        {
            var previous = opaqueRoot ? opaqueRoot : page;
            if (previous)
            {
                previous.gameObject.SetActive(false);
                Destroy(previous.gameObject);
            }
            combatTime = combatScore = combatHealth = combatXp = notice = null;
            healthFill = xpFill = stick = knob = pauseControl = fusionControl = echoControl = null;
            echoButton = null;
            echoText = null;
            noticeUntil = 0;
            stickHint = null;
            synthesisText = null;
            displayedCharge = -1;
            bossHudRoot = null;
            bossLabel = null;
            bossHealthFill = null;
            menuContent = null;
            menuScroll = null;
            pageBack = null;
            profileTransferOpen = false;
            var canvasRoot = (RectTransform)canvas.transform;
            if (opaque)
            {
                // Cover the world across the whole viewport, including the area behind system cutouts.
                page = MakeRect(canvasRoot, "Экран", Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
                if (!stationArt) stationArt = Resources.Load<Texture2D>("OneMore/UI/signal-station");
                if (!stationArt && !signalBackdrop) signalBackdrop = MakeSignalTexture(false);
                var background = page.gameObject.AddComponent<RawImage>();
                background.texture = stationArt ? stationArt : signalBackdrop;
                background.raycastTarget = false;
                Paint(Stretch(page, "Подложка для текста", 0, 0, 0, 0), new Color(0.035f, .059f, .106f, .38f));
            }
            RectTransform outer = opaque ? page : canvasRoot;
            page = MakeRect(outer, "Безопасная зона", Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
            safeApplied = false;
            UpdateSafeArea();
            if (opaque)
            {
                // The next page destroys this full-screen container, not just its safe area.
                opaqueRoot = outer;
                Paint(Top(page, "Шкала сигнала", 0, 1, 0, 4), Ion);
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
            // Decorational front/back controls stay fixed. Only the list is draggable.
            var viewport = Stretch(page, "Область прокрутки", 0, 224, 0, 112);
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
            (fusionControl && RectTransformUtility.RectangleContainsScreenPoint(fusionControl, screenPoint)) ||
            (echoControl && echoButton && echoButton.interactable && RectTransformUtility.RectangleContainsScreenPoint(echoControl,screenPoint));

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
                    float edge = Mathf.Max(Mathf.SmoothStep(.96f, 0f, Mathf.InverseLerp(.16f, .67f, v)),
                        Mathf.SmoothStep(0f, .84f, Mathf.InverseLerp(.62f, 1f, v)));
                    pixels[y * w + x] = new Color(0.03f, .055f, .09f, edge);
                }
                else
                {
                    float glow = Mathf.Max(0, 1f - Vector2.Distance(new Vector2(u, v), new Vector2(.9f, .88f)) * 1.32f);
                    float grid = x % 8 == 0 || y % 8 == 0 ? .022f * v : 0;
                    pixels[y * w + x] = new Color(.032f + glow * .05f + grid, .06f + glow * .095f + grid,
                        .10f + glow * .13f + grid, 1);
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
        }

        private void DrawHub(HeroSpec selected)
        {
            NewPage(false);
            if (!heroShade) heroShade = MakeSignalTexture(true);
            var shade = Stretch(page, "Виньетка", 0, 0, 0, 0).gameObject.AddComponent<RawImage>();
            shade.texture = heroShade;
            shade.raycastTarget = false;

            Section("ШТАБ   /   СИГНАЛ АКТИВЕН", "ONE MORE", "ПРОТОКОЛ ВОЗВРАТА");
            var record = Top(page, "Рекорд", 0, .5f, 226, 89, 36, 6);
            var credits = Top(page, "Кредиты", .5f, 1, 226, 89, 6, 36);
            Metric(record, "РЕКОРД РЕЖИМА", (selectedMode == RunMode.Sprint ? profile.SprintBest : profile.Best).ToString());
            Metric(credits, "КРЕДИТЫ", profile.Credits.ToString());
            if (!string.IsNullOrEmpty(lastResult))
                Caption(Top(page, "Последний результат", 0, 1, 331, 31, 36, 36), lastResult, 19, Paper);

            // The hero stays a real model on the camera; the operation dock never covers the top half.
            var dock = Bottom(page, "Операционный пульт", 0, 1, 20, 404, 28, 28);
            Card(dock, true);
            Caption(Top(dock, "Выбранный герой", 0, 1, 12, 42, 18, 18), selected.name, 28, Paper, bold: true);

            var mode = Top(dock, "Режим", 0, .5f, 66, 70, 18, 6);
            var map = Top(dock, "Арена", .5f, 1, 66, 70, 6, 18);
            Control(mode, ModeName(selectedMode) + "   ›", () => ShowModePicker(selected), kicker: "РЕЖИМ");
            Control(map, catalog.biomes[biome].name + "   ›", () => ShowArenaPicker(selected), kicker: "АРЕНА");

            if (pendingCheckpoint == null)
                Control(Top(dock, "Начать забег", 0, 1, 151, 75, 18, 18), "Начать забег   ›", () => StartRun(selectedMode), true);
            else
            {
                Control(Top(dock, "Продолжить", 0, .61f, 151, 75, 18, 5),
                    pendingCheckpoint.checkpoint.finished ? "К итогам   ›" : "Продолжить   ›", ResumeCheckpoint, true);
                Control(Top(dock, "Новый забег", .61f, 1, 151, 75, 5, 18),
                    "Новый забег", () => StartRun(selectedMode), size: 22);
            }
            Control(Top(dock, "Герои", 0, .5f, 242, 64, 18, 6), "Герои", () => ShowHeroes());
            Control(Top(dock, "Пробуждение", .5f, 1, 242, 64, 6, 18), "Пробуждение", ShowAwakening);
            Control(Top(dock, "Врата", 0, .5f, 320, 64, 18, 6), "Врата", ShowGates);
            Control(Top(dock, "Настройки", .5f, 1, 320, 64, 6, 18), "Настройки", ShowSettings);
        }

        private void ShowModePicker(HeroSpec selected)
        {
            NewPage(true);
            Section("01.1  /  ВЫЛАЗКА", "Режим", "Выбери правила следующего забега");
            Row("01", "Бесконечный", "ВЫЖИВАЙ КАК МОЖНО ДОЛЬШЕ", 242, () =>
            {
                selectedMode = RunMode.Endless;
                DrawHub(selected);
            }, selectedMode == RunMode.Endless);
            Row("02", "60 секунд", "НАБЕРИ МАКСИМУМ ОЧКОВ ЗА МИНУТУ", 357, () =>
            {
                selectedMode = RunMode.Sprint;
                DrawHub(selected);
            }, selectedMode == RunMode.Sprint);
            Back("В штаб", () => DrawHub(selected));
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
                    240 + i * 107, () => { biome = index; DrawHub(selected); }, active, 94);
            }
            Back("В штаб", () => DrawHub(selected));
        }

        private static string ModeName(RunMode mode) =>
            mode == RunMode.Endless ? "Бесконечный" : mode == RunMode.Gate ? "Врата" : "60 секунд";

        private void DrawCombatHud()
        {
            var strip = Top(page, "Боевой HUD", 0, 1, 12, 162, 18, 18);
            Card(strip, true);
            combatTime = Caption(Top(strip, "Таймер", 0, .27f, 5, 52, 16, 5), "", 33, Ion, bold: true);
            Caption(Top(strip, "Тип таймера", 0, .28f, 52, 16, 16, 2),
                run.Mode == RunMode.Endless ? "ВРЕМЯ" : "ОСТАЛОСЬ", 14, Mist, bold: true);
            combatScore = Caption(Top(strip, "Счёт", .27f, .78f, 6, 49, 5, 6), "", 22, Paper);
            pauseControl = Top(strip, "Пауза", .78f, 1, 9, 52, 2, 9);
            Control(pauseControl, "Пауза", Pause, size: 20);
            combatHealth = Caption(Top(strip, "Здоровье", 0, 1, 65, 26, 16, 16), "", 19, Paper);
            healthFill = Meter(Top(strip, "Шкала здоровья", 0, 1, 92, 12, 16, 16), Ion);
            combatXp = Caption(Top(strip, "Опыт", 0, 1, 111, 26, 16, 16), "", 18, Mist);
            xpFill = Meter(Top(strip, "Шкала опыта", 0, 1, 138, 7, 16, 16), Pulse);
            notice = Caption(Top(page, "Полученная ячейка", .08f, .92f, 185, 48), "", 21, Ion,
                TextAnchor.MiddleCenter, true);
            fusionControl = Bottom(page, "Синтез", .63f, 1, 21, 76, 4, 18);
            Control(fusionControl, null, ShowFusion, true);
            synthesisText = Caption(Stretch(fusionControl, "Заряд синтеза", 8, 3, 8, 3),
                "", 25, Void, TextAnchor.MiddleCenter, true);
            echoControl = Bottom(page,"Эхо маршрута",.63f,1,110,70,4,18);
            echoButton = Control(echoControl,null,() =>
            {
                if (!run.TriggerEcho()) return;
                SaveCheckpoint(run);
                ShowNotice("ЭХО ИДЁТ НАЗАД ПО ТВОЕМУ СЛЕДУ");
                RefreshHud();
            }, accented:true);
            echoText = Caption(Stretch(echoControl,"Заряд эха",8,3,8,3),"",21,Ion,TextAnchor.MiddleCenter,true);
            if (!hasMoved)
            {
                var hint = Bottom(page, "Подсказка движения", 0, .59f, 23, 64, 18, 5);
                Card(hint);
                stickHint = Caption(Stretch(hint, "Текст подсказки", 13, 3, 10, 3),
                    "Потяни, чтобы двигаться", 19, Mist);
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
                    waveMarker.SetPosition(i, Point(spawn + new FieldPoint(Mathf.Cos(angle),Mathf.Sin(angle)) * .9f)
                        + Vector3.up * .11f);
                }
            }
            waveMarker.enabled = true;
            float t = 1f - Mathf.Clamp01(run.IncomingWaveTime / .65f);
            waveMarker.startWidth = waveMarker.endWidth = Mathf.Lerp(.06f,.14f,t);
            waveMarker.startColor = waveMarker.endColor = new Color(1f,.60f,.33f,Mathf.Lerp(.5f,.9f,t));
        }

        private void ClearBossMarkers()
        {
            for (int i = 0; i < bossLines.Length; i++) bossLines[i] = null;
            markedTelegraphUntil = -1;
        }

        private void UpdateBossTelegraph()
        {
            Actor boss = run.ActiveBoss;
            if (boss == null || !boss.TelegraphActive)
            {
                foreach (var line in bossLines) if (line) line.enabled = false;
                return;
            }
            bool refreshVertices = markedTelegraphUntil != boss.TelegraphUntil;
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
                    go.transform.SetParent(world.transform,false);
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
                        line.SetPosition(i,Point(boss.Telegraph.Point(loop,i)) + Vector3.up * .13f);
                }
                float remaining = Mathf.Clamp01((boss.TelegraphUntil - run.Elapsed) / BossRules.ForBiome(run.Biome).Windup);
                line.startWidth = line.endWidth = Mathf.Lerp(.14f,.075f,remaining);
                line.startColor = line.endColor = new Color(1f,.19f,.11f,Mathf.Lerp(.97f,.51f,remaining));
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
                var card = Top(page,"Босс",.15f,.85f,230,52,8,8);
                bossHudRoot = card.gameObject;
                Card(card,true);
                bossLabel = Caption(Top(card,"Имя босса",0,1,3,30,10,10),"",19,Paper,TextAnchor.MiddleCenter,true);
                bossHealthFill = Meter(Top(card,"Здоровье босса",0,1,37,7,10,10),Warning);
            }
            bossHudRoot.SetActive(true);
            bossLabel.text = BossRules.ForBiome(run.Biome).Name + (boss.TelegraphActive ? "   ·   АТАКА" : "");
            SetMeter(bossHealthFill,boss.Health,boss.Maximum);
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
                go.transform.SetParent(world.transform,false);
                echoMarker = go.AddComponent<LineRenderer>();
                echoMarker.sharedMaterial = ShotMaterial();
                echoMarker.positionCount = 16;
                echoMarker.loop = true;
                echoMarker.useWorldSpace = true;
                echoMarker.alignment = LineAlignment.View;
            }
            echoMarker.enabled = true;
            float ratio = Mathf.Clamp01(run.Echo.Remaining / RunEcho.ReplaySeconds);
            var center = run.Echo.Position;
            float radius = .63f + (1f-ratio) * .29f;
            for (int i = 0; i < echoMarker.positionCount; i++)
            {
                float angle = 2f * Mathf.PI * i / echoMarker.positionCount;
                echoMarker.SetPosition(i,Point(center + new FieldPoint(Mathf.Cos(angle),Mathf.Sin(angle)) * radius) + Vector3.up * .25f);
            }
            echoMarker.startWidth = echoMarker.endWidth = .12f;
            echoMarker.startColor = echoMarker.endColor = new Color(.29f,.93f,.88f,Mathf.Lerp(.3f,.86f,ratio));
        }

        private void UpdateEchoHud()
        {
            if (!echoButton || !echoText) return;
            var echo = run.Echo;
            bool can = echo.CanTrigger(run.Position);
            echoButton.interactable = can;
            echoButton.targetGraphic.raycastTarget = can;
            echoText.color = can ? Ion : Mist;
            string caption = echo.IsActive ? $"Эхо  {Mathf.CeilToInt(echo.Remaining)} с" :
                echo.Used >= RunEcho.UsesPerRun ? "Эхо использовано" :
                can ? "Выпустить эхо" : echo.IsCharged ? "Эхо: пройди дальше" : $"Эхо  {echo.Earned}/{RunEcho.KillsRequired}";
            if (caption != echoText.text) echoText.text = caption;
        }

        private void RefreshHud()
        {
            if (!combatTime || run == null) return;
            var loadout = run.Loadout;
            int time = InterfaceRules.ClockSeconds(run.Mode, run.Elapsed);
            combatTime.color = InterfaceRules.TimerWarning(run.Mode, time) ? Amber : Ion;
            combatTime.text = $"{time / 60:00}:{time % 60:00}";
            combatScore.text = $"{run.Score} очк.    ×{run.Combo}";
            combatHealth.text = $"ЗДОРОВЬЕ  {Mathf.CeilToInt(loadout.Health)} / {loadout.Stats.health:0}";
            int wait = Mathf.Max(0, Mathf.CeilToInt(run.NextUpgradeAt - run.Elapsed));
            string xp = run.ExperienceTarget == 0 ? "МАКСИМУМ" : run.Experience >= run.ExperienceTarget && wait > 0
                ? $"УСИЛЕНИЕ ЧЕРЕЗ {wait} С" : $"ОПЫТ {run.Experience}/{run.ExperienceTarget}";
            combatXp.text = $"УР. {run.Level}  /  {xp}  /  {FocusName(run.Focus)}";
            SetMeter(healthFill, loadout.Health, loadout.Stats.health);
            healthFill.GetComponent<Graphic>().color = loadout.Health <= loadout.Stats.health * .25f ? Warning : Ion;
            if (run.ExperienceTarget == 0) SetMeter(xpFill, 1, 1);
            else SetMeter(xpFill, run.Experience, run.ExperienceTarget);
            if (synthesisText && displayedCharge != loadout.SynthesisCharge)
            {
                displayedCharge = loadout.SynthesisCharge;
                synthesisText.text = $"Синтез  {displayedCharge}  ›";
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
                DiscardCheckpoint(); // A stale file is also rejected by profile.LastSettledRunId.
                pendingCheckpoint = null;
            }
            lastResult = saved ? $"Последний забег  /  +{reward.Credits} кр.  ·  {finished.Score} очк." : "Профиль не сохранён";
            ShowResults(finished, saved, reward);
        }

        private void ShowResults(RunSimulation finished, bool saved, RunReward reward)
        {
            NewPage(true);
            Section("СВОДКА  /  " + ModeName(finished.Mode), finished.Cleared ? "Врата пройдены" : "Забег окончен",
                saved ? "Результат сохранён" : "Не сохранено. Награда пока не начислена");
            ScrollBody(951);
            Metric(Top(Content, "Очки", 0, 1, ContentY(233), 133, 36, 36), "ИТОГОВЫЙ СЧЁТ", finished.Score.ToString(), 55);
            Metric(Top(Content, "Кредиты", 0, .5f, ContentY(383), 97, 36, 7), saved ? "НАЧИСЛЕНО КР." : "ОЖИДАЕТ КР.", $"+{reward.Credits}");
            Metric(Top(Content, "Опыт охотника", .5f, 1, ContentY(383), 97, 7, 36), "ОПЫТ ОХОТНИКА", $"+{reward.HunterXp}");
            Label(reward.CountsForQuests
                ? $"Бой +{reward.Combat}   ·   Время +{reward.Survival}   ·   Цель +{reward.Objective}" +
                    (reward.FirstGate > 0 ? $"   ·   Первые врата +{reward.FirstGate}" : "")
                : "Нужно 12 сек. и победа над врагом или 3 осколка. За победу во вратах награда сразу.", 495, 60, 22);
            var duration = TimeSpan.FromSeconds(finished.Elapsed);
            Label($"Уровень {finished.Level}    ·    Повержено {finished.Kills}    ·    Осколки {finished.Collected}", 571, 74, 22);
            Label($"Время в забеге: {(int)duration.TotalMinutes:00}:{duration.Seconds:00}", 642, 40, 20);
            if (saved)
                Button("Повторить забег   ›", 720, () => StartRun(finished.Mode, finished.GateRank), true);
            else
                Button("Повторить сохранение", 720, () => SaveFinishedRun(finished), true);
            Back(saved ? "В штаб" : "В штаб без награды", ShowMenu);
            if (!saved) pageBack = null; // Don't accidentally discard a pending settlement via Android Back.
        }

        private void Section(string kicker, string title, string detail)
        {
            Caption(Top(page, "Раздел", 0, 1, 38, 29, 36, 36), kicker, 19, Ion, bold: true);
            Header(title);
            Caption(Top(page, "Описание", 0, 1, 165, 42, 36, 36), detail, 23, Mist);
            Paint(Top(page, "Разделитель", 0, 1, 214, 2, 36, 36), Frame);
        }

        private void Header(string title) =>
            Caption(Top(page, "Заголовок", 0, 1, 72, 90, 34, 34), title, 64, Paper, bold: true);

        private Text Label(string title, float y, float height, int size) =>
            Caption(Top(Content, "Сообщение", 0, 1, ContentY(y), height, 38, 38), title, size, Mist);

        private Button Button(string title, float y, Action action, bool primary = false) =>
            Control(Top(Content, title, 0, 1, ContentY(y), 72, 36, 36), title, action, primary);

        private void Back(string title, Action action)
        {
            pageBack = action;
            Control(Bottom(page, title, 0, 1, 24, 73, 36, 36), "‹   " + title, action);
        }

        private Button Row(string tag, string title, string detail, float y, Action action, bool featured = false, float height = 100)
        {
            var rect = Top(Content, title, 0, 1, ContentY(y), height, 36, 36);
            var button = Control(rect, null, action, accented: featured);
            var badge = MakeRect(rect, "Индекс", new Vector2(0, .5f), new Vector2(0, .5f),
                new Vector2(13, -25), new Vector2(70, 25));
            Paint(badge, Void);
            Caption(Stretch(badge, "Ранг", 2, 0, 2, 0), tag, 21, featured ? Ion : Pulse, TextAnchor.MiddleCenter, true);
            Caption(Top(rect, "Название", 0, 1, 8, 38, 87, 30), title, 29, Paper, bold: true);
            Caption(Top(rect, "Подробности", 0, 1, 47, height - 53, 87, 31), detail, 20, Mist);
            Caption(Top(rect, "Переход", 1, 1, 6, 39, -28, 8), "›", 25, Ion, TextAnchor.MiddleCenter, true);
            return button;
        }

        private void Metric(RectTransform rect, string title, string value, int size = 33)
        {
            Card(rect);
            Caption(Top(rect, "Единица", 0, 1, 8, 26, 14, 14), title, 17, Mist, bold: true);
            Caption(Stretch(rect, "Значение", 14, 34, 14, 8), value, size, Paper, bold: true);
        }

        private Button Control(RectTransform rect, string title, Action action, bool primary = false,
            string kicker = null, bool accented = false, int size = 27)
        {
            var panel = Card(rect, accented, primary);
            panel.raycastTarget = true;
            var button = rect.gameObject.AddComponent<Button>();
            button.targetGraphic = panel;
            var states = button.colors;
            states.normalColor = Color.white;
            states.highlightedColor = new Color(.95f, .99f, 1);
            states.pressedColor = new Color(.70f, .83f, .87f);
            states.selectedColor = Color.white;
            states.disabledColor = new Color(.49f, .56f, .61f, .8f);
            states.fadeDuration = .08f;
            button.colors = states;
            button.onClick.AddListener(() => action());
            if (title != null)
            {
                Color color = primary ? Void : Paper;
                if (kicker != null)
                    Caption(Top(rect, "Тип", 0, 1, 4, 24, 12, 12), kicker, 15, Mist, bold: true);
                Caption(Stretch(rect, "Действие", 12, kicker != null ? 28 : 4, 12, 4), title, size,
                    color, kicker != null ? TextAnchor.MiddleLeft : TextAnchor.MiddleCenter, true);
            }
            return button;
        }

        private static Image Card(RectTransform rect, bool accent = false, bool primary = false)
        {
            Paint(Stretch(rect, "Контур", 0, 0, 0, 0), primary || accent ? Ion : Frame);
            var surface = Paint(Stretch(rect, "Поверхность", 2, 2, 2, 2), primary ? Ion : SurfaceColor);
            if (!primary)
            {
                Paint(Stretch(rect, "Маркер", 0, 9, 0, 9, .009f), accent ? Ion : Frame);
                if (accent)
                    Paint(Top(rect, "Индикатор", 1, 1, 0, 4, -26, 0), Ion);
            }
            return surface;
        }

        private static RectTransform Meter(RectTransform rect, Color tint)
        {
            Paint(rect, Frame);
            var fill = Stretch(rect, "Заполнение", 0, 0, 0, 0);
            Paint(fill, tint);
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
            text.resizeTextMinSize = Mathf.Clamp(size - 9, 13, 20);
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
