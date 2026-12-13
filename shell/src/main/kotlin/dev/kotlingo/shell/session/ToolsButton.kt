package dev.kotlingo.shell.session

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import dev.kotlingo.shell.ui.ShellIcons
import kotlin.math.roundToInt

/**
 * Floats over the open app, an upright pill: reload on top, the developer menu below. Translucent so the
 * app shows through, and dragged anywhere it is in the way. Switched off in the menu's Tools.
 */
@Composable
fun ToolsButton(onReload: () -> Unit, onOpenMenu: () -> Unit, modifier: Modifier = Modifier) {
    var x by rememberSaveable { mutableStateOf(0f) }
    var y by rememberSaveable { mutableStateOf(0f) }
    val shape = RoundedCornerShape(50)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    x += drag.x
                    y += drag.y
                }
            }
            // Glass: a dark tint the app shows through, lit from above, with a thin bright rim.
            .shadow(12.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.32f))
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.06f))))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.15f))), shape)
            .padding(vertical = 4.dp),
    ) {
        GlassAction(ShellIcons.Reload, "Reload", onReload)
        Box(Modifier.width(18.dp).height(1.dp).background(Color.White.copy(alpha = 0.3f)))
        GlassAction(ShellIcons.More, "Developer menu", onOpenMenu)
    }
}

@Composable
private fun GlassAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(icon, contentDescription = label, Modifier.size(20.dp), tint = Color.White)
    }
}
