package audio.fieldprobe;

import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.util.Arrays;

public class EditorCheck {
  private static void expect(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  private static double rms(Processor.Settings s, double hz, double rightHz) {
    Processor p = new Processor(s, 4);
    short[] l = new short[p.H], r = new short[p.H];
    double before = 0, after = 0;
    for (int h = 0; h < 140; h++) {
      for (int i = 0; i < p.H; i++) {
        int n = h * p.H + i;
        l[i] = (short) (6000 * Math.sin(2 * Math.PI * hz * n / 48000));
        r[i] = (short) (10000 * Math.sin(2 * Math.PI * rightHz * n / 48000));
      }
      p.process(l, r);
      if (h > 100)
        for (int i = 0; i < p.H; i++) {
          before += p.raw[i] * p.raw[i];
          after += p.out[i] * p.out[i];
        }
    }
    return 10 * Math.log10(after / before);
  }

  private static void curves() throws Exception {
    SpectralCurve c = SpectralCurve.flat(-90).point(100, -65).point(10000, -25);
    expect(Math.abs(c.at(1000) + 45) < .001, "midpoint on log scale");
    expect(c.shifted(4).at(100) == -61, "curve offset");
    expect(c.without(100, 100).hz.length == 1, "delete node");
    SpectralCurve restored = SpectralCurve.read(c.bytes());
    expect(restored.at(300) == c.at(300), "curve preset roundtrip");
    Processor.Settings s = new Processor.Settings();
    s.eq = SpectralCurve.eq(0, 0, 0, 0, 0, 6, 0, 0, 0, 0);
    expect(Math.abs(rms(s, 996, 0) - 6) < .1, "10-band EQ");
    s.eq = null;
    s.manualNoise = SpectralCurve.flat(-10);
    s.method = 1;
    expect(rms(s, 996, 0) < -18, "draw before learning changes DSP");
    s.manualNoise = null;
    s.spectralGate = true;
    s.gateCurve = SpectralCurve.flat(-6);
    s.gateFloor = -40;
    expect(rms(s, 996, 0) < -35, "per-bin gate");
    s.spectralGate = false;
    s.compress = true;
    s.compCurve = SpectralCurve.flat(-40);
    expect(rms(s, 996, 0) < -8, "per-bin compression");
    s.compress = false;
    s.stereoFilter = true;
    expect(rms(s, 996, 996) > rms(s, 996, 3000) + 40, "independent L/R spectral filter");
  }

  private static void linearFilter() {
    for (int size : new int[] {128, 1024, 32768})
      for (int overlap : new int[] {2, 4, 8}) {
        Processor.Settings s = new Processor.Settings();
        s.fftSize = size;
        s.fir = true;
        Processor p = new Processor(s, overlap);
        short[] input = new short[p.H];
        input[3] = 20000;
        for (int frame = 0; frame < overlap + 2; frame++) {
          p.process(input);
          for (int i = 0; i < p.H; i++)
            expect(Math.abs(p.raw[i] - p.out[i]) < 1e-6, "FIR alignment");
          Arrays.fill(input, (short) 0);
        }
      }
    Processor.Settings s = new Processor.Settings();
    s.fir = true;
    s.eq = SpectralCurve.flat(-12);
    expect(Math.abs(rms(s, 996, 0) + 12) < .01, "FIR gain");
  }

  private static void builder() {
    Processor.Settings s = new Processor.Settings();
    s.fftSize = 128;
    Processor p = new Processor(s, 4);
    short[] x = new short[p.H];
    Arrays.fill(x, (short) 12000);
    p.continuous = true;
    for (int i = 0; i < 300; i++) p.process(x);
    expect(p.measured != null && p.remaining > 0, "continuous preview");
    p.continuous = false;
    p.process(x);
    expect(p.profileRevision == 1 && p.remaining == 0 && p.profiled, "freeze saves once");
    p.clearRequested = true;
    p.process(x);
    expect(!p.profiled && p.measured == null && p.profileRevision == 2, "clear removes print");
  }

  private static void files() throws Exception {
    File dir = Files.createTempDirectory("takes").toFile();
    WavTake take = new WavTake(dir, 4);
    take.start();
    take.offer(new float[] {.25f, -.5f, 0, .5f}, new float[] {-.25f, .125f, .75f, 0});
    take.finishTake();
    take.join(3000);
    expect(!take.isAlive() && take.error == null, "WAV writer finalized");
    File file = dir.listFiles()[0];
    for (int ch = -1; ch < 2; ch++) {
      ByteArrayOutputStream dst = new ByteArrayOutputStream();
      WavTake.export(file, dst, ch);
      ByteBuffer b = ByteBuffer.wrap(dst.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
      int channels = ch < 0 ? 2 : 1;
      expect(b.getShort(22) == channels && b.getInt(40) == 8 * channels, "WAV header");
      int[][] samples = {{8192, -16384, 0, 16384}, {-8192, 4096, 24576, 0}};
      for (int i = 0; i < 4; i++)
        for (int j = 0; j < channels; j++)
          expect(
              b.getShort(44 + 2 * (i * channels + j)) == samples[ch < 0 ? j : ch][i],
              "sample-aligned WAV export");
    }
    expect(file.delete() && dir.delete(), "clean temporary take");
  }

  public static void main(String[] args) throws Exception {
    curves();
    linearFilter();
    builder();
    files();
    System.out.println(
        "Editor, noise print, spectral dynamics, FIR, stereo filter and WAV checks passed.");
  }
}
