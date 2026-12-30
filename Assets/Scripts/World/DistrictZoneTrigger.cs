using UnityEngine;

namespace CityOpenWorld.World
{
    public class DistrictZoneTrigger : MonoBehaviour
    {
        public string districtDisplayName = "DOWNTOWN DISTRICT";
        private CityOpenWorld.UI.MobileHUDBuilder _hud;

        private void Start()
        {
            _hud = FindObjectOfType<CityOpenWorld.UI.MobileHUDBuilder>();
        }

        private void OnTriggerEnter(Collider other)
        {
            if (other.GetComponent<CityOpenWorld.Player.MobileFPSController>() != null && _hud != null)
            {
                _hud.ShowDistrictBanner(districtDisplayName);
            }
        }
    }
}
