package org.munassiq.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogPullToRefresh(
    isRefreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val state = rememberPullToRefreshState()
    val scope = rememberCoroutineScope()
    val refresh = rememberUpdatedState(onRefresh)
    val refreshing = rememberUpdatedState(isRefreshing)
    val threshold = with(LocalDensity.current) { PullToRefreshDefaults.PositionalThreshold.toPx() }
    // Capture density in composition so a late scroll callback never reads a detached modifier.
    val connection = remember(state, scope, threshold) {
        object : NestedScrollConnection {
            private var pull = 0f
            private val progress get() = pull * 0.5f / threshold

            private fun drag(delta: Float): Offset {
                if (!scope.isActive || refreshing.value || state.isAnimating || delta == 0f) return Offset.Zero
                val next = (pull + delta).coerceAtLeast(0f)
                val consumed = next - pull
                if (consumed == 0f) return Offset.Zero
                pull = next
                val fraction = progress.coerceAtMost(2f)
                scope.launch(start = CoroutineStart.UNDISPATCHED) { state.snapTo(fraction) }
                return Offset(0f, consumed)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && available.y < 0f) drag(available.y) else Offset.Zero

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && available.y > 0f) drag(available.y) else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!scope.isActive || pull == 0f) return Velocity.Zero
                val shouldRefresh = progress >= 1f && !refreshing.value
                pull = 0f
                scope.launch { state.animateToHidden() }
                if (shouldRefresh) refresh.value()
                return Velocity(0f, available.y.coerceAtLeast(0f))
            }
        }
    }
    LaunchedEffect(isRefreshing) {
        if (isRefreshing) state.animateToThreshold() else state.animateToHidden()
    }
    Box(modifier.nestedScroll(connection)) {
        content()
        PullToRefreshDefaults.Indicator(state = state, isRefreshing = isRefreshing, modifier = Modifier.align(Alignment.TopCenter))
    }
}
