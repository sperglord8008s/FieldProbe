package audio.fieldprobe;

import java.io.*;
import java.util.*;

/**
 * Immutable dB curve. A measured, uniformly spaced FFT can underlie editable log-frequency offsets.
 */
final class SpectralCurve {
  static final int NYQUIST = 24000;
  static final float[] EQ_HZ = {31.5f, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
  final float neutral, shift;
  final float[] base, hz, offsets;
  final boolean smooth;

  SpectralCurve(
      float neutral, float[] base, float[] hz, float[] offsets, float shift, boolean smooth) {
    this.neutral = neutral;
    this.base = base;
    this.hz = hz;
    this.offsets = offsets;
    this.shift = shift;
    this.smooth = smooth;
  }

  static SpectralCurve flat(float value) {
    return new SpectralCurve(value, new float[0], new float[0], new float[0], 0, false);
  }

  static SpectralCurve eq(float... levels) {
    return new SpectralCurve(0, new float[0], EQ_HZ, levels.clone(), 0, true);
  }

  double baseline(double f) {
    if (base.length == 0) return neutral;
    double k = Math.max(0, Math.min(base.length - 1, f * (base.length - 1) / NYQUIST));
    int i = (int) k;
    return base[i] + (base[Math.min(base.length - 1, i + 1)] - base[i]) * (k - i);
  }

  double at(double f) {
    double value = baseline(f) + shift;
    int n = hz.length;
    if (n == 0) return value;
    int i = Arrays.binarySearch(hz, (float) f);
    if (i >= 0) return value + offsets[i];
    i = -1 - i;
    if (i == 0 || i == n) return value + offsets[i == 0 ? 0 : n - 1];
    double t = Math.log(f / hz[i - 1]) / Math.log(hz[i] / hz[i - 1]);
    if (smooth) t = t * t * (3 - 2 * t);
    return value + offsets[i - 1] + (offsets[i] - offsets[i - 1]) * t;
  }

  SpectralCurve interpolated(boolean smooth) {
    return new SpectralCurve(neutral, base, hz, offsets, shift, smooth);
  }

  SpectralCurve shifted(float db) {
    return new SpectralCurve(
        neutral, base, hz, offsets, Math.max(-160, Math.min(160, shift + db)), smooth);
  }

  SpectralCurve without(float from, float to) {
    int start = 0, end;
    while (start < hz.length && hz[start] < from) start++;
    end = start;
    while (end < hz.length && hz[end] <= to) end++;
    if (end == start) return this;
    float[] f = Arrays.copyOf(hz, hz.length - end + start);
    float[] v = Arrays.copyOf(offsets, f.length);
    System.arraycopy(hz, end, f, start, hz.length - end);
    System.arraycopy(offsets, end, v, start, hz.length - end);
    return new SpectralCurve(neutral, base, f, v, shift, smooth);
  }

  SpectralCurve point(float f, float db) {
    f = Math.max(1, Math.min(NYQUIST, f));
    int i = Arrays.binarySearch(hz, f);
    int count = i < 0 ? hz.length + 1 : hz.length;
    float[] x = Arrays.copyOf(hz, count), y = Arrays.copyOf(offsets, count);
    if (i < 0) {
      i = -1 - i;
      System.arraycopy(hz, i, x, i + 1, hz.length - i);
      System.arraycopy(offsets, i, y, i + 1, hz.length - i);
    }
    x[i] = f;
    y[i] = (float) (db - baseline(f) - shift);
    return new SpectralCurve(neutral, base, x, y, shift, smooth);
  }

  byte[] bytes() throws IOException {
    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    DataOutputStream d = new DataOutputStream(buffer);
    d.writeInt(1);
    d.writeFloat(neutral);
    d.writeFloat(shift);
    d.writeBoolean(smooth);
    for (float[] a : new float[][] {base, hz, offsets}) {
      d.writeInt(a.length);
      for (float v : a) d.writeFloat(v);
    }
    return buffer.toByteArray();
  }

  static SpectralCurve read(byte[] data) throws IOException {
    DataInputStream d = new DataInputStream(new ByteArrayInputStream(data));
    if (d.readInt() != 1) throw new IOException("Unknown curve format");
    float zero = d.readFloat(), shift = d.readFloat();
    boolean smooth = d.readBoolean();
    float[][] a = new float[3][];
    for (int k = 0; k < 3; k++) {
      int n = d.readInt();
      if (n < 0 || n > d.available() / 4) throw new IOException("Incomplete curve");
      a[k] = new float[n];
      for (int i = 0; i < n; i++) {
        a[k][i] = d.readFloat();
        if (!Float.isFinite(a[k][i])) throw new IOException("Invalid curve");
      }
    }
    if (!Float.isFinite(zero)
        || !Float.isFinite(shift)
        || a[1].length != a[2].length
        || d.available() != 0) throw new IOException("Invalid points");
    for (int i = 0; i < a[1].length; i++)
      if (a[1][i] < 1 || a[1][i] > NYQUIST || i > 0 && a[1][i] <= a[1][i - 1])
        throw new IOException("Invalid frequency");
    return new SpectralCurve(zero, a[0], a[1], a[2], shift, smooth);
  }
}
