using UnityEngine;

namespace CityOpenWorld.World
{
    public class PickupCollectible : MonoBehaviour
    {
        public float rotateSpeed = 90f;
        public float bobAmplitude = 0.25f;
        public float bobSpeed = 2.4f;

        private Vector3 _basePos;

        private void Start()
        {
            _basePos = transform.position;
            if (CityOpenWorld.Core.GameManager.Instance != null)
                CityOpenWorld.Core.GameManager.Instance.RegisterCollectible();
        }

        private void Update()
        {
            transform.Rotate(0f, rotateSpeed * Time.deltaTime, 0f, Space.World);
            transform.position = _basePos + Vector3.up * (Mathf.Sin(Time.time * bobSpeed) * bobAmplitude);
        }

        private void OnTriggerEnter(Collider other)
        {
            if (other.GetComponent<CityOpenWorld.Player.MobileFPSController>() != null)
            {
                if (CityOpenWorld.Core.GameManager.Instance != null)
                    CityOpenWorld.Core.GameManager.Instance.AddCollected();
                if (CityOpenWorld.Core.SimpleAudioManager.Instance != null)
                    CityOpenWorld.Core.SimpleAudioManager.Instance.PlayPickup();
                Destroy(gameObject);
            }
        }
    }
}
