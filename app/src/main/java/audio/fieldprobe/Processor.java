package audio.fieldprobe;

import java.util.Arrays;

/** Mono short-time Fourier transform. Weighted overlap-add with 2, 4 or 8 overlapping frames. */
final class Processor {
  static final int RATE = 48000;
  final int N, H, B, overlaps;
  int learningFrames;
  private final Biquads biquads = new Biquads();

  static final class Settings {
    volatile boolean subtract = true, band = false, gate = false;
    volatile int amount = 100, lower = 35, upper = 6000, threshold = -55;
    volatile int bass, mid, treble, gain;
    volatile boolean viewWave;
    volatile int method = 0, memoryMs = 140, thresholdTenths = 15, kneeDb = 6;
    volatile boolean protectOnsets = true, trackNoise = false;
    volatile int trackSeconds = 20;
    volatile int fftSize = 4096,
        overlapChoice = 0,
        depth = 20,
        smoothBins = 1,
        closeMs = 95,
        openMs = 12,
        learnMs = 2000;
    volatile int mainsHz = 0,
        harmonics = 1,
        notchQ = 30,
        rumbleHz = 0,
        gateAttack = 4,
        gateRelease = 45;
    volatile int dbRange = 100,
        minHz = 20,
        maxHz = 24000,
        historySec = 4,
        waveMs = 85,
        waveDb = 0,
        updateHz = 0,
        palette = 0,
        viewWindow = 0;
    volatile boolean autoWave = true, logFreq = true;
  }

  final Settings settings;
  final double[] noise, meanDb, stdDb;
  private final double[] meanLearn, moment;
  private final double[] sum,
      re,
      im,
      history,
      overlap,
      window,
      cos,
      sin,
      curve,
      mask,
      smoothed,
      priorPower,
      tracked;
  private final int[] reversal;
  final float[] raw, out;
  volatile int remaining;
  volatile boolean profiled, learnRequested;
  private int learningWarmup;
  private double gateGain = 1, amplifier = 1;
  private int oldBass = 999, oldMid, oldTreble, oldLower, oldUpper;

  Processor(Settings s) {
    this(s, s.overlapChoice == 0 ? 4 : s.overlapChoice);
  }

  Processor(Settings s, int overlapCount) {
    settings = s;
    N = s.fftSize;
    overlaps = overlapCount;
    H = N / overlaps;
    B = N / 2 + 1;
    noise = new double[B];
    sum = new double[B];
    meanDb = new double[B];
    stdDb = new double[B];
    meanLearn = new double[B];
    moment = new double[B];
    re = new double[N];
    im = new double[N];
    history = new double[N];
    overlap = new double[N];
    window = new double[N];
    cos = new double[N / 2];
    sin = new double[N / 2];
    curve = new double[B];
    mask = new double[B];
    priorPower = new double[B];
    tracked = new double[B];
    smoothed = new double[B];
    Arrays.fill(smoothed, 1);
    raw = new float[H];
    out = new float[H];
    reversal = new int[N];
    for (int i = 0; i < N; i++) {
      window[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / N);
      if (overlaps == 2) window[i] = Math.sqrt(window[i]);
      reversal[i] = Integer.reverse(i) >>> (32 - Integer.numberOfTrailingZeros(N));
      if (i < N / 2) {
        cos[i] = Math.cos(2 * Math.PI * i / N);
        sin[i] = Math.sin(2 * Math.PI * i / N);
      }
    }
  }

  void fft(double[] r, double[] v, boolean inverse) {
    for (int i = 0; i < N; i++) {
      int j = reversal[i];
      if (j > i) {
        double t = r[i];
        r[i] = r[j];
        r[j] = t;
        t = v[i];
        v[i] = v[j];
        v[j] = t;
      }
    }
    for (int len = 2; len <= N; len *= 2) {
      int half = len / 2, step = N / len;
      for (int base = 0; base < N; base += len)
        for (int j = 0; j < half; j++) {
          int a = base + j, b = a + half, k = j * step;
          double c = cos[k], s = inverse ? sin[k] : -sin[k];
          double x = c * r[b] - s * v[b], y = s * r[b] + c * v[b];
          r[b] = r[a] - x;
          v[b] = v[a] - y;
          r[a] += x;
          v[a] += y;
        }
    }
    if (inverse)
      for (int i = 0; i < N; i++) {
        r[i] /= N;
        v[i] /= N;
      }
  }

  static double eqDb(double f, int bass, int mid, int treble) {
    double low = 1 / (1 + Math.pow(f / 250, 2)), high = 1 / (1 + Math.pow(2500 / f, 2));
    return bass * low + treble * high + mid * (1 - low - high);
  }

  private void refreshCurve() {
    int lo = settings.band ? settings.lower : 0, hi = settings.band ? settings.upper : 0;
    int bass = settings.bass, mid = settings.mid, treble = settings.treble;
    if (bass == oldBass && mid == oldMid && treble == oldTreble && lo == oldLower && hi == oldUpper)
      return;
    oldBass = bass;
    oldMid = mid;
    oldTreble = treble;
    oldLower = lo;
    oldUpper = hi;
    for (int i = 0; i < B; i++) {
      double f = Math.max(0.01, (double) i * RATE / N);
      curve[i] = Math.pow(10, eqDb(f, bass, mid, treble) / 20);
      if (lo > 0) curve[i] /= Math.sqrt((1 + Math.pow(lo / f, 4)) * (1 + Math.pow(f / hi, 4)));
    }
  }

  void process(short[] block) {
    System.arraycopy(history, H, history, 0, N - H);
    for (int i = 0; i < H; i++) {
      history[N - H + i] = block[i] / 32768.0;
      raw[i] = (float) history[i];
    }
    for (int i = 0; i < N; i++) re[i] = history[i] * window[i];
    Arrays.fill(im, 0);
    fft(re, im, false);
    refreshCurve();
    if (learnRequested) {
      learnRequested = false;
      Arrays.fill(sum, 0);
      Arrays.fill(meanLearn, 0);
      Arrays.fill(moment, 0);
      learningFrames = Math.max(1, (int) Math.ceil(settings.learnMs * .001 * RATE / H));
      remaining = learningFrames;
      // The current FFT still contains older audio until a full window has arrived.
      learningWarmup = overlaps - 1;
    }
    boolean learning = remaining > 0 && learningWarmup == 0;
    if (learningWarmup > 0) learningWarmup--;
    double strength = settings.subtract && profiled ? settings.amount / 100.0 : 0;
    double memory = Math.exp(-1000.0 * H / (RATE * Math.max(.1, settings.memoryMs)));
    double follow = 1 - Math.exp(-H / (double) (RATE * settings.trackSeconds));
    double floor = Math.pow(10, -settings.depth / 20.0);
    double opening = 1 - Math.exp(-1000.0 * H / (RATE * Math.max(0.1, settings.openMs)));
    double closing = 1 - Math.exp(-1000.0 * H / (RATE * Math.max(0.1, settings.closeMs)));
    for (int i = 0; i < B; i++) {
      double mag = Math.sqrt(re[i] * re[i] + im[i] * im[i]);
      if (learning) {
        sum[i] += mag * mag;
        double db = 20 * Math.log10(Math.max(1e-12, mag)), delta = db - meanLearn[i];
        meanLearn[i] += delta / (learningFrames - remaining + 1);
        moment[i] += delta * (db - meanLearn[i]);
      }
      double power = mag * mag;
      double base = noise[i] * noise[i];
      if (!settings.trackNoise || tracked[i] <= 0) tracked[i] = base;
      else if (profiled && !learning && power < 2.5 * tracked[i])
        tracked[i] =
            Math.max(.5 * base, Math.min(2 * base, tracked[i] + follow * (power - tracked[i])));
      if (strength <= 0) mask[i] = 1;
      else if (settings.method == 2) {
        double drift = 10 * Math.log10(Math.max(1e-20, tracked[i]) / Math.max(1e-20, base));
        double threshold =
            meanDb[i]
                + Math.max(1, stdDb[i]) * settings.thresholdTenths * .1
                + 20 * Math.log10(strength)
                + drift;
        double t =
            Math.max(
                0,
                Math.min(1, (20 * Math.log10(Math.max(1e-12, mag)) - threshold) / settings.kneeDb));
        mask[i] = floor + (1 - floor) * t * t * (3 - 2 * t);
      } else if (settings.method == 1)
        mask[i] = Math.max(floor, 1 - strength * Math.sqrt(tracked[i]) / Math.max(1e-12, mag));
      else {
        double variance = Math.max(1e-20, strength * strength * tracked[i]);
        double posterior = power / variance, instant = Math.max(0, posterior - 1);
        double prior = priorPower[i] / variance;
        double a = memory;
        if (settings.protectOnsets && instant > 4 * (1 + prior)) a = Math.min(a, .15);
        double xi = a * prior + (1 - a) * instant;
        mask[i] = Math.max(floor, xi / (1 + xi));
      }
      priorPower[i] = power * mask[i] * mask[i];
    }
    int radius = settings.smoothBins;
    for (int i = 0; i < B; i++) {
      double g = mask[i];
      if (strength > 0 && radius > 0) {
        // Weight neighbours with similar magnitude ratios. This avoids filling a deep tonal notch
        // with adjacent pass bins, while softening random isolated suppression decisions.
        double total = g, weight = 1;
        for (int j = Math.max(0, i - radius); j <= Math.min(B - 1, i + radius); j++)
          if (j != i) {
            double delta = mask[j] - g, w = 1 / ((1 + Math.abs(i - j)) * (1 + 64 * delta * delta));
            total += mask[j] * w;
            weight += w;
          }
        g = total / weight;
      }
      smoothed[i] += (g - smoothed[i]) * (g > smoothed[i] ? opening : closing);
      double scale = curve[i] * smoothed[i];
      re[i] *= scale;
      im[i] *= scale;
      if (i > 0 && i < N / 2) {
        re[N - i] = re[i];
        im[N - i] = -im[i];
      }
    }
    if (learning && --remaining == 0) {
      for (int i = 0; i < B; i++) {
        noise[i] = Math.sqrt(sum[i] / learningFrames);
        meanDb[i] = meanLearn[i];
        stdDb[i] = Math.sqrt(Math.max(0, moment[i] / learningFrames));
      }
      Arrays.fill(tracked, 0);
      profiled = true;
    }
    fft(re, im, true);
    for (int i = 0; i < N; i++)
      overlap[i] += re[i] * window[i] / (overlaps == 2 ? 1 : overlaps * .375);
    biquads.configure(settings);
    for (int i = 0; i < H; i++) overlap[i] = biquads.apply(overlap[i]);
    double power = 0;
    for (int i = 0; i < H; i++) power += overlap[i] * overlap[i];
    double target = settings.gate && power / H < Math.pow(10, settings.threshold / 10.0) ? 0 : 1;
    double
        slew =
            1
                - Math.exp(
                    -1000.0
                        / (RATE
                            * (target > gateGain ? settings.gateAttack : settings.gateRelease))),
        gain = Math.pow(10, settings.gain / 20.0);
    for (int i = 0; i < H; i++) {
      gateGain += (target - gateGain) * slew;
      amplifier += (gain - amplifier) * .004;
      out[i] = (float) Math.max(-1, Math.min(32767.0 / 32768, overlap[i] * amplifier * gateGain));
    }
    System.arraycopy(overlap, H, overlap, 0, N - H);
    Arrays.fill(overlap, N - H, N, 0);
  }
}
