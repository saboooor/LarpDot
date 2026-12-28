@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.MusicLook
import ca.saboor.larpdot.service.MusicPreset
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.theme.LarpIcons

/** Keep a single undo point while trying looks in this editor, including rapid successive taps. */
internal class MusicPresetSession {
    private data class Change(val original: MusicLook, val applied: MusicLook)
    private var change by mutableStateOf<Change?>(null)

    fun undoTarget(current: MusicLook): MusicLook? = change?.takeIf { it.applied == current }?.original

    fun select(context: Context, preset: MusicPreset) {
        val before = MusicLook.current()
        val original = undoTarget(before) ?: before
        val applied = preset.lookFor(original)
        if (applied == before) return
        applied.applyTo(context)
        change = if (original == applied) null else Change(original, applied)
    }

    fun undo(context: Context) {
        undoTarget(MusicLook.current())?.applyTo(context)
        change = null
    }
}

private val MusicPreset.icon get() = when (this) {
    MusicPreset.CLASSIC -> LarpIcons.MusicNote
    MusicPreset.MONO -> LarpIcons.Bedtime
    MusicPreset.VINYL -> LarpIcons.DonutLarge
    MusicPreset.COVER -> LarpIcons.PhotoLibrary
    MusicPreset.PRISM -> LarpIcons.Palette
    MusicPreset.STUDIO -> LarpIcons.GraphicEq
}

@Composable
internal fun MusicPresetPicker(session: MusicPresetSession) {
    val context = LocalContext.current
    // The element inspector replaces this picker. Recheck the actual look when the grid returns.
    val current = MusicLook.current()
    val canUndo = session.undoTarget(current) != null
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Presets", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (canUndo) {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { session.undo(context) },
                ) {
                    Icon(LarpIcons.RestartAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Undo")
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val labelSize = MaterialTheme.typography.labelLarge.fontSize
            val slot = 32.dp + with(LocalDensity.current) { labelSize.toDp() } * 4.5f
            LarpConnectedButtons(
                options = MusicPreset.entries.map { preset ->
                    LarpButtonOption(preset.label, checked = current == preset.lookFor(current), icon = preset.icon) {
                        session.select(context, preset)
                    }
                },
                maxButtonsPerRow = (maxWidth / slot).toInt().coerceAtLeast(1),
            )
        }
    }
}
