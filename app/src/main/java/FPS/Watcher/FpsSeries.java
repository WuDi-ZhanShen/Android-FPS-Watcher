package FPS.Watcher;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

/** Elapsed milliseconds, not wall-clock dates. No dependency on a visible chart. */
final class FpsSeries {
    static final long WINDOW_MS = 30_000;

    static final class Sample {
        final long ms;
        final float fps;

        Sample(long ms, float fps) {
            this.ms = ms;
            this.fps = fps;
        }
    }

    final ArrayList<Sample> samples = new ArrayList<>();
    private double sum;
    float min = Float.MAX_VALUE, max;

    int size() {
        return samples.size();
    }

    Sample last() {
        return samples.get(size() - 1);
    }

    float average() {
        return size() == 0 ? 0 : (float) (sum / size());
    }

    void add(long ms, float fps) {
        if (!Float.isFinite(fps) || fps < 0 || ms < 0 || (size() > 0 && ms < last().ms)) return;
        samples.add(new Sample(ms, fps));
        sum += fps;
        min = Math.min(min, fps);
        max = Math.max(max, fps);
    }

    void addLive(long ms, float fps) {
        add(ms, fps);
        int n = 0;
        while (n < size() && samples.get(n).ms < ms - WINDOW_MS) n++;
        if (n == 0) return;
        samples.subList(0, n).clear();
        min = Float.MAX_VALUE;
        max = 0;
        sum = 0;
        for (Sample sample : samples) {
            min = Math.min(min, sample.fps);
            max = Math.max(max, sample.fps);
            sum += sample.fps;
        }
    }

    int nearest(long ms) {
        int lo = 0, hi = size() - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (samples.get(mid).ms < ms) lo = mid + 1;
            else hi = mid;
        }
        if (lo > 0 && ms - samples.get(lo - 1).ms < samples.get(lo).ms - ms) return lo - 1;
        return lo;
    }

    static String time(long ms, boolean precise) {
        return String.format(
                Locale.ROOT,
                precise ? "%d:%02d.%03d" : "%d:%02d",
                ms / 60000,
                ms / 1000 % 60,
                ms % 1000);
    }

    void write(File file) throws IOException {
        try (BufferedWriter out =
                new BufferedWriter(
                        new OutputStreamWriter(
                                new FileOutputStream(file), StandardCharsets.UTF_8))) {
            out.write("time,FPS\n");
            for (Sample s : samples) out.write(time(s.ms, true) + "," + s.fps + "\n");
        }
    }

    static FpsSeries read(File file) throws IOException {
        FpsSeries result = new FpsSeries();
        try (BufferedReader in =
                new BufferedReader(
                        new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            long offset = 0;
            while ((line = in.readLine()) != null) {
                int colon = line.indexOf(':'), comma = line.indexOf(',');
                if (colon < 1 || comma < colon + 2) continue;
                try {
                    long ms =
                            Long.parseLong(line.substring(0, colon).trim()) * 60000L
                                    + Math.round(
                                            1000
                                                    * Double.parseDouble(
                                                            line.substring(colon + 1, comma)));
                    float fps = Float.parseFloat(line.substring(comma + 1));
                    // Legacy m:ss.SSS files reset minutes to zero each hour.
                    if (result.size() > 0 && result.last().ms - (ms + offset) > 3_000_000)
                        offset += 3_600_000;
                    result.add(ms + offset, fps);
                } catch (NumberFormatException ignored) {
                    /* Skip a damaged row. */
                }
            }
        }
        return result;
    }
}
