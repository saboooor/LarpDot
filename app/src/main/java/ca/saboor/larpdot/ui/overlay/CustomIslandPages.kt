package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.util.lerp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.CustomComponentKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import kotlinx.coroutines.launch

@Composable
internal fun CustomIslandPages(
    island: CustomIsland, interactive: Boolean, pagerState: PagerState?, search: CampfireAppSearch? = null,
    modifier: Modifier = Modifier,
    content: @Composable (String, Boolean) -> Unit,
) {
    if (island.extraPages.isEmpty()) {
        if (modifier == Modifier) content("", true) else Box(modifier) { content("", true) }
        return
    }
    val ids = remember(island.extraPages) { island.pageIds }
    val pager = pagerState ?: key(island.id) { rememberPagerState { ids.size } }
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalIslandReducedMotion.current
    val searching = search?.searching == true
    val progress = search?.progress
    val hideDots by remember(progress) { derivedStateOf { progress?.value == 1f } }
    val list = LocalListMotion.current
    val readable = remember(island, list) {
        if (list == null || (!list.ambient && list.morph == null)) emptySet() else
            island.components.filterNot { it.kind == CustomComponentKind.BUTTONS }.mapTo(mutableSetOf()) { it.pageId }
    }
    val heights = remember(island.id, ids) { mutableStateMapOf<String, Int>() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
            .clipToBounds().layout { measurable, constraints ->
                // Measure both visible pages against the full available height before clipping the viewport.
                val pages = measurable.measure(constraints)
                val position = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, ids.lastIndex.toFloat())
                val first = position.toInt()
                // During the handoff the current page changes height on every frame.
                // Only use the previous measured heights to interpolate an actual swipe.
                val height = if (list != null && !pager.isScrollInProgress) pages.height else {
                    val from = heights[ids[first]] ?: pages.height
                    val to = heights[ids[minOf(first + 1, ids.lastIndex)]] ?: from
                    lerp(from, to, position - first)
                }
                layout(pages.width, constraints.constrainHeight(height)) { pages.place(0, 0) }
            },
            verticalAlignment = Alignment.Top, userScrollEnabled = interactive && !searching,
            reverseLayout = LocalLayoutDirection.current == LayoutDirection.Rtl,
            key = { ids[it] }) { index ->
            val id = ids[index]
            val measure = if (list?.morph != null) Modifier else Modifier.onSizeChanged { heights[id] = it.height }
            Box(Modifier.fillMaxWidth().heightIn(min = 60.dp).then(measure)) {
                // The selected page may contain only controls. In that case use the first
                // readable page on AOD without changing where the pager resumes on wake.
                val fallback = if (id in readable) null else ids.firstOrNull { it in readable }
                val selected = pager.settledPage == index
                if (fallback == null || list?.morph == null) {
                    content(fallback ?: id, selected)
                } else {
                    // Swap whole pages, including their padding, on the same clock as the dots.
                    Column {
                        for (onAod in listOf(false, true)) {
                            val endpoint = remember { ListMotion(null, onAod, list.blackWithOutline) }
                            Box(Modifier.listSlotScale(list, onAod = onAod)) {
                                CompositionLocalProvider(LocalListMotion provides endpoint) {
                                    content(if (onAod) fallback else id, selected && !onAod)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!hideDots && listControlsVisible) {
            val dots = if (progress == null) Modifier else Modifier.clipToBounds().layout { measurable, constraints ->
                val row = measurable.measure(constraints)
                val visible = 1f - progress.value
                layout(row.width, lerp(0, row.height, visible)) {
                    row.placeWithLayer(0, 0) { alpha = visible }
                }
            }
            Box(dots.listControlMotion()) {
                IslandPageNavigation(pager.currentPage, ids.size, interactive && !searching, overlay = true, pager = pager) { target ->
                    scope.launch {
                        if (reducedMotion) pager.scrollToPage(target) else pager.animateScrollToPage(target)
                    }
                }
            }
        }
    }
}

@Composable
internal fun IslandPageNavigation(
    index: Int, count: Int, enabled: Boolean = true, overlay: Boolean = false,
    pager: PagerState? = null,
    onPage: (Int) -> Unit,
) {
    val reduced = LocalIslandReducedMotion.current
    val tint = if (overlay) Color.White else LocalContentColor.current
    val scroll = rememberLazyListState()
    LaunchedEffect(index, count) {
        if (scroll.layoutInfo.visibleItemsInfo.none { it.index == index }) scroll.scrollToItem(index)
    }
    LazyRow(state = scroll, modifier = Modifier.islandSpread().selectableGroup(), verticalAlignment = Alignment.CenterVertically,
        reverseLayout = LocalLayoutDirection.current == LayoutDirection.Rtl) {
        items(count) { page ->
            val selected = page == index
            Box(Modifier.size(width = 20.dp, height = 28.dp)
                .selectable(selected, enabled = enabled, role = Role.Tab, onClick = { onPage(page) })
                .semantics { contentDescription = "Page ${page + 1} of $count" }, contentAlignment = Alignment.Center) {
                Spacer(Modifier.size(8.dp).graphicsLayer {
                    val position = if (pager != null && !reduced) pager.currentPage + pager.currentPageOffsetFraction
                        else index.toFloat()
                    val weight = (1f - kotlin.math.abs(position - page)).coerceIn(0f, 1f)
                    scaleX = lerp(.75f, 1f, weight)
                    scaleY = scaleX
                    alpha = lerp(.45f, 1f, weight)
                }.background(tint, CircleShape))
            }
        }
    }
}
