package com.tanveer.astradrift.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tanveer.astradrift.audio.SoundBank
import com.tanveer.astradrift.data.Prefs
import com.tanveer.astradrift.runner.Command
import com.tanveer.astradrift.runner.RunEvent
import com.tanveer.astradrift.runner.RunState
import com.tanveer.astradrift.runner.RunnerEngine
import com.tanveer.astradrift.runner.RunnerRenderer
import com.tanveer.astradrift.runner.RunnerView

private const val PRIVACY_URL = "https://tanveer526.github.io/astra-drift/privacy/"
private const val TERMS_URL = "https://tanveer526.github.io/astra-drift/terms/"
private const val REPO_URL = "https://github.com/tanveer526/astra-drift"

@Composable
fun GameScreen() {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val prefs = remember { Prefs(context) }
    val sound = remember { SoundBank(context) }
    val engine = remember { RunnerEngine().apply { best = prefs.best } }
    val renderer = remember { RunnerRenderer(engine) }
    var runnerView by remember { mutableStateOf<RunnerView?>(null) }

    var uiState by remember { mutableStateOf(RunState.READY) }
    var score by remember { mutableIntStateOf(0) }
    var shards by remember { mutableIntStateOf(0) }
    var best by remember { mutableIntStateOf(prefs.best) }
    var newBest by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(prefs.muted) }
    var flash by remember { mutableFloatStateOf(0f) }

    SideEffect {
        sound.muted = muted
        engine.onEvent = { event ->
            when (event) {
                RunEvent.START -> {
                    sound.start()
                    haptic(view, HapticFeedbackConstants.CONFIRM)
                }

                RunEvent.JUMP -> {
                    sound.jump()
                    haptic(view, HapticFeedbackConstants.CLOCK_TICK)
                }

                RunEvent.DOUBLE_JUMP -> {
                    sound.doubleJump()
                    haptic(view, HapticFeedbackConstants.KEYBOARD_TAP)
                }

                RunEvent.SLIDE -> {
                    sound.slide()
                    haptic(view, HapticFeedbackConstants.CLOCK_TICK)
                }

                RunEvent.SHARD -> {
                    sound.star(engine.shardCount)
                    haptic(view, HapticFeedbackConstants.KEYBOARD_TAP)
                }

                RunEvent.HIT -> {
                    sound.hit()
                    haptic(view, HapticFeedbackConstants.LONG_PRESS)
                }

                RunEvent.LAND -> sound.land()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { sound.release() }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    engine.request(Command.PAUSE)
                    runnerView?.onPause()
                }

                Lifecycle.Event.ON_RESUME -> runnerView?.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runnerView?.onPause()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos {
                if (engine.score != score) score = engine.score
                if (engine.shardCount != shards) shards = engine.shardCount
                val hitFlash = engine.flash
                if (hitFlash > 0.01f || flash > 0.01f) flash = hitFlash

                val next = engine.state
                if (next != uiState) {
                    when (next) {
                        RunState.OVER -> {
                            if (engine.newBest) {
                                prefs.best = engine.best
                                best = engine.best
                                newBest = true
                            } else {
                                newBest = false
                            }
                        }

                        RunState.RUNNING -> newBest = false
                        else -> Unit
                    }
                    uiState = next
                }
            }
        }
    }

    BackHandler(enabled = uiState != RunState.READY) {
        when (uiState) {
            RunState.RUNNING -> engine.request(Command.PAUSE)
            RunState.PAUSED, RunState.OVER -> {
                engine.request(Command.HOME)
                score = 0
                shards = 0
            }

            else -> Unit
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepSpace)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                RunnerView(ctx, engine, renderer).also { runnerView = it }
            }
        )

        if (flash > 0.01f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFF3D5A).copy(alpha = flash * 0.26f))
            )
        }

        when (uiState) {
            RunState.READY -> TitleOverlay(
                best = best,
                muted = muted,
                onToggleSound = {
                    muted = !muted
                    prefs.muted = muted
                },
                onOpenLink = { openUrl(context, it) }
            )

            RunState.RUNNING -> Hud(
                score = score,
                best = best,
                shards = shards,
                onPause = { engine.request(Command.PAUSE) }
            )

            RunState.PAUSED -> PauseOverlay(
                muted = muted,
                onToggleSound = {
                    muted = !muted
                    prefs.muted = muted
                },
                onResume = { engine.request(Command.RESUME) },
                onQuit = {
                    engine.request(Command.HOME)
                    score = 0
                    shards = 0
                }
            )

            RunState.OVER -> GameOverOverlay(
                score = score,
                best = best,
                newBest = newBest,
                shards = shards,
                onRetry = {
                    engine.request(Command.START)
                    score = 0
                    shards = 0
                },
                onHome = {
                    engine.request(Command.HOME)
                    score = 0
                    shards = 0
                },
                onShare = { shareRun(context, score) }
            )
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Overlays                                                                  */
/* ------------------------------------------------------------------------- */

@Composable
private fun TitleOverlay(
    best: Int,
    muted: Boolean,
    onToggleSound: () -> Unit,
    onOpenLink: (String) -> Unit
) {
    val pulse = rememberInfiniteTransition(label = "title-pulse")
    val glow by pulse.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 26.dp)
            .padding(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 22.dp,
                bottom = 22.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "✦  A 3D COSMIC RUN",
                style = TextStyle(
                    color = StarCyan.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    letterSpacing = 2.6.sp,
                    fontWeight = FontWeight.Medium
                )
            )
            SoundToggle(muted = muted, onToggle = onToggleSound)
        }

        Spacer(Modifier.height(58.dp))

        Text(
            text = "ASTRA",
            modifier = Modifier.offset(x = 6.dp),
            style = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Light,
                fontSize = 62.sp,
                letterSpacing = 13.sp,
                color = Moonlight
            )
        )
        Text(
            text = "DRIFT",
            modifier = Modifier.offset(x = 6.dp),
            style = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Light,
                fontSize = 62.sp,
                letterSpacing = 13.sp,
                color = Moonlight
            )
        )

        Spacer(Modifier.height(18.dp))

        Box(
            Modifier
                .width(56.dp)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.5f to NebulaViolet,
                        1f to Color.Transparent
                    )
                )
        )

        Spacer(Modifier.height(18.dp))

        Text(
            text = "Outrun the dark. Gather the light.",
            style = TextStyle(
                fontFamily = FontFamily.Serif,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                fontSize = 15.sp,
                letterSpacing = 0.4.sp,
                color = MutedText
            ),
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.weight(1f))

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "BEST",
                style = TextStyle(
                    color = MutedText,
                    fontSize = 10.sp,
                    letterSpacing = 3.sp,
                    fontWeight = FontWeight.Medium
                )
            )
            Text(
                text = "$best",
                style = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Light,
                    fontSize = 34.sp,
                    letterSpacing = 2.sp,
                    color = StardustGold
                )
            )
        }

        Spacer(Modifier.height(26.dp))

        Text(
            text = "TAP TO LAUNCH",
            style = TextStyle(
                color = Moonlight.copy(alpha = glow),
                fontSize = 13.sp,
                letterSpacing = 4.sp,
                fontWeight = FontWeight.SemiBold
            )
        )

        Spacer(Modifier.height(18.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ControlChip("← →", "DRIFT")
            ControlChip("TAP / ↑", "JUMP ×2")
            ControlChip("↓", "SLIDE")
        }

        Spacer(Modifier.height(28.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FooterLink("Privacy") { onOpenLink(PRIVACY_URL) }
            Text("·", color = MutedText.copy(alpha = 0.5f), fontSize = 11.sp)
            FooterLink("Terms") { onOpenLink(TERMS_URL) }
            Text("·", color = MutedText.copy(alpha = 0.5f), fontSize = 11.sp)
            FooterLink("GitHub") { onOpenLink(REPO_URL) }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "v1.1.0 · 3D · no ads · no permissions",
            style = TextStyle(color = MutedText.copy(alpha = 0.45f), fontSize = 9.sp, letterSpacing = 1.sp)
        )
    }
}

@Composable
private fun ControlChip(keys: String, label: String) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0x14FFFFFF))
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = keys,
            style = TextStyle(
                color = StarCyan.copy(alpha = 0.9f),
                fontSize = 9.sp,
                letterSpacing = 0.6.sp,
                fontWeight = FontWeight.SemiBold
            )
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = TextStyle(
                color = MutedText,
                fontSize = 8.sp,
                letterSpacing = 1.2.sp,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

@Composable
private fun Hud(score: Int, best: Int, shards: Int, onPause: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 16.dp)
            .padding(horizontal = 20.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "$score",
                style = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Light,
                    fontSize = 46.sp,
                    letterSpacing = 2.sp,
                    color = Moonlight
                )
            )
            Text(
                text = "BEST $best",
                style = TextStyle(
                    color = StarCyan.copy(alpha = 0.7f),
                    fontSize = 9.sp,
                    letterSpacing = 2.6.sp,
                    fontWeight = FontWeight.Medium
                )
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .clip(RoundedCornerShape(50))
                .background(Color(0x14FFFFFF))
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(50))
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("◈", style = TextStyle(color = StardustGold, fontSize = 11.sp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = "$shards",
                style = TextStyle(
                    color = StardustGold,
                    fontSize = 12.sp,
                    letterSpacing = 1.sp,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }

        PauseButton(
            modifier = Modifier.align(Alignment.TopEnd),
            onClick = onPause
        )
    }
}

@Composable
private fun PauseOverlay(
    muted: Boolean,
    onToggleSound: () -> Unit,
    onResume: () -> Unit,
    onQuit: () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB304020A)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Text(
                text = "PAUSED",
                style = TextStyle(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Light,
                    fontSize = 44.sp,
                    letterSpacing = 12.sp,
                    color = Moonlight
                )
            )
            Text(
                text = "the stars can wait",
                style = TextStyle(
                    fontFamily = FontFamily.Serif,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    color = MutedText,
                    fontSize = 14.sp
                )
            )
            Spacer(Modifier.height(36.dp))
            PillButton(text = "RESUME", onClick = onResume)
            Spacer(Modifier.height(14.dp))
            PillButton(text = if (muted) "SOUND OFF" else "SOUND ON", primary = false, onClick = onToggleSound)
            Spacer(Modifier.height(14.dp))
            PillButton(text = "ABANDON RUN", primary = false, onClick = onQuit)
        }
    }
}

@Composable
private fun GameOverOverlay(
    score: Int,
    best: Int,
    newBest: Boolean,
    shards: Int,
    onRetry: () -> Unit,
    onHome: () -> Unit,
    onShare: () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.32f to Color(0xB305030C),
                    0.62f to Color(0xEE05030C),
                    1f to Color(0xFF05030C)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "SIGNAL LOST",
                style = TextStyle(
                    color = StarCyan.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    letterSpacing = 5.sp,
                    fontWeight = FontWeight.Medium
                )
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "$score",
                style = TextStyle(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Light,
                    fontSize = 76.sp,
                    letterSpacing = 2.sp,
                    color = Moonlight
                )
            )
            Text(
                text = "SCORE",
                style = TextStyle(
                    color = MutedText,
                    fontSize = 9.sp,
                    letterSpacing = 4.sp,
                    fontWeight = FontWeight.Medium
                )
            )

            if (newBest) {
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(StardustGold.copy(alpha = 0.14f))
                        .border(1.dp, StardustGold.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "✦  NEW BEST  ✦",
                        style = TextStyle(
                            color = StardustGold,
                            fontSize = 10.sp,
                            letterSpacing = 2.4.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                Stat("BEST", "$best")
                Stat("SHARDS", "$shards")
            }

            Spacer(Modifier.height(38.dp))
            PillButton(text = "DRIFT AGAIN", onClick = onRetry)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(text = "HOME", primary = false, onClick = onHome)
                PillButton(text = "SHARE", primary = false, onClick = onShare)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = TextStyle(
                color = MutedText,
                fontSize = 8.sp,
                letterSpacing = 2.6.sp,
                fontWeight = FontWeight.Medium
            )
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            style = TextStyle(
                color = Moonlight.copy(alpha = 0.9f),
                fontSize = 17.sp,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.Light
            )
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Building blocks                                                           */
/* ------------------------------------------------------------------------- */

@Composable
private fun PillButton(
    text: String,
    primary: Boolean = true,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    val background = if (primary) {
        Brush.horizontalGradient(listOf(NebulaViolet, StarCyan))
    } else {
        Brush.horizontalGradient(listOf(Color(0x1FFFFFFF), Color(0x0DFFFFFF)))
    }
    Box(
        modifier = Modifier
            .clip(shape)
            .background(background)
            .border(1.dp, if (primary) Color.Transparent else Color(0x33FFFFFF), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 34.dp, vertical = 15.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = TextStyle(
                color = if (primary) Color(0xFF080415) else Moonlight,
                fontSize = 12.sp,
                letterSpacing = 2.6.sp,
                fontWeight = FontWeight.Bold
            )
        )
    }
}

@Composable
private fun PauseButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color(0x1AFFFFFF))
            .border(1.dp, Color(0x33FFFFFF), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(2) {
                Box(
                    Modifier
                        .size(width = 3.dp, height = 13.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Moonlight.copy(alpha = 0.9f))
                )
            }
        }
    }
}

@Composable
private fun SoundToggle(muted: Boolean, onToggle: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(50))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = if (muted) "SOUND OFF" else "SOUND ON",
            style = TextStyle(
                color = if (muted) MutedText else StarCyan.copy(alpha = 0.85f),
                fontSize = 8.sp,
                letterSpacing = 1.8.sp,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

@Composable
private fun FooterLink(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        style = TextStyle(
            color = MutedText.copy(alpha = 0.75f),
            fontSize = 10.sp,
            letterSpacing = 1.4.sp
        )
    )
}

/* ------------------------------------------------------------------------- */
/* Helpers                                                                   */
/* ------------------------------------------------------------------------- */

private fun haptic(view: View, type: Int) {
    view.post { view.performHapticFeedback(type) }
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun shareRun(context: Context, score: Int) {
    runCatching {
        val text = "I scored $score in Astra Drift ✦ — a 3D cosmic endless runner. Can you outrun the dark?"
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, "Share your run"))
    }
}
