/*
 * Copyright (c) 2026 Auxio Project
 * DrawerTabTest.kt is part of Auxio.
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

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerTabTest {
    @Test
    fun defaultsToQueueWhenPreferenceIsMissingOrUnknown() {
        assertEquals(DrawerTab.QUEUE, DrawerTab.defaultFor(null, true))
        assertEquals(DrawerTab.QUEUE, DrawerTab.defaultFor("unknown", true))
        assertEquals(DrawerTab.QUEUE, DrawerTab.defaultFor("queue", true))
    }

    @Test
    fun opensLyricsWhenSelectedAndSongIsAvailable() {
        assertEquals(DrawerTab.LYRICS, DrawerTab.defaultFor("lyrics", true))
    }

    @Test
    fun fallsBackToQueueWhenNoSongIsAvailable() {
        assertEquals(DrawerTab.QUEUE, DrawerTab.defaultFor("lyrics", false))
    }
}
