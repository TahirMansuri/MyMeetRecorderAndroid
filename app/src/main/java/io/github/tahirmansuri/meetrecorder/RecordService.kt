package io.github.tahirmansuri.meetrecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.provider.MediaStore
import android.view.WindowManager
import io.github.muntashirakon.adb.AdbStream
import io.github.tahirmansuri.meetrecorder.shell.SoundPipe
import java.io.EOFException
import java.io.IOException
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** What the page shows while the service works. */
object Now {
    enum class Phase { IDLE, CONNECTING, RECORDING, SAVING }
    @Volatile var phase = Phase.IDLE
    @Volatile var startedAt = 0L
    @Volatile var other = 0
    @Volatile var voice = 0
    @Volatile var otherBest = 0
    @Volatile var voiceBest = 0
    @Volatile var message: String? = null
    @Volatile var saved: Uri? = null
    val notes: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    fun note(text: String) {
        android.util.Log.i("MeetRecorder", text)
        if (notes.size < 300) notes += text
    }
}

class RecordService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var stream: AdbStream? = null
    private var wake: PowerManager.WakeLock? = null
    private var file: Uri? = null
    private var target: ParcelFileDescriptor? = null
    private var writer: Writer? = null
    private var video: MediaCodec? = null
    private var sound: MediaCodec? = null
    @Volatile private var stopping = false
    private val ended = CountDownLatch(2)       // both encoders have handed over everything

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        if (intent?.action == STOP) {
            finish(null)
            return START_NOT_STICKY
        }
        val consent = intent?.getParcelableExtra("data", Intent::class.java)
        if (consent == null || Now.phase != Now.Phase.IDLE) return START_NOT_STICKY
        Now.phase = Now.Phase.CONNECTING
        Now.message = null
        Now.saved = null
        Now.notes.clear()
        Now.other = 0; Now.voice = 0; Now.otherBest = 0; Now.voiceBest = 0
        startForeground(ID, note("Getting ready…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "meetrecorder:record")
            .apply { acquire(6 * 3600_000L) }
        projection = getSystemService(MediaProjectionManager::class.java).getMediaProjection(intent.getIntExtra("code", 0), consent)
            .apply {
                registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() { finish(null) }
                }, Handler(Looper.getMainLooper()))
            }
        val small = intent.getBooleanExtra("small", true)
        val microphone = intent.getIntExtra("microphone", 0)
        thread {
            try {
                Switches.turnOn(this)
                val source = AdbLink.get(this).openSound(microphone)
                stream = source
                val pipe = Pipe(source)
                pipe.waitForHello()
                if (stopping) return@thread
                begin(small)
                Now.startedAt = System.currentTimeMillis()
                Now.phase = Now.Phase.RECORDING
                getSystemService(NotificationManager::class.java).notify(ID, note("Recording in progress"))
                listen(pipe)
            } catch (error: Throwable) {
                Now.note(error.toString())
                finish(if (stopping) null else (error.message ?: error.toString()))
            }
        }
        return START_NOT_STICKY
    }

    // MARK: setting up

    private fun begin(small: Boolean) {
        val bounds = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val short = minOf(bounds.width(), bounds.height())
        val scale = minOf(1f, (if (small) 720f else 1080f) / short)
        val width = (bounds.width() * scale / 16).toInt() * 16
        val height = (bounds.height() * scale / 16).toInt() * 16

        val name = "Meeting " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date()) + ".mp4"
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/MeetRecorder")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }) ?: throw IOException("The file could not be created")
        file = uri
        val descriptor = contentResolver.openFileDescriptor(uri, "rw") ?: throw IOException("The file could not be opened")
        target = descriptor
        val writer = Writer(MediaMuxer(descriptor.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4), System.nanoTime() / 1000)
        this.writer = writer

        val video = videoEncoder(width, height, if (small) 450_000 else 900_000)
        this.video = video
        val surface = video.createInputSurface()
        val sound = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
            configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48000, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        this.sound = sound
        video.start()
        sound.start()
        thread { drain(video, writer, Writer.VIDEO) }
        thread { drain(sound, writer, Writer.SOUND) }
        display = projection?.createVirtualDisplay("Meet Recorder", width, height, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null) ?: throw IOException("Screen recording did not start")
    }

    private fun videoEncoder(width: Int, height: Int, rate: Int): MediaCodec {
        var problem: Exception? = null
        for ((type, more) in listOf(MediaFormat.MIMETYPE_VIDEO_HEVC to 1.0, MediaFormat.MIMETYPE_VIDEO_AVC to 1.6)) {
            var codec: MediaCodec? = null
            try {
                codec = MediaCodec.createEncoderByType(type)
                codec.configure(MediaFormat.createVideoFormat(type, width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, (rate * more).toInt())
                    setInteger(MediaFormat.KEY_FRAME_RATE, 15)
                    setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, 15f)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 8)
                    setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 1_000_000L)     // a still screen sends no pictures
                }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                Now.note("$type ${width}x$height")
                return codec
            } catch (error: Exception) {
                problem = error
                codec?.release()
            }
        }
        throw problem ?: IOException("No video encoder was found")
    }

    // MARK: while it runs

    private class Pipe(private val stream: AdbStream) {
        private val buffer = ByteArray(65536)
        private var from = 0
        private var until = 0

        fun byte(): Int {
            if (from == until) {
                from = 0
                until = 0
                val count = stream.read(buffer, 0, buffer.size)
                if (count <= 0) throw EOFException("The sound connection was lost")
                until = count
            }
            return buffer[from++].toInt() and 255
        }

        fun number() = (byte() shl 24) or (byte() shl 16) or (byte() shl 8) or byte()
        fun bytes(count: Int) = ByteArray(count) { byte().toByte() }

        fun waitForHello() {
            var matched = 0
            var seen = 0
            while (matched < SoundPipe.HELLO.size) {
                val value = byte().toByte()
                matched = if (value == SoundPipe.HELLO[matched]) matched + 1 else if (value == SoundPipe.HELLO[0]) 1 else 0
                if (++seen > 20_000) throw IOException("The sound part did not start")
            }
        }
    }

    private fun listen(pipe: Pipe) {
        val sound = sound ?: return
        try {
            while (!stopping) {
                val type = pipe.byte()
                val length = pipe.number()
                if (length < 0 || length > 1_000_000) throw IOException("The sound data was damaged ($length)")
                val content = ByteBuffer.wrap(pipe.bytes(length))
                when (type) {
                    SoundPipe.SOUND -> encode(sound, content.long / 1000, content)
                    SoundPipe.LEVELS -> {
                        Now.other = content.int * 100 / 32768
                        Now.voice = content.int * 100 / 32768
                        Now.otherBest = maxOf(Now.otherBest, Now.other)
                        Now.voiceBest = maxOf(Now.voiceBest, Now.voice)
                    }
                    SoundPipe.NOTE -> Now.note(String(content.array()))
                }
            }
        } catch (error: Throwable) {
            if (!stopping) {
                Now.note(error.toString())
                finish("Recording stopped: ${error.message}. The video up to that point is saved.")
            }
        }
        // The end of the sound, from the same thread that fed it.
        try {
            val index = sound.dequeueInputBuffer(2_000_000)
            if (index >= 0) sound.queueInputBuffer(index, 0, 0, System.nanoTime() / 1000, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        } catch (_: Exception) { }
    }

    private fun encode(codec: MediaCodec, time: Long, samples: ByteBuffer) {
        val index = codec.dequeueInputBuffer(1_000_000)
        if (index < 0) return
        val input = codec.getInputBuffer(index) ?: return
        input.clear()
        input.order(java.nio.ByteOrder.nativeOrder())
        val size = samples.remaining()
        input.asShortBuffer().put(samples.asShortBuffer())
        codec.queueInputBuffer(index, 0, size, time, 0)
    }

    private fun drain(codec: MediaCodec, writer: Writer, track: Int) {
        val info = MediaCodec.BufferInfo()
        try {
            while (true) {
                val index = codec.dequeueOutputBuffer(info, 500_000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    writer.format(track, codec.outputFormat)
                } else if (index >= 0) {
                    val data = codec.getOutputBuffer(index)
                    if (data != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) writer.write(track, data, info)
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } catch (error: Throwable) {
            if (!stopping) {
                Now.note("encoder: $error")
                finish("Recording stopped: $error")
            }
        } finally {
            ended.countDown()
        }
    }

    /** Puts both tracks into the file. Both use the phone's clock; the file starts at zero. */
    private class Writer(private val muxer: MediaMuxer, private val zero: Long) {
        private val tracks = intArrayOf(-1, -1)
        private val last = longArrayOf(-1, -1)
        private val waiting = mutableListOf<Triple<Int, ByteBuffer, MediaCodec.BufferInfo>>()
        private var started = false
        private var closed = false

        @Synchronized fun format(track: Int, format: MediaFormat) {
            if (tracks[track] >= 0 || closed) return
            tracks[track] = muxer.addTrack(format)
            if (tracks.all { it >= 0 }) {
                muxer.start()
                started = true
                waiting.sortedBy { it.third.presentationTimeUs }.forEach { put(it.first, it.second, it.third) }
                waiting.clear()
            }
        }

        @Synchronized fun write(track: Int, data: ByteBuffer, info: MediaCodec.BufferInfo) {
            if (closed || info.presentationTimeUs < zero) return
            data.position(info.offset).limit(info.offset + info.size)
            if (started) return put(track, data, info)
            val copy = ByteBuffer.allocateDirect(info.size).put(data).apply { flip() }
            waiting += Triple(track, copy, MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) })
        }

        private fun put(track: Int, data: ByteBuffer, info: MediaCodec.BufferInfo) {
            val time = maxOf(info.presentationTimeUs - zero, last[track] + 1)
            last[track] = time
            val placed = MediaCodec.BufferInfo().apply { set(info.offset, info.size, time, info.flags) }
            muxer.writeSampleData(tracks[track], data, placed)
        }

        /** Returns whether there is anything to keep. */
        @Synchronized fun close(): Boolean {
            closed = true
            val kept = started && last.any { it > 0 }
            try { if (started) muxer.stop() } finally { muxer.release() }
            return kept
        }

        companion object { const val VIDEO = 0; const val SOUND = 1 }
    }

    // MARK: ending

    @Synchronized private fun finish(problem: String?) {
        if (stopping) return
        stopping = true
        Now.phase = Now.Phase.SAVING
        thread {
            var message = problem
            try {
                try { video?.signalEndOfInputStream() } catch (_: Exception) { }
                if (writer != null) ended.await(6, TimeUnit.SECONDS)
                val kept = writer?.close() ?: false
                target?.close()
                val uri = file
                if (uri != null && kept) {
                    contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                    Now.saved = uri
                    if (message == null) {
                        message = when {
                            Now.otherBest < 2 && Now.voiceBest < 2 -> "Saved, but neither voice was heard."
                            Now.otherBest < 2 -> "Saved, but the other person's voice was not heard."
                            Now.voiceBest < 2 -> "Saved, but your voice was not heard."
                            else -> "Saved with both voices."
                        }
                    }
                } else if (uri != null) {
                    contentResolver.delete(uri, null, null)
                }
            } catch (error: Throwable) {
                Now.note("saving: $error")
                message = "The file could not be saved: ${error.message}"
            }
            try { display?.release() } catch (_: Exception) { }
            try { projection?.stop() } catch (_: Exception) { }
            try { video?.release(); sound?.release() } catch (_: Exception) { }
            try { stream?.close() } catch (_: Exception) { }
            AdbLink.get(this).leave()
            Switches.restore(this)
            try { wake?.release() } catch (_: Exception) { }
            Now.message = message ?: "Recording cancelled."
            Now.phase = Now.Phase.IDLE
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun note(text: String): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("record", "Recordings", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, RecordService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "record").setSmallIcon(R.drawable.small).setContentTitle("Meet Recorder").setContentText(text)
            .setContentIntent(open).setOngoing(true).setUsesChronometer(Now.phase == Now.Phase.RECORDING).setShowWhen(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.small), "Stop and save", stop).build())
            .build()
    }

    companion object {
        private const val ID = 5
        const val STOP = "stop"

        fun start(context: Context, code: Int, data: Intent, small: Boolean, microphone: Int) {
            context.startForegroundService(Intent(context, RecordService::class.java)
                .putExtra("code", code).putExtra("data", data).putExtra("small", small).putExtra("microphone", microphone))
        }

        fun stop(context: Context) { context.startService(Intent(context, RecordService::class.java).setAction(STOP)) }
    }
}
