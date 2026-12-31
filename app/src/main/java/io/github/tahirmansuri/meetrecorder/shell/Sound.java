package io.github.tahirmansuri.meetrecorder.shell;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Opens the two sources: what the phone plays, and the microphone. */
@SuppressLint({"PrivateApi", "MissingPermission", "BlockedPrivateApi", "SoonBlockedPrivateApi"})
final class Sound {
    static final int RATE = 48000;

    private Sound() {}

    /**
     * A copy of everything played with one of the usages. The phone keeps playing it.
     * With `privileged`, apps cannot opt out, but Android then allows only 16 kHz and one channel.
     */
    static AudioRecord playback(Context context, boolean privileged, int rate, int... usages) throws Exception {
        Class<?> ruleType = Class.forName("android.media.audiopolicy.AudioMixingRule");
        Class<?> ruleBuilder = Class.forName("android.media.audiopolicy.AudioMixingRule$Builder");
        Object rule = ruleBuilder.getConstructor().newInstance();
        ruleBuilder.getMethod("setTargetMixRole", int.class).invoke(rule, ruleType.getField("MIX_ROLE_PLAYERS").getInt(null));
        int byUsage = ruleType.getField("RULE_MATCH_ATTRIBUTE_USAGE").getInt(null);
        for (int usage : usages) {
            AudioAttributes attributes = new AudioAttributes.Builder().setUsage(usage).build();
            ruleBuilder.getMethod("addRule", AudioAttributes.class, int.class).invoke(rule, attributes, byUsage);
        }
        if (privileged) ruleBuilder.getMethod("allowPrivilegedPlaybackCapture", boolean.class).invoke(rule, true);
        Object rules = ruleBuilder.getMethod("build").invoke(rule);

        Class<?> mixType = Class.forName("android.media.audiopolicy.AudioMix");
        Class<?> mixBuilder = Class.forName("android.media.audiopolicy.AudioMix$Builder");
        Object builder = mixBuilder.getConstructor(ruleType).newInstance(rules);
        mixBuilder.getMethod("setFormat", AudioFormat.class).invoke(builder, new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build());
        mixBuilder.getMethod("setRouteFlags", int.class).invoke(builder, mixType.getField("ROUTE_FLAG_LOOP_BACK_RENDER").getInt(null));
        Object mix = mixBuilder.getMethod("build").invoke(builder);

        Class<?> policyType = Class.forName("android.media.audiopolicy.AudioPolicy");
        Class<?> policyBuilder = Class.forName("android.media.audiopolicy.AudioPolicy$Builder");
        Object builder2 = policyBuilder.getConstructor(Context.class).newInstance(context);
        policyBuilder.getMethod("addMix", mixType).invoke(builder2, mix);
        Object policy = policyBuilder.getMethod("build").invoke(builder2);
        java.lang.reflect.Method register = AudioManager.class.getDeclaredMethod("registerAudioPolicyStatic", policyType);
        register.setAccessible(true);
        int result = (int) register.invoke(null, policy);
        if (result != 0) throw new IOException("the phone refused the sound policy (" + result + ")");
        AudioRecord record = (AudioRecord) policyType.getMethod("createAudioRecordSink", mixType).invoke(policy, mix);
        if (record == null) throw new IOException("the phone gave no recorder for the sound policy");
        return record;
    }

    static AudioRecord microphone(Context context, int source) throws IOException {
        int size = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord record = new AudioRecord.Builder().setContext(context).setAudioSource(source)
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                .setBufferSizeInBytes(Math.max(size, RATE / 5) * 4).build();
        if (record.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException("the microphone did not open");
        return record;
    }

    static String cause(Throwable error) {
        while (error.getCause() != null) error = error.getCause();
        return error.getClass().getSimpleName() + ": " + error.getMessage();
    }

    /** A sound file that also reports how loud each second was. */
    static final class Wave implements AutoCloseable {
        private final RandomAccessFile file;
        private final int rate;
        private boolean closed;
        private long bytes;
        private int count;
        private int peak;
        final StringBuilder peaks = new StringBuilder();
        int loudest;

        Wave(String path, int rate) throws IOException {
            this.rate = rate;
            file = new RandomAccessFile(path, "rw");
            file.setLength(0);
            file.write(new byte[44]);
        }

        void write(short[] samples, int length) throws IOException {
            ByteBuffer buffer = ByteBuffer.allocate(length * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < length; i++) {
                buffer.putShort(samples[i]);
                peak = Math.max(peak, Math.abs((int) samples[i]));
                if (++count == rate) endSecond();
            }
            file.write(buffer.array());
            bytes += length * 2L;
        }

        private void endSecond() {
            loudest = Math.max(loudest, peak);
            peaks.append(peaks.length() > 0 ? " " : "").append(peak * 100 / 32768);
            peak = 0;
            count = 0;
        }

        @Override
        public void close() throws IOException {
            if (closed) return;
            closed = true;
            if (count > rate / 2) endSecond();
            ByteBuffer head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
            head.put("RIFF".getBytes()).putInt((int) (36 + bytes)).put("WAVEfmt ".getBytes()).putInt(16)
                    .putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2)
                    .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt((int) bytes);
            file.seek(0);
            file.write(head.array());
            file.close();
        }
    }
}
