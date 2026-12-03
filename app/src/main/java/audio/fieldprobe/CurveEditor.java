package audio.fieldprobe;

import android.app.AlertDialog;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/**
 * The compact and expanded views edit the same immutable curve and share the same frequency
 * mapping.
 */
final class CurveEditor extends View {
  final Main main;
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path line = new Path();
  private SpectralCurve original;
  private float startDb, previousHz, selected = -1, lastX, lastY;
  private boolean moved, held;
  private int toolAtDown;
  private final Runnable inspector = this::inspectSelected;

  private void inspectSelected() {
    if (!moved && original != null) {
      held = true;
      editPoint(previousHz, (float) original.at(previousHz));
    }
  }

  CurveEditor(Main main) {
    super(main);
    this.main = main;
    setContentDescription(
        "Editable frequency curve. Hold a point for exact frequency and level. Editor tools are"
            + " available below.");
  }

  private float dp(float v) {
    return v * getResources().getDisplayMetrics().density;
  }

  private float left() {
    return dp(35);
  }

  private float width() {
    return Math.max(1, getWidth() - left() - dp(8));
  }

  private float top() {
    return dp(14);
  }

  private float height() {
    return Math.max(1, getHeight() - top() - dp(18));
  }

  private boolean gain() {
    return main.target == 1;
  }

  private float low() {
    return gain() ? main.settings.eqLow : main.settings.graphLow;
  }

  private float high() {
    return gain() ? main.settings.eqHigh : main.settings.graphHigh;
  }

  private float x(double hz) {
    double lo = main.settings.minHz, hi = main.settings.maxHz;
    return left()
        + width()
            * (float)
                (main.settings.logFreq
                    ? Math.log(Math.max(lo, hz) / lo) / Math.log(hi / lo)
                    : (hz - lo) / (hi - lo));
  }

  private float frequency(float x) {
    double t = Math.max(0, Math.min(1, (x - left()) / width())),
        lo = main.settings.minHz,
        hi = main.settings.maxHz;
    return (float) (main.settings.logFreq ? lo * Math.pow(hi / lo, t) : lo + (hi - lo) * t);
  }

  private float db(float y) {
    return high() - (high() - low()) * Math.max(0, Math.min(1, (y - top()) / height()));
  }

  private float y(double v) {
    return top() + height() * (float) ((high() - v) / (high() - low()));
  }

  private void text(Canvas c, String s, float x, float y, int color) {
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(color);
    paint.setTextSize(dp(10));
    c.drawText(s, x, y, paint);
  }

  private static final int MINT = 0xff74e0be,
      GOLD = 0xfff1bf5b,
      BLUE = 0xff70a9e8,
      GRID = 0xff344246,
      LABEL = 0xffbdcbd0;

  private void plot(Canvas c, SpectralCurve curve, int channel, int color) {
    line.reset();
    int count = Math.max(2, (int) width());
    for (int i = 0; i <= count; i++) {
      float xx = left() + width() * i / count, f = frequency(xx);
      double level = curve == null ? main.scope.analysis(channel, f) : curve.at(f);
      float yy =
          curve != null
              ? y(level)
              : top() + height() * (float) (-level / -main.settings.analysisFloor);
      if (i == 0) line.moveTo(xx, yy);
      else line.lineTo(xx, yy);
    }
    paint.setColor(color);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(dp(curve == null ? 1 : 1.6f));
    c.drawPath(line, paint);
    paint.setStyle(Paint.Style.FILL);
  }

  protected void onDraw(Canvas c) {
    SpectralCurve curve = main.curve();
    c.drawColor(0xff10191c);
    for (int i = 0; i < 3; i++) {
      float yy = top() + height() * i / 2;
      paint.setColor(GRID);
      c.drawLine(left(), yy, left() + width(), yy, paint);
      text(c, Math.round(high() - (high() - low()) * i / 2) + "", dp(2), yy + dp(3), LABEL);
    }
    for (int f : new int[] {50, 100, 500, 1000, 5000, 10000, 20000}) {
      if (f < main.settings.minHz || f > main.settings.maxHz) continue;
      float xx = x(f);
      paint.setColor(GRID);
      c.drawLine(xx, top(), xx, top() + height(), paint);
      if (width() > dp(480) || f == 100 || f == 1000 || f == 10000)
        text(c, f >= 1000 ? f / 1000 + "k" : f + " Hz", xx - dp(8), getHeight() - dp(2), LABEL);
    }
    c.save();
    c.clipRect(left(), top() - dp(2), left() + width() + 1, top() + height() + dp(2));
    if (main.scope.processor != null && main.settings.analysisIn) plot(c, null, 0, 0x9986baff);
    if (main.scope.processor != null && main.settings.analysisOut) plot(c, null, 1, 0x99f1bf5b);
    Processor dsp = main.scope.processor;
    if (main.target == 0 && dsp != null && dsp.effective != null && main.settings.trackNoise)
      plot(c, dsp.effective, 0, 0xffcb79d3);
    plot(c, curve, 0, MINT);
    if (main.editTool != 0)
      for (float f : curve.hz) {
        float xx = x(f);
        if (xx < left() || xx > left() + width()) continue;
        paint.setColor(f == selected ? GOLD : MINT);
        c.drawCircle(xx, y(curve.at(f)), dp(3), paint);
      }
    c.restore();
    String caption = Main.TARGETS[main.target] + (gain() ? " · dB" : " · dBFS");
    if (selected > 0)
      caption += String.format(Locale.US, "   %.1f Hz   %.1f dB", selected, curve.at(selected));
    else if (main.target == 0
        && main.settings.manualNoise == null
        && (dsp == null || dsp.measured == null)) caption += " · empty";
    text(c, caption, left(), dp(11), MINT);
  }

  private float nearest(SpectralCurve curve, float xx, float yy) {
    double best = dp(22);
    float hit = -1;
    for (float f : curve.hz) {
      double dist = Math.hypot(x(f) - xx, y(curve.at(f)) - yy);
      if (dist < best) {
        best = dist;
        hit = f;
      }
    }
    return hit;
  }

  void exact() {
    SpectralCurve c = main.curve();
    float f = selected > 0 ? selected : 1000;
    editPoint(f, (float) c.at(f));
  }

  private void editPoint(float current, float value) {
    LinearLayout box = new LinearLayout(main);
    box.setOrientation(1);
    box.setPadding(main.dp(20), 0, main.dp(20), 0);
    EditText hz = new EditText(main), level = new EditText(main);
    hz.setSingleLine();
    level.setSingleLine();
    int numeric =
        android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL;
    hz.setInputType(numeric);
    level.setInputType(numeric | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
    box.addView(main.label("Frequency (Hz)", 14, -1));
    box.addView(hz);
    box.addView(main.label("Level (dB)", 14, -1));
    box.addView(level);
    hz.setText(String.format(Locale.US, "%.2f", current));
    level.setText(String.format(Locale.US, "%.2f", value));
    new AlertDialog.Builder(main)
        .setTitle("Edit point")
        .setView(box)
        .setNegativeButton("Cancel", null)
        .setNeutralButton(
            "Point actions",
            (d, w) ->
                new AlertDialog.Builder(main)
                    .setItems(
                        new String[] {"Delete point", "Reset point to baseline"},
                        (q, i) -> {
                          SpectralCurve c = main.curve();
                          main.remember();
                          main.setCurve(
                              i == 0
                                  ? c.without(current, current)
                                  : c.point(current, (float) c.baseline(current) + c.shift));
                          selected = -1;
                        })
                    .show())
        .setPositiveButton(
            "Set",
            (d, w) -> {
              try {
                float f = Float.parseFloat(hz.getText().toString()),
                    v = Float.parseFloat(level.getText().toString());
                if (!Float.isFinite(f)
                    || !Float.isFinite(v)
                    || f < 1
                    || f > 24000
                    || v < -180
                    || v > 36) throw new NumberFormatException();
                main.remember();
                SpectralCurve c = main.curve();
                if (c.hz.length == 0)
                  c = c.point(1, (float) c.at(1)).point(24000, (float) c.at(24000));
                main.setCurve(c.without(current, current).point(f, v));
                selected = f;
              } catch (NumberFormatException e) {
                main.notice("Use 1–24000 Hz and −180 to +36 dB.");
              }
            })
        .show();
  }

  public boolean onTouchEvent(MotionEvent e) {
    float xx = e.getX(), yy = e.getY(), f = frequency(xx), v = db(yy);
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        getParent().requestDisallowInterceptTouchEvent(true);
        original = main.curve();
        toolAtDown = main.editTool;
        startDb = v;
        moved = held = false;
        lastX = xx;
        lastY = yy;
        selected = nearest(original, xx, yy);
        previousHz = toolAtDown != 0 && selected > 0 ? selected : f;
        main.remember();
        postDelayed(inspector, 550);
        return true;
      case MotionEvent.ACTION_MOVE:
      case MotionEvent.ACTION_UP:
        if (original == null) return false;
        boolean end = e.getActionMasked() == MotionEvent.ACTION_UP;
        if (Math.hypot(xx - lastX, yy - lastY) > dp(3)) {
          moved = true;
          removeCallbacks(inspector);
        }
        if (!held && (moved || end)) {
          SpectralCurve c = main.curve();
          if (toolAtDown == 3) main.setCurve(original.shifted(v - startDb));
          else if (toolAtDown == 4) {
            // Move both endpoints of the segment containing the initial touch.
            int k = java.util.Arrays.binarySearch(original.hz, frequency(lastX));
            if (k < 0) k = -k - 2;
            if (original.hz.length >= 2) {
              k = Math.max(0, Math.min(original.hz.length - 2, k));
              float a = original.hz[k], b = original.hz[k + 1], delta = v - startDb;
              main.setCurve(
                  original
                      .point(a, (float) original.at(a) + delta)
                      .point(b, (float) original.at(b) + delta));
            }
          } else if (toolAtDown == 0) {
            float first = frequency(lastX);
            float a = Math.min(first, f), b = Math.max(first, f);
            float lower = frequency(x(a) - dp(2)), upper = frequency(x(b) + dp(2));
            float prior = previousHz == first ? startDb : (float) c.at(previousHz);
            c = c.without(Math.min(previousHz, f), Math.max(previousHz, f)).interpolated(false);
            c = c.point(previousHz, prior);
            if (lower < a) c = c.point(lower, (float) original.at(lower));
            if (upper > b) c = c.point(upper, (float) original.at(upper));
            if (!moved || previousHz == first) c = c.point(first, startDb);
            main.setCurve(c.point(f, v));
            previousHz = f;
            selected = f;
          } else {
            float use = main.settings.lockHz && selected > 0 ? selected : f;
            c = original.interpolated(toolAtDown == 2);
            if (selected > 0) c = c.without(selected, selected);
            if (c.hz.length == 0) {
              c = c.point(1, (float) c.at(1)).point(24000, (float) c.at(24000));
            }
            main.setCurve(c.point(use, v));
            previousHz = use;
          }
        }
        if (end) {
          if (!held && toolAtDown != 3 && toolAtDown != 4) selected = previousHz;
          removeCallbacks(inspector);
          getParent().requestDisallowInterceptTouchEvent(false);
          original = null;
          performClick();
        }
        return true;
      case MotionEvent.ACTION_CANCEL:
        removeCallbacks(inspector);
        if (original != null && !held) main.setCurve(original);
        original = null;
        getParent().requestDisallowInterceptTouchEvent(false);
        return true;
      default:
        return false;
    }
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }
}
