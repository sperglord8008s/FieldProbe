package audio.fieldprobe;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Arrays;

final class Scope {
  private static final int ROWS = 256, COLS = 384, POINTS = 256;
  private final Bitmap[] maps = new Bitmap[2];
  private final float[][] hist = new float[2][24576], peaks = new float[2][2 * POINTS];
  private final int[] palette = new int[256], column = new int[ROWS], bins = new int[ROWS + 1];
  private double[] r, v, window;
  private int n, oldWindow = -1, oldPalette = -1, oldRange = -1, oldHistory = -1, lo, hi;
  private boolean oldLog;
  private double reference;
  private long lastPaint, lastPacket, drawColumn;
  private float autoFps = 45;
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  final Panel before, after;
  final Equalizer eq;
  final Processor.Settings settings;
  private final float[][] spectrum = new float[2][ROWS];
  boolean waveform;
  private float cursor = 1;
  private final float density;
  private static final int GOLD = 0xffffc53f,
      GRID = 0xff2c373c,
      TYPE = 0xffb7c0c2,
      CORAL = 0xffff806b;
  private static final int[] HZ = {100, 1000, 10000};
  private int head;
  private float waveformRange = 1;

  Scope(Context c, Processor.Settings settings) {
    this.settings = settings;
    density = c.getResources().getDisplayMetrics().density;
    before = new Panel(c, 0);
    after = new Panel(c, 1);
    eq = new Equalizer(c);
    for (int j = 0; j < 2; j++) maps[j] = Bitmap.createBitmap(COLS, ROWS, Bitmap.Config.ARGB_8888);
    reset();
  }

  synchronized void configure(Processor dsp) {
    n = dsp.N;
    r = new double[n];
    v = new double[n];
    window = new double[n];
    oldWindow = -1;
    oldRange = -1;
    lastPaint = lastPacket = drawColumn = 0;
    autoFps = 45;
    updateMapping();
    reset();
  }

  private void updateMapping() {
    if (oldWindow != settings.viewWindow) {
      reference = 0;
      oldWindow = settings.viewWindow;
      for (int i = 0; i < n; i++) {
        double a = 2 * Math.PI * i / n;
        window[i] =
            oldWindow == 0
                ? .5 - .5 * Math.cos(a)
                : oldWindow == 1
                    ? .54 - .46 * Math.cos(a)
                    : .42 - .5 * Math.cos(a) + .08 * Math.cos(2 * a);
        reference += window[i] / 2;
      }
    }
    if (oldPalette != settings.palette) {
      oldPalette = settings.palette;
      makePalette();
    }
    if (lo == settings.minHz
        && hi == settings.maxHz
        && oldLog == settings.logFreq
        && oldRange == settings.dbRange
        && oldHistory == settings.historySec
        && drawnPalette == oldPalette) return;
    lo = settings.minHz;
    hi = Math.max(lo + 1, settings.maxHz);
    oldLog = settings.logFreq;
    oldRange = settings.dbRange;
    oldHistory = settings.historySec;
    drawnPalette = oldPalette;
    for (int i = 0; i <= ROWS; i++) {
      double frac = i / (double) ROWS,
          f = oldLog ? lo * Math.pow(hi / (double) lo, frac) : lo + (hi - lo) * frac;
      bins[i] = Math.min(n / 2, (int) Math.round(f * n / Processor.RATE));
    }
    for (Bitmap map : maps) map.eraseColor(palette[0]);
    head = 0;
    drawColumn = lastPacket * COLS / ((long) Processor.RATE * settings.historySec);
  }

  private int drawnPalette = -1;

  private void makePalette() {
    int[] stops = {0xff081418, 0xff06363c, 0xff224063, 0xff765794, 0xffcf76c1, 0xffffc889};
    if (oldPalette == 1)
      stops = new int[] {0xff081014, 0xff0d3651, 0xff177f91, 0xffaacc7a, 0xfffff3bb};
    if (oldPalette == 2) stops = new int[] {0xff050505, 0xfff5f5f5};
    for (int i = 0; i < 256; i++) {
      double x = i / 255.0 * (stops.length - 1);
      int k = Math.min((int) x, stops.length - 2);
      int a = stops[k], b = stops[k + 1];
      double t = x - k;
      palette[i] =
          Color.rgb(
              (int) (Color.red(a) * (1 - t) + Color.red(b) * t),
              (int) (Color.green(a) * (1 - t) + Color.green(b) * t),
              (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t));
    }
  }

  synchronized void reset() {
    head = 0;
    waveformRange = 1;
    for (int j = 0; j < 2; j++) {
      maps[j].eraseColor(palette[0]);
      Arrays.fill(hist[j], 0);
      Arrays.fill(spectrum[j], -settings.dbRange);
      Arrays.fill(peaks[j], 0);
    }
    redraw();
  }

  synchronized void accept(Processor dsp, float[] raw, float[] out, long clock, boolean behind) {
    updateMapping();
    boolean gap = lastPacket != 0 && clock - lastPacket != dsp.H;
    lastPacket = clock;
    if (gap) {
      for (Bitmap map : maps) map.eraseColor(palette[0]);
      head = 0;
      drawColumn = clock * COLS / ((long) Processor.RATE * settings.historySec);
    }
    if (settings.updateHz == 0) autoFps = Math.max(8, Math.min(60, autoFps + (behind ? -3 : .06f)));
    double fps = settings.updateHz == 0 ? autoFps : settings.updateHz;
    boolean draw = clock - lastPaint >= Processor.RATE / fps;
    long nextColumn = clock * COLS / ((long) Processor.RATE * settings.historySec);
    int advance = (int) Math.min(COLS, Math.max(0, nextColumn - drawColumn));
    int samples =
        Math.max(POINTS, Math.min(hist[0].length, (int) (settings.waveMs * .001 * Processor.RATE)));
    for (int j = 0; j < 2; j++) {
      float[] h = hist[j], hop = j == 0 ? raw : out;
      if (gap) Arrays.fill(h, 0);
      System.arraycopy(h, dsp.H, h, 0, h.length - dsp.H);
      System.arraycopy(hop, 0, h, h.length - dsp.H, dsp.H);
      if (!draw) continue;
      for (int i = 0; i < n; i++) r[i] = h[h.length - n + i] * window[i];
      Arrays.fill(v, 0);
      dsp.fft(r, v, false);
      for (int y = 0; y < ROWS; y++) {
        double power = 1e-20;
        for (int k = bins[y]; k <= Math.max(bins[y], bins[y + 1] - 1); k++)
          power = Math.max(power, r[k] * r[k] + v[k] * v[k]);
        double db = 10 * Math.log10(power / (reference * reference));
        spectrum[j][y] = (float) Math.max(-settings.dbRange, Math.min(0, db));
        column[ROWS - 1 - y] =
            palette[(int) Math.max(0, Math.min(255, (db / settings.dbRange + 1) * 255))];
      }
      for (int dx = 0; dx < advance; dx++)
        maps[j].setPixels(column, 0, 1, (head + dx) % COLS, 0, 1, ROWS);
      for (int x = 0; x < POINTS; x++) {
        float low = 1, high = -1;
        for (int k = x * samples / POINTS; k < (x + 1) * samples / POINTS; k++) {
          float value = h[h.length - samples + k];
          low = Math.min(low, value);
          high = Math.max(high, value);
        }
        peaks[j][2 * x] = low;
        peaks[j][2 * x + 1] = high;
      }
    }
    if (draw) {
      float peak = .001f;
      for (float[] channel : peaks)
        for (float sample : channel) peak = Math.max(peak, Math.abs(sample));
      waveformRange =
          settings.autoWave
              ? Math.max(peak, waveformRange * .94f)
              : (float) Math.pow(10, -settings.waveDb / 20.);
      lastPaint = clock;
      drawColumn = nextColumn;
      head = (head + advance) % COLS;
      redraw();
    }
  }

  void redraw() {
    before.postInvalidateOnAnimation();
    after.postInvalidateOnAnimation();
    if (eq.isShown()) eq.postInvalidateOnAnimation();
  }

  private float dp(float n) {
    return n * density;
  }

  private float shown(double f) {
    double low = settings.minHz, high = Math.max(low + 1, settings.maxHz);
    return (float)
        (settings.logFreq ? Math.log(f / low) / Math.log(high / low) : (f - low) / (high - low));
  }

  private float unit(double hz) {
    return (float) (Math.log(hz / 20) / Math.log(1200));
  }

  private void word(Canvas c, String text, float x, float y, int color, float size) {
    p.setColor(color);
    p.setTextSize(dp(size));
    c.drawText(text, x, y, p);
  }

  private void grid(Canvas c, float x, float y, float w, float h, int divisions) {
    p.setColor(GRID);
    p.setStrokeWidth(1);
    for (int i = 0; i <= divisions; i++)
      c.drawLine(x, y + h * i / divisions, x + w, y + h * i / divisions, p);
    for (int i = 0; i <= 6; i++) c.drawLine(x + w * i / 6, y, x + w * i / 6, y + h, p);
  }

  private void trace(Canvas c, int j, float l, float t, float w, float h, int color) {
    p.setColor(color);
    p.setStrokeWidth(dp(1.1f));
    for (int i = 1; i < ROWS; i++)
      c.drawLine(
          l + w * (i - 1) / (ROWS - 1),
          t - h * spectrum[j][i - 1] / settings.dbRange,
          l + w * i / (ROWS - 1),
          t - h * spectrum[j][i] / settings.dbRange,
          p);
    p.setStrokeWidth(1);
  }

  final class Panel extends View {
    final int channel;

    Panel(Context c, int j) {
      super(c);
      channel = j;
      setContentDescription((j == 0 ? "Before" : "After") + " filter trace and waterfall");
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
      if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN
          || e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) {
        float l = dp(34);
        cursor = Math.max(0, Math.min(1, (e.getX() - l) / Math.max(1, getWidth() - l - dp(5))));
        redraw();
        return true;
      }
      if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
        performClick();
        return true;
      }
      return false;
    }

    @Override
    public boolean performClick() {
      return super.performClick();
    }

    @Override
    protected void onDraw(Canvas c) {
      synchronized (Scope.this) {
        float l = dp(34), w = getWidth() - l - dp(5), avail = getHeight() - dp(30);
        if (avail < dp(15) || w <= 0) return;
        float chart = avail * .33f, fall = avail - chart;
        float lineTop = channel == 0 ? dp(2) : fall + dp(17),
            waterTop = channel == 0 ? chart + dp(17) : dp(2);
        grid(c, l, lineTop, w, chart, 2);
        if (waveform) {
          p.setColor(GOLD);
          float center = lineTop + chart / 2, scale = chart / (2 * waveformRange);
          c.save();
          c.clipRect(l, lineTop, l + w, lineTop + chart);
          for (int i = 0; i < POINTS; i++) {
            float x = l + w * i / (POINTS - 1);
            c.drawLine(
                x,
                center - scale * peaks[channel][2 * i + 1] - .5f,
                x,
                center - scale * peaks[channel][2 * i] + .5f,
                p);
          }
          c.restore();
          word(c, "0", dp(18), center + dp(3), TYPE, 9);
          word(c, settings.waveMs + " ms", l, lineTop + chart + dp(10), TYPE, 9);
          word(
              c,
              "±" + Math.round(100 * waveformRange * 10) / 10f + "% FS",
              l + w - dp(52),
              lineTop + chart + dp(10),
              TYPE,
              9);
        } else {
          trace(c, channel, l, lineTop, w, chart, GOLD);
          word(c, "0", dp(19), lineTop + dp(7), TYPE, 9);
          word(c, "−" + settings.dbRange, dp(4), lineTop + chart, TYPE, 9);
          int[] freq = {60, 250, 1000, 4000, 16000};
          for (int f : freq)
            if (shown(f) >= 0 && shown(f) <= 1)
              word(
                  c,
                  f < 1000 ? f + " Hz" : f / 1000 + "k",
                  l + w * shown(f) - dp(9),
                  lineTop + chart + dp(10),
                  TYPE,
                  9);
        }
        p.setColor(-1);
        p.setFilterBitmap(true);
        float split = l + (COLS - head) * w / COLS;
        c.drawBitmap(
            maps[channel],
            new Rect(head, 0, COLS, ROWS),
            new RectF(l, waterTop, split, waterTop + fall),
            p);
        if (head > 0)
          c.drawBitmap(
              maps[channel],
              new Rect(0, 0, head, ROWS),
              new RectF(split, waterTop, l + w, waterTop + fall),
              p);
        for (int f : HZ)
          if (shown(f) >= 0 && shown(f) <= 1)
            word(
                c,
                f == 100 ? "100" : f == 1000 ? "1k" : "10k",
                dp(6),
                waterTop + fall * (1 - shown(f)) + dp(3),
                TYPE,
                9);
        p.setColor(0x998da9ad);
        float cx = l + w * cursor;
        c.drawLine(cx, waterTop, cx, waterTop + fall, p);
        for (int i = 0; i < 5; i++)
          word(
              c,
              (i == 4 ? "0" : "−" + (settings.historySec * (4 - i) / 4f)) + " s",
              l + w * i / 4 - dp(i == 4 ? 12 : 5),
              waterTop + fall + dp(10),
              TYPE,
              9);
      }
    }
  }

  final class Equalizer extends View {
    private int band;

    Equalizer(Context c) {
      super(c);
      setContentDescription("Three band EQ. Drag a handle vertically or use Filters for sliders.");
    }

    private int gain(int b) {
      return b == 0 ? settings.bass : b == 1 ? settings.mid : settings.treble;
    }

    private final int[] anchors = {60, 800, 10000};

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
      float left = dp(32), w = getWidth() - left - dp(8), top = dp(6), h = getHeight() - dp(22);
      if (h <= 0 || w <= 0) return false;
      int action = e.getActionMasked();
      if (action == android.view.MotionEvent.ACTION_DOWN) {
        float dist = Float.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
          float d = Math.abs(e.getX() - left - w * unit(anchors[i]));
          if (d < dist) {
            dist = d;
            band = i;
          }
        }
        getParent().requestDisallowInterceptTouchEvent(true);
      } else if (action == android.view.MotionEvent.ACTION_UP
          || action == android.view.MotionEvent.ACTION_CANCEL) {
        getParent().requestDisallowInterceptTouchEvent(false);
        if (action == android.view.MotionEvent.ACTION_UP) performClick();
        return true;
      } else if (action != android.view.MotionEvent.ACTION_MOVE) return false;
      int value = Math.max(-15, Math.min(15, Math.round(18 - 36 * (e.getY() - top) / h)));
      if (band == 0) settings.bass = value;
      else if (band == 1) settings.mid = value;
      else settings.treble = value;
      invalidate();
      return true;
    }

    @Override
    public boolean performClick() {
      return super.performClick();
    }

    @Override
    protected void onDraw(Canvas c) {
      synchronized (Scope.this) {
        float x = dp(32), y = dp(6), w = getWidth() - x - dp(8), h = getHeight() - dp(22);
        if (h < 1 || w < 1) return;
        grid(c, x, y, w, h, 4);
        if (settings.logFreq && settings.minHz == 20 && settings.maxHz == 24000)
          trace(c, 0, x, y, w, h, 0x888b794b);
        if (settings.logFreq && settings.minHz == 20 && settings.maxHz == 24000)
          trace(c, 1, x, y, w, h, 0xb8ffbf43);
        p.setStrokeWidth(dp(1.7f));
        p.setColor(CORAL);
        float last = 0;
        for (int i = 0; i < 120; i++) {
          double f = 20 * Math.pow(1200, i / 119.0);
          float py =
              y
                  + (18 - (float) Processor.eqDb(f, settings.bass, settings.mid, settings.treble))
                      * h
                      / 36;
          if (i > 0) c.drawLine(x + w * (i - 1) / 119, last, x + w * i / 119, py, p);
          last = py;
        }
        p.setStrokeWidth(1);
        for (int i = 0; i < 3; i++) {
          float fx = x + w * unit(anchors[i]), fy = y + (18 - gain(i)) * h / 36;
          p.setColor(CORAL);
          c.drawCircle(fx, fy, dp(3.8f), p);
          p.setColor(0xfffdf1dd);
          c.drawCircle(fx, fy, dp(2.4f), p);
        }
        word(c, "+18", dp(3), y + dp(8), TYPE, 9);
        word(c, "0", dp(13), y + h / 2 + dp(3), TYPE, 9);
        word(c, "−18", dp(3), y + h, TYPE, 9);
        for (int f : HZ)
          word(
              c,
              f == 100 ? "100 Hz" : f / 1000 + " kHz",
              x + w * unit(f) - dp(10),
              y + h + dp(10),
              TYPE,
              9);
      }
    }
  }
}
