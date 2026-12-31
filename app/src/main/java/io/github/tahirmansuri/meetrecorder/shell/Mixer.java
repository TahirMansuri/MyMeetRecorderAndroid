package io.github.tahirmansuri.meetrecorder.shell;

/** Adds several sounds together at the right moment. Frame 0 is the start; 48,000 frames are one second. */
final class Mixer {
    static final int RATE = 48000;
    private static final int LENGTH = RATE * 4;
    private static final int TOLERANCE = RATE / 16;

    private final int[] sum = new int[LENGTH];
    private final long[] ends;
    private long position;

    Mixer(int sources) {
        ends = new long[sources];
        java.util.Arrays.fill(ends, Long.MIN_VALUE);
    }

    /** Small differences in the time stamps are ignored; larger ones are real gaps. */
    synchronized void add(int source, long frame, short[] samples, int count) {
        long start = frame;
        int skip = 0;
        long end = ends[source];
        if (end != Long.MIN_VALUE) {
            if (Math.abs(frame - end) <= TOLERANCE) {
                start = end;
            } else if (frame < end) {
                skip = (int) Math.min(count, end - frame);
                start = end;
            }
        }
        if (start < position) {
            skip += (int) Math.min(count, position - start);
            start = position;
        }
        int used = count - skip;
        if (used <= 0 || start + used > position + LENGTH) return;
        for (int i = 0; i < used; i++) sum[(int) ((start + i) % LENGTH)] += samples[skip + i];
        ends[source] = start + used;
    }

    /** Takes out the next frames and clears their place. */
    synchronized short[] take(int count) {
        short[] result = new short[count];
        for (int i = 0; i < count; i++) {
            int place = (int) ((position + i) % LENGTH);
            result[i] = limit(sum[place]);
            sum[place] = 0;
        }
        position += count;
        return result;
    }

    synchronized long position() {
        return position;
    }

    /** Two loud voices together bend softly instead of crackling. */
    static short limit(int value) {
        int size = Math.abs(value);
        if (size <= 26000) return (short) value;
        double soft = 26000 + 6700 * Math.tanh((size - 26000) / 6700.0);
        return (short) (value < 0 ? -soft : soft);
    }
}
