package FPS.Watcher;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;

public class FpsSeriesTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void liveWindowDropsExpiredExtrema() {
        FpsSeries series = new FpsSeries();
        series.addLive(0, 120);
        series.addLive(100, 0);
        series.addLive(200, 30);
        series.addLive(30200, 60);
        assertEquals(2, series.size());
        assertEquals(30, series.min, 0);
        assertEquals(60, series.max, 0);
        assertEquals(45, series.average(), 0);
    }

    @Test
    public void scrubByTimeNotByIndex() {
        FpsSeries series = new FpsSeries();
        series.add(10, 0);
        series.add(100, 30);
        series.add(5000, 60);
        assertEquals(0, series.nearest(-100));
        assertEquals(1, series.nearest(2000));
        assertEquals(2, series.nearest(4000));
        assertEquals(2, series.nearest(7000));
    }

    @Test
    public void csvPreservesTimeBeyondOneHour() throws Exception {
        File file = temp.newFile();
        FpsSeries data = new FpsSeries();
        data.add(0, 0);
        data.add(3600123L, 119.9f);
        data.write(file);
        assertEquals("60:00.123", FpsSeries.time(3600123L, true));
        FpsSeries loaded = FpsSeries.read(file);
        assertEquals(2, loaded.size());
        assertEquals(3600123L, loaded.last().ms);
        assertEquals(119.9f, loaded.last().fps, 0);
    }

    @Test
    public void oldCsvWithDamagedRowAndHourRollover() throws Exception {
        File file = temp.newFile();
        Files.write(
                file.toPath(),
                Arrays.asList(
                        "time,FPS", "59:59.899,58.4", "bad,row", "0:00.050,NaN", "0:00.200,60"));
        FpsSeries loaded = FpsSeries.read(file);
        assertEquals(2, loaded.size());
        assertEquals(3600200, loaded.last().ms);
    }

    @Test
    public void invalidSamplesDoNotDistortAverage() {
        FpsSeries series = new FpsSeries();
        series.add(200, 45);
        series.add(100, 30);
        series.add(300, Float.POSITIVE_INFINITY);
        series.add(400, -1);
        assertEquals(1, series.size());
        assertEquals(45, series.average(), 0);
    }
}
