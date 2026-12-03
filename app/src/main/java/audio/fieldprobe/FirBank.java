package audio.fieldprobe;

import java.util.Arrays;

/**
 * Linear convolution of one hop with a windowed, zero-phase FIR designed from the current bin
 * gains.
 */
final class FirBank {
  private final Processor dsp;
  private final double[] real, imag, blockR, blockI, tail, delay, taper;
  private final int radius, extra;
  private int cursor;

  FirBank(Processor dsp) {
    this.dsp = dsp;
    int n = dsp.N;
    radius = (n - dsp.H) / 2;
    extra = n - dsp.H - radius;
    real = new double[n];
    imag = new double[n];
    blockR = new double[n];
    blockI = new double[n];
    tail = new double[n];
    delay = new double[extra];
    taper = new double[radius + 1];
    for (int i = 0; i <= radius; i++) taper[i] = .5 + .5 * Math.cos(Math.PI * i / radius);
  }

  void apply(double[] gains, short[] input, double[] output) {
    int n = dsp.N, h = dsp.H;
    for (int k = 0; k < n; k++) real[k] = gains[Math.min(k, n - k)];
    Arrays.fill(imag, 0);
    dsp.fft(real, imag, true);
    Arrays.fill(blockR, 0);
    Arrays.fill(blockI, 0);
    for (int k = -radius; k <= radius; k++)
      blockR[k + radius] = real[(k + n) % n] * taper[Math.abs(k)];
    dsp.fft(blockR, blockI, false);
    Arrays.fill(real, 0);
    Arrays.fill(imag, 0);
    for (int i = 0; i < h; i++) real[i] = input[i] / 32768.;
    dsp.fft(real, imag, false);
    for (int i = 0; i < n; i++) {
      double a = real[i], b = imag[i];
      real[i] = a * blockR[i] - b * blockI[i];
      imag[i] = a * blockI[i] + b * blockR[i];
    }
    dsp.fft(real, imag, true);
    for (int i = 0; i < n; i++) tail[i] += real[i];
    for (int i = 0; i < h; i++) {
      output[i] = delay[cursor];
      delay[cursor] = tail[i];
      cursor = (cursor + 1) % extra;
    }
    System.arraycopy(tail, h, tail, 0, n - h);
    Arrays.fill(tail, n - h, n, 0);
  }
}
