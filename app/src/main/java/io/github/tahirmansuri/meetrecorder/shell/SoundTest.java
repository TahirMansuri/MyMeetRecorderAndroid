package io.github.tahirmansuri.meetrecorder.shell;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Looper;
import android.os.Process;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileWriter;

/**
 * Listens for the other person for the whole test, and tries the microphone in three ways, one after another.
 * Writes sound files and report.json into the folder it is given.
 */
public final class SoundTest {
    private static final int QUIET = 10;        // seconds with only the other side
    private static final int EACH = 10;         // seconds for each microphone

    private static volatile boolean running = true;

    private SoundTest() {}

    public static void main(String[] words) {
        String folder = words[0];
        JSONObject report = new JSONObject();
        int code = 0;
        try {
            Looper.prepareMainLooper();
            report.put("phone", Build.MANUFACTURER + " " + Build.MODEL).put("android", Build.VERSION.RELEASE)
                    .put("build", Build.DISPLAY).put("user", Process.myUid());
            test(folder, report);
        } catch (Throwable error) {
            error.printStackTrace(System.out);
            code = 1;
            try { report.put("problem", Sound.cause(error)); } catch (Exception ignored) { }
        }
        try {
            // Renamed at the end, so that the app never reads half a report.
            File part = new File(folder, "report.part");
            try (FileWriter writer = new FileWriter(part)) { writer.write(report.toString(1)); }
            if (!part.renameTo(new File(folder, "report.json"))) System.out.println("could not finish the report");
        } catch (Throwable error) {
            error.printStackTrace(System.out);
        }
        System.exit(code);
    }

    private static void test(String folder, JSONObject report) throws Exception {
        Context context = ShellContext.create();
        AudioManager manager = null;
        try {
            manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            report.put("mode", manager.getMode());          // 3 is a call in an app
        } catch (Throwable error) {
            report.put("mode", Sound.cause(error));
        }

        JSONObject other = new JSONObject();
        report.put("other", other);
        Thread thread = new Thread(() -> listen(context, folder, other));
        thread.start();
        Thread.sleep(QUIET * 1000L);

        JSONArray microphones = new JSONArray();
        report.put("microphones", microphones);
        int[] sources = {MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.VOICE_COMMUNICATION};
        String[] names = {"mic", "recognition", "communication"};
        for (int i = 0; i < sources.length; i++) {
            JSONObject result = new JSONObject().put("name", names[i]);
            microphones.put(result);
            try {
                record(Sound.microphone(context, sources[i]), folder, names[i] + ".wav", 1, EACH, result);
            } catch (Throwable error) {
                result.put("problem", Sound.cause(error));
            }
        }
        running = false;
        thread.join(5000);
        if (manager != null) {
            try { report.put("modeAtEnd", manager.getMode()); } catch (Throwable ignored) { }
        }
    }

    private static void listen(Context context, String folder, JSONObject result) {
        int[][] choices = {{AudioAttributes.USAGE_VOICE_COMMUNICATION, AudioAttributes.USAGE_MEDIA},
                {AudioAttributes.USAGE_VOICE_COMMUNICATION}};
        for (int[] usages : choices) {
            try {
                record(Sound.playback(context, usages), folder, "other.wav", 2, Integer.MAX_VALUE, result);
                result.put("usages", usages.length).remove("problem");
                return;
            } catch (Throwable error) {
                error.printStackTrace(System.out);
                try { result.put("problem", Sound.cause(error)); } catch (Exception ignored) { }
            }
        }
    }

    private static void record(AudioRecord record, String folder, String name, int channels, int seconds, JSONObject result)
            throws Exception {
        try (Sound.Wave wave = new Sound.Wave(new File(folder, name).getPath(), channels)) {
            record.startRecording();
            short[] samples = new short[Sound.RATE / 50 * channels];
            long end = System.nanoTime() + seconds * 1_000_000_000L;
            boolean silenced = false;
            while (running && System.nanoTime() < end) {
                int count = record.read(samples, 0, samples.length);
                if (count < 0) throw new IllegalStateException("reading failed (" + count + ")");
                wave.write(samples, count);
                if (record.getActiveRecordingConfiguration() != null) {
                    silenced |= record.getActiveRecordingConfiguration().isClientSilenced();
                }
            }
            record.stop();
            wave.close();
            result.put("file", name).put("loudest", wave.loudest * 100 / 32768).put("seconds", wave.peaks.toString())
                    .put("silenced", silenced);
        } finally {
            record.release();
        }
    }
}
