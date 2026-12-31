package io.github.tahirmansuri.meetrecorder.shell;

/** Checks the mixing with plain numbers. */
public final class MixerTest {
    private static int failures;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
        if (!ok) failures++;
    }

    private static short[] tone(int value, int count) {
        short[] samples = new short[count];
        java.util.Arrays.fill(samples, (short) value);
        return samples;
    }

    public static void main(String[] words) {
        Mixer a = new Mixer(2);
        a.add(0, 0, tone(1000, 4800), 4800);
        a.add(1, 2400, tone(2000, 4800), 4800);
        short[] one = a.take(9600);
        check(one[0] == 1000 && one[3000] == 3000 && one[5000] == 2000 && one[8000] == 0, "both sounds at the right time");
        Mixer b = new Mixer(1);
        b.add(0, 0, tone(500, 960), 960);
        b.add(0, 1100, tone(500, 960), 960);
        b.add(0, 1800, tone(500, 960), 960);
        boolean even = true;
        for (short value : b.take(2880)) even &= value == 500;
        check(even, "uneven time stamps leave no clicks");
        b.add(0, -5000, tone(900, 960), 960);
        check(b.take(960)[0] == 0, "late sound is dropped");
        Mixer c = new Mixer(1);
        boolean round = true;
        for (int i = 0; i < 1000; i++) {
            c.add(0, i * 960L, tone(i % 90 + 1, 960), 960);
            short[] block = c.take(960);
            round &= block[0] == i % 90 + 1 && block[959] == i % 90 + 1;
        }
        check(round, "twenty seconds go round the buffer");
        check(Mixer.limit(60000) > 32000 && Mixer.limit(-60000) < -32000 && Mixer.limit(5000) == 5000, "loud voices do not crackle");
        if (failures > 0) System.exit(1);
    }
}
