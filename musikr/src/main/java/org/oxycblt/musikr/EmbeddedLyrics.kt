/*
 * Copyright (c) 2026 Auxio Project
 * EmbeddedLyrics.kt is part of Auxio.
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
 
package org.oxycblt.musikr

import android.content.ContentResolver
import java.io.FileInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.oxycblt.musikr.metadata.TagLibJNI

/** Read embedded plain lyrics from a song on demand. */
suspend fun Song.embeddedLyrics(resolver: ContentResolver): String? =
    withContext(Dispatchers.IO) {
        try {
            resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).use { stream ->
                    TagLibJNI.lyrics(path.name ?: uri.lastPathSegment ?: "audio", stream)
                }
            }
        } catch (e: java.io.IOException) {
            null
        } catch (e: SecurityException) {
            null
        }
    }
