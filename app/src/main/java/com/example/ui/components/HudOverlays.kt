package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.HudSnapshot
import com.example.engine.MinimapRect
import com.example.engine.VehicleMode
import com.example.engine.WorldData
import com.example.ui.theme.DayAccent
import com.example.ui.theme.ExplorerAmber
import com.example.ui.theme.ExplorerCyan
import com.example.ui.theme.ExplorerGold
import com.example.ui.theme.ExplorerGoldBright
import com.example.ui.theme.ExplorerNavy
import com.example.ui.theme.ExplorerNavyDeep
import com.example.ui.theme.ExplorerNavyGlass
import com.example.ui.theme.ExplorerNavyStroke
import com.example.ui.theme.ExplorerSlate
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NightAccent
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.SunsetAccent
import com.example.viewmodel.SettingsState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun LoadingScreen() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A1624), Color(0xFF152A40), Color(0xFF0A1420))
                )
            )
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.velocity_logo_fg),
                contentDescription = stringResource(R.string.cd_logo),
                modifier = Modifier
                    .size(124.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(2.5.dp, ExplorerGold, CircleShape)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.brand_upper),
                color = ExplorerGoldBright,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                letterSpacing = 3.sp
            )
            Spacer(modifier = Modifier.height(18.dp))
            CircularProgressIndicator(
                color = ExplorerCyan,
                trackColor = Color(0x33FFFFFF),
                strokeWidth = 3.dp,
                modifier = Modifier.size(30.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.loading_city),
                color = HudTextSecondary,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun ErrorScreen(message: String, onRetry: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(ExplorerNavyDeep)
            .padding(24.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.load_error),
                color = HudTextPrimary,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                color = HudTextMuted,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                modifier = Modifier.testTag("retry_button")
            ) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
fun GameHudOverlay(
    hud: HudSnapshot,
    settings: SettingsState,
    minimapRects: List<MinimapRect>,
    onMoveInput: (Float, Float) -> Unit,
    onLookDelta: (Float, Float) -> Unit,
    onJump: () -> Unit,
    onSprintChange: (Boolean) -> Unit,
    onToggleCrouch: () -> Unit,
    onToggleCamera: () -> Unit,
    onCycleAtmosphere: () -> Unit,
    onTogglePause: () -> Unit,
    onEnterExitVehicle: () -> Unit,
    onThrottleChange: (Boolean) -> Unit,
    onBrakeChange: (Boolean) -> Unit,
    onSteerLeftChange: (Boolean) -> Unit,
    onSteerRightChange: (Boolean) -> Unit,
    onHorn: () -> Unit
) {
    // Auto-fading district banner
    var showBanner by remember { mutableStateOf(false) }
    LaunchedEffect(hud.bannerTriggerId) {
        if (hud.bannerTriggerId > 0 && hud.bannerDistrict.isNotEmpty()) {
            showBanner = true
            delay(2800L)
            showBanner = false
        }
    }

    val isOnFoot = hud.vehicleMode == VehicleMode.ON_FOOT
    val isDriving = hud.vehicleMode == VehicleMode.DRIVING
    val isAnimatingVehicle = hud.vehicleMode == VehicleMode.ENTERING || hud.vehicleMode == VehicleMode.EXITING

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Full right-side look pad BEHIND interactive controls
        if (!settings.isPaused) {
            TouchLookPad(
                onLookDelta = onLookDelta,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.60f)
                    .fillMaxHeight()
            )
        }

        // 2. Center subtle crosshair on foot (pulses gold when very close to a City Orb)
        if (isOnFoot) {
            val nearOrb = hud.nearestOrbDist < 14f
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(if (nearOrb) 12.dp else 7.dp)
                    .clip(CircleShape)
                    .background(if (nearOrb) ExplorerGoldBright.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.78f))
                    .border(
                        width = if (nearOrb) 1.5.dp else 0.dp,
                        color = if (nearOrb) Color.White else Color.Transparent,
                        shape = CircleShape
                    )
            )
        }

        // 3. Safe-drawing padded HUD shell
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // Top-Left: Rotating Minimap + Score + FPS + District label
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.align(Alignment.TopStart)
            ) {
                MinimapOverlay(
                    rects = minimapRects,
                    playerX = hud.playerX,
                    playerZ = hud.playerZ,
                    playerYawDeg = hud.playerYawDeg,
                    collectedMask = hud.collectedMask,
                    carBlips = hud.carBlips
                )
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    // Gold Orb Counter pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ExplorerNavyGlass)
                            .border(1.dp, ExplorerGold.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = stringResource(R.string.cd_orb),
                            tint = ExplorerGoldBright,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${hud.collectedCount} / ${hud.totalCollectibles}",
                            color = ExplorerGoldBright,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }

                    // FPS & Compass heading pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ExplorerNavyGlass)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "${hud.fps} FPS",
                            color = HudTextSecondary,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp
                        )
                        Text(
                            text = compassLabel(hud.playerYawDeg),
                            color = ExplorerCyan,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }

                    // Nearest orb beacon distance
                    if (!hud.allCollected && hud.nearestOrbDist < 400f) {
                        Text(
                            text = "ORB ${hud.nearestOrbDist.roundToInt()}m",
                            color = ExplorerGold.copy(alpha = 0.9f),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0x880B1522))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Top-Center: Animated District Zone Banner
            AnimatedVisibility(
                visible = showBanner && !settings.isPaused,
                enter = fadeIn(tween(260)),
                exit = fadeOut(tween(520)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = hud.bannerDistrict,
                        color = HudTextPrimary,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        letterSpacing = 2.4.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x990A1420))
                            .border(1.dp, ExplorerGold.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                    )
                }
            }

            // Top-Right: Camera Mode (1P/3P), Atmosphere Cycle & Pause Buttons (48.dp+ touch targets)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Surface(
                    onClick = onToggleCamera,
                    shape = RoundedCornerShape(12.dp),
                    color = ExplorerNavyGlass,
                    modifier = Modifier
                        .height(48.dp)
                        .border(1.dp, if (hud.isThirdPerson) ExplorerGold.copy(alpha = 0.7f) else ExplorerNavyStroke, RoundedCornerShape(12.dp))
                        .testTag("toggle_camera_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = if (hud.isThirdPerson) Icons.Default.Person else Icons.Default.Visibility,
                            contentDescription = stringResource(R.string.cd_toggle_camera),
                            tint = if (hud.isThirdPerson) ExplorerGoldBright else ExplorerCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (hud.isThirdPerson) stringResource(R.string.cam_3p) else stringResource(R.string.cam_1p),
                            color = HudTextPrimary,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }

                val (atmIcon, atmTint, atmText) = when (hud.atmosphereIndex) {
                    1 -> Triple(Icons.Default.WbTwilight, SunsetAccent, stringResource(R.string.atmosphere_sunset))
                    2 -> Triple(Icons.Default.NightsStay, NightAccent, stringResource(R.string.atmosphere_night))
                    else -> Triple(Icons.Default.WbSunny, DayAccent, stringResource(R.string.atmosphere_day))
                }
                Surface(
                    onClick = onCycleAtmosphere,
                    shape = RoundedCornerShape(12.dp),
                    color = ExplorerNavyGlass,
                    modifier = Modifier
                        .height(48.dp)
                        .border(1.dp, ExplorerNavyStroke, RoundedCornerShape(12.dp))
                        .testTag("cycle_time_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = atmIcon,
                            contentDescription = stringResource(R.string.cd_cycle_time),
                            tint = atmTint,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = atmText.uppercase(),
                            color = HudTextPrimary,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp
                        )
                    }
                }

                Surface(
                    onClick = onTogglePause,
                    shape = RoundedCornerShape(12.dp),
                    color = ExplorerNavyGlass,
                    modifier = Modifier
                        .size(48.dp)
                        .border(1.dp, ExplorerNavyStroke, RoundedCornerShape(12.dp))
                        .testTag("pause_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Pause,
                            contentDescription = stringResource(R.string.cd_pause),
                            tint = HudTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // --- ON FOOT CONTROLS ---
            if (!settings.isPaused && isOnFoot) {
                // Bottom-Left: Virtual Joystick
                VirtualJoystick(
                    onDirectionChanged = onMoveInput,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = 10.dp)
                )

                // Bottom-Center: Sleek Stamina Bar + fading initial hint
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                ) {
                    AnimatedVisibility(
                        visible = !hud.hasMoved,
                        enter = fadeIn(),
                        exit = fadeOut(tween(600))
                    ) {
                        Text(
                            text = stringResource(R.string.hint_controls),
                            color = HudTextSecondary,
                            fontFamily = SpaceGroteskFamily,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x990A1420))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(168.dp)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0x9908111C))
                            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(4.dp))
                    ) {
                        val staminaColor = when {
                            hud.staminaRatio < 0.25f -> Color(0xFFEF4444)
                            hud.isSprinting -> ExplorerAmber
                            else -> ExplorerCyan
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(hud.staminaRatio.coerceIn(0f, 1f))
                                .clip(RoundedCornerShape(4.dp))
                                .background(staminaColor)
                        )
                    }
                }

                // Floating ENTER CAR / ENTER AUTO pill when near any vehicle
                val nearVehicleAuto = hud.nearbyVehicleIsAuto
                AnimatedVisibility(
                    visible = nearVehicleAuto != null,
                    enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.88f),
                    exit = fadeOut(tween(150)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 18.dp, bottom = 182.dp)
                ) {
                    val isAuto = nearVehicleAuto == true
                    val enterLabel = stringResource(
                        if (isAuto) R.string.action_enter_auto else R.string.action_enter_car
                    )
                    val distMeters = hud.nearbyVehicleDist.roundToInt().coerceAtLeast(1)
                    Surface(
                        onClick = onEnterExitVehicle,
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xE60F1D2E),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .height(50.dp)
                            .border(2.dp, ExplorerGoldBright, RoundedCornerShape(24.dp))
                            .testTag("enter_vehicle_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 18.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DirectionsCar,
                                contentDescription = stringResource(R.string.cd_enter_vehicle),
                                tint = ExplorerGoldBright,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = enterLabel,
                                color = Color.White,
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = "${distMeters}m",
                                color = ExplorerCyan,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // Bottom-Right: Multi-touch safe Action Button Cluster (JUMP, RUN, LOW)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(width = 186.dp, height = 166.dp)
                        .padding(end = 6.dp, bottom = 6.dp)
                ) {
                    ActionCircleButton(
                        label = stringResource(R.string.action_jump),
                        size = 76.dp,
                        bgColor = Color(0xB80EA5E9),
                        activeColor = Color(0xE638BDF8),
                        isActive = false,
                        contentDesc = stringResource(R.string.cd_jump),
                        testTagName = "jump_button",
                        onDown = onJump,
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )

                    ActionCircleButton(
                        label = stringResource(R.string.action_run),
                        size = 64.dp,
                        bgColor = Color(0xB8D97706),
                        activeColor = Color(0xF0F59E0B),
                        isActive = hud.isSprinting,
                        contentDesc = stringResource(R.string.cd_sprint),
                        testTagName = "sprint_button",
                        onDown = { onSprintChange(true) },
                        onUp = { onSprintChange(false) },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(bottom = 2.dp, start = 16.dp)
                    )

                    ActionCircleButton(
                        label = if (hud.isCrouching) stringResource(R.string.action_stand) else stringResource(R.string.action_crouch),
                        size = 56.dp,
                        bgColor = Color(0xB8475569),
                        activeColor = Color(0xE664748B),
                        isActive = hud.isCrouching,
                        contentDesc = stringResource(R.string.cd_crouch),
                        testTagName = "crouch_button",
                        onDown = onToggleCrouch,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(end = 26.dp, top = 10.dp)
                    )
                }
            }

            // --- ENTERING / EXITING CINEMATIC STATUS BADGE ---
            if (!settings.isPaused && isAnimatingVehicle) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 22.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xD90A1420))
                        .border(1.5.dp, ExplorerGoldBright, RoundedCornerShape(18.dp))
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag("vehicle_sequence_badge")
                ) {
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = null,
                        tint = ExplorerGoldBright,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = hud.sequenceStage.ifEmpty { "ENTERING" },
                        color = HudTextPrimary,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = 1.6.sp
                    )
                }
            }

            // --- DEDICATED DRIVING CONTROLS ---
            if (!settings.isPaused && isDriving) {
                // Bottom-Left: Dedicated LEFT & RIGHT Steering Buttons
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = 14.dp)
                ) {
                    DriveHoldButton(
                        label = stringResource(R.string.action_steer_left),
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        width = 76.dp,
                        height = 76.dp,
                        bgColor = Color(0xB81E293B),
                        activeColor = Color(0xE60EA5E9),
                        borderColor = ExplorerCyan.copy(alpha = 0.75f),
                        contentDesc = stringResource(R.string.cd_steer_left),
                        testTagName = "steer_left_button",
                        onPressChanged = onSteerLeftChange
                    )
                    DriveHoldButton(
                        label = stringResource(R.string.action_steer_right),
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        width = 76.dp,
                        height = 76.dp,
                        bgColor = Color(0xB81E293B),
                        activeColor = Color(0xE60EA5E9),
                        borderColor = ExplorerCyan.copy(alpha = 0.75f),
                        contentDesc = stringResource(R.string.cd_steer_right),
                        testTagName = "steer_right_button",
                        onPressChanged = onSteerRightChange
                    )
                }

                // Bottom-Center: Digital Speedometer + Gear Badge + Subtle Control Hint
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.hint_drive_controls),
                        color = HudTextSecondary.copy(alpha = 0.9f),
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x880A1420))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xCC0A1422))
                            .border(1.5.dp, ExplorerCyan.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("speedometer_panel")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = ExplorerCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${hud.speedKmh}",
                                color = Color.White,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp
                            )
                            Text(
                                text = stringResource(R.string.unit_kmh),
                                color = HudTextMuted,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when (hud.gearLabel) {
                                        "R" -> Color(0xCCDC2626)
                                        "D" -> Color(0xCC059669)
                                        else -> Color(0xCC475569)
                                    }
                                )
                        ) {
                            Text(
                                text = hud.gearLabel,
                                color = Color.White,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                        Text(
                            text = if (hud.activeVehicleIsAuto) "AUTO" else "CAR",
                            color = ExplorerGoldBright,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }

                // Bottom-Right: Dedicated EXIT, HORN, BRAKE & GAS Cluster
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 10.dp, bottom = 12.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // HORN tap button (48.dp+ touch target)
                        Surface(
                            onClick = onHorn,
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xCCF59E0B),
                            modifier = Modifier
                                .height(48.dp)
                                .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                                .testTag("horn_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Campaign,
                                    contentDescription = stringResource(R.string.cd_horn),
                                    tint = ExplorerNavyDeep,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.action_horn),
                                    color = ExplorerNavyDeep,
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        // EXIT vehicle button (48.dp+ touch target)
                        Surface(
                            onClick = onEnterExitVehicle,
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xDCE11D48),
                            modifier = Modifier
                                .height(48.dp)
                                .border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                                .testTag("exit_vehicle_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = stringResource(R.string.cd_exit_vehicle),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.action_exit_vehicle),
                                    color = Color.White,
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        DriveHoldButton(
                            label = stringResource(R.string.action_brake),
                            width = 74.dp,
                            height = 70.dp,
                            bgColor = Color(0xCCDC2626),
                            activeColor = Color(0xF5EF4444),
                            borderColor = Color(0xFFFCA5A5),
                            contentDesc = stringResource(R.string.cd_brake),
                            testTagName = "brake_button",
                            onPressChanged = onBrakeChange
                        )
                        DriveHoldButton(
                            label = stringResource(R.string.action_gas),
                            width = 80.dp,
                            height = 96.dp,
                            bgColor = Color(0xCC059669),
                            activeColor = Color(0xF510B981),
                            borderColor = Color(0xFF6EE7B7),
                            contentDesc = stringResource(R.string.cd_gas),
                            testTagName = "gas_button",
                            onPressChanged = onThrottleChange
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PauseMenuOverlay(
    hud: HudSnapshot,
    settings: SettingsState,
    onResume: () -> Unit,
    onRespawn: () -> Unit,
    onResetOrbs: () -> Unit,
    onSetAtmosphere: (Int) -> Unit,
    onAutoCycleChange: (Boolean) -> Unit,
    onAudioChange: (Boolean) -> Unit,
    onSensitivityChange: (Float) -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC908111D))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ExplorerNavy,
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .border(1.5.dp, ExplorerGold.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.velocity_logo_fg),
                            contentDescription = stringResource(R.string.cd_logo),
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .border(1.5.dp, ExplorerGold, CircleShape)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.pause_title).uppercase(),
                                color = HudTextPrimary,
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                letterSpacing = 1.6.sp
                            )
                            Text(
                                text = "${hud.currentDistrict} · ${hud.collectedCount}/${hud.totalCollectibles} Orbs",
                                color = ExplorerGoldBright,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp
                            )
                        }
                    }

                    IconButton(
                        onClick = onResume,
                        modifier = Modifier.testTag("close_pause_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.action_resume),
                            tint = ExplorerCyan
                        )
                    }
                }

                // Atmosphere selector chips
                Text(
                    text = stringResource(R.string.label_atmosphere),
                    color = HudTextSecondary,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        Triple(0, stringResource(R.string.atmosphere_day), Icons.Default.WbSunny),
                        Triple(1, stringResource(R.string.atmosphere_sunset), Icons.Default.WbTwilight),
                        Triple(2, stringResource(R.string.atmosphere_night), Icons.Default.NightsStay)
                    ).forEach { (idx, label, icon) ->
                        val selected = hud.atmosphereIndex == idx
                        FilterChip(
                            selected = selected,
                            onClick = { onSetAtmosphere(idx) },
                            label = {
                                Text(label, fontFamily = SpaceGroteskFamily, fontSize = 12.sp)
                            },
                            leadingIcon = {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ExplorerCyan.copy(alpha = 0.25f),
                                selectedLabelColor = ExplorerCyan,
                                selectedLeadingIconColor = ExplorerCyan
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("atmosphere_chip_$idx")
                        )
                    }
                }

                // Look sensitivity slider
                Column {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.label_sensitivity),
                            color = HudTextSecondary,
                            fontFamily = SpaceGroteskFamily,
                            fontSize = 13.sp
                        )
                        Text(
                            text = String.format(java.util.Locale.US, "%.2f", settings.lookSensitivity),
                            color = ExplorerCyan,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp
                        )
                    }
                    Slider(
                        value = settings.lookSensitivity,
                        onValueChange = onSensitivityChange,
                        valueRange = WorldData.MIN_TOUCH_SENSITIVITY..WorldData.MAX_TOUCH_SENSITIVITY,
                        colors = SliderDefaults.colors(
                            thumbColor = ExplorerGoldBright,
                            activeTrackColor = ExplorerCyan,
                            inactiveTrackColor = ExplorerSlate.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.testTag("sensitivity_slider")
                    )
                }

                // Toggles
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.label_auto_cycle),
                        color = HudTextPrimary,
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 13.sp
                    )
                    Switch(
                        checked = settings.autoCycle,
                        onCheckedChange = onAutoCycleChange,
                        colors = SwitchDefaults.colors(checkedTrackColor = ExplorerCyan),
                        modifier = Modifier.testTag("auto_cycle_switch")
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.label_audio),
                        color = HudTextPrimary,
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 13.sp
                    )
                    Switch(
                        checked = settings.audioEnabled,
                        onCheckedChange = onAudioChange,
                        colors = SwitchDefaults.colors(checkedTrackColor = ExplorerCyan),
                        modifier = Modifier.testTag("audio_switch")
                    )
                }

                // Primary actions
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onResume,
                        colors = ButtonDefaults.buttonColors(containerColor = ExplorerCyan, contentColor = ExplorerNavyDeep),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("resume_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_resume), fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onRespawn,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("respawn_button")
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_respawn), maxLines = 1, fontSize = 12.sp)
                    }
                }

                if (hud.collectedCount > 0) {
                    OutlinedButton(
                        onClick = onResetOrbs,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("reset_orbs_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_reset_orbs))
                    }
                }
            }
        }
    }
}

@Composable
fun VictoryOverlay(
    onKeepExploring: () -> Unit,
    onPlayAgain: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB808111D))
            .padding(24.dp)
    ) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn() + scaleIn(initialScale = 0.88f)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = ExplorerNavy,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .border(2.dp, ExplorerGold, RoundedCornerShape(24.dp))
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.velocity_logo_fg),
                        contentDescription = stringResource(R.string.cd_logo),
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(2.5.dp, ExplorerGoldBright, CircleShape)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.complete_title),
                        color = ExplorerGoldBright,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.complete_subtitle),
                        color = HudTextSecondary,
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onKeepExploring,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("keep_exploring_button")
                        ) {
                            Text(stringResource(R.string.action_keep_exploring), fontSize = 12.sp)
                        }
                        Button(
                            onClick = onPlayAgain,
                            colors = ButtonDefaults.buttonColors(containerColor = ExplorerGold, contentColor = ExplorerNavyDeep),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("play_again_button")
                        ) {
                            Text(stringResource(R.string.action_play_again), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun compassLabel(yawDeg: Float): String {
    val norm = ((yawDeg % 360f) + 360f) % 360f
    return when {
        norm < 22.5f || norm >= 337.5f -> "N"
        norm < 67.5f -> "NE"
        norm < 112.5f -> "E"
        norm < 157.5f -> "SE"
        norm < 202.5f -> "S"
        norm < 247.5f -> "SW"
        norm < 292.5f -> "W"
        else -> "NW"
    }
}
