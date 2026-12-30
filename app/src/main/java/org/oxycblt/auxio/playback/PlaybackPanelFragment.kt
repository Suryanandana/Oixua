/*
 * Copyright (c) 2021 Auxio Project
 * PlaybackPanelFragment.kt is part of Auxio.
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

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.updatePadding
import androidx.dynamicanimation.animation.SpringForce
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.divider.MaterialDivider
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider
import com.google.android.material.slider.TickVisibilityMode
import dagger.hilt.android.AndroidEntryPoint
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.oxycblt.auxio.R
import org.oxycblt.auxio.databinding.FragmentPlaybackPanelBinding
import org.oxycblt.auxio.detail.DetailViewModel
import org.oxycblt.auxio.list.ListViewModel
import org.oxycblt.auxio.music.resolve
import org.oxycblt.auxio.music.resolveNames
import org.oxycblt.auxio.playback.queue.QueueViewModel
import org.oxycblt.auxio.playback.state.RepeatMode
import org.oxycblt.auxio.playback.ui.StyledSeekBar
import org.oxycblt.auxio.playback.ui.stepper.Direction
import org.oxycblt.auxio.playback.ui.stepper.StepperOverlay
import org.oxycblt.auxio.playback.ui.swiper.CarouselTransformer
import org.oxycblt.auxio.playback.ui.swiper.CoverPagerAdapter
import org.oxycblt.auxio.playback.ui.swiper.UserAwarePagerCallback
import org.oxycblt.auxio.ui.ViewBindingFragment
import org.oxycblt.auxio.util.collectImmediately
import org.oxycblt.auxio.util.dampen
import org.oxycblt.auxio.util.recycler
import org.oxycblt.auxio.util.showToast
import org.oxycblt.auxio.util.smoothScrollByPageTo
import org.oxycblt.auxio.util.systemBarInsetsCompat
import org.oxycblt.musikr.MusicParent
import org.oxycblt.musikr.Song
import timber.log.Timber as L

/**
 * A [ViewBindingFragment] more information about the currently playing song, alongside all
 * available controls.
 *
 * @author Alexander Capehart (OxygenCobalt)
 *
 * TODO: Improve flickering situation on play button
 */
@AndroidEntryPoint
class PlaybackPanelFragment :
    ViewBindingFragment<FragmentPlaybackPanelBinding>(),
    Toolbar.OnMenuItemClickListener,
    StyledSeekBar.Listener,
    StepperOverlay.Listener {
    private val coverPagerAdapter = CoverPagerAdapter(this)
    private val playbackModel: PlaybackViewModel by activityViewModels()
    private val detailModel: DetailViewModel by activityViewModels()
    private val listModel: ListViewModel by activityViewModels()
    private val queueModel: QueueViewModel by viewModels()
    private var equalizerLauncher: ActivityResultLauncher<Intent>? = null
    private var userAwarePagerCallback: UserAwarePagerCallback? = null

    override fun onCreateBinding(inflater: LayoutInflater) =
        FragmentPlaybackPanelBinding.inflate(inflater)

    override fun onBindingCreated(
        binding: FragmentPlaybackPanelBinding,
        savedInstanceState: Bundle?,
    ) {
        super.onBindingCreated(binding, savedInstanceState)

        // AudioEffect expects you to use startActivityForResult with the panel intent. There is no
        // contract analogue for this intent, so the generic contract is used instead.
        equalizerLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                // Nothing to do
            }

        // --- UI SETUP ---
        binding.root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.systemBarInsetsCompat
            view.updatePadding(bottom = bars.bottom)
            insets
        }

        binding.playbackToolbar.apply {
            setNavigationOnClickListener { playbackModel.openMain() }
            setOnMenuItemClickListener(this@PlaybackPanelFragment)
        }

        binding.playbackPager?.apply {
            // intentional LTR override since thepager is a chronological element
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            adapter = coverPagerAdapter
            userAwarePagerCallback =
                UserAwarePagerCallback(this) {
                        // Posting the queue goto command prevents the seekbar pos from desyncing
                        // from the song's duration, which creates a visual flicker in the seekbar.
                        post { queueModel.goto(it) }
                    }
                    .also { it.attach() }
            setPageTransformer(CarouselTransformer())
            recycler().apply {
                // Make it possible to collapse the bottom sheet from the ViewPager's touch area.
                isNestedScrollingEnabled = false
                // Visual effect consistency
                // TODO: Custom overscroll?
                overScrollMode = View.OVER_SCROLL_NEVER
            }
            // Make it easier to collapse the bottom sheet
            dampen()
            offscreenPageLimit = 1
        }

        // Set up fast seek overlay
        binding.playbackSong.apply {
            isSelected = true
            setOnClickListener { navigateToCurrentSong() }
        }
        binding.playbackArtist.apply {
            isSelected = true
            setOnClickListener { navigateToCurrentArtist() }
        }
        binding.playbackAlbum?.apply {
            isSelected = true
            setOnClickListener { navigateToCurrentAlbum() }
        }

        binding.playbackSeekBar?.listener = this

        // Set up actions
        // TODO: Add better playback button accessibility
        binding.playbackRepeat.setOnClickListener { playbackModel.toggleRepeatMode() }
        binding.playbackSkipPrev.setOnClickListener { playbackModel.prev() }
        binding.playbackPlayPause.apply {
            @SuppressLint("RestrictedApi")
            setCornerSpringForce(
                SpringForce().apply {
                    stiffness = 700f
                    dampingRatio = 0.9f
                },
            )
            setOnClickListener { playbackModel.togglePlaying() }
        }
        binding.playbackSkipNext.setOnClickListener { playbackModel.next() }
        binding.playbackShuffle.setOnClickListener { playbackModel.toggleShuffled() }
        binding.playbackMore?.setOnClickListener {
            playbackModel.song.value?.let {
                listModel.openMenu(R.menu.playback_song, it, PlaySong.ByItself)
            }
        }

        // --- VIEWMODEL SETUP --
        collectImmediately(playbackModel.song, ::updateSong)
        collectImmediately(playbackModel.parent, ::updateParent)
        collectImmediately(playbackModel.positionDs, ::updatePosition)
        collectImmediately(playbackModel.repeatMode, ::updateRepeat)
        collectImmediately(playbackModel.isPlaying, ::updatePlaying)
        collectImmediately(playbackModel.isShuffled, ::updateShuffled)
        collectImmediately(playbackModel.pagerQueue, ::updatePager)
        collectImmediately(playbackModel.sleepTimerRemainingSeconds, ::updateSleepTimerMenu)
    }

    override fun openLyrics() {
        playbackModel.song.value?.let { playbackModel.showLyrics(it) }
    }

    // FIXME: Old code!! Maybe not necessary anymore?
    //    override fun onStart() {
    //        super.onStart()
    //        playbackModel.song.value?.let { requireBinding().playbackCover.bind(it) }
    //        requireBinding().root.viewTreeObserver.addOnGlobalLayoutListener(this)
    //    }

    //    override fun onStop() {
    //        super.onStop()
    //        requireBinding().root.viewTreeObserver.removeOnGlobalLayoutListener(this)
    //    }

    //    override fun onGlobalLayout() {
    //        if (binding == null || lastCoverWidth < 0) {
    //            return
    //        }
    // Hacky workaround for cover radius not being preserved in between sizing changes
    // (i.e split screen or landscape mode)
    // For some reason ConstraintLayout does several passes on 1:1 elements that causes their
    // size to radically change, so we wait until it stabilizes and then force an image
    // reload if needed. Optimistically this is a no-op from coil caching, but when the cover
    // did accidentally load the wrong image (with weird corner radius intended for bigger
    // covers) we can force it to reload.
    // If this breaks, it's fine since we also started a load as we normally did w/state
    // updates, so the cover will not break.
    //        val binding = requireBinding()
    //        val coverWidth = binding.playbackCover.width
    //        if (lastCoverWidth != coverWidth) {
    //            lastCoverWidth = coverWidth
    //        } else {
    //            playbackModel.song.value?.let { binding.playbackCover.bind(it) }
    //            lastCoverWidth = -1
    //        }
    //    }

    override fun onDestroyBinding(binding: FragmentPlaybackPanelBinding) {
        equalizerLauncher = null
        binding.playbackRepeat.clearPendingIcon()
        binding.playbackSong.isSelected = false
        binding.playbackArtist.isSelected = false
        binding.playbackAlbum?.isSelected = false
        binding.playbackToolbar.setOnMenuItemClickListener(null)
        userAwarePagerCallback?.release()
        binding.playbackPager?.adapter = null
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        if (item.itemId == R.id.action_sleep_timer) {
            showSleepTimerDialog()
            return true
        }
        if (item.itemId == R.id.action_open_equalizer) {
            // Launch the system equalizer app, if possible.
            L.d("Launching equalizer")
            val equalizerIntent =
                Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                    // Provide audio session ID so the equalizer can show options for this app
                    // in particular.
                    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, playbackModel.currentAudioSessionId)
                    // Signal music type so that the equalizer settings are appropriate for
                    // music playback.
                    .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            try {
                requireNotNull(equalizerLauncher) { "Equalizer panel launcher was not available" }
                    .launch(equalizerIntent)
            } catch (e: ActivityNotFoundException) {
                requireContext().showToast(R.string.err_no_app)
            }
            return true
        }

        return false
    }

    private fun showSleepTimerDialog() {
        val context = requireContext()
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val onSurface =
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorOnSurface,
                0xfff1eff7.toInt(),
            )
        val primary =
            MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, onSurface)
        val onPrimary =
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorOnPrimary,
                0xff003259.toInt(),
            )
        val secondary =
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorSecondary,
                onSurface,
            )
        val secondaryContainer =
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorSecondaryContainer,
                0xff3c4858.toInt(),
            )
        val onSecondaryContainer =
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorOnSecondaryContainer,
                onSurface,
            )
        val error = MaterialColors.getColor(context, android.R.attr.colorError, secondary)
        val cancelTimerColor = androidx.core.graphics.ColorUtils.blendARGB(onSurface, error, 0.38f)
        val currentSeconds = playbackModel.sleepTimerRemainingSeconds.value
        val initialMinutes =
            currentSeconds?.takeIf { it > 0L }?.let { ((it + 59) / 60).toInt().coerceIn(5, 120) }
                ?: playbackModel.lastSleepTimerMinutes()
        val root =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24), dp(24), dp(24), dp(20))
            }
        val title =
            TextView(context).apply {
                text = context.getString(R.string.lbl_sleep_timer)
                setTextColor(onSurface)
                textSize = 24f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
        root.addView(title, LinearLayout.LayoutParams(-1, -2))

        val waveAmplitudePx = context.resources.getDimensionPixelSize(R.dimen.progress_amplitude)
        val wavelengthPx = context.resources.getDimensionPixelSize(R.dimen.progress_wavelength)
        val waveSpeedPx = context.resources.getDimensionPixelSize(R.dimen.progress_wave_speed)
        val indicator =
            CircularProgressIndicator(context).apply {
                isIndeterminate = false
                max = 1000
                indicatorSize = dp(120)
                trackThickness = dp(6)
                trackCornerRadius = dp(3)
                waveAmplitude = waveAmplitudePx
                setWavelength(wavelengthPx)
                waveSpeed = waveSpeedPx
                setWaveAmplitudeRampProgressMin(0f)
                setWaveAmplitudeRampProgressMax(1f)
                setIndicatorColor(secondary)
                trackColor =
                    MaterialColors.getColor(
                        context,
                        com.google.android.material.R.attr.colorSurfaceVariant,
                        0xff484650.toInt(),
                    )
            }
        val countdown =
            TextView(context).apply {
                setTextColor(onSurface)
                textSize = 23f
                gravity = Gravity.CENTER
            }
        val statusFrame =
            FrameLayout(context).apply {
                addView(indicator, FrameLayout.LayoutParams(dp(120), dp(120), Gravity.CENTER))
                addView(countdown, FrameLayout.LayoutParams(dp(100), dp(100), Gravity.CENTER))
                layoutParams = LinearLayout.LayoutParams(-1, dp(136)).apply { topMargin = dp(12) }
            }
        root.addView(statusFrame)
        val stopTimer =
            TextView(context).apply {
                id = View.generateViewId()
                text = context.getString(R.string.act_cancel_timer)
                setTextColor(cancelTimerColor)
                textSize = 13f
                maxLines = 1
                isSingleLine = true
                gravity = Gravity.CENTER
                visibility =
                    if (currentSeconds != null && currentSeconds > 0L) View.VISIBLE else View.GONE
                val selectableBackground = android.util.TypedValue()
                context.theme.resolveAttribute(
                    android.R.attr.selectableItemBackgroundBorderless,
                    selectableBackground,
                    true,
                )
                setBackgroundResource(selectableBackground.resourceId)
                setPadding(dp(2), dp(6), dp(2), dp(6))
                setOnClickListener { playbackModel.cancelSleepTimer() }
            }
        val description =
            TextView(context).apply {
                id = View.generateViewId()
                setTextColor(onSurface)
                textSize = 13f
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, dp(6))
            }
        val descriptionRow =
            ConstraintLayout(context).apply {
                setPadding(0, dp(2), 0, dp(8))
                addView(
                    description,
                    ConstraintLayout.LayoutParams(
                            ConstraintLayout.LayoutParams.WRAP_CONTENT,
                            ConstraintLayout.LayoutParams.WRAP_CONTENT,
                        )
                        .apply {
                            constrainedWidth = true
                            horizontalChainStyle = ConstraintLayout.LayoutParams.CHAIN_PACKED
                            horizontalBias = 0.5f
                            startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                            endToStart = stopTimer.id
                            topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                            bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                        },
                )
                addView(
                    stopTimer,
                    ConstraintLayout.LayoutParams(
                            ConstraintLayout.LayoutParams.WRAP_CONTENT,
                            ConstraintLayout.LayoutParams.WRAP_CONTENT,
                        )
                        .apply {
                            marginStart = dp(2)
                            startToEnd = description.id
                            endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                            baselineToBaseline = description.id
                        },
                )
            }
        root.addView(descriptionRow, LinearLayout.LayoutParams(-1, -2))

        val divider =
            MaterialDivider(context).apply {
                dividerThickness = dp(1)
            }
        root.addView(
            divider,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(4)
                bottomMargin = dp(14)
            },
        )

        val valueLabel =
            TextView(context).apply {
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                setTextColor(onSurface)
                textSize = 18f
            }
        val slider =
            Slider(context).apply {
                valueFrom = 5f
                valueTo = 120f
                stepSize = 5f
                value = (((initialMinutes + 2) / 5) * 5).coerceIn(5, 120).toFloat()
                labelBehavior = LabelFormatter.LABEL_GONE
                tickVisibilityMode = TickVisibilityMode.TICK_VISIBILITY_AUTO_LIMIT
                tickActiveRadius = dp(2)
                tickInactiveRadius = dp(2)
                trackHeight = dp(16)
                trackCornerSize = dp(8)
                trackInsideCornerSize = dp(2)
                thumbWidth = dp(4)
                thumbHeight = dp(44)
                thumbTrackGapSize = dp(6)
                trackStopIndicatorSize = 0
                thumbTintList = android.content.res.ColorStateList.valueOf(primary)
                trackActiveTintList = android.content.res.ColorStateList.valueOf(primary)
                trackInactiveTintList =
                    android.content.res.ColorStateList.valueOf(secondaryContainer)
                tickActiveTintList = android.content.res.ColorStateList.valueOf(onPrimary)
                tickInactiveTintList =
                    android.content.res.ColorStateList.valueOf(onSecondaryContainer)
            }
        fun updateValue(minutes: Int) {
            valueLabel.text = context.getString(R.string.lbl_minutes, minutes)
        }
        updateValue(slider.value.toInt())
        slider.addOnChangeListener { _, newValue, _ -> updateValue(newValue.toInt()) }
        root.addView(valueLabel)
        root.addView(slider, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
        lateinit var dialog: AlertDialog
        val actionGroups =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
        val rightButtons =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
        val cancel =
            TextView(context).apply {
                text = context.getString(R.string.lbl_close)
                setTextColor(secondary)
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }
        val confirm =
            MaterialButton(context).apply {
                text =
                    context.getString(
                        if (currentSeconds != null && currentSeconds > 0L) R.string.act_change_time
                        else R.string.act_select_time,
                    )
                setOnClickListener {
                    playbackModel.setSleepTimer(slider.value.toInt())
                }
            }
        rightButtons.addView(cancel)
        rightButtons.addView(
            confirm,
            LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) },
        )
        actionGroups.addView(View(context), LinearLayout.LayoutParams(0, dp(48), 1f))
        actionGroups.addView(rightButtons, LinearLayout.LayoutParams(-2, -2))
        root.addView(actionGroups, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        dialog = MaterialAlertDialogBuilder(context).setView(root).create()
        val dialogWidth =
            (context.resources.displayMetrics.widthPixels - dp(20)).coerceAtMost(dp(500))
        dialog.window?.setLayout(dialogWidth, -2)
        cancel.setOnClickListener { dialog.dismiss() }
        fun updateCountdown(seconds: Long?) {
            val active = seconds != null && seconds > 0L
            val done = seconds == 0L
            stopTimer.visibility = if (active) View.VISIBLE else View.GONE
            confirm.text =
                context.getString(
                    if (active) R.string.act_change_time else R.string.act_select_time,
                )
            when {
                active -> {
                    val remaining = seconds!!
                    countdown.text = formatTimer(remaining)
                    val activeMinutes = playbackModel.lastSleepTimerMinutes()
                    indicator.waveAmplitude = waveAmplitudePx
                    indicator.progress =
                        ((remaining.toFloat() / (activeMinutes * 60f)) * 1000f)
                            .toInt()
                            .coerceIn(0, 1000)
                    description.maxLines = 1
                    description.text =
                        context.getString(
                            R.string.lbl_sleep_timer_active_description,
                            ((remaining + 59) / 60).toInt(),
                        )
                }
                done -> {
                    countdown.text = context.getString(R.string.lbl_sleep_timer_done)
                    indicator.waveAmplitude = 0
                    indicator.progress = 0
                    description.maxLines = 2
                    description.text = context.getString(R.string.lbl_sleep_timer_done_description)
                }
                else -> {
                    countdown.text = context.getString(R.string.lbl_sleep_timer_off)
                    indicator.waveAmplitude = 0
                    indicator.progress = 0
                    description.maxLines = 2
                    description.text = context.getString(R.string.lbl_sleep_timer_description)
                }
            }
        }
        updateCountdown(currentSeconds)
        var countdownJob: Job? = null
        dialog.setOnShowListener {
            countdownJob =
                viewLifecycleOwner.lifecycleScope.launch {
                    playbackModel.sleepTimerRemainingSeconds.collect(::updateCountdown)
                }
        }
        dialog.setOnDismissListener {
            countdownJob?.cancel()
            playbackModel.clearFinishedSleepTimer()
        }
        dialog.show()
        dialog.window?.setLayout(dialogWidth, -2)
    }

    private fun updateSleepTimerMenu(remainingSeconds: Long?) {
        val item = requireBinding().playbackToolbar.menu.findItem(R.id.action_sleep_timer) ?: return
        item.title =
            if (remainingSeconds != null && remainingSeconds > 0L)
                getString(R.string.lbl_sleep_timer_active)
            else getString(R.string.lbl_sleep_timer)
    }

    private fun formatTimer(seconds: Long): String =
        String.format(java.util.Locale.getDefault(), "%d:%02d", seconds / 60, seconds % 60)

    override fun onSeekConfirmed(positionDs: Long) {
        playbackModel.seekTo(positionDs)
    }

    private fun updateSong(song: Song?) {
        if (
            playbackModel.lyricsRequest.value != null &&
                playbackModel.lyricsRequest.value != song?.uid
        ) {
            if (song == null) playbackModel.hideLyrics() else playbackModel.selectLyrics(song)
        }
        if (song == null) {
            // Nothing to do.
            return
        }

        val binding = requireBinding()
        val context = requireContext()
        L.d("Updating song display: $song")
        binding.playbackSong.text = song.name.resolve(context)
        binding.playbackArtist.text = song.artists.resolveNames(context)
        binding.playbackAlbum?.text = song.album.name.resolve(context)
        binding.playbackSeekBar?.durationDs = song.durationMs.msToDs()
    }

    private fun updateParent(parent: MusicParent?) {
        val binding = requireBinding()
        val context = requireContext()
        binding.playbackToolbar.subtitle =
            parent?.run { name.resolve(context) } ?: context.getString(R.string.lbl_all_songs)
    }

    private fun updatePosition(positionDs: Long) {
        requireBinding().playbackSeekBar?.positionDs = positionDs
    }

    private fun updateRepeat(repeatMode: RepeatMode) {
        val repeatButton = requireBinding().playbackRepeat
        repeatButton.isChecked = repeatMode != RepeatMode.NONE
        repeatButton.setIconResource(repeatMode.icon)
    }

    private fun updatePlaying(isPlaying: Boolean) {
        requireBinding().playbackPlayPause.isChecked = isPlaying
        requireBinding().playbackSeekBar?.setWaveEnabled(isPlaying)
    }

    private fun updateShuffled(isShuffled: Boolean) {
        requireBinding().playbackShuffle.isChecked = isShuffled
    }

    private fun updatePager(queue: PagerQueue) {
        // Right now there's easily 140ms of frame skipping when going next/prev. This is primarily
        // the fault of specifically the nested bottom sheet UI setup, which is intractable to
        // optimize. If I don't do multiple remeasures/relayouts on every slightest state
        // instability
        // I will suddenly encounter insane issues where the sheet fails to measure, appears below
        // the sidebar, flies away, not changing with ui scale, etc, often only on third-party OEM
        // ROMs that randomly mangle  SDK APIs and the SystemUI chrome for no reason.
        //
        // Historically this was not an issue, as I did not animate next/prev. Now I do, and it's
        // highly noticeable. So at least for plain next/prev I have to hack around it, do not
        // execute any transition until the state has fully adjudicated and laid out the UI. It's
        // not effective for swiping but there's nothing I can do there.
        //
        // Eventually one day Claude Fable 6.7 will probably be able to figure out that you need to
        // reflect into System.FoobaCrumbo::beegieConnector(GoolaUtils.PlubBud) and call it
        // specifically with 0x189B31FA alongside disabling the AndroidX Helpo SuperCharge by
        // manually clobbering `BottomSheetM2InternalBoogieCompat::scrimbloManager` to null for it
        // to not actually randomly mangle the sheets and do it in 1 clean layout, but for now I
        // must do this to keep my sanity.
        //
        // Actual snippet here was codex, just cleaned & adapted it / cognitive ownership
        requireBinding().playbackPager.apply {
            if (!isAttachedToWindow) {
                post { updatePagerImpl(queue) }
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isHardwareAccelerated) {
                // New version using post-Q frame hooks
                viewTreeObserver.registerFrameCommitCallback {
                    post { postOnAnimation { updatePagerImpl(queue) } }
                }
                postInvalidateOnAnimation()
            } else {
                // Let current layout happen, then wait for the next to conclude
                postOnAnimation { postOnAnimation { updatePagerImpl(queue) } }
            }
        }
    }

    private fun updatePagerImpl(queue: PagerQueue) {
        // Android insanity means this may be executed after view destruction
        // but only on some devices.
        val binding = binding ?: return

        val command = playbackModel.pagerCommand.consume()
        if (command == null) {
            // This probably shouldn't happen in practice, as QueueViewModel directly
            // attaches to PlaybackStateManager and will basically always initialize
            // with a command as a result.
            //
            // If it does happen we should just make sure the UI state is aligned. Don't
            // want broken UI.
            coverPagerAdapter.update(queue.queue, null)
            binding.playbackPager.setCurrentItem(queue.index, false)
            return
        }

        if (command.update != null) {
            // queue needs to be updated.
            coverPagerAdapter.update(queue.queue, command.update)
        }

        if (command.scroll != null) {
            // we need to scroll, however the smooth scroll only really looks best
            // when we are only doing next/prev due to various factors. better to
            // just not animate on outright gotos or queue updates
            val delta = binding.playbackPager.currentItem - command.scroll
            if (delta == 0) {
                // user scroll, carry on
                return
            }
            if (command.update == null && abs(delta) == 1) {
                binding.playbackPager.smoothScrollByPageTo(command.scroll)
            } else {
                binding.playbackPager.setCurrentItem(command.scroll, false)
            }
        }
    }

    private fun navigateToCurrentSong() {
        playbackModel.song.value?.let(detailModel::showAlbum)
    }

    private fun navigateToCurrentArtist() {
        playbackModel.song.value?.let(detailModel::showArtist)
    }

    private fun navigateToCurrentAlbum() {
        playbackModel.song.value?.let { detailModel.showAlbum(it.album) }
    }

    override fun seek(direction: Direction) {
        when (direction) {
            Direction.FORWARDS -> playbackModel.stepForward()
            Direction.BACKWARDS -> playbackModel.stepBackwards()
        }
    }
}
