using UnityEngine;

namespace CityOpenWorld.Core
{
    public class MobilePerformanceSetup : MonoBehaviour
    {
        public int targetFPS = 60;

        private void Awake()
        {
            Application.targetFrameRate = targetFPS;
            QualitySettings.vSyncCount = 0;
            Screen.sleepTimeout = SleepTimeout.NeverSleep;
        }
    }
}
