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
    volatile boolean viewWave, spectralGate, compress, stereoFilter, fir;
    volatile boolean analysisIn = true, analysisOut = true, lockHz, requestFocus = true;
    volatile int gateFloor = -80, ratio100 = 200, startupDelay, analysisFloor = -90;
    volatile int graphLow = -100, graphHigh = 0, eqLow = -24, eqHigh = 24;
    volatile SpectralCurve eq, manualNoise;
    volatile SpectralCurve gateCurve = SpectralCurve.flat(-60), compCurve = SpectralCurve.flat(-24);

    SpectralCurve equalizer() {
      SpectralCurve current = eq;
      if (current != null) return current;
      float[] values = new float[SpectralCurve.EQ_HZ.length];
      for (int i = 0; i < values.length; i++)
        values[i] = (float) eqDb(SpectralCurve.EQ_HZ[i], bass, mid, treble);
      return SpectralCurve.eq(values);
    }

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
  private int learningWarmup, learnedCount, snapshotHop;
  volatile boolean continuous, clearRequested;
  private boolean collecting;
  volatile SpectralCurve measured, effective;
  int profileRevision;
  final double reference;
  private final double[] noiseBins, gateLevels, compLevels, gains;
  private SpectralCurve oldEq, oldNoise, oldGate, oldComp;
  private final FirBank firBank;
  private final double[] rightHistory, rightReal, rightImag;
  private final double[] dynamics;
  private final boolean stereo;

  void publishProfile() {
    float[] values = new float[B];
    for (int k = 0; k < B; k++) values[k] = (float) binDb(noise[k], k);
    measured = new SpectralCurve(-120, values, new float[0], new float[0], 0, false);
  }

  private double reference(int k) {
    return k == 0 || k == B - 1 ? 2 * reference : reference;
  }

  double binDb(double mag, int k) {
    return 20 * Math.log10(Math.max(1e-9, mag / reference(k)));
  }

  private static double amplitude(double db) {
    return Math.pow(10, Math.max(-180, Math.min(48, db)) / 20);
  }

  private void cacheLevels(SpectralCurve c, double[] bins) {
    for (int k = 0; k < B; k++) bins[k] = reference(k) * amplitude(c.at((double) k * RATE / N));
  }

  private void updateSpectralCurves() {
    SpectralCurve noise = settings.manualNoise,
        gate = settings.gateCurve,
        comp = settings.compCurve;
    if (noise != oldNoise) {
      if (noise != null) cacheLevels(noise, noiseBins);
      Arrays.fill(tracked, 0);
      oldNoise = noise;
    }
    if (settings.spectralGate && oldGate != gate) {
      cacheLevels(gate, gateLevels);
      oldGate = gate;
    }
    if (settings.compress && oldComp != comp) {
      cacheLevels(comp, compLevels);
      oldComp = comp;
    }
  }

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
    noiseBins = new double[B];
    gateLevels = new double[B];
    compLevels = new double[B];
    gains = new double[B];
    dynamics = new double[B];
    Arrays.fill(dynamics, 1);
    stereo = s.stereoFilter;
    rightHistory = stereo ? new double[N] : null;
    rightReal = stereo ? new double[N] : null;
    rightImag = stereo ? new double[N] : null;
    firBank = s.fir ? new FirBank(this) : null;
    double windowSum = 0;
    reversal = new int[N];
    for (int i = 0; i < N; i++) {
      window[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / N);
      if (overlaps == 2) window[i] = Math.sqrt(window[i]);
      windowSum += window[i];
      reversal[i] = Integer.reverse(i) >>> (32 - Integer.numberOfTrailingZeros(N));
      if (i < N / 2) {
        cos[i] = Math.cos(2 * Math.PI * i / N);
        sin[i] = Math.sin(2 * Math.PI * i / N);
      }
    }
    reference = windowSum / 2;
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
    SpectralCurve eq = settings.eq;
    if (eq == oldEq
        && bass == oldBass
        && mid == oldMid
        && treble == oldTreble
        && lo == oldLower
        && hi == oldUpper) return;
    oldEq = eq;
    oldBass = bass;
    oldMid = mid;
    oldTreble = treble;
    oldLower = lo;
    oldUpper = hi;
    for (int i = 0; i < B; i++) {
      double f = Math.max(0.01, (double) i * RATE / N);
      curve[i] = amplitude(eq == null ? eqDb(f, bass, mid, treble) : eq.at(f));
      if (lo > 0) curve[i] /= Math.sqrt((1 + Math.pow(lo / f, 4)) * (1 + Math.pow(f / hi, 4)));
    }
  }

  void process(short[] block) {
    process(block, null);
  }

  void process(short[] block, short[] right) {
    if (stereo) {
      System.arraycopy(rightHistory, H, rightHistory, 0, N - H);
      for (int i = 0; i < H; i++) rightHistory[N - H + i] = right == null ? 0 : right[i] / 32768.;
      for (int i = 0; i < N; i++) rightReal[i] = rightHistory[i] * window[i];
      Arrays.fill(rightImag, 0);
      fft(rightReal, rightImag, false);
    }
    System.arraycopy(history, H, history, 0, N - H);
    for (int i = 0; i < H; i++) {
      history[N - H + i] = block[i] / 32768.0;
      raw[i] = (float) history[i];
    }
    for (int i = 0; i < N; i++) re[i] = history[i] * window[i];
    Arrays.fill(im, 0);
    fft(re, im, false);
    refreshCurve();
    updateSpectralCurves();
    if (clearRequested) {
      clearRequested = false;
      remaining = 0;
      continuous = false;
      collecting = false;
      learnRequested = false;
      profiled = false;
      measured = null;
      effective = null;
      Arrays.fill(noise, 0);
      Arrays.fill(tracked, 0);
      profileRevision++;
    }
    if (learnRequested || continuous && !collecting) {
      learnRequested = false;
      Arrays.fill(sum, 0);
      Arrays.fill(meanLearn, 0);
      Arrays.fill(moment, 0);
      learningFrames = Math.max(1, (int) Math.ceil(settings.learnMs * .001 * RATE / H));
      remaining = learningFrames;
      learnedCount = 0;
      collecting = continuous;
      // The current FFT still contains older audio until a full window has arrived.
      learningWarmup = overlaps - 1;
    }
    boolean learning = remaining > 0 && learningWarmup == 0;
    if (learningWarmup > 0) learningWarmup--;
    boolean freezing = collecting && !continuous;
    if (learning) learnedCount++;
    boolean manual = oldNoise != null;
    double strength = settings.subtract && (profiled || manual) ? settings.amount / 100.0 : 0;
    double memory = Math.exp(-1000.0 * H / (RATE * Math.max(.1, settings.memoryMs)));
    double follow = 1 - Math.exp(-H / (double) (RATE * settings.trackSeconds));
    double floor = Math.pow(10, -settings.depth / 20.0);
    double opening = 1 - Math.exp(-1000.0 * H / (RATE * Math.max(0.1, settings.openMs)));
    double closing = 1 - Math.exp(-1000.0 * H / (RATE * Math.max(0.1, settings.closeMs)));
    boolean gate = settings.spectralGate, compress = settings.compress;
    double gateFloor = amplitude(settings.gateFloor),
        exponent = 100. / Math.max(10, settings.ratio100) - 1;
    for (int i = 0; i < B; i++) {
      double mag = Math.sqrt(re[i] * re[i] + im[i] * im[i]);
      if (learning) {
        sum[i] += mag * mag;
        double db = 20 * Math.log10(Math.max(1e-12, mag)), delta = db - meanLearn[i];
        meanLearn[i] += delta / learnedCount;
        moment[i] += delta * (db - meanLearn[i]);
      }
      double power = mag * mag;
      double rms = manual ? noiseBins[i] : noise[i];
      double base = rms * rms;
      if (!settings.trackNoise || tracked[i] <= 0) tracked[i] = base;
      else if ((profiled || manual) && !learning && power < 2.5 * tracked[i])
        tracked[i] =
            Math.max(.5 * base, Math.min(2 * base, tracked[i] + follow * (power - tracked[i])));
      if (strength <= 0) mask[i] = 1;
      else if (settings.method == 2) {
        double drift = 10 * Math.log10(Math.max(1e-20, tracked[i]) / Math.max(1e-20, base));
        double threshold =
            (manual
                    ? (profiled && noise[i] > 1e-12
                        ? meanDb[i] + 20 * Math.log10(Math.max(1e-12, rms) / noise[i])
                        : 20 * Math.log10(Math.max(1e-12, rms)))
                    : meanDb[i])
                + (profiled ? Math.max(1, stdDb[i]) : 1) * settings.thresholdTenths * .1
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
      double targetGain = gate && mag < gateLevels[i] ? gateFloor : 1;
      if (compress && mag > compLevels[i])
        targetGain *= Math.min(16, Math.pow(mag / compLevels[i], exponent));
      dynamics[i] += (targetGain - dynamics[i]) * (targetGain > dynamics[i] ? opening : closing);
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
      double scale = curve[i] * smoothed[i] * dynamics[i];
      if (stereo) scale *= Math.hypot(rightReal[i], rightImag[i]) / reference(i);
      gains[i] = scale;
      re[i] *= scale;
      im[i] *= scale;
      if (i > 0 && i < N / 2) {
        re[N - i] = re[i];
        im[N - i] = -im[i];
      }
    }
    boolean preview = collecting && learning && learnedCount % Math.max(1, RATE / (8 * H)) == 0;
    boolean finished = learning && (!collecting && --remaining == 0 || freezing);
    if (finished || preview) {
      for (int i = 0; i < B; i++) {
        noise[i] = Math.sqrt(sum[i] / learnedCount);
        meanDb[i] = meanLearn[i];
        stdDb[i] = Math.sqrt(Math.max(0, moment[i] / learnedCount));
      }
      Arrays.fill(tracked, 0);
      profiled = true;
      publishProfile();
      if (finished) {
        remaining = 0;
        collecting = false;
        profileRevision++;
      }
    }
    if (++snapshotHop >= Math.max(1, RATE / (8 * H))) {
      snapshotHop = 0;
      if (settings.trackNoise && strength > 0) {
        float[] db = new float[B];
        for (int i = 0; i < B; i++) db[i] = (float) binDb(Math.sqrt(tracked[i]), i);
        effective = new SpectralCurve(-120, db, new float[0], new float[0], 0, false);
      } else effective = null;
    }
    if (firBank != null) firBank.apply(gains, block, overlap);
    else {
      fft(re, im, true);
      for (int i = 0; i < N; i++)
        overlap[i] += re[i] * window[i] / (overlaps == 2 ? 1 : overlaps * .375);
    }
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
