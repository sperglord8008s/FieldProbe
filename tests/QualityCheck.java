package audio.fieldprobe;

import java.util.Random;

public class QualityCheck {
  static final int R = Processor.RATE;

  static double sine(double hz, int n) {
    return Math.sin(2 * Math.PI * hz * n / R);
  }

  static double db(double power, double ref) {
    return 10 * Math.log10(Math.max(1e-20, power / ref));
  }

  static void exactReconstruction() {
    for (int size : new int[] {1024, 2048, 4096, 8192})
      for (int overlap : new int[] {2, 4, 8}) {
        Processor.Settings s = new Processor.Settings();
        s.fftSize = size;
        Processor p = new Processor(s, overlap);
        short[] x = new short[p.H];
        Random rng = new Random(71);
        for (int frame = 0; frame < 32; frame++) {
          for (int i = 0; i < x.length; i++) x[i] = (short) (rng.nextInt(65536) - 32768);
          p.process(x);
          for (int i = 0; i < x.length; i++)
            ProcessorCheck.require(
                Math.abs(p.raw[i] - p.out[i]) < 1e-6,
                "Overlap reconstruction " + size + "/" + overlap);
        }
      }
  }

  static void mixedSignal(int method) {
    Processor.Settings s = new Processor.Settings();
    s.method = method;
    Processor p = new Processor(s, 4);
    short[] x = new short[p.H];
    p.learnRequested = true;
    Random random = new Random(4242);
    double humIn = 0,
        humOut = 0,
        wanted = 0,
        ref = 0,
        noiseIn = 0,
        noiseOut = 0,
        clickOut = 0,
        clickRef = 0;
    // 2 s learning, 1 s settling, 1 s hum+noise, then a steady target, then high-frequency bursts.
    int total = R * 8, delay = p.N - p.H;
    for (int pos = 0; pos < total; pos += p.H) {
      for (int i = 0; i < x.length; i++) {
        int n = pos + i;
        double click = burst(n);
        double target = n >= R * 4 && n < R * 6 ? .04 * sine(997, n) : 0;
        x[i] =
            (short)
                Math.round(
                    32768 * (.07 * sine(50, n) + random.nextGaussian() * .009 + target + click));
      }
      p.process(x);
      for (int i = 0; i < x.length; i++) {
        int n = pos + i - delay;
        double a = p.raw[i], b = p.out[i];
        if (n >= R * 3 && n < R * 4) {
          humIn += a * sine(50, n);
          humOut += b * sine(50, n);
          noiseIn += a * a;
          noiseOut += b * b;
        }
        if (n >= R * 5 && n < R * 6) {
          wanted += b * sine(997, n);
          ref += a * sine(997, n);
        }
        if (n >= R * 6) {
          double click = burst(n);
          clickOut += click * b;
          clickRef += click * a;
        }
      }
    }
    double hum = db(humOut * humOut, humIn * humIn),
        level = db(noiseOut, noiseIn),
        tone = db(wanted * wanted, ref * ref),
        burst = db(clickOut * clickOut, clickRef * clickRef);
    System.out.printf(
        "%s: 50 Hz %.2f dB, noise-only RMS %.2f dB, 997 Hz %.2f dB, burst projection %.2f dB%n",
        new String[] {"Wiener", "Subtraction", "Statistical gate"}[method],
        hum,
        level,
        tone,
        burst);
    ProcessorCheck.require(
        hum < -10 && level < -8 && Math.abs(tone) < 2 && burst > -8, "Mixed-signal regression");
  }

  static double burst(int n) {
    if (n < R * 6 || n >= R * 8) return 0;
    int phase = (n - R * 6) % (R / 5);
    return phase >= R / 100 ? 0 : .22 * Math.exp(-phase / 120.) * sine(3100, n);
  }

  static void learnAfterRequest() {
    for (int overlap : new int[] {2, 4, 8}) {
      Processor.Settings s = new Processor.Settings();
      s.learnMs = 250;
      Processor p = new Processor(s, overlap);
      short[] block = new short[p.H];
      java.util.Arrays.fill(block, (short) 24000);
      for (int hop = 0; hop < overlap; hop++) p.process(block);

      // The signal stops exactly when learning starts. Every learned bin should be silent.
      java.util.Arrays.fill(block, (short) 0);
      p.learnRequested = true;
      p.process(block);
      while (p.remaining > 0) p.process(block);
      ProcessorCheck.require(p.profiled, "New profile available");
      for (double rms : p.noise)
        ProcessorCheck.require(rms == 0, "Pre-request signal in profile at " + overlap + "x overlap");
    }
  }

  static void notches() {
    Processor.Settings s = new Processor.Settings();
    s.mainsHz = 50;
    s.harmonics = 3;
    s.rumbleHz = 12;
    Biquads b = new Biquads();
    b.configure(s);
    double[] sum = new double[4];
    int[] f = {50, 100, 150, 220};
    for (int n = 0; n < R * 5; n++) {
      double x = 0;
      for (int hz : f) x += .1 * sine(hz, n);
      double y = b.apply(x);
      if (n >= R * 4) for (int j = 0; j < 4; j++) sum[j] += y * sine(f[j], n);
    }
    for (int i = 0; i < 4; i++) {
      double gain = 20 * Math.log10(Math.abs(sum[i] * 2 / R / .1));
      ProcessorCheck.require(i < 3 ? gain < -55 : Math.abs(gain) < .3, "Notch selectivity");
    }
  }

  public static void main(String[] args) {
    exactReconstruction();
    learnAfterRequest();
    notches();
    for (int m = 0; m < 3; m++) mixedSignal(m);
  }
}
