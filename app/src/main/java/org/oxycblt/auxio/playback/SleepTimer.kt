/*
 * Copyright (c) 2026 Auxio Project
 * SleepTimer.kt is part of Auxio.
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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Owns the countdown state and lifecycle for a playback sleep timer. */
internal class SleepTimer(
    private val scope: CoroutineScope,
    private val onFinished: () -> Unit,
) {
    private var job: Job? = null
    private var lastMinutes = DEFAULT_MINUTES
    private val _remainingSeconds = MutableStateFlow<Long?>(null)

    val remainingSeconds: StateFlow<Long?> = _remainingSeconds

    fun start(minutes: Int) {
        lastMinutes = minutes.coerceIn(MIN_MINUTES, MAX_MINUTES)
        job?.cancel()
        job = scope.launch {
            var remaining = lastMinutes.toLong() * SECONDS_PER_MINUTE
            _remainingSeconds.value = remaining
            while (remaining > 0) {
                delay(SECONDS_PER_TICK * 1_000L)
                remaining--
                _remainingSeconds.value = remaining
            }
            onFinished()
            job = null
        }
    }

    fun lastMinutes(): Int = lastMinutes

    fun cancel() {
        job?.cancel()
        job = null
        _remainingSeconds.value = null
    }

    fun clearFinished() {
        if (_remainingSeconds.value == 0L) {
            _remainingSeconds.value = null
        }
    }

    private companion object {
        const val DEFAULT_MINUTES = 30
        const val MIN_MINUTES = 5
        const val MAX_MINUTES = 120
        const val SECONDS_PER_MINUTE = 60L
        const val SECONDS_PER_TICK = 1L
    }
}
