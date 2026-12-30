using UnityEngine;

namespace CityOpenWorld.Core
{
    public class GameManager : MonoBehaviour
    {
        public static GameManager Instance { get; private set; }
        public int CollectedCount { get; private set; }
        public int TotalCollectibles { get; private set; }

        private void Awake()
        {
            if (Instance != null && Instance != this)
            {
                Destroy(gameObject);
                return;
            }
            Instance = this;
        }

        public void RegisterCollectible() => TotalCollectibles++;
        public void AddCollected() => CollectedCount++;
    }
}
