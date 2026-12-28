package com.compressly.ui.studio

import com.compressly.core.Feel
import com.compressly.domain.SpeedCurve
import com.compressly.domain.TextMotion
import com.compressly.domain.LayerItem
import android.graphics.Bitmap
import com.compressly.service.ClipMaker
import com.compressly.engine.ProjectArgs
import com.compressly.domain.Transition
import com.compressly.domain.ExportKind
import com.compressly.domain.Backdrop
import com.compressly.data.VoiceRecorder
import com.compressly.data.SavedEdit
import com.compressly.data.ProjectStore
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.compressly.R
import com.compressly.data.JobRepository
import com.compressly.data.MediaReader
import com.compressly.domain.ClipItem
import com.compressly.domain.CompressionPreset
import com.compressly.domain.EditProject
import com.compressly.domain.EncoderSettings
import com.compressly.domain.OutputNaming
import com.compressly.domain.SizeEstimator
import com.compressly.domain.SoundItem
import com.compressly.domain.TextItem
import com.compressly.domain.TrimRange
import com.compressly.domain.VideoInfo
import com.compressly.domain.fittedTo
import com.compressly.service.CompressionService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StudioState(
    val project: EditProject = EditProject(),
    val playheadMs: Long = 0L,
    val playing: Boolean = false,
    /** Id of the selected clip, sound or text. */
    val selectedId: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val loading: Boolean = false,
    /** Set while a voice-over is being recorded. */
    val recording: Boolean = false,
    val kind: ExportKind = ExportKind.MP4,
    val saved: List<SavedEdit> = emptyList(),
    val fps: Double = 30.0,
    val preset: CompressionPreset = CompressionPreset.BALANCED,
    val settings: EncoderSettings = EncoderSettings(),
    val estimatedBytes: Long = 0L,
    val name: String = "",
    /** String resource for a short notice. */
    val message: Int? = null,
) {
    val clip: ClipItem? get() = project.clips.firstOrNull { it.id == selectedId }
    val sound: SoundItem? get() = project.sounds.firstOrNull { it.id == selectedId }
    val text: TextItem? get() = project.texts.firstOrNull { it.id == selectedId }
    val layer: LayerItem? get() = project.layers.firstOrNull { it.id == selectedId }

    /** One clip, at most cut shorter, saved as an ordinary file: that needs no editing at all. */
    val plain: Boolean get() = kind == ExportKind.MP4 && project.onlyCut != null

    val canExport: Boolean
        get() = when {
            kind.isVideo -> !settings.cannotFit
            kind.isSound -> project.hasSound
            else -> project.durationMs <= ProjectArgs.MAX_GIF_MS
        }
}

class StudioViewModel(app: Application) : AndroidViewModel(app) {

    private val reader = MediaReader(app)
    private val store = ProjectStore(app)
    private val maker = ClipMaker(app, reader)
    private val voice = VoiceRecorder(app)

    /** Which saved edit is open. */
    private var editId = newId()
    private var voiceFrom = 0L

    private val _state = MutableStateFlow(StudioState())
    val state: StateFlow<StudioState> = _state.asStateFlow()

    private val past = ArrayDeque<EditProject>()
    private val future = ArrayDeque<EditProject>()

    /** Same tag in a row (one slider drag, one handle drag) becomes a single undo step. */
    private var lastTag: String? = null
    private var saving: Job? = null

    init {
        viewModelScope.launch {
            // Safe only now, before an undo step could still point at one of the files.
            withContext(Dispatchers.IO) { maker.clean(store.usedUris()) }
            refreshSaved()
        }
    }

    private suspend fun refreshSaved() {
        val saved = withContext(Dispatchers.IO) { store.list() }
        _state.update { it.copy(saved = saved) }
    }

    // region Opening

    /** Starts over with [uris]; [onReady] runs once at least one of them could be read. */
    fun start(uris: List<Uri>, onReady: () -> Unit) = load(uris) { clips ->
        open(EditProject(clips = clips))
        onReady()
    }

    fun start(video: VideoInfo, trim: TrimRange, onReady: () -> Unit) = load(listOf(video.uri)) { clips ->
        // Re-read so that portrait clips get their displayed size, not the stored one.
        open(EditProject(clips = clips.map { it.copy(trim = trim.clampedTo(it.video.durationMs)) }))
        onReady()
    }

    fun resume(id: String, onReady: () -> Unit) {
        viewModelScope.launch {
            val (name, saved) = withContext(Dispatchers.IO) { store.load(id) } ?: ("" to null)
            // Files may have been deleted, or access may have ended with the last session.
            val usable = saved != null && saved.clips.isNotEmpty() &&
                (saved.clips.map { it.video.uri } + saved.layers.map { it.video.uri }).distinct().all { reader.video(it) != null }
            if (saved == null || !usable) {
                notify(R.string.draft_gone)
                return@launch
            }
            val sounds = saved.sounds.filter { reader.sound(it.uri) != null }
            open(saved.copy(sounds = sounds), id, name)
            onReady()
        }
    }

    fun deleteSaved(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.delete(id) }
            refreshSaved()
        }
    }

    private fun open(project: EditProject, id: String = newId(), savedName: String? = null) {
        editId = id
        past.clear()
        future.clear()
        lastTag = null
        val name = savedName ?: OutputNaming.defaultFor(project.clips.first().video.displayName) + "-edit"
        _state.value = StudioState(project = project, name = name, saved = _state.value.saved)
        applyPreset(CompressionPreset.BALANCED)
        saveSoon(project)
        readFps()
    }

    /** The smoothest clip decides; photos on their own play at a normal rate too. */
    private fun readFps() {
        viewModelScope.launch {
            val uris = _state.value.project.clips.map { it.video.uri }.distinct()
            val fps = uris.maxOfOrNull { reader.frameRate(it) }?.coerceAtLeast(24.0) ?: 30.0
            _state.update { it.copy(fps = fps) }
            refit()
        }
    }

    private fun load(uris: List<Uri>, then: (List<ClipItem>) -> Unit) {
        if (uris.isEmpty() || _state.value.loading) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val clips = uris.mapNotNull { uri ->
                if (maker.isPhoto(uri)) maker.photo(uri)
                else reader.video(uri)?.let { ClipItem(it, TrimRange.full(it.durationMs)) }
            }
            _state.update {
                it.copy(
                    loading = false,
                    message = if (clips.size < uris.size) R.string.cannot_open_video else it.message,
                )
            }
            if (clips.isNotEmpty()) then(clips)
        }
    }

    // endregion

    // region History

    private fun edit(tag: String? = null, feel: Feel? = null, change: (EditProject) -> EditProject) {
        val before = _state.value.project
        val after = change(before)
        if (after == before) {
            // Pulled as far as it goes: one firm bump, not one per finger movement.
            if (tag?.startsWith("trim") == true && !atEdge) Feel.EDGE.play(getApplication())
            atEdge = tag?.startsWith("trim") == true
            return
        }
        atEdge = false
        val grown = after.pieces - before.pieces
        (feel ?: if (grown > 0) Feel.ADD else if (grown < 0) Feel.REMOVE else null)?.play(getApplication())
        if (tag == null || tag != lastTag) {
            past.addLast(before)
            if (past.size > MAX_UNDO) past.removeFirst()
        }
        lastTag = tag
        future.clear()
        show(after)
    }

    private val EditProject.pieces: Int get() = clips.size + sounds.size + texts.size + layers.size

    private var atEdge = false

    /** Ends a drag, so the next one is its own undo step. */
    fun settle() {
        lastTag = null
        atEdge = false
        // Not done while dragging: pulling a clip short and long again must not lose a text.
        val tidy = _state.value.project.tidied()
        if (tidy != _state.value.project) show(tidy)
    }

    fun undo() {
        val previous = past.removeLastOrNull() ?: return
        future.addLast(_state.value.project)
        lastTag = null
        show(previous)
    }

    fun redo() {
        val next = future.removeLastOrNull() ?: return
        past.addLast(_state.value.project)
        lastTag = null
        show(next)
    }

    private fun show(project: EditProject) {
        _state.update { s ->
            val ids = project.clips.map { it.id } + project.sounds.map { it.id } + project.texts.map { it.id } +
                project.layers.map { it.id }
            s.copy(
                project = project,
                playheadMs = s.playheadMs.coerceIn(0L, project.durationMs),
                selectedId = s.selectedId?.takeIf { it in ids },
                canUndo = past.isNotEmpty(),
                canRedo = future.isNotEmpty(),
            )
        }
        refit()
        saveSoon(project)
    }

    private fun saveSoon(project: EditProject) {
        saving?.cancel()
        saving = viewModelScope.launch {
            delay(600)
            withContext(Dispatchers.IO) { runCatching { store.save(editId, _state.value.name, project) } }
            refreshSaved()
        }
    }

    // endregion

    // region Playback & selection

    fun seek(ms: Long) = _state.update { it.copy(playheadMs = ms.coerceIn(0L, it.project.durationMs)) }

    fun setPlaying(on: Boolean) {
        if (!on) finishVoice()
        _state.update {
            val restart = on && it.playheadMs >= it.project.durationMs - 50
            it.copy(playing = on, playheadMs = if (restart) 0L else it.playheadMs)
        }
    }

    fun select(id: String?) = _state.update { it.copy(selectedId = if (it.selectedId == id) null else id) }

    fun previewFailed() = notify(R.string.cannot_play)

    fun voiceRefused() = notify(R.string.voice_refused)

    fun messageShown() = _state.update { it.copy(message = null) }

    // endregion

    // region Clips

    fun addClips(uris: List<Uri>) = load(uris) { added ->
        edit { p ->
            val at = if (p.clips.isEmpty()) 0 else p.indexAt(_state.value.playheadMs) + 1
            p.copy(clips = p.clips.take(at) + added + p.clips.drop(at))
        }
        readFps()
    }

    fun split() {
        val s = _state.value
        val sound = s.sound
        if (sound != null && !sound.loop) {
            val cut = EditProject.splitTrim(sound.trim, 1f, s.playheadMs - sound.startMs)
            if (cut == null) return notify(R.string.split_too_close)
            edit(feel = Feel.CUT) { p ->
                val second = sound.copy(trim = cut.second, startMs = s.playheadMs, fadeIn = false, id = newId())
                val first = sound.copy(trim = cut.first, fadeOut = false)
                p.copy(sounds = p.sounds.flatMap { if (it.id == sound.id) listOf(first, second) else listOf(it) })
            }
            return
        }
        val next = s.project.splitAt(s.playheadMs) ?: return notify(R.string.split_too_close)
        edit(feel = Feel.CUT) { next }
    }

    fun changeClip(tag: String? = null, change: (ClipItem) -> ClipItem) {
        val id = _state.value.clip?.id ?: return
        edit(tag?.plus(id)) { p -> p.copy(clips = p.clips.map { if (it.id == id) change(it) else it }) }
    }

    /** Drags one end of a clip by [byMs] of timeline time. */
    fun trimClip(id: String, fromStart: Boolean, byMs: Long) = edit("trim$id$fromStart") { p ->
        p.copy(
            clips = p.clips.map { c ->
                if (c.id != id) return@map c
                val by = (byMs * c.speed).toLong()
                val least = (EditProject.MIN_PIECE_MS * c.speed).toLong().coerceAtLeast(EditProject.MIN_PIECE_MS)
                    .coerceAtMost(c.trim.durationMs)
                c.copy(
                    trim = if (fromStart) {
                        c.trim.copy(startMs = (c.trim.startMs + by).coerceIn(0L, c.trim.endMs - least))
                    } else {
                        c.trim.copy(endMs = (c.trim.endMs + by).coerceIn(c.trim.startMs + least, c.video.durationMs))
                    },
                )
            },
        )
    }

    fun moveClip(by: Int) {
        val id = _state.value.clip?.id ?: return
        edit { it.moveClip(id, by) }
        seek(_state.value.project.let { p -> p.startOf(p.clips.indexOfFirst { it.id == id }) })
    }

    /** One pinch or drag on the picture; shares are of the picture's size. */
    fun frameClip(zoomBy: Float, dx: Float, dy: Float) {
        val project = _state.value.project
        changeClip("frame") { c ->
            val zoom = (c.zoom * zoomBy).coerceIn(1f, 4f)
            val shape = c.turnedWidth.toFloat() / c.turnedHeight.coerceAtLeast(1) / project.ratio
            val crop = project.backdrop == Backdrop.CROP
            // Size of the clip compared with the picture; only what sticks out can be moved.
            val wide = zoom * if (crop) maxOf(1f, shape) else minOf(1f, shape)
            val tall = zoom * if (crop) maxOf(1f, 1f / shape) else minOf(1f, 1f / shape)
            fun pan(old: Float, by: Float, size: Float) =
                if (size <= 1.001f) 0f else (old + by * 2f / (size - 1f)).coerceIn(-1f, 1f)
            c.copy(zoom = zoom, panX = pan(c.panX, dx, wide), panY = pan(c.panY, dy, tall))
        }
    }

    /** Shows a freshly picked transition by playing over the cut. */
    fun playTransition() {
        settle()
        val p = _state.value.project
        val index = p.clips.indexOfFirst { it.id == _state.value.selectedId }
        if (index <= 0) return
        setPlaying(false)
        seek(p.startOf(index) - 500)
        viewModelScope.launch {
            delay(150)
            setPlaying(true)
        }
    }

    fun curveSpeed(curve: SpeedCurve) {
        val s = _state.value
        val clip = s.clip ?: return
        val inside = ((s.playheadMs - s.project.startOf(s.project.clips.indexOf(clip))) * clip.speed).toLong()
        val at = (clip.trim.startMs + inside).coerceIn(clip.trim.startMs, clip.trim.endMs)
        edit { p ->
            p.copy(clips = p.clips.flatMap { c ->
                if (c.id != clip.id) listOf(c)
                else curve.pieces(c.trim, c.speed, at).mapIndexed { i, (trim, speed) ->
                    c.copy(
                        trim = trim, speed = speed, smooth = speed < 1f || c.smooth,
                        id = if (i == 0) c.id else newId(),
                        transition = if (i == 0) c.transition else Transition.NONE,
                    )
                }
            })
        }
        settle()
    }

    /** Holds the picture under the playhead for two seconds. */
    fun freeze() {
        val s = _state.value
        if (s.loading) return
        val index = s.project.indexAt(s.playheadMs)
        val clip = s.project.clips.getOrNull(index) ?: return
        val at = clip.trim.startMs + ((s.playheadMs - s.project.startOf(index)) * clip.speed).toLong()
        setPlaying(false)
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val frame = reader.still(clip.video.uri, at.coerceAtMost(clip.trim.endMs - 1), 0, exact = true)
            val still = frame?.let { maker.still(it.evenSides(), clip.video.displayName, 2_000L) }
            _state.update { it.copy(loading = false) }
            if (still == null) return@launch notify(R.string.err_generic)
            // Same look as the clip it comes from, so nothing jumps.
            val hold = still.copy(
                quarterTurns = clip.quarterTurns, mirrored = clip.mirrored,
                zoom = clip.zoom, panX = clip.panX, panY = clip.panY,
            )
            edit { p ->
                val parts = p.splitAt(s.playheadMs)
                val into = parts ?: p
                // Too close to an edge to cut: it goes before or after the clip instead.
                val before = s.playheadMs - p.startOf(index) < clip.durationMs / 2
                val place = if (parts != null) index + 1 else if (before) index else index + 1
                into.copy(clips = into.clips.take(place) + hold + into.clips.drop(place))
            }
        }
    }

    private fun Bitmap.evenSides(): Bitmap = Bitmap.createBitmap(this, 0, 0, width / 2 * 2, height / 2 * 2)

    fun reverseClip() {
        val clip = _state.value.clip ?: return
        if (_state.value.loading) return
        if (clip.trim.durationMs > ClipMaker.MAX_REVERSE_MS) return notify(R.string.reverse_too_long)
        setPlaying(false)
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val video = maker.reversed(clip)
            _state.update { it.copy(loading = false) }
            if (video == null) return@launch notify(R.string.err_generic)
            edit { p ->
                p.copy(clips = p.clips.map {
                    if (it.id == clip.id) it.copy(video = video, trim = TrimRange.full(video.durationMs)) else it
                })
            }
        }
    }

    /** Lifts a clip's sound onto its own track, where it can be moved and faded. */
    fun detachSound() {
        val s = _state.value
        val clip = s.clip ?: return
        if (!clip.video.hasAudio) return notify(R.string.no_sound_in_file)
        if (clip.speed != 1f) return notify(R.string.detach_needs_normal_speed)
        val at = s.project.startOf(s.project.clips.indexOf(clip))
        val sound = SoundItem(
            uri = clip.video.uri,
            name = clip.video.displayName,
            sourceDurationMs = clip.video.durationMs,
            trim = clip.trim,
            startMs = at,
            volume = clip.volume.takeIf { it > 0f } ?: 1f,
        )
        edit { p ->
            p.copy(
                clips = p.clips.map { if (it.id == clip.id) it.copy(volume = 0f) else it },
                sounds = p.sounds + sound,
            )
        }
        _state.update { it.copy(selectedId = sound.id) }
    }

    fun saveFrame() {
        val s = _state.value
        val index = s.project.indexAt(s.playheadMs)
        val clip = s.project.clips.getOrNull(index) ?: return
        val at = clip.trim.startMs + ((s.playheadMs - s.project.startOf(index)) * clip.speed).toLong()
        viewModelScope.launch {
            val name = OutputNaming.defaultFor(clip.video.displayName) + "-$at.jpg"
            val ok = reader.saveFrame(clip.video.uri, at.coerceAtMost(clip.trim.endMs - 1), name)
            notify(if (ok) R.string.frame_saved else R.string.frame_failed)
        }
    }

    // endregion

    // region Sounds

    /** Plays the video in silence while the microphone records over it. */
    fun startVoice() {
        if (_state.value.recording) return
        setPlaying(true)
        voiceFrom = _state.value.playheadMs
        if (voice.start(maker.newFile(".m4a"))) {
            _state.update { it.copy(recording = true, selectedId = null) }
        } else {
            _state.update { it.copy(playing = false, message = R.string.voice_failed) }
        }
    }

    private fun finishVoice() {
        if (!_state.value.recording) return
        _state.update { it.copy(recording = false) }
        val uri = voice.stop()?.let(Uri::fromFile) ?: return
        viewModelScope.launch {
            val found = reader.sound(uri) ?: return@launch
            val name = getApplication<Application>().getString(R.string.voice)
            val item = SoundItem(uri, name, found.durationMs, TrimRange.full(found.durationMs), voiceFrom, voice = true)
            edit { it.copy(sounds = it.sounds + item) }
        }
    }

    override fun onCleared() {
        voice.stop()
    }

    fun addSound(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val found = reader.sound(uri)
            _state.update { it.copy(loading = false) }
            if (found == null) return@launch notify(R.string.no_sound_in_file)
            val total = _state.value.project.durationMs
            // At the very end there would be no room left for it.
            val at = _state.value.playheadMs.takeIf { it < total - 500 } ?: 0L
            val item = SoundItem(
                uri = found.uri,
                name = found.name,
                sourceDurationMs = found.durationMs,
                trim = TrimRange.full(found.durationMs),
                startMs = at,
            )
            edit { it.copy(sounds = it.sounds + item) }
            _state.update { it.copy(selectedId = item.id) }
        }
    }

    fun changeSound(tag: String? = null, change: (SoundItem) -> SoundItem) {
        val id = _state.value.sound?.id ?: return
        edit(tag?.plus(id)) { p -> p.copy(sounds = p.sounds.map { if (it.id == id) change(it) else it }) }
    }

    fun moveSound(id: String, byMs: Long) = edit("move$id") { p ->
        p.copy(sounds = p.sounds.map {
            if (it.id == id) it.copy(startMs = (it.startMs + byMs).coerceIn(0L, (p.durationMs - 200).coerceAtLeast(0L)))
            else it
        })
    }

    fun trimSound(id: String, fromStart: Boolean, byMs: Long) = edit("trim$id$fromStart") { p ->
        p.copy(sounds = p.sounds.map { s ->
            if (s.id != id) return@map s
            if (fromStart) {
                val by = byMs.coerceIn(-minOf(s.trim.startMs, s.startMs), s.trim.durationMs - 200)
                s.copy(trim = s.trim.copy(startMs = s.trim.startMs + by), startMs = s.startMs + by)
            } else {
                // Start from the visible end: the sound may run on past the end of the video.
                val shown = if (s.loop) s.trim.endMs else s.trim.startMs + s.lengthMs(p.durationMs)
                s.copy(trim = s.trim.copy(endMs = (shown + byMs).coerceIn(s.trim.startMs + 200, s.sourceDurationMs)))
            }
        })
    }

    // endregion

    // region Layers

    fun addLayer(uri: Uri?) = load(listOfNotNull(uri)) { added ->
        val clip = added.first()
        val total = _state.value.project.durationMs
        val at = _state.value.playheadMs.takeIf { it < total - 500 } ?: 0L
        val item = LayerItem(clip.video, clip.trim, at)
        edit { it.copy(layers = it.layers + item) }
        _state.update { it.copy(selectedId = item.id) }
    }

    fun changeLayer(id: String, tag: String? = null, change: (LayerItem) -> LayerItem) =
        edit(tag?.plus(id)) { p -> p.copy(layers = p.layers.map { if (it.id == id) change(it) else it }) }

    fun moveLayer(id: String, byMs: Long) = changeLayer(id, "move") {
        it.copy(startMs = (it.startMs + byMs).coerceIn(0L, (_state.value.project.durationMs - 200).coerceAtLeast(0L)))
    }

    fun trimLayer(id: String, fromStart: Boolean, byMs: Long) = changeLayer(id, "trim$fromStart") { l ->
        if (fromStart) {
            val by = byMs.coerceIn(-minOf(l.trim.startMs, l.startMs), l.trim.durationMs - 200)
            l.copy(trim = l.trim.copy(startMs = l.trim.startMs + by), startMs = l.startMs + by)
        } else {
            val shown = l.trim.startMs + l.endMs(_state.value.project.durationMs) - l.startMs
            l.copy(trim = l.trim.copy(endMs = (shown + byMs).coerceIn(l.trim.startMs + 200, l.video.durationMs)))
        }
    }

    // endregion

    // region Texts

    fun addSticker(emoji: String) = addText(emoji, boxed = false, size = 0.28f, y = 0.5f, motion = TextMotion.POP)

    fun addText(
        text: String,
        boxed: Boolean = true,
        size: Float = 0.1f,
        y: Float = 0.8f,
        motion: TextMotion = TextMotion.NONE,
    ) {
        val s = _state.value
        val total = s.project.durationMs
        val from = s.playheadMs.coerceAtMost((total - 500).coerceAtLeast(0L))
        val item = TextItem(text = text, startMs = from, endMs = (from + 3000).coerceAtMost(total),
            boxed = boxed, size = size, y = y, motion = motion)
        edit { it.copy(texts = it.texts + item) }
        _state.update { it.copy(selectedId = item.id, playing = false) }
    }

    fun changeText(id: String, tag: String? = null, change: (TextItem) -> TextItem) =
        edit(tag?.plus(id)) { p -> p.copy(texts = p.texts.map { if (it.id == id) change(it) else it }) }

    fun moveText(id: String, byMs: Long) = changeText(id, "move") {
        val total = _state.value.project.durationMs
        val by = byMs.coerceIn(-it.startMs, (total - it.endMs).coerceAtLeast(0L))
        it.copy(startMs = it.startMs + by, endMs = it.endMs + by)
    }

    fun trimText(id: String, fromStart: Boolean, byMs: Long) = changeText(id, "trim$fromStart") {
        if (fromStart) it.copy(startMs = (it.startMs + byMs).coerceIn(0L, it.endMs - 200))
        else it.copy(endMs = (it.endMs + byMs).coerceIn(it.startMs + 200, _state.value.project.durationMs.coerceAtLeast(it.startMs + 200)))
    }

    // endregion

    fun duplicate() {
        val s = _state.value
        s.clip?.let { clip ->
            edit { p -> p.copy(clips = p.clips.flatMap { if (it.id == clip.id) listOf(it, it.copy(id = newId(), transition = Transition.NONE)) else listOf(it) }) }
        }
        s.text?.let { text ->
            val copy = text.copy(id = newId(), y = (text.y - 0.12f).coerceAtLeast(0.05f))
            edit { it.copy(texts = it.texts + copy) }
            _state.update { it.copy(selectedId = copy.id) }
        }
        s.sound?.let { sound ->
            val copy = sound.copy(id = newId(), startMs = sound.endMs(s.project.durationMs))
            if (copy.startMs >= s.project.durationMs - 200) return notify(R.string.no_room)
            edit { it.copy(sounds = it.sounds + copy) }
            _state.update { it.copy(selectedId = copy.id) }
        }
    }

    fun delete() {
        val s = _state.value
        val id = s.selectedId ?: return
        if (s.clip != null && s.project.clips.size == 1) return notify(R.string.keep_one_clip)
        edit { p ->
            p.copy(
                clips = p.clips.filterNot { it.id == id },
                sounds = p.sounds.filterNot { it.id == id },
                texts = p.texts.filterNot { it.id == id },
                layers = p.layers.filterNot { it.id == id },
            ).tidied()
        }
    }

    fun changeProject(tag: String? = null, change: (EditProject) -> EditProject) = edit(tag, change = change)

    // region Export

    fun setName(name: String) {
        _state.update { it.copy(name = name) }
        saveSoon(_state.value.project)
    }

    fun setKind(kind: ExportKind) {
        _state.update { it.copy(kind = kind) }
        refit()
    }

    fun applyPreset(preset: CompressionPreset) {
        val project = _state.value.project
        if (project.clips.isEmpty()) return
        _state.update {
            it.copy(
                preset = preset,
                settings = if (preset.isPreset) {
                    preset.settingsFor(project.asVideo())
                } else {
                    it.settings.copy(targetBytes = null, videoBitrateKbps = null)
                },
            )
        }
        refit()
    }

    /** Makes the file fit [bytes]; the same limit again turns it off. */
    fun setLimit(bytes: Long) {
        if (_state.value.settings.targetBytes == bytes) return applyPreset(CompressionPreset.BALANCED)
        _state.update {
            it.copy(
                preset = CompressionPreset.CUSTOM,
                settings = it.settings.copy(targetBytes = bytes),
            )
        }
        refit()
    }

    fun changeSettings(change: (EncoderSettings) -> EncoderSettings) {
        _state.update { s ->
            val old = s.settings
            val next = change(old)
            val takesOver = next.crf != old.crf || next.codec != old.codec || next.resolution != old.resolution
            val settings = if (takesOver) next.copy(targetBytes = null, videoBitrateKbps = null) else next
            s.copy(settings = settings, preset = CompressionPreset.CUSTOM)
        }
        refit()
    }

    private fun refit() = _state.update { s ->
        if (s.project.clips.isEmpty()) return@update s
        val video = s.project.asVideo()
        val whole = TrimRange.full(s.project.durationMs)
        val settings = s.settings.fittedTo(video, whole, s.fps)
        s.copy(
            settings = settings,
            estimatedBytes = SizeEstimator.estimateBytes(video, whole, settings, s.fps, chip = s.plain && SizeEstimator.chipSuits(video, settings, s.fps)),
        )
    }

    /** Queues the project and starts the encode service. */
    fun export(): Boolean {
        val s = _state.value
        if (s.project.clips.isEmpty() || !s.canExport) return false
        val first = s.project.clips.first()
        JobRepository.enqueue(
            video = first.video,
            trim = if (s.plain) first.trim else TrimRange.full(s.project.durationMs),
            settings = s.settings,
            trimmedSourceBytes = if (s.kind.isVideo) s.project.sourceBytes else 0L,
            outputName = OutputNaming.sanitize(s.name, first.video.displayName, s.kind.extension),
            project = s.project.takeUnless { s.plain },
            projectFps = s.fps,
            kind = s.kind,
        )
        CompressionService.start(getApplication())
        Feel.START.play(getApplication())
        setPlaying(false)
        return true
    }

    // endregion

    private fun notify(message: Int) = _state.update { it.copy(message = message) }

    private fun newId() = java.util.UUID.randomUUID().toString()

    private companion object {
        const val MAX_UNDO = 60
    }
}
