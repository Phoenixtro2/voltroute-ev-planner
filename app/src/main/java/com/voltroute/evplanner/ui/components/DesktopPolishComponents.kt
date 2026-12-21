package com.voltroute.evplanner.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Tracks whether ANY Compose TextField currently holds focus so global keyboard shortcuts
 * never intercept printable characters, Shift+/, Space, Enter, or Ctrl+Z while typing.
 */
class TextInputFocusTracker {
    private var focusedCount by mutableIntStateOf(0)
    val isTextInputFocused: Boolean get() = focusedCount > 0

    fun onFieldFocusChanged(focused: Boolean, wasFocused: MutableState<Boolean>) {
        if (focused && !wasFocused.value) {
            wasFocused.value = true
            focusedCount++
        } else if (!focused && wasFocused.value) {
            wasFocused.value = false
            focusedCount = (focusedCount - 1).coerceAtLeast(0)
        }
    }
}

val LocalTextInputFocusTracker = compositionLocalOf { TextInputFocusTracker() }

@Composable
fun Modifier.trackTextInputFocus(): Modifier {
    val tracker = LocalTextInputFocusTracker.current
    val wasFocused = remember { mutableStateOf(false) }
    return this
        .pointerHoverIcon(PointerIcon.Text)
        .onFocusChanged { state ->
            tracker.onFieldFocusChanged(state.isFocused, wasFocused)
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesktopTooltipIconButton(
    tooltip: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val tooltipState = rememberTooltipState()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = tooltipState
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            modifier = modifier
                .minimumInteractiveComponentSize()
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .hoverable(interactionSource)
                .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default),
            content = content
        )
    }
}

/**
 * Visible, draggable vertical scrollbar for ScrollState containers on desktop and mobile.
 */
@Composable
fun VerticalScrollStateBar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier
) {
    val maxVal = scrollState.maxValue
    if (maxVal <= 0) return

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .width(12.dp)
            .fillMaxHeight()
            .padding(vertical = 8.dp, horizontal = 2.dp)
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val viewportPx = scrollState.viewportSize.toFloat().coerceAtLeast(1f)
        val contentPx = viewportPx + maxVal.toFloat()
        val thumbHeightPx = (trackHeightPx * (viewportPx / contentPx)).coerceIn(36f, trackHeightPx)
        val scrollableTrackPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val fraction = (scrollState.value.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
        val thumbOffsetPx = (scrollableTrackPx * fraction).roundToInt()

        val interactionSource = remember { MutableInteractionSource() }
        val hovered by interactionSource.collectIsHoveredAsState()

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f))
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(maxVal, scrollableTrackPx) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaScroll = (dragAmount / scrollableTrackPx) * maxVal
                        scope.launch {
                            scrollState.scrollTo((scrollState.value + deltaScroll).roundToInt().coerceIn(0, maxVal))
                        }
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(0, thumbOffsetPx) }
                    .fillMaxWidth()
                    .height(with(density) { thumbHeightPx.toDp() })
                    .clip(CircleShape)
                    .background(
                        if (hovered) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    )
            )
        }
    }
}

/**
 * Visible, draggable vertical scrollbar for LazyColumn lists.
 */
@Composable
fun VerticalLazyListScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val layoutInfo = listState.layoutInfo
    val totalItems = layoutInfo.totalItemsCount
    val visibleItems = layoutInfo.visibleItemsInfo.size
    if (totalItems <= 0 || visibleItems >= totalItems) return

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .width(12.dp)
            .fillMaxHeight()
            .padding(vertical = 8.dp, horizontal = 2.dp)
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val thumbHeightPx = (trackHeightPx * (visibleItems.toFloat() / totalItems.toFloat()))
            .coerceIn(36f, trackHeightPx)
        val scrollableTrackPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val maxFirstIndex = (totalItems - visibleItems).coerceAtLeast(1)
        val fraction = (listState.firstVisibleItemIndex.toFloat() / maxFirstIndex.toFloat()).coerceIn(0f, 1f)
        val thumbOffsetPx = (scrollableTrackPx * fraction).roundToInt()

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f))
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(totalItems, scrollableTrackPx) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaItems = (dragAmount / scrollableTrackPx) * maxFirstIndex
                        val target = (listState.firstVisibleItemIndex + deltaItems.roundToInt())
                            .coerceIn(0, totalItems - 1)
                        scope.launch { listState.scrollToItem(target) }
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(0, thumbOffsetPx) }
                    .fillMaxWidth()
                    .height(with(density) { thumbHeightPx.toDp() })
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
            )
        }
    }
}

/**
 * Bounded Material 3 Dialog with immediate Key.Escape dismissal (zero prior Tabs needed).
 */
@Composable
fun BoundedEscapeDialog(
    onDismissRequest: () -> Unit,
    autoFocusContainer: Boolean = true,
    content: @Composable () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(autoFocusContainer) {
            if (autoFocusContainer) {
                runCatching { focusRequester.requestFocus() }
            }
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onDismissRequest()
                        true
                    } else {
                        false
                    }
                }
        ) {
            content()
        }
    }
}

/**
 * Draggable split-pane divider clamped via rememberUpdatedState so multi-pane layouts
 * resize smoothly while enforcing minimum pane widths.
 */
@Composable
fun DraggablePaneDivider(
    totalWidthPx: Float,
    currentFraction: Float,
    minPaneWidthPx: Float,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestFraction by rememberUpdatedState(currentFraction)
    val latestWidth by rememberUpdatedState(totalWidthPx)
    val latestMinPx by rememberUpdatedState(minPaneWidthPx)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(12.dp)
            .fillMaxHeight()
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Crosshair)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    val width = latestWidth.coerceAtLeast(1f)
                    val minFrac = (latestMinPx / width).coerceIn(0.25f, 0.48f)
                    val maxFrac = (1f - minFrac).coerceAtLeast(minFrac)
                    val next = (latestFraction + dragAmount / width).coerceIn(minFrac, maxFrac)
                    onFractionChange(next)
                }
            }
    ) {
        Box(
            modifier = Modifier
                .width(if (hovered) 4.dp else 2.dp)
                .height(64.dp)
                .clip(CircleShape)
                .background(
                    if (hovered) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant
                )
        )
    }
}
