using UnityEngine;
using UnityEngine.UI;

namespace CityOpenWorld.UI
{
    /// <summary>
    /// Simple top-down minimap using an orthographic camera and RenderTexture.
    /// </summary>
    public class MinimapController : MonoBehaviour
    {
        public Transform target;
        public Camera minimapCamera;
        public RawImage minimapDisplay;
        public float height = 115f;
        public float orthoSize = 62f;

        private RenderTexture _rt;

        private void Start()
        {
            if (minimapCamera == null)
            {
                var go = new GameObject("MinimapCamera");
                minimapCamera = go.AddComponent<Camera>();
                minimapCamera.orthographic = true;
                minimapCamera.orthographicSize = orthoSize;
                minimapCamera.nearClipPlane = 5f;
                minimapCamera.farClipPlane = 260f;
                minimapCamera.clearFlags = CameraClearFlags.SolidColor;
                minimapCamera.backgroundColor = new Color(0.09f, 0.14f, 0.22f, 1f);
                minimapCamera.depth = -5f;
            }

            _rt = new RenderTexture(256, 256, 16);
            minimapCamera.targetTexture = _rt;

            if (minimapDisplay != null)
                minimapDisplay.texture = _rt;
        }

        private void LateUpdate()
        {
            if (target == null || minimapCamera == null) return;
            minimapCamera.transform.position = new Vector3(target.position.x, height, target.position.z);
            minimapCamera.transform.rotation = Quaternion.Euler(90f, target.eulerAngles.y, 0f);
        }

        private void OnDestroy()
        {
            if (_rt != null)
            {
                _rt.Release();
                Destroy(_rt);
            }
        }
    }
}
