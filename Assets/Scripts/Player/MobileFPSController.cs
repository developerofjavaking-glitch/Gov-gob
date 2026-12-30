using UnityEngine;

namespace CityOpenWorld.Player
{
    /// <summary>
    /// Mobile + Editor First-Person Open World Controller.
    /// Supports virtual joystick + touch look pad on mobile, and WASD + Mouse in Editor.
    /// </summary>
    [RequireComponent(typeof(CharacterController))]
    public class MobileFPSController : MonoBehaviour
    {
        [Header("References")]
        public Transform cameraPivot;
        public CityOpenWorld.UI.VirtualJoystick moveJoystick;
        public CityOpenWorld.Player.MobileLookPad lookPad;

        [Header("Movement Speeds (m/s)")]
        public float walkSpeed = 6.2f;
        public float sprintSpeed = 10.5f;
        public float crouchSpeed = 3.2f;
        public float acceleration = 14f;

        [Header("Jumping & Gravity")]
        public float jumpHeight = 1.65f;
        public float gravity = -22f;
        public float coyoteTime = 0.14f;

        [Header("Crouch & Head Bob")]
        public float standingHeight = 1.8f;
        public float crouchingHeight = 1.05f;
        public float cameraStandingY = 1.62f;
        public float cameraCrouchingY = 0.92f;
        public float bobFrequency = 9.5f;
        public float bobAmplitude = 0.055f;

        [Header("Stamina")]
        public float maxStamina = 100f;
        public float staminaDrainPerSec = 22f;
        public float staminaRegenPerSec = 16f;
        public float CurrentStamina { get; private set; }

        [Header("Look Settings")]
        public float touchLookSensitivity = 0.16f;
        public float mouseLookSensitivity = 2.0f;
        public float maxPitch = 82f;

        [Header("Safety")]
        public Vector3 spawnPosition = new Vector3(-30f, 2.5f, 45f);
        public float fallRespawnY = -12f;

        private CharacterController _cc;
        private Vector3 _horizontalVel;
        private float _verticalVel;
        private float _coyoteTimer;
        private float _pitch;
        private float _bobTimer;
        private bool _isCrouching;
        private bool _sprintHeld;
        private bool _jumpQueued;
        private float _lastStepBob;

        public bool IsMoving { get; private set; }
        public bool IsSprinting { get; private set; }
        public bool IsCrouching => _isCrouching;
        public bool IsGrounded => _cc != null && _cc.isGrounded;

        private void Awake()
        {
            _cc = GetComponent<CharacterController>();
            _cc.height = standingHeight;
            _cc.center = new Vector3(0f, standingHeight * 0.5f, 0f);
            _cc.radius = 0.38f;
            _cc.stepOffset = 0.45f;
            _cc.slopeLimit = 48f;
            CurrentStamina = maxStamina;

            if (cameraPivot == null && Camera.main != null)
                cameraPivot = Camera.main.transform;
        }

        private void Update()
        {
            if (Time.timeScale <= 0.001f) return;

            HandleLook();
            HandleMovement();
            HandleHeadBobAndCameraHeight();
            HandleSafetyRespawn();
        }

        public void SetSprintHeld(bool held) => _sprintHeld = held;

        public void QueueJump() => _jumpQueued = true;

        public void ToggleCrouch()
        {
            _isCrouching = !_isCrouching;
        }

        public void Respawn()
        {
            _cc.enabled = false;
            transform.position = spawnPosition;
            _cc.enabled = true;
            _horizontalVel = Vector3.zero;
            _verticalVel = 0f;
            CurrentStamina = maxStamina;
        }

        private void HandleLook()
        {
            float yawDelta = 0f;
            float pitchDelta = 0f;

            if (lookPad != null)
            {
                Vector2 touchDelta = lookPad.ConsumeLookDelta();
                yawDelta += touchDelta.x * touchLookSensitivity;
                pitchDelta -= touchDelta.y * touchLookSensitivity;
            }

            #if UNITY_EDITOR || UNITY_STANDALONE
            if (Input.GetMouseButton(1))
            {
                yawDelta += Input.GetAxis("Mouse X") * mouseLookSensitivity;
                pitchDelta -= Input.GetAxis("Mouse Y") * mouseLookSensitivity;
            }
            #endif

            if (Mathf.Abs(yawDelta) > 0.0001f)
                transform.Rotate(0f, yawDelta, 0f);

            if (cameraPivot != null)
            {
                _pitch = Mathf.Clamp(_pitch + pitchDelta, -maxPitch, maxPitch);
                cameraPivot.localRotation = Quaternion.Euler(_pitch, 0f, 0f);
            }
        }

        private void HandleMovement()
        {
            Vector2 input = Vector2.zero;
            if (moveJoystick != null)
                input += moveJoystick.Direction;

            #if UNITY_EDITOR || UNITY_STANDALONE
            input.x += Input.GetAxisRaw("Horizontal");
            input.y += Input.GetAxisRaw("Vertical");
            if (Input.GetKeyDown(KeyCode.Space)) _jumpQueued = true;
            if (Input.GetKeyDown(KeyCode.C)) ToggleCrouch();
            bool kbSprint = Input.GetKey(KeyCode.LeftShift);
            #else
            bool kbSprint = false;
            #endif

            if (input.sqrMagnitude > 1f) input.Normalize();
            IsMoving = input.sqrMagnitude > 0.02f;

            bool wantsSprint = (_sprintHeld || kbSprint) && IsMoving && !_isCrouching && input.y > 0.1f;
            if (wantsSprint && CurrentStamina > 2f)
            {
                IsSprinting = true;
                CurrentStamina = Mathf.Max(0f, CurrentStamina - staminaDrainPerSec * Time.deltaTime);
            }
            else
            {
                IsSprinting = false;
                CurrentStamina = Mathf.Min(maxStamina, CurrentStamina + staminaRegenPerSec * Time.deltaTime);
            }

            float targetSpeed = _isCrouching ? crouchSpeed : (IsSprinting ? sprintSpeed : walkSpeed);
            Vector3 desiredDir = transform.right * input.x + transform.forward * input.y;
            Vector3 targetVel = desiredDir * targetSpeed;
            _horizontalVel = Vector3.Lerp(_horizontalVel, targetVel, acceleration * Time.deltaTime);

            // Grounding & coyote time
            if (_cc.isGrounded)
            {
                _coyoteTimer = coyoteTime;
                if (_verticalVel < 0f) _verticalVel = -2.2f;
            }
            else
            {
                _coyoteTimer -= Time.deltaTime;
            }

            if (_jumpQueued && _coyoteTimer > 0f)
            {
                _verticalVel = Mathf.Sqrt(jumpHeight * -2f * gravity);
                _coyoteTimer = 0f;
                _isCrouching = false;
                if (CityOpenWorld.Core.SimpleAudioManager.Instance != null)
                    CityOpenWorld.Core.SimpleAudioManager.Instance.PlayJump();
            }
            _jumpQueued = false;

            _verticalVel += gravity * Time.deltaTime;

            // Smooth capsule height for crouch
            float desiredHeight = _isCrouching ? crouchingHeight : standingHeight;
            _cc.height = Mathf.Lerp(_cc.height, desiredHeight, 10f * Time.deltaTime);
            _cc.center = new Vector3(0f, _cc.height * 0.5f, 0f);

            Vector3 finalMove = _horizontalVel + Vector3.up * _verticalVel;
            _cc.Move(finalMove * Time.deltaTime);
        }

        private void HandleHeadBobAndCameraHeight()
        {
            if (cameraPivot == null) return;

            float baseY = _isCrouching ? cameraCrouchingY : cameraStandingY;
            float bobOffset = 0f;

            if (_cc.isGrounded && IsMoving)
            {
                float speedMult = IsSprinting ? 1.38f : (_isCrouching ? 0.65f : 1f);
                _bobTimer += Time.deltaTime * bobFrequency * speedMult;
                float sin = Mathf.Sin(_bobTimer);
                bobOffset = sin * bobAmplitude * speedMult;

                // Trigger procedural footstep at bottom of sine wave
                if (_lastStepBob >= -0.7f && sin < -0.7f && CityOpenWorld.Core.SimpleAudioManager.Instance != null)
                {
                    CityOpenWorld.Core.SimpleAudioManager.Instance.PlayFootstep(IsSprinting);
                }
                _lastStepBob = sin;
            }
            else
            {
                _bobTimer = 0f;
                _lastStepBob = 0f;
            }

            Vector3 camLocal = cameraPivot.localPosition;
            camLocal.y = Mathf.Lerp(camLocal.y, baseY + bobOffset, 12f * Time.deltaTime);
            cameraPivot.localPosition = camLocal;
        }

        private void HandleSafetyRespawn()
        {
            if (transform.position.y < fallRespawnY)
            {
                Respawn();
            }
        }
    }
}
