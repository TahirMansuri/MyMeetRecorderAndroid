package io.github.tahirmansuri.meetrecorder.shell;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Looper;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Runs as the shell user while a recording lasts. Listens to the call and the microphone, mixes both,
 * and sends the result to the app: a type, a length, and the content. Ends when the app stops reading.
 */
public final class SoundPipe {
    public static final byte[] HELLO = "MEETREC1".getBytes();
    public static final int SOUND = 1;      // the time of the first sample in nanoseconds, then samples
    public static final int LEVELS = 2;     // the loudest sample of the other side and of the microphone
    public static final int NOTE = 3;       // text for the report

    private static final int CLEAR = 0, NARROW = 1, VOICE = 2;
    private static final int DELAY = Mixer.RATE / 4;
    private static final int[] MICROPHONES = {MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION};

    private final DataOutputStream out;
    private final Mixer mixer = new Mixer(3);
    private final long began = System.nanoTime();
    private final Context context;
    private volatile int chosen = CLEAR;
    private final int[] peaks = new int[3];
    private int narrowOnly;

    private SoundPipe(Context context, DataOutputStream out) {
        this.context = context;
        this.out = out;
    }

    /** Word 0 is the way to use the microphone, 0 to 2, or -1 for none. */
    public static void main(String[] words) {
        // Nothing but our own data may go into the pipe.
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(FileDescriptor.out), 32768));
        System.setOut(System.err);
        try {
            Looper.prepareMainLooper();
            out.write(HELLO);
            out.flush();
            new SoundPipe(ShellContext.create(), out).run(Integer.parseInt(words[0]));
        } catch (Throwable error) {
            // Usually the app has closed the pipe.
        }
        System.exit(0);
    }

    private void run(int microphone) throws Exception {
        // Some calling apps do not allow the clear copy of their sound. The narrow one always works, at telephone quality.
        new Thread(() -> listen(CLEAR)).start();
        new Thread(() -> listen(NARROW)).start();
        if (microphone >= 0) new Thread(() -> speak(microphone)).start();
        int block = Mixer.RATE / 50;
        long second = 0;
        while (true) {
            long ready = frame(System.nanoTime()) - DELAY;
            while (mixer.position() + block <= ready) {
                long start = began + mixer.position() * 1_000_000_000L / Mixer.RATE;
                short[] samples = mixer.take(block);
                byte[] bytes = new byte[8 + samples.length * 2];
                java.nio.ByteBuffer.wrap(bytes).putLong(start).asShortBuffer().put(samples);
                send(SOUND, bytes);
            }
            if (System.nanoTime() - second > 500_000_000L) {
                second = System.nanoTime();
                byte[] bytes = new byte[8];
                synchronized (peaks) {
                    java.nio.ByteBuffer.wrap(bytes).putInt(Math.max(peaks[CLEAR], peaks[NARROW])).putInt(peaks[VOICE]);
                    java.util.Arrays.fill(peaks, 0);
                }
                send(LEVELS, bytes);
            }
            synchronized (out) { out.flush(); }
            Thread.sleep(20);
        }
    }

    private long frame(long time) {
        return (time - began) * Mixer.RATE / 1_000_000_000L;
    }

    private void send(int type, byte[] content) throws IOException {
        synchronized (out) {
            out.writeByte(type);
            out.writeInt(content.length);
            out.write(content);
        }
    }

    private void note(String text) {
        try { send(NOTE, text.getBytes()); } catch (IOException ignored) { }
    }

    private static int peak(short[] samples, int count) {
        int peak = 0;
        for (int i = 0; i < count; i++) peak = Math.max(peak, Math.abs((int) samples[i]));
        return peak;
    }

    private void listen(int source) {
        String name = source == CLEAR ? "clear" : "narrow";
        int rate = source == CLEAR ? Mixer.RATE : 16000;
        AudioRecord record = null;
        try {
            record = Sound.playback(context, source == NARROW, rate, AudioAttributes.USAGE_VOICE_COMMUNICATION, AudioAttributes.USAGE_MEDIA);
            record.startRecording();
            note(name + ": open");
            short[] samples = new short[rate / 50];
            short last = 0;
            while (true) {
                int count = record.read(samples, 0, samples.length);
                if (count < 0) throw new IOException("read " + count);
                if (count == 0) continue;
                long start = frame(System.nanoTime()) - (long) count * Mixer.RATE / rate;
                int peak = peak(samples, count);
                synchronized (peaks) { peaks[source] = Math.max(peaks[source], peak); }
                choose(source, peak);
                if (chosen != source) continue;
                if (source == CLEAR) {
                    mixer.add(source, start, samples, count);
                } else {
                    short[] wide = new short[count * 3];
                    for (int i = 0; i < count; i++) {
                        for (int j = 1; j <= 3; j++) wide[i * 3 + j - 1] = (short) (last + (samples[i] - last) * j / 3);
                        last = samples[i];
                    }
                    mixer.add(source, start, wide, wide.length);
                }
            }
        } catch (Throwable error) {
            note(name + ": " + Sound.cause(error));
            if (source == CLEAR) chosen = NARROW;
            if (record != null) record.release();
        }
    }

    private boolean clearHeard;

    /** Goes over to the narrow copy when half a second of speech is missing from the clear one. */
    private synchronized void choose(int source, int peak) {
        if (chosen == NARROW || clearHeard) return;
        if (source == CLEAR) {
            if (peak > 60) clearHeard = true;
        } else if (peak > 300 && ++narrowOnly >= 25) {
            chosen = NARROW;
            note("using the narrow copy");
        }
    }

    /** A silenced microphone gives exact zeros. After three seconds of them the next way is tried. */
    private void speak(int first) {
        for (int attempt = 0; attempt < 6; attempt++) {
            int way = (first + attempt) % MICROPHONES.length;
            AudioRecord record = null;
            try {
                record = Sound.microphone(context, MICROPHONES[way]);
                record.startRecording();
                note("microphone way " + (way + 1) + ": open");
                short[] samples = new short[Mixer.RATE / 50];
                long quietSince = System.nanoTime();
                boolean worked = false;
                while (worked || System.nanoTime() - quietSince < 3_000_000_000L) {
                    int count = record.read(samples, 0, samples.length);
                    if (count < 0) throw new IOException("read " + count);
                    int peak = peak(samples, count);
                    if (peak > 0) worked = true;
                    synchronized (peaks) { peaks[VOICE] = Math.max(peaks[VOICE], peak); }
                    mixer.add(VOICE, frame(System.nanoTime()) - count, samples, count);
                }
                note("microphone way " + (way + 1) + ": only silence");
            } catch (Throwable error) {
                note("microphone way " + (way + 1) + ": " + Sound.cause(error));
            }
            if (record != null) record.release();
            try { Thread.sleep(500); } catch (InterruptedException ignored) { }
        }
    }
}
