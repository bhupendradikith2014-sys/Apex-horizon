package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CarCatalog
import com.example.data.GameSettings
import com.example.data.GraphicsQuality
import com.example.data.HudSnapshot
import com.example.data.SteeringMode
import com.example.data.TimeOfDay
import com.example.ui.theme.ApexCrimson
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.EmeraldSignal
import com.example.ui.theme.MutedText
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SolarAmber

@Composable
fun MainMenuOverlay(
    settings: GameSettings,
    onPlay: () -> Unit,
    onGarage: () -> Unit,
    onSettings: () -> Unit,
    onCycleTime: () -> Unit,
    onOrbitDrag: (Float, Float) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    onOrbitDrag(drag.x, drag.y)
                }
            }
            .background(
                Brush.horizontalGradient(
                    listOf(Color(0xD8050912), Color(0x38050912), Color(0x00050912))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        // Left Hero Title & Actions over the live 3D city & spinning car
        Column(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ApexCrimson)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = settings.quality.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite
                    )
                }
                Text(
                    text = CarCatalog.byId(settings.selectedCarId).name,
                    style = MaterialTheme.typography.labelSmall,
                    color = NitroCyan
                )
            }

            Column {
                Text(
                    text = "APEX",
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 54.sp, lineHeight = 48.sp),
                    color = PureWhite
                )
                Text(
                    text = "HORIZON",
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 46.sp, lineHeight = 42.sp, letterSpacing = 5.sp),
                    color = ApexCrimson
                )
            }

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = onPlay,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ApexCrimson, contentColor = PureWhite),
                modifier = Modifier
                    .width(210.dp)
                    .height(52.dp)
                    .testTag("play_button")
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_play), style = MaterialTheme.typography.titleMedium)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onGarage,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("garage_button")
                ) {
                    Icon(Icons.Filled.DirectionsCar, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_garage), style = MaterialTheme.typography.labelLarge, color = PureWhite)
                }
                OutlinedButton(
                    onClick = onSettings,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("settings_button")
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_settings), style = MaterialTheme.typography.labelLarge, color = PureWhite)
                }
            }
        }

        // Top-right quick Day / Sunset / Night toggle pill
        Surface(
            color = CarbonSurface,
            shape = RoundedCornerShape(24.dp),
            onClick = onCycleTime,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(24.dp))
                .testTag("menu_time_toggle")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                val icon = when (settings.timeOfDay) {
                    TimeOfDay.DAY -> Icons.Filled.WbSunny
                    TimeOfDay.SUNSET -> Icons.Filled.WbTwilight
                    TimeOfDay.NIGHT -> Icons.Filled.NightsStay
                }
                Icon(icon, contentDescription = "Time of day", tint = SolarAmber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(settings.timeOfDay.displayName, style = MaterialTheme.typography.labelLarge, color = PureWhite)
            }
        }

        Text(
            text = stringResource(R.string.label_orbit_hint),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.align(Alignment.BottomEnd)
        )
    }
}

@Composable
fun GarageOverlay(
    settings: GameSettings,
    onSelectCar: (String) -> Unit,
    onDrive: () -> Unit,
    onBack: () -> Unit,
    onOrbitDrag: (Float, Float) -> Unit
) {
    val selected = CarCatalog.byId(settings.selectedCarId)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    onOrbitDrag(drag.x, drag.y)
                }
            }
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x99060B14), Color(0x00060B14), Color(0xDC060B14))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        // Top header
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("garage_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PureWhite)
                }
                Text(
                    text = stringResource(R.string.action_garage),
                    style = MaterialTheme.typography.headlineMedium,
                    color = PureWhite
                )
            }
            Text(
                text = stringResource(R.string.label_orbit_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MutedText
            )
        }

        // Right floating car specs panel
        Surface(
            color = CarbonSurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(selected.classTag, style = MaterialTheme.typography.labelSmall, color = NitroCyan)
                Text(selected.name, style = MaterialTheme.typography.headlineMedium, color = PureWhite)
                Spacer(Modifier.height(6.dp))
                StatBarRow(stringResource(R.string.label_stat_speed), selected.statSpeed, ApexCrimson)
                StatBarRow(stringResource(R.string.label_stat_handling), selected.statHandling, EmeraldSignal)
                StatBarRow(stringResource(R.string.label_stat_accel), selected.statAccel, SolarAmber)
                StatBarRow(stringResource(R.string.label_stat_nitro), selected.statNitro, NitroCyan)
            }
        }

        // Bottom car cards + Drive button
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(CarCatalog.cars, key = { it.id }) { car ->
                    val isSel = car.id == selected.id
                    Surface(
                        color = if (isSel) CarbonElevated else CarbonSurface,
                        shape = RoundedCornerShape(14.dp),
                        onClick = { onSelectCar(car.id) },
                        modifier = Modifier
                            .border(
                                width = if (isSel) 2.dp else 1.dp,
                                color = if (isSel) NitroCyan else Color.White.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .testTag("car_card_${car.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(car.bodyHex))
                                    .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(car.name, style = MaterialTheme.typography.labelLarge, color = PureWhite)
                                Text(car.classTag, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MutedText)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Button(
                onClick = onDrive,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ApexCrimson, contentColor = PureWhite),
                modifier = Modifier
                    .height(50.dp)
                    .testTag("select_drive_button")
            ) {
                Text(stringResource(R.string.action_select_drive), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun RacingHudOverlay(
    viewModel: GameViewModel,
    settings: GameSettings,
    hud: HudSnapshot
) {
    val input = viewModel.controlInput

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (hud.collisionFlash > 0.04f) {
                    Modifier.background(ApexCrimson.copy(alpha = (hud.collisionFlash * 0.25f).coerceAtMost(0.28f)))
                } else Modifier
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // TOP LEFT: Minimap + Zone + Score
        Row(
            modifier = Modifier.align(Alignment.TopStart),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            WorldMinimap(worldMap = viewModel.worldMap, hud = hud, sizeDp = 82.dp)
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x99070C16))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("SCORE ${hud.totalScore}", style = MaterialTheme.typography.labelLarge, color = PureWhite)
                Text("%.2f KM".format(hud.distanceKm), style = MaterialTheme.typography.labelSmall, color = MutedText)
            }
        }

        // TOP CENTER: Drift / Near-Miss combo popup
        AnimatedVisibility(
            visible = hud.activeDriftScore > 20 || hud.nearMissBanner > 0,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp)
        ) {
            Surface(
                color = Color(0xC0091220),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.border(
                    1.dp,
                    if (hud.nearMissBanner > 0) NitroCyan else SolarAmber,
                    RoundedCornerShape(20.dp)
                )
            ) {
                Text(
                    text = if (hud.nearMissBanner > 0) {
                        "NEAR MISS +${hud.nearMissBanner}"
                    } else {
                        "DRIFT +${hud.activeDriftScore}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (hud.nearMissBanner > 0) NitroCyan else SolarAmber,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }

        // TOP RIGHT: FPS / Quality badge + Day/Night + Camera + Audio + Pause
        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(
                color = Color(0xAA070C16),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Filled.Speed, contentDescription = null, tint = EmeraldSignal, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("${hud.fps} FPS · ${settings.quality.displayName}", style = MaterialTheme.typography.labelSmall, color = PureWhite)
                }
            }
            IconButton(
                onClick = { viewModel.cycleTimeOfDay() },
                modifier = Modifier.testTag("hud_time_button")
            ) {
                val ic = when (settings.timeOfDay) {
                    TimeOfDay.DAY -> Icons.Filled.WbSunny
                    TimeOfDay.SUNSET -> Icons.Filled.WbTwilight
                    TimeOfDay.NIGHT -> Icons.Filled.NightsStay
                }
                Icon(ic, contentDescription = "Switch Day/Night", tint = SolarAmber)
            }
            IconButton(
                onClick = { viewModel.cycleCameraMode() },
                modifier = Modifier.testTag("hud_camera_button")
            ) {
                Icon(Icons.Filled.Videocam, contentDescription = "Switch Camera", tint = PureWhite)
            }
            IconButton(
                onClick = { viewModel.toggleSound() },
                modifier = Modifier.testTag("hud_audio_button")
            ) {
                Icon(
                    if (settings.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = "Toggle Audio",
                    tint = PureWhite
                )
            }
            IconButton(
                onClick = { viewModel.togglePause() },
                modifier = Modifier.testTag("hud_pause_button")
            ) {
                Icon(Icons.Filled.Pause, contentDescription = "Pause", tint = PureWhite)
            }
        }

        // BOTTOM LEFT: Left / Right Steering buttons (or subtle Tilt indicator)
        if (settings.steeringMode == SteeringMode.TOUCH) {
            Row(
                modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TouchHoldControl(
                    modifier = Modifier.size(width = 86.dp, height = 74.dp),
                    testTag = "steer_left_button",
                    activeColor = NitroCyan,
                    onPressedChange = { input.steerLeft = if (it) 1f else 0f }
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Steer Left", tint = PureWhite, modifier = Modifier.size(34.dp))
                }
                TouchHoldControl(
                    modifier = Modifier.size(width = 86.dp, height = 74.dp),
                    testTag = "steer_right_button",
                    activeColor = NitroCyan,
                    onPressedChange = { input.steerRight = if (it) 1f else 0f }
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Steer Right", tint = PureWhite, modifier = Modifier.size(34.dp))
                }
            }
        } else {
            Surface(
                color = Color(0x99070C16),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 14.dp)
            ) {
                Text(
                    "TILT TO STEER",
                    style = MaterialTheme.typography.labelLarge,
                    color = NitroCyan,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        // BOTTOM RIGHT: Speedometer + Brake/Drift + Nitro + Gas Pedals
        Row(
            modifier = Modifier.align(Alignment.BottomEnd),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SpeedometerGauge(hud = hud)

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TouchHoldControl(
                    modifier = Modifier.size(width = 76.dp, height = 52.dp),
                    testTag = "drift_button",
                    activeColor = SolarAmber,
                    onPressedChange = { input.handbrake = it }
                ) {
                    Text(stringResource(R.string.label_drift), style = MaterialTheme.typography.labelLarge, color = SolarAmber)
                }
                TouchHoldControl(
                    modifier = Modifier.size(width = 76.dp, height = 68.dp),
                    testTag = "brake_button",
                    activeColor = ApexCrimson,
                    onPressedChange = { input.brake = if (it) 1f else 0f }
                ) {
                    Text(stringResource(R.string.label_brake), style = MaterialTheme.typography.labelLarge, color = PureWhite)
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TouchHoldControl(
                    modifier = Modifier.size(width = 88.dp, height = 56.dp),
                    testTag = "nitro_button",
                    activeColor = NitroCyan,
                    idleColor = Color(0xD80A2636),
                    shape = RoundedCornerShape(16.dp),
                    onPressedChange = { input.nitro = it }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Bolt, contentDescription = "Nitro", tint = NitroCyan, modifier = Modifier.size(20.dp))
                        Text(
                            text = "${(hud.nitro * 100).toInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = NitroCyan
                        )
                    }
                }
                TouchHoldControl(
                    modifier = Modifier.size(width = 88.dp, height = 98.dp),
                    testTag = "gas_button",
                    activeColor = EmeraldSignal,
                    shape = RoundedCornerShape(18.dp),
                    onPressedChange = { input.throttle = if (it) 1f else 0f }
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.label_gas), style = MaterialTheme.typography.titleMedium, color = PureWhite)
                    }
                }
            }
        }
    }
}

@Composable
fun PauseOverlay(
    onResume: () -> Unit,
    onReset: () -> Unit,
    onGarage: () -> Unit,
    onSettings: () -> Unit,
    onMainMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8050912)),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = CarbonElevated,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .width(300.dp)
                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(22.dp))
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("PAUSED", style = MaterialTheme.typography.headlineMedium, color = PureWhite)
                Button(
                    onClick = onResume,
                    colors = ButtonDefaults.buttonColors(containerColor = ApexCrimson),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("resume_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_resume), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("reset_car_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = PureWhite)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_reset_car), color = PureWhite, style = MaterialTheme.typography.labelLarge)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onGarage, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text(stringResource(R.string.action_garage), color = PureWhite, style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(onClick = onSettings, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text(stringResource(R.string.action_settings), color = PureWhite, style = MaterialTheme.typography.labelLarge)
                    }
                }
                OutlinedButton(onClick = onMainMenu, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text(stringResource(R.string.action_main_menu), color = MutedText, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun SettingsOverlay(
    settings: GameSettings,
    onQuality: (GraphicsQuality) -> Unit,
    onTime: (TimeOfDay) -> Unit,
    onSteering: (SteeringMode) -> Unit,
    onToggleFps30: () -> Unit,
    onToggleSound: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC8050912))
            .clickable { onClose() },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = CarbonElevated,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .width(460.dp)
                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(stringResource(R.string.action_settings), style = MaterialTheme.typography.headlineMedium, color = PureWhite)
                        Text(stringResource(R.string.label_m13_tip), style = MaterialTheme.typography.labelSmall, color = NitroCyan)
                    }
                    OutlinedButton(onClick = onClose, modifier = Modifier.height(48.dp).testTag("settings_close_button")) {
                        Text("DONE", color = PureWhite, style = MaterialTheme.typography.labelLarge)
                    }
                }

                // Graphics Quality Tier: Low / Medium / High
                Text(stringResource(R.string.label_graphics_quality), style = MaterialTheme.typography.labelSmall, color = MutedText)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    GraphicsQuality.entries.forEach { q ->
                        val active = settings.quality == q
                        Surface(
                            color = if (active) ApexCrimson else CarbonSurface,
                            shape = RoundedCornerShape(10.dp),
                            onClick = { onQuality(q) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .border(1.dp, if (active) PureWhite else Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                                .testTag("quality_${q.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(q.displayName, style = MaterialTheme.typography.labelLarge, color = PureWhite)
                            }
                        }
                    }
                }

                // Time of Day: Day / Sunset / Night
                Text(stringResource(R.string.label_time_of_day), style = MaterialTheme.typography.labelSmall, color = MutedText)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TimeOfDay.entries.forEach { tod ->
                        val active = settings.timeOfDay == tod
                        Surface(
                            color = if (active) SolarAmber.copy(alpha = 0.85f) else CarbonSurface,
                            shape = RoundedCornerShape(10.dp),
                            onClick = { onTime(tod) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .border(1.dp, if (active) PureWhite else Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                                .testTag("time_${tod.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(tod.displayName, style = MaterialTheme.typography.labelLarge, color = if (active) Color.Black else PureWhite)
                            }
                        }
                    }
                }

                // Steering & Toggles Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteeringMode.entries.forEach { sm ->
                            val active = settings.steeringMode == sm
                            Surface(
                                color = if (active) NitroCyan.copy(alpha = 0.85f) else CarbonSurface,
                                shape = RoundedCornerShape(10.dp),
                                onClick = { onSteering(sm) },
                                modifier = Modifier
                                    .width(88.dp)
                                    .height(48.dp)
                                    .border(1.dp, if (active) PureWhite else Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(sm.displayName, style = MaterialTheme.typography.labelLarge, color = if (active) Color.Black else PureWhite)
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("30 FPS", style = MaterialTheme.typography.labelSmall, color = PureWhite)
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = settings.targetFps30,
                                onCheckedChange = { onToggleFps30() },
                                colors = SwitchDefaults.colors(checkedTrackColor = EmeraldSignal)
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("SFX", style = MaterialTheme.typography.labelSmall, color = PureWhite)
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = settings.soundEnabled,
                                onCheckedChange = { onToggleSound() },
                                colors = SwitchDefaults.colors(checkedTrackColor = NitroCyan)
                            )
                        }
                    }
                }
            }
        }
    }
}
