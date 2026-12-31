package io.github.tahirmansuri.meetrecorder.shell;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Looper;

/** For the automatic check only: plays a tone the way a calling app plays the other person. */
public final class CallTone {
    private CallTone() {}

    public static void main(String[] words) throws Exception {
        Looper.prepareMainLooper();
        ShellContext.create();
        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .build();
        track.play();
        short[] samples = new short[4800];
        for (int part = 0; part < Integer.parseInt(words[0]) * 10; part++) {
            for (int i = 0; i < samples.length; i++) {
                samples[i] = (short) (Math.sin((part * samples.length + i) * 2 * Math.PI * 440 / 48000) * 16000);
            }
            track.write(samples, 0, samples.length);
        }
        System.exit(0);
    }
}
