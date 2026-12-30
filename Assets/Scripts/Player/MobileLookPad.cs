using UnityEngine;
using UnityEngine.EventSystems;

namespace CityOpenWorld.Player
{
    /// <summary>
    /// Multi-touch safe camera look pad for the right half of the mobile screen.
    /// Tracks only the finger ID that began inside this panel.
    /// </summary>
    public class MobileLookPad : MonoBehaviour, IPointerDownHandler, IDragHandler, IPointerUpHandler
    {
        private int _activePointerId = -999;
        private Vector2 _lastPos;
        private Vector2 _accumulatedDelta;

        public void OnPointerDown(PointerEventData eventData)
        {
            if (_activePointerId != -999) return;
            _activePointerId = eventData.pointerId;
            _lastPos = eventData.position;
        }

        public void OnDrag(PointerEventData eventData)
        {
            if (eventData.pointerId != _activePointerId) return;
            Vector2 delta = eventData.position - _lastPos;
            _lastPos = eventData.position;
            _accumulatedDelta += delta;
        }

        public void OnPointerUp(PointerEventData eventData)
        {
            if (eventData.pointerId != _activePointerId) return;
            _activePointerId = -999;
        }

        public Vector2 ConsumeLookDelta()
        {
            Vector2 d = _accumulatedDelta;
            _accumulatedDelta = Vector2.zero;
            return d;
        }
    }
}
