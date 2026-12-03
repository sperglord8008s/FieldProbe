package audio.fieldprobe;

import java.util.Random;

public class ProcessorCheck {
  static final int H = 1024;

  static void require(boolean ok, String reason) {
    if (!ok) throw new AssertionError(reason);
  }

  static double tone(int sample, int bin) {
    return Math.sin(2 * Math.PI * sample * bin / 4096);
  }

  static double response(Processor.Settings s, int bin, double amplitude) {
    Processor dsp = new Processor(s);
    short[] hop = new short[H];
    double pre = 0, post = 0;
    for (int h = 0; h < 45; h++) {
      for (int i = 0; i < H; i++) hop[i] = (short) (32768 * amplitude * tone(h * H + i, bin));
      dsp.process(hop);
      if (h > 25)
        for (int i = 0; i < H; i++) {
          pre += dsp.raw[i] * dsp.raw[i];
          post += dsp.out[i] * dsp.out[i];
        }
    }
    return 10 * Math.log10(post / pre);
  }

  public static void main(String[] args) {
    Processor.Settings s = new Processor.Settings();
    Processor dsp = new Processor(s);
    short[] hop = new short[H];
    Random random = new Random(24);
    double peakError = 0;
    for (int h = 0; h < 30; h++) {
      for (int i = 0; i < H; i++) hop[i] = (short) (random.nextInt(60001) - 30000);
      dsp.process(hop);
      for (int i = 0; i < H; i++)
        peakError = Math.max(peakError, Math.abs(dsp.raw[i] - dsp.out[i]));
    }
    require(peakError < 0.000001, "Bypass reconstruction");
    double hum = 0, target = 0;
    dsp.learnRequested = true;
    for (int h = 0; h < 180; h++) {
      for (int i = 0; i < H; i++) {
        int n = h * H + i;
        hop[i] = (short) (5000 * tone(n, 5) + (h >= 110 ? 3000 * tone(n, 90) : 0));
      }
      dsp.process(hop);
      if (h >= 140)
        for (int i = 0; i < H; i++) {
          int n = (h - 3) * H + i;
          hum += dsp.out[i] * tone(n, 5);
          target += dsp.out[i] * tone(n, 90);
        }
    }
    require(dsp.profiled, "Profile complete");
    double residual = 20 * Math.log10(hum * 2 / (40 * H) * 32768 / 5000);
    double retained = 20 * Math.log10(target * 2 / (40 * H) * 32768 / 3000);
    require(residual < -18 && Math.abs(retained) < 0.1, "Noise selection");
    s.gain = 12;
    require(Math.abs(response(s, 50, .05) - 12) < .05, "Amplifier");
    s.gain = 0;
    s.band = true;
    s.lower = 400;
    s.upper = 1200;
    require(
        response(s, 4, .1) < -34 && response(s, 64, .1) > -2 && response(s, 800, .1) < -33,
        "Band-pass");
    s.band = false;
    s.gate = true;
    require(response(s, 20, .001) < -75, "Gate closed");
    require(Math.abs(response(s, 20, .1)) < .1, "Gate open");
    s.gate = false;
    s.treble = 12;
    require(response(s, 1000, .05) > 11 && response(s, 5, .05) < .1, "EQ");
    System.out.printf(
        "Max bypass error %.9f FS; learned tone %.2f dB; second tone %.3f dB. Amplifier, band-pass,"
            + " gate, EQ passed.%n",
        peakError, residual, retained);
  }
}
