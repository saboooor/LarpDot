package ca.saboor.larpdot.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.service.AudioOutputDevice
import ca.saboor.larpdot.service.AudioOutputKind
import ca.saboor.larpdot.service.AudioOutputTracker
import androidx.compose.animation.AnimatedContent
import ca.saboor.larpdot.ui.overlay.islandIconSwapTransition
import ca.saboor.larpdot.ui.overlay.islandSpringPress
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal fun resolveDisplayedAudioOutput(
    localOutput: AudioOutputDevice,
    isRemotePlayback: Boolean,
    remoteOutputName: String?,
): AudioOutputDevice = if (isRemotePlayback) {
    AudioOutputDevice(
        id = "remote_cast",
        name = remoteOutputName?.trim()?.takeIf { it.isNotEmpty() } ?: "Cast device",
        kind = AudioOutputKind.REMOTE_CAST,
        isExternal = true,
    )
} else {
    localOutput
}

@Composable
private fun rememberDisplayedAudioOutput(): AudioOutputDevice {
    val localOutput by AudioOutputTracker.activeOutput.collectAsState()
    val remoteStateFlow = remember {
        MediaPlaybackState.currentTrack
            .map { it.isRemotePlayback to it.remoteOutputName }
            .distinctUntilChanged()
    }
    val initialRemote = remember {
        MediaPlaybackState.currentTrack.value.let { it.isRemotePlayback to it.remoteOutputName }
    }
    val remoteState by remoteStateFlow.collectAsState(initial = initialRemote)
    val (isRemote, remoteName) = remoteState
    return remember(localOutput, isRemote, remoteName) {
        resolveDisplayedAudioOutput(
            localOutput = localOutput,
            isRemotePlayback = isRemote,
            remoteOutputName = remoteName,
        )
    }
}

@Composable
fun AudioOutputChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    showBackground: Boolean = true,
    maxWidth: Dp = 132.dp,
) {
    val activeOutput = rememberDisplayedAudioOutput()
    val boundedModifier = if (maxWidth != Dp.Unspecified) modifier.widthIn(max = maxWidth) else modifier
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (showBackground) Color.White.copy(alpha = 0.22f) else Color.Transparent,
            modifier = (if (highlighted) boundedModifier.border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape) else boundedModifier)
                .islandSpringPress(pressedScale = 0.94f),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (showBackground) 10.dp else 2.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedContent(
                    targetState = audioOutputIcon(activeOutput),
                    transitionSpec = { islandIconSwapTransition(180) },
                    label = "audio_output_chip_icon",
                ) { outputIcon ->
                    Icon(
                        imageVector = outputIcon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Spacer(Modifier.width(5.dp))
                RollingMarqueeText(
                    text = activeOutput.name,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = MaterialTheme.typography.bodyMedium.fontWeight,
                    ),
                    color = Color.White,
                    textAlign = TextAlign.Start,
                    fadeWidth = 8.dp,
                    fillWidth = false,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}

private val AudioOutputButtonShape = RoundedCornerShape(12.dp)

@Composable
internal fun AudioOutputButton(
    onClick: () -> Unit,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    showBackground: Boolean = true,
    buttonSize: Dp = 36.dp,
) {
    val activeOutput = rememberDisplayedAudioOutput()
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Surface(
            onClick = onClick,
            shape = AudioOutputButtonShape,
            color = if (showBackground) Color.White.copy(alpha = 0.22f) else Color.Transparent,
            modifier = modifier
                .size(buttonSize)
                .islandSpringPress(pressedScale = 0.90f)
                .then(
                    if (highlighted) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, AudioOutputButtonShape) else Modifier,
                ),
        ) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = audioOutputIcon(activeOutput),
                    transitionSpec = { islandIconSwapTransition(180) },
                    label = "audio_output_btn_icon",
                ) { outputIcon ->
                    Icon(
                        imageVector = outputIcon,
                        contentDescription = "Playing on ${activeOutput.name}",
                        tint = Color.White,
                        modifier = Modifier.size(if (buttonSize <= 30.dp) 16.dp else 18.dp),
                    )
                }
            }
        }
    }
}

private fun audioOutputIcon(device: AudioOutputDevice) = when (device.kind) {
    AudioOutputKind.PHONE_SPEAKER -> LarpIcons.PhoneAndroid
    AudioOutputKind.BLUETOOTH_AUDIO -> LarpIcons.BluetoothAudio
    AudioOutputKind.WIRED_HEADSET -> LarpIcons.Headphones
    AudioOutputKind.USB_AUDIO -> LarpIcons.Usb
    AudioOutputKind.CAR_AUDIO -> LarpIcons.DirectionsCar
    AudioOutputKind.HEARING_AID -> LarpIcons.Hearing
    AudioOutputKind.EXTERNAL_DISPLAY -> LarpIcons.Tv
    AudioOutputKind.REMOTE_CAST -> LarpIcons.Cast
}
