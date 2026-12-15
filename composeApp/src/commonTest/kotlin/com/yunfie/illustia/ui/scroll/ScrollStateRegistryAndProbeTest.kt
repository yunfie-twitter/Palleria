package com.yunfie.illustia.ui.scroll

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ScrollStateRegistryAndProbeTest {
    @Test
    fun evictsLeastRecentlyUsedEntriesBeyondMaxCached() {
        val registry = ScrollStateRegistry()
        val firstGrid = registry.grid(ScrollStateKeys.illustDetail(1L))
        for (id in 2L..24L) {
            registry.grid(ScrollStateKeys.illustDetail(id))
            registry.list(ScrollStateKeys.illustDetail(id))
        }
        assertTrue(
            registry.cachedGridCount <= ScrollStateRegistry.MAX_CACHED,
            "grid cache size (${registry.cachedGridCount}) must be capped at ${ScrollStateRegistry.MAX_CACHED}",
        )
        assertTrue(
            registry.cachedListCount <= ScrollStateRegistry.MAX_CACHED,
            "list cache size (${registry.cachedListCount}) must be capped at ${ScrollStateRegistry.MAX_CACHED}",
        )
        val reloadedFirstGrid = registry.grid(ScrollStateKeys.illustDetail(1L))
        assertNotSame(firstGrid, reloadedFirstGrid, "oldest evicted entry should be recreated on next access")
    }

    @Test
    fun probeCoordinatorIgnoresDisposeFromSupersededProbe() {
        var activeProbe: ScrollPositionProbe = ScrollPositionProbe.Never
        val coordinator = HomeScrollProbeCoordinator { activeProbe = it }
        val probeA = ScrollPositionProbe { true }
        val probeB = ScrollPositionProbe { false }

        coordinator.install(probeA)
        assertSame(probeA, activeProbe)

        coordinator.install(probeB)
        assertSame(probeB, activeProbe)

        coordinator.uninstall(probeA)
        assertSame(probeB, activeProbe, "disposing superseded probeA must not clobber active probeB")

        coordinator.uninstall(probeB)
        assertEquals(ScrollPositionProbe.Never, activeProbe)
    }
}
