/*
 * Copyright (c) 2026 Auxio Project
 * LyricsSheet.kt is part of Auxio.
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

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.oxycblt.auxio.R
import org.oxycblt.musikr.Song
import org.oxycblt.musikr.embeddedLyrics

class LyricsSheet(private val fragment: Fragment) {
    private var lyricsJob: Job? = null

    fun create(song: Song): View {
        val context = fragment.requireContext()
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val text =
            TextView(context).apply {
                textSize = 24f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(dp(24), dp(16), dp(24), dp(96))
                setTextIsSelectable(true)
                setTextColor(
                    MaterialColors.getColor(
                        context,
                        com.google.android.material.R.attr.colorOnSurface,
                        currentTextColor,
                    ),
                )
            }
        val scroll =
            android.widget.ScrollView(context).apply {
                isFillViewport = true
                addView(text)
            }
        val prefs =
            context.getSharedPreferences("manual_lyrics", android.content.Context.MODE_PRIVATE)
        val key = song.uid.toString()
        var lyrics: String? = prefs.getString(key, null)
        var loaded = lyrics != null
        fun saveLyrics(updated: String) {
            lyricsJob?.cancel()
            loaded = true
            lyrics = updated.asManualLyrics()
            if (lyrics == null) prefs.edit().remove(key).apply()
            else prefs.edit().putString(key, lyrics).apply()
            text.text = lyrics ?: context.getString(R.string.lbl_no_lyrics)
        }
        fun edit() {
            showLyricsEditor(lyrics.orEmpty(), ::saveLyrics)
        }
        val editButton =
            FloatingActionButton(context).apply {
                setImageResource(R.drawable.ic_edit_24)
                contentDescription = context.getString(R.string.lbl_edit_lyrics)
                setOnClickListener { edit() }
            }
        val panel =
            FrameLayout(context).apply {
                addView(scroll, FrameLayout.LayoutParams(-1, -1))
                addView(
                    editButton,
                    FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.BOTTOM).apply {
                        marginEnd = dp(16)
                        bottomMargin = dp(16)
                    },
                )
            }
        text.text = lyrics ?: context.getString(R.string.lbl_no_lyrics)
        if (!loaded)
            lyricsJob =
                fragment.viewLifecycleOwner.lifecycleScope.launch {
                    lyrics = song.embeddedLyrics(context.contentResolver)
                    loaded = true
                    text.text = lyrics ?: context.getString(R.string.lbl_no_lyrics)
                }
        return panel
    }

    private fun showLyricsEditor(initial: String, save: (String) -> Unit) {
        val context = fragment.requireContext()
        val input =
            android.widget.EditText(context).apply {
                hint = context.getString(R.string.hint_lyrics)
                gravity = Gravity.TOP or Gravity.START
                minLines = 6
                maxLines = 16
                inputType =
                    android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setSingleLine(false)
                setHorizontallyScrolling(false)
                setText(initial)
            }
        val container =
            FrameLayout(context).apply {
                val inset = (24 * resources.displayMetrics.density).toInt()
                setPadding(inset, 0, inset, 0)
                addView(input)
            }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.lbl_edit_lyrics)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.lbl_save) { _, _ -> save(input.text.toString()) }
            .show()
    }

    fun release() {
        lyricsJob?.cancel()
    }
}
