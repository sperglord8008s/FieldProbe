package audio.fieldprobe;

/** A high-pass and five narrow mains notches, with independent state per section. */
final class Biquads {
  private static final int COUNT = 6;
  private final double[] b0 = new double[COUNT],
      b1 = new double[COUNT],
      b2 = new double[COUNT],
      a1 = new double[COUNT],
      a2 = new double[COUNT],
      z1 = new double[COUNT],
      z2 = new double[COUNT],
      mix = new double[COUNT];
  private final boolean[] enabled = new boolean[COUNT];
  private int hp = -1, mains = -1, harmonics = -1, q = -1;

  void configure(Processor.Settings s) {
    if (hp == s.rumbleHz && mains == s.mainsHz && harmonics == s.harmonics && q == s.notchQ) return;
    hp = s.rumbleHz;
    mains = s.mainsHz;
    harmonics = s.harmonics;
    q = s.notchQ;
    for (int i = 0; i < COUNT; i++) {
      enabled[i] = i == 0 ? hp > 0 : mains > 0 && i <= harmonics;
      if (!enabled[i]) continue;
      double f = i == 0 ? hp : i * mains,
          w = 2 * Math.PI * f / Processor.RATE,
          c = Math.cos(w),
          alpha = Math.sin(w) / (2 * (i == 0 ? Math.sqrt(.5) : q)),
          norm = 1 / (1 + alpha);
      b0[i] = (i == 0 ? (1 + c) / 2 : 1) * norm;
      b2[i] = b0[i];
      b1[i] = (i == 0 ? -(1 + c) : -2 * c) * norm;
      a1[i] = -2 * c * norm;
      a2[i] = (1 - alpha) * norm;
    }
  }

  double apply(double x) {
    for (int i = 0; i < COUNT; i++) {
      if (!enabled[i] && mix[i] < 1e-6) {
        z1[i] = z2[i] = mix[i] = 0;
        continue;
      }
      double y = b0[i] * x + z1[i];
      z1[i] = b1[i] * x - a1[i] * y + z2[i];
      z2[i] = b2[i] * x - a2[i] * y;
      mix[i] += ((enabled[i] ? 1 : 0) - mix[i]) * .004;
      x += (y - x) * mix[i];
    }
    return x;
  }
}
