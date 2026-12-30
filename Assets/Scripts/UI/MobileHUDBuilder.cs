using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;
using CityOpenWorld.Core;
using CityOpenWorld.Player;
using CityOpenWorld.World;

namespace CityOpenWorld.UI
{
    /// <summary>
    /// Automatically builds a responsive, crisp mobile FPS HUD at runtime with zero prefab dependencies.
    /// Includes Left Virtual Joystick, Right Touch Look Pad, Jump / Sprint / Crouch / Respawn / Day-Night / Pause buttons,
    /// Crosshair, Stamina Bar, Collectibles Counter, FPS Readout, Minimap & District Banner.
    /// </summary>
    public class MobileHUDBuilder : MonoBehaviour
    {
        public MobileFPSController player;
        public DayNightCycle dayNightCycle;

        private Text _fpsText;
        private Text _scoreText;
        private Text _districtText;
        private Image _staminaFill;
        private GameObject _pausePanel;
        private float _fpsTimer;
        private int _frames;
        private float _districtHideTimer;

        private static Sprite _circleSprite;

        private void Start()
        {
            if (player == null) player = FindObjectOfType<MobileFPSController>();
            if (dayNightCycle == null) dayNightCycle = FindObjectOfType<DayNightCycle>();
            EnsureEventSystem();
            BuildCanvas();
        }

        private void Update()
        {
            // FPS counter
            _frames++;
            _fpsTimer += Time.unscaledDeltaTime;
            if (_fpsTimer >= 0.5f)
            {
                if (_fpsText != null)
                    _fpsText.text = $"{Mathf.RoundToInt(_frames / _fpsTimer)} FPS";
                _frames = 0;
                _fpsTimer = 0f;
            }

            // Stamina fill
            if (player != null && _staminaFill != null)
            {
                _staminaFill.fillAmount = player.CurrentStamina / Mathf.Max(1f, player.maxStamina);
            }

            // Score counter
            if (GameManager.Instance != null && _scoreText != null)
            {
                _scoreText.text = $"★ {GameManager.Instance.CollectedCount} / {GameManager.Instance.TotalCollectibles}";
            }

            // District banner auto-fade
            if (_districtText != null && _districtHideTimer > 0f)
            {
                _districtHideTimer -= Time.unscaledDeltaTime;
                Color c = _districtText.color;
                c.a = Mathf.Clamp01(_districtHideTimer * 1.4f);
                _districtText.color = c;
            }
        }

        public void ShowDistrictBanner(string districtName)
        {
            if (_districtText == null) return;
            _districtText.text = districtName;
            _districtHideTimer = 3.0f;
        }

        private void EnsureEventSystem()
        {
            if (FindObjectOfType<EventSystem>() == null)
            {
                var es = new GameObject("EventSystem");
                es.AddComponent<EventSystem>();
                es.AddComponent<StandaloneInputModule>();
            }
        }

        private static Sprite GetCircleSprite()
        {
            if (_circleSprite != null) return _circleSprite;
            int s = 128;
            var tex = new Texture2D(s, s, TextureFormat.RGBA32, false);
            float r = s * 0.5f;
            for (int y = 0; y < s; y++)
            {
                for (int x = 0; x < s; x++)
                {
                    float dx = x - r + 0.5f;
                    float dy = y - r + 0.5f;
                    float d = Mathf.Sqrt(dx * dx + dy * dy);
                    float a = Mathf.Clamp01(r - d);
                    tex.SetPixel(x, y, new Color(1f, 1f, 1f, a));
                }
            }
            tex.Apply();
            _circleSprite = Sprite.Create(tex, new Rect(0, 0, s, s), new Vector2(0.5f, 0.5f));
            return _circleSprite;
        }

        private void BuildCanvas()
        {
            var canvasGO = new GameObject("MobileHUD_Canvas");
            canvasGO.transform.SetParent(transform, false);
            var canvas = canvasGO.AddComponent<Canvas>();
            canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            canvas.sortingOrder = 10;

            var scaler = canvasGO.AddComponent<CanvasScaler>();
            scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            scaler.referenceResolution = new Vector2(1280, 720);
            scaler.matchWidthOrHeight = 0.5f;
            canvasGO.AddComponent<GraphicRaycaster>();

            Font uiFont = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");
            if (uiFont == null) uiFont = Resources.GetBuiltinResource<Font>("Arial.ttf");

            // 1. Right-side touch look pad (behind buttons)
            var lookGO = CreatePanel(canvasGO.transform, "LookPad", new Vector2(0.45f, 0f), new Vector2(1f, 1f), Vector2.zero, Vector2.zero, new Color(0, 0, 0, 0f));
            var lookPad = lookGO.AddComponent<MobileLookPad>();
            if (player != null) player.lookPad = lookPad;

            // 2. Left Virtual Joystick
            var joyBG = CreateImage(canvasGO.transform, "JoystickBG", GetCircleSprite(), new Color(1f, 1f, 1f, 0.22f));
            var joyRT = joyBG.rectTransform;
            joyRT.anchorMin = joyRT.anchorMax = new Vector2(0f, 0f);
            joyRT.pivot = new Vector2(0.5f, 0.5f);
            joyRT.anchoredPosition = new Vector2(150f, 145f);
            joyRT.sizeDelta = new Vector2(168f, 168f);

            var joyHandle = CreateImage(joyBG.transform, "JoystickHandle", GetCircleSprite(), new Color(0.22f, 0.74f, 0.97f, 0.85f));
            var hRT = joyHandle.rectTransform;
            hRT.anchorMin = hRT.anchorMax = new Vector2(0.5f, 0.5f);
            hRT.sizeDelta = new Vector2(72f, 72f);

            var joystick = joyBG.gameObject.AddComponent<VirtualJoystick>();
            joystick.background = joyRT;
            joystick.handle = hRT;
            joystick.handleRange = 54f;
            if (player != null) player.moveJoystick = joystick;

            // 3. Action Buttons (Right bottom cluster)
            CreateActionButton(canvasGO.transform, "JumpBtn", "JUMP", new Vector2(-110f, 125f), new Vector2(96f, 96f), new Color(0.06f, 0.65f, 0.91f, 0.72f), uiFont,
                () => { if (player != null) player.QueueJump(); }, null);

            CreateActionButton(canvasGO.transform, "SprintBtn", "RUN", new Vector2(-225f, 95f), new Vector2(82f, 82f), new Color(0.96f, 0.62f, 0.04f, 0.72f), uiFont,
                () => { if (player != null) player.SetSprintHeld(true); },
                () => { if (player != null) player.SetSprintHeld(false); });

            CreateActionButton(canvasGO.transform, "CrouchBtn", "LOW", new Vector2(-205f, 200f), new Vector2(72f, 72f), new Color(0.39f, 0.45f, 0.55f, 0.72f), uiFont,
                () => { if (player != null) player.ToggleCrouch(); }, null);

            // 4. Center Crosshair
            var ch = CreateImage(canvasGO.transform, "Crosshair", GetCircleSprite(), new Color(1f, 1f, 1f, 0.82f));
            ch.rectTransform.anchorMin = ch.rectTransform.anchorMax = new Vector2(0.5f, 0.5f);
            ch.rectTransform.sizeDelta = new Vector2(8f, 8f);
            ch.raycastTarget = false;

            // 5. Top-Left Minimap + Score
            var mapFrame = CreatePanel(canvasGO.transform, "MinimapFrame", new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(20f, -160f), new Vector2(160f, -20f), new Color(0.05f, 0.09f, 0.16f, 0.8f));
            var rawGO = new GameObject("MinimapRaw");
            rawGO.transform.SetParent(mapFrame.transform, false);
            var rawImg = rawGO.AddComponent<RawImage>();
            var rawRT = rawImg.rectTransform;
            rawRT.anchorMin = Vector2.zero; rawRT.anchorMax = Vector2.one;
            rawRT.offsetMin = new Vector2(4, 4); rawRT.offsetMax = new Vector2(-4, -4);

            var mmCtrl = gameObject.AddComponent<MinimapController>();
            mmCtrl.target = player != null ? player.transform : null;
            mmCtrl.minimapDisplay = rawImg;

            _scoreText = CreateText(canvasGO.transform, "ScoreText", "★ 0 / 0", uiFont, 20, TextAnchor.MiddleLeft,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(178f, -45f), new Vector2(190f, 36f), new Color(1f, 0.92f, 0.55f));

            _fpsText = CreateText(canvasGO.transform, "FPSText", "60 FPS", uiFont, 15, TextAnchor.MiddleLeft,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(178f, -72f), new Vector2(140f, 26f), new Color(0.8f, 0.9f, 1f, 0.85f));

            // 6. Stamina Bar (bottom center)
            var stBG = CreatePanel(canvasGO.transform, "StaminaBG", new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(-110f, 28f), new Vector2(110f, 38f), new Color(0f, 0f, 0f, 0.5f));
            var fillGO = new GameObject("StaminaFill");
            fillGO.transform.SetParent(stBG.transform, false);
            _staminaFill = fillGO.AddComponent<Image>();
            _staminaFill.color = new Color(0.22f, 0.74f, 0.97f, 0.95f);
            _staminaFill.type = Image.Type.Filled;
            _staminaFill.fillMethod = Image.FillMethod.Horizontal;
            var fRT = _staminaFill.rectTransform;
            fRT.anchorMin = Vector2.zero; fRT.anchorMax = Vector2.one; fRT.offsetMin = Vector2.zero; fRT.offsetMax = Vector2.zero;

            // 7. District Banner (top center)
            _districtText = CreateText(canvasGO.transform, "DistrictBanner", "", uiFont, 26, TextAnchor.MiddleCenter,
                new Vector2(0.5f, 1f), new Vector2(0.5f, 1f), new Vector2(0f, -52f), new Vector2(420f, 44f), new Color(1f, 1f, 1f, 0f));

            // 8. Top-Right Controls: Day/Night & Pause
            CreateTopButton(canvasGO.transform, "TimeBtn", "☀ / ☾", new Vector2(-130f, -24f), new Vector2(90f, 42f), uiFont, () =>
            {
                if (dayNightCycle != null) dayNightCycle.CyclePreset();
            });
            CreateTopButton(canvasGO.transform, "PauseBtn", "II", new Vector2(-28f, -24f), new Vector2(62f, 42f), uiFont, () =>
            {
                TogglePause();
            });

            // 9. Pause Menu Panel
            _pausePanel = CreatePanel(canvasGO.transform, "PauseMenu", Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero, new Color(0.04f, 0.06f, 0.12f, 0.78f));
            _pausePanel.SetActive(false);

            CreateText(_pausePanel.transform, "PauseTitle", "PAUSED", uiFont, 36, TextAnchor.MiddleCenter,
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0f, 120f), new Vector2(300f, 60f), Color.white);

            CreateMenuButton(_pausePanel.transform, "ResumeBtn", "RESUME", new Vector2(0f, 40f), uiFont, TogglePause);
            CreateMenuButton(_pausePanel.transform, "RespawnBtn", "RESPAWN AT PARK", new Vector2(0f, -25f), uiFont, () =>
            {
                if (player != null) player.Respawn();
                TogglePause();
            });
            CreateMenuButton(_pausePanel.transform, "SensPlusBtn", "LOOK SENS +", new Vector2(0f, -90f), uiFont, () =>
            {
                if (player != null) player.touchLookSensitivity = Mathf.Clamp(player.touchLookSensitivity + 0.04f, 0.06f, 0.45f);
            });
            CreateMenuButton(_pausePanel.transform, "SensMinusBtn", "LOOK SENS -", new Vector2(0f, -155f), uiFont, () =>
            {
                if (player != null) player.touchLookSensitivity = Mathf.Clamp(player.touchLookSensitivity - 0.04f, 0.06f, 0.45f);
            });
        }

        public void TogglePause()
        {
            if (_pausePanel == null) return;
            bool show = !_pausePanel.activeSelf;
            _pausePanel.SetActive(show);
            Time.timeScale = show ? 0f : 1f;
        }

        private GameObject CreatePanel(Transform parent, string name, Vector2 aMin, Vector2 aMax, Vector2 oMin, Vector2 oMax, Color col)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.color = col;
            var rt = img.rectTransform;
            rt.anchorMin = aMin; rt.anchorMax = aMax;
            rt.offsetMin = oMin; rt.offsetMax = oMax;
            return go;
        }

        private Image CreateImage(Transform parent, string name, Sprite sprite, Color col)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.sprite = sprite;
            img.color = col;
            return img;
        }

        private Text CreateText(Transform parent, string name, string content, Font font, int size, TextAnchor align, Vector2 aMin, Vector2 aMax, Vector2 pos, Vector2 sz, Color col)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var t = go.AddComponent<Text>();
            t.text = content;
            t.font = font;
            t.fontSize = size;
            t.alignment = align;
            t.color = col;
            t.raycastTarget = false;
            var rt = t.rectTransform;
            rt.anchorMin = aMin; rt.anchorMax = aMax;
            rt.anchoredPosition = pos;
            rt.sizeDelta = sz;
            return t;
        }

        private void CreateActionButton(Transform parent, string name, string label, Vector2 anchoredPos, Vector2 size, Color color, Font font, System.Action onDown, System.Action onUp)
        {
            var img = CreateImage(parent, name, GetCircleSprite(), color);
            var rt = img.rectTransform;
            rt.anchorMin = rt.anchorMax = new Vector2(1f, 0f);
            rt.pivot = new Vector2(0.5f, 0.5f);
            rt.anchoredPosition = anchoredPos;
            rt.sizeDelta = size;

            CreateText(img.transform, "Label", label, font, 16, TextAnchor.MiddleCenter,
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, size, Color.white);

            var trigger = img.gameObject.AddComponent<EventTrigger>();
            if (onDown != null)
            {
                var entry = new EventTrigger.Entry { eventID = EventTriggerType.PointerDown };
                entry.callback.AddListener(_ => onDown());
                trigger.triggers.Add(entry);
            }
            if (onUp != null)
            {
                var entry = new EventTrigger.Entry { eventID = EventTriggerType.PointerUp };
                entry.callback.AddListener(_ => onUp());
                trigger.triggers.Add(entry);
            }
        }

        private void CreateTopButton(Transform parent, string name, string label, Vector2 pos, Vector2 size, Font font, System.Action onClick)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.color = new Color(0.06f, 0.09f, 0.16f, 0.72f);
            var rt = img.rectTransform;
            rt.anchorMin = rt.anchorMax = new Vector2(1f, 1f);
            rt.pivot = new Vector2(1f, 1f);
            rt.anchoredPosition = pos;
            rt.sizeDelta = size;
            var btn = go.AddComponent<Button>();
            btn.onClick.AddListener(() => onClick?.Invoke());
            CreateText(go.transform, "Label", label, font, 16, TextAnchor.MiddleCenter,
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, size, Color.white);
        }

        private void CreateMenuButton(Transform parent, string name, string label, Vector2 pos, Font font, System.Action onClick)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.color = new Color(0.08f, 0.45f, 0.72f, 0.92f);
            var rt = img.rectTransform;
            rt.anchorMin = rt.anchorMax = new Vector2(0.5f, 0.5f);
            rt.anchoredPosition = pos;
            rt.sizeDelta = new Vector2(260f, 50f);
            var btn = go.AddComponent<Button>();
            btn.onClick.AddListener(() => onClick?.Invoke());
            CreateText(go.transform, "Label", label, font, 18, TextAnchor.MiddleCenter,
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, rt.sizeDelta, Color.white);
        }
    }
}
