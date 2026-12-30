using UnityEngine;

namespace CityOpenWorld.Core
{
    /// <summary>
    /// Procedural Web/Mobile audio synthesizer so footsteps, jumps and pickups work with zero external audio files.
    /// </summary>
    public class SimpleAudioManager : MonoBehaviour
    {
        public static SimpleAudioManager Instance { get; private set; }
        private AudioSource _src;
        private AudioClip _stepClip;
        private AudioClip _jumpClip;
        private AudioClip _pickupClip;

        private void Awake()
        {
            if (Instance != null && Instance != this) { Destroy(gameObject); return; }
            Instance = this;
            _src = gameObject.AddComponent<AudioSource>();
            _src.playOnAwake = false;

            _stepClip = MakeTone(0.06f, 110f, 55f, true);
            _jumpClip = MakeTone(0.14f, 180f, 420f, false);
            _pickupClip = MakeTone(0.22f, 520f, 960f, false);
        }

        public void PlayFootstep(bool sprinting)
        {
            _src.pitch = sprinting ? Random.Range(1.08f, 1.25f) : Random.Range(0.92f, 1.05f);
            _src.PlayOneShot(_stepClip, sprinting ? 0.28f : 0.16f);
        }

        public void PlayJump()
        {
            _src.pitch = 1f;
            _src.PlayOneShot(_jumpClip, 0.28f);
        }

        public void PlayPickup()
        {
            _src.pitch = 1f;
            _src.PlayOneShot(_pickupClip, 0.35f);
        }

        private AudioClip MakeTone(float duration, float fStart, float fEnd, bool noisy)
        {
            int sr = 22050;
            int count = Mathf.RoundToInt(sr * duration);
            float[] data = new float[count];
            float phase = 0f;
            for (int i = 0; i < count; i++)
            {
                float t = i / (float)count;
                float env = (1f - t) * (1f - t);
                float freq = Mathf.Lerp(fStart, fEnd, t);
                phase += (2f * Mathf.PI * freq) / sr;
                float sample = Mathf.Sin(phase);
                if (noisy) sample = sample * 0.4f + (Random.value * 2f - 1f) * 0.6f;
                data[i] = sample * env * 0.45f;
            }
            var clip = AudioClip.Create("proc_" + fStart, count, 1, sr, false);
            clip.SetData(data, 0);
            return clip;
        }
    }
}
