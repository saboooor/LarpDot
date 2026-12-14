package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import kotlinx.coroutines.launch

@Composable
internal fun CustomIslandPages(
    island: CustomIsland, interactive: Boolean, pagerState: PagerState?,
    content: @Composable (String) -> Unit,
) {
    if (island.extraPages.isEmpty()) {
        content("")
        return
    }
    val ids = remember(island.extraPages) { island.pageIds }
    val pager = pagerState ?: key(island.id) { rememberPagerState { ids.size } }
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalIslandReducedMotion.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            verticalAlignment = Alignment.Top, userScrollEnabled = interactive,
            reverseLayout = LocalLayoutDirection.current == LayoutDirection.Rtl,
            key = { ids[it] }) { index ->
            Box(Modifier.fillMaxWidth().heightIn(min = 60.dp)) { content(ids[index]) }
        }
        IslandPageNavigation(pager.currentPage, ids.size, interactive, overlay = true) { target ->
            scope.launch {
                if (reducedMotion) pager.scrollToPage(target) else pager.animateScrollToPage(target)
            }
        }
    }
}

@Composable
internal fun IslandPageNavigation(
    index: Int, count: Int, enabled: Boolean = true, overlay: Boolean = false,
    onPage: (Int) -> Unit,
) {
    val tint = if (overlay) Color.White else LocalContentColor.current
    val container = if (overlay) Modifier.padding(bottom = 4.dp)
        .background(Color.Black.copy(alpha = .64f), CircleShape) else Modifier
    BoxWithConstraints(container, contentAlignment = Alignment.Center) {
        val narrow = maxWidth < 148.dp
        val buttonWidth = if (narrow) minOf(48.dp, maxWidth / 2) else 48.dp
        val label = "Page ${index + 1} of $count"
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (narrow) Text(label, color = tint, style = MaterialTheme.typography.labelSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                PageArrow(true, enabled && index > 0, tint, buttonWidth) { onPage(index - 1) }
                if (!narrow) Text(label, color = tint, style = MaterialTheme.typography.labelMedium)
                PageArrow(false, enabled && index < count - 1, tint, buttonWidth) { onPage(index + 1) }
            }
        }
    }
}

@Composable
private fun PageArrow(previous: Boolean, enabled: Boolean, tint: Color, width: Dp, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.width(width)) {
        Icon(LarpIcons.ArrowForwardIos, if (previous) "Previous page" else "Next page",
            Modifier.size(16.dp).rotate(if (previous) 180f else 0f),
            tint = tint.copy(alpha = if (enabled) 1f else .35f))
    }
}
