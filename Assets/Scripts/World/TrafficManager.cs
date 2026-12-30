using System.Collections.Generic;
using UnityEngine;

namespace CityOpenWorld.World
{
    /// <summary>
    /// Lightweight mobile-friendly AI traffic running on the exact road coordinates of big_city_unity_map.glb.
    /// </summary>
    public class TrafficManager : MonoBehaviour
    {
        public int carsPerRoad = 2;
        public float minSpeed = 10f;
        public float maxSpeed = 18f;

        private struct CarAgent
        {
            public Transform transform;
            public bool isXAxis;
            public float speed;
            public float pos;
        }

        private readonly List<CarAgent> _agents = new List<CarAgent>();
        private readonly float[] _roadX = { -120f, -60f, 0f, 118f };
        private readonly float[] _roadZ = { -120f, -60f, 0f, 60f, 120f };

        private void Start()
        {
            Color[] colors = {
                new Color(0.94f, 0.27f, 0.27f),
                new Color(0.23f, 0.51f, 0.96f),
                new Color(0.98f, 0.80f, 0.08f),
                new Color(0.95f, 0.96f, 0.98f),
                new Color(0.06f, 0.72f, 0.51f)
            };

            int colorIdx = 0;
            foreach (float rz in _roadZ)
            {
                for (int i = 0; i < carsPerRoad; i++)
                {
                    float dir = (i % 2 == 0) ? 1f : -1f;
                    float laneZ = rz + (dir > 0 ? 3.1f : -3.1f);
                    float startX = Random.Range(-130f, 130f);
                    SpawnCar(true, startX, laneZ, dir * Random.Range(minSpeed, maxSpeed), colors[colorIdx++ % colors.Length]);
                }
            }
            foreach (float rx in _roadX)
            {
                for (int i = 0; i < carsPerRoad; i++)
                {
                    float dir = (i % 2 == 0) ? 1f : -1f;
                    float laneX = rx + (dir > 0 ? -3.1f : 3.1f);
                    float startZ = Random.Range(-130f, 130f);
                    SpawnCar(false, startZ, laneX, dir * Random.Range(minSpeed, maxSpeed), colors[colorIdx++ % colors.Length]);
                }
            }
        }

        private void SpawnCar(bool isXAxis, float startPos, float laneCoord, float speed, Color col)
        {
            var car = new GameObject("TrafficCar");
            car.transform.SetParent(transform, false);

            var body = GameObject.CreatePrimitive(PrimitiveType.Cube);
            body.transform.SetParent(car.transform, false);
            body.transform.localPosition = new Vector3(0f, 0.8f, 0f);
            body.transform.localScale = new Vector3(2.1f, 1.1f, 4.3f);
            body.GetComponent<Renderer>().material.color = col;

            var cabin = GameObject.CreatePrimitive(PrimitiveType.Cube);
            cabin.transform.SetParent(car.transform, false);
            cabin.transform.localPosition = new Vector3(0f, 1.6f, -0.2f);
            cabin.transform.localScale = new Vector3(1.8f, 0.8f, 2.2f);
            cabin.GetComponent<Renderer>().material.color = new Color(0.12f, 0.16f, 0.24f);
            Destroy(cabin.GetComponent<Collider>());

            if (isXAxis)
            {
                car.transform.position = new Vector3(startPos, 0.12f, laneCoord);
                car.transform.rotation = Quaternion.Euler(0f, speed > 0 ? 90f : -90f, 0f);
            }
            else
            {
                car.transform.position = new Vector3(laneCoord, 0.12f, startPos);
                car.transform.rotation = Quaternion.Euler(0f, speed > 0 ? 0f : 180f, 0f);
            }

            _agents.Add(new CarAgent { transform = car.transform, isXAxis = isXAxis, speed = speed, pos = startPos });
        }

        private void Update()
        {
            float dt = Time.deltaTime;
            for (int i = 0; i < _agents.Count; i++)
            {
                var a = _agents[i];
                a.pos += a.speed * dt;
                if (a.pos > 152f) a.pos = -152f;
                if (a.pos < -152f) a.pos = 152f;

                Vector3 p = a.transform.position;
                if (a.isXAxis) p.x = a.pos;
                else p.z = a.pos;
                a.transform.position = p;
                _agents[i] = a;
            }
        }
    }
}
