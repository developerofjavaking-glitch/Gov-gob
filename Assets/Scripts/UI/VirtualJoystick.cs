using UnityEngine;
using UnityEngine.EventSystems;

namespace CityOpenWorld.UI
{
    /// <summary>
    /// Zero-dependency multi-touch Virtual Joystick for mobile FPS movement.
    /// </summary>
    public class VirtualJoystick : MonoBehaviour, IPointerDownHandler, IDragHandler, IPointerUpHandler
    {
        public RectTransform background;
        public RectTransform handle;
        [Range(0.02f, 0.35f)] public float deadZone = 0.08f;
        public float handleRange = 64f;

        private int _activePointerId = -999;
        private Canvas _rootCanvas;
        public Vector2 Direction { get; private set; }

        private void Awake()
        {
            _rootCanvas = GetComponentInParent<Canvas>();
            if (background == null) background = GetComponent<RectTransform>();
        }

        public void OnPointerDown(PointerEventData eventData)
        {
            if (_activePointerId != -999) return;
            _activePointerId = eventData.pointerId;
            OnDrag(eventData);
        }

        public void OnDrag(PointerEventData eventData)
        {
            if (eventData.pointerId != _activePointerId || background == null) return;

            Camera uiCam = (_rootCanvas != null && _rootCanvas.renderMode != RenderMode.ScreenSpaceOverlay)
                ? _rootCanvas.worldCamera
                : null;

            RectTransformUtility.ScreenPointToLocalPointInRectangle(background, eventData.position, uiCam, out Vector2 localPoint);
            float radius = Mathf.Max(background.rect.width * 0.5f, 1f);
            Vector2 norm = localPoint / radius;
            if (norm.magnitude > 1f) norm.Normalize();

            Direction = norm.magnitude < deadZone ? Vector2.zero : norm;

            if (handle != null)
                handle.anchoredPosition = norm * handleRange;
        }

        public void OnPointerUp(PointerEventData eventData)
        {
            if (eventData.pointerId != _activePointerId) return;
            _activePointerId = -999;
            Direction = Vector2.zero;
            if (handle != null) handle.anchoredPosition = Vector2.zero;
        }
    }
}
