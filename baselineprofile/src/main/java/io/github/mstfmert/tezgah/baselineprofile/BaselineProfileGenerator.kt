package io.github.mstfmert.tezgah.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

internal const val PACKAGE = "io.github.mstfmert.tezgah"

/** Records the journeys whose code should be compiled ahead of time. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    /** Cold start to the first feed frame; also becomes the startup profile that orders the dex files. */
    @Test
    fun startup() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()
        waitForFeed()
    }

    /** Scrolling the feed and opening a listing, the most common thing people do. */
    @Test
    fun browseFeed() = rule.collect(packageName = PACKAGE) {
        pressHome()
        startActivityAndWait()
        browse()
    }
}

internal fun MacrobenchmarkScope.waitForFeed(): Boolean =
    device.wait(Until.hasObject(By.res("listing_card")), 15_000) == true

internal fun MacrobenchmarkScope.browse() {
    if (!waitForFeed()) return
    val feed = device.findObject(By.res("feed")) ?: return
    // Keep the fling away from the screen edges, where it would trigger system gestures.
    feed.setGestureMargin(device.displayWidth / 5)
    repeat(3) {
        feed.fling(Direction.DOWN)
        device.waitForIdle()
    }
    feed.fling(Direction.UP)
    device.waitForIdle()
    device.findObject(By.res("listing_card"))?.click() ?: return
    device.wait(Until.gone(By.res("feed")), 5_000)
    device.waitForIdle()
    device.pressBack()
    device.wait(Until.hasObject(By.res("feed")), 5_000)
}
