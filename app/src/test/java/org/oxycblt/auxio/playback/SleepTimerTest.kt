/*
 * Copyright (c) 2026 Auxio Project
 * SleepTimerTest.kt is part of Auxio.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
 
package org.oxycblt.auxio.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerTest {
    @Test
    fun startsWithDefaultDurationAndCountsDownEachSecond() = runTest {
        val timer = SleepTimer(backgroundScope) {}

        assertEquals(30, timer.lastMinutes())
        timer.start(5)
        runCurrent()
        assertEquals(300L, timer.remainingSeconds.value)

        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(299L, timer.remainingSeconds.value)
    }

    @Test
    fun clampsDurationToSupportedRange() = runTest {
        val timer = SleepTimer(backgroundScope) {}

        timer.start(1)
        runCurrent()
        assertEquals(5, timer.lastMinutes())
        assertEquals(300L, timer.remainingSeconds.value)

        timer.start(121)
        runCurrent()
        assertEquals(120, timer.lastMinutes())
        assertEquals(7_200L, timer.remainingSeconds.value)
    }

    @Test
    fun replacingTimerStartsOverWithNewDuration() = runTest {
        val timer = SleepTimer(backgroundScope) {}
        timer.start(5)
        runCurrent()
        advanceTimeBy(10_000L)
        runCurrent()

        timer.start(12)
        runCurrent()

        assertEquals(12, timer.lastMinutes())
        assertEquals(720L, timer.remainingSeconds.value)
    }

    @Test
    fun cancellationClearsCountdownButKeepsLastDuration() = runTest {
        val timer = SleepTimer(backgroundScope) {}
        timer.start(45)
        runCurrent()

        timer.cancel()

        assertNull(timer.remainingSeconds.value)
        assertEquals(45, timer.lastMinutes())
    }

    @Test
    fun expirationInvokesCallbackAndCanBeAcknowledged() = runTest {
        var finished = false
        val timer = SleepTimer(backgroundScope) { finished = true }
        timer.start(5)
        runCurrent()

        advanceTimeBy(300_000L)
        runCurrent()

        assertEquals(0L, timer.remainingSeconds.value)
        assertEquals(true, finished)
        timer.clearFinished()
        assertNull(timer.remainingSeconds.value)
    }
}
