package audio.fieldprobe;

import android.Manifest;
import android.app.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.IntConsumer;

public class Main extends Activity {
  private static final int INK = 0xff0c1012,
      TEXT = 0xffe7f1f7,
      MUTED = 0xffa7bac8,
      MINT = 0xff63de83;
  final Processor.Settings settings = new Processor.Settings();
  final Handler handler = new Handler(Looper.getMainLooper());
  private AudioDeviceInfo input, output;
  private Session session;
  private Scope scope;
  private TextView status, profile;
  private Button start, learn;
  private LinearLayout editor;
  private Button inputButton, outputButton, modeSpectrum, modeWave;
  private final Button[] tabs = new Button[4], monitors = new Button[4];
  private TextView indicator;
  private Button fft;
  private int selectedTab;
  private static final int SURFACE = 0xff1c2225, EDGE = 0xff394144, GREEN = 0xff277c41;
  private int tap;
  private String message = "Stopped";
  private boolean restart, visible, startOnResume;

  int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  TextView label(String s, int size, int color) {
    TextView v = new TextView(this);
    v.setText(s);
    v.setTextSize(size);
    v.setTextColor(color);
    return v;
  }

  LinearLayout column() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(1);
    return l;
  }

  Button button(String s, Runnable action) {
    Button b = new Button(this);
    b.setText(s);
    b.setAllCaps(false);
    b.setMinWidth(0);
    b.setMinimumWidth(0);
    b.setTextSize(12);
    b.setMinHeight(0);
    b.setMinimumHeight(0);
    b.setSingleLine();
    b.setEllipsize(android.text.TextUtils.TruncateAt.END);
    b.setPadding(dp(4), 0, dp(4), 0);
    b.setStateListAnimator(null);
    selectStyle(b, false, false);
    b.setOnClickListener(v -> action.run());
    return b;
  }

  void addEqual(LinearLayout row, View view) {
    row.addView(view, new LinearLayout.LayoutParams(0, -2, 1));
  }

  private android.graphics.drawable.GradientDrawable surface(int color, int radius) {
    android.graphics.drawable.GradientDrawable bg =
        new android.graphics.drawable.GradientDrawable();
    bg.setColor(color);
    bg.setCornerRadius(dp(radius));
    bg.setStroke(dp(1), EDGE);
    return bg;
  }

  private void selectStyle(Button b, boolean selected, boolean green) {
    b.setBackground(surface(selected ? (green ? GREEN : 0xff394144) : SURFACE, 7));
    b.setTextColor(selected ? 0xffffffff : 0xffcdd2d3);
    b.setSelected(selected);
  }

  private LinearLayout row() {
    LinearLayout r = new LinearLayout(this);
    r.setGravity(Gravity.CENTER_VERTICAL);
    return r;
  }

  private void segment(LinearLayout r, Button b, float weight, int height) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(height), weight);
    lp.setMargins(dp(1), 0, dp(1), 0);
    r.addView(b, lp);
  }

  private TextView heading(String name) {
    TextView v = label(name, 16, TEXT);
    v.setTypeface(null, android.graphics.Typeface.BOLD);
    return v;
  }

  private void pickDevice(boolean capture) {
    AudioManager manager = getSystemService(AudioManager.class);
    List<AudioDeviceInfo> list = new ArrayList<>();
    list.add(null);
    Collections.addAll(
        list,
        manager.getDevices(
            capture ? AudioManager.GET_DEVICES_INPUTS : AudioManager.GET_DEVICES_OUTPUTS));
    String[] labels = new String[list.size()];
    int index = 0;
    AudioDeviceInfo selected = capture ? input : output;
    for (int i = 0; i < labels.length; i++) {
      labels[i] = deviceLabel(list.get(i));
      if (selected != null && list.get(i) != null && selected.getId() == list.get(i).getId())
        index = i;
    }
    new AlertDialog.Builder(this)
        .setTitle(capture ? "Input device" : "Output device")
        .setSingleChoiceItems(
            labels,
            index,
            (dialog, i) -> {
              if (capture) input = list.get(i);
              else output = list.get(i);
              dialog.dismiss();
              if (session != null) {
                restart = true;
                stop();
              } else refresh();
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  private void displayMode(boolean wave) {
    scope.waveform = wave;
    settings.viewWave = wave;
    selectStyle(modeSpectrum, !wave, false);
    selectStyle(modeWave, wave, false);
    scope.redraw();
  }

  private void chooseMonitor(int n) {
    tap = n;
    if (session != null) session.monitor = tap;
    for (int i = 0; i < monitors.length; i++) selectStyle(monitors[i], i == n, true);
  }

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    SettingsStore.load(this, settings);
    setVolumeControlStream(AudioManager.STREAM_MUSIC);
    getWindow().setStatusBarColor(INK);
    getWindow().setNavigationBarColor(INK);
    LinearLayout root =
        new LinearLayout(this) {
          @Override
          protected void onMeasure(int w, int h) {
            super.onMeasure(
                w,
                View.MeasureSpec.makeMeasureSpec(
                    Math.max(dp(645), getMinimumHeight()), View.MeasureSpec.EXACTLY));
          }
        };
    root.setOrientation(1);
    root.setBackgroundColor(INK);
    root.setPadding(dp(7), dp(2), dp(7), dp(5));
    ScrollView outer =
        new ScrollView(this) {
          @Override
          protected void onMeasure(int w, int h) {
            int height = Math.max(dp(645), View.MeasureSpec.getSize(h));
            if (height != root.getMinimumHeight()) root.setMinimumHeight(height);
            super.onMeasure(w, h);
          }
        };
    outer.setFillViewport(true);
    outer.setBackgroundColor(INK);
    outer.addView(root);
    setContentView(outer);
    LinearLayout bar = row();
    bar.addView(label("FieldProbe", 21, TEXT));
    indicator = label("  ●", 14, MUTED);
    bar.addView(indicator, new LinearLayout.LayoutParams(0, -2, 1));
    start = button("Start", this::toggle);
    bar.addView(start, new LinearLayout.LayoutParams(dp(62), dp(32)));
    Button advanced = button("⋮", this::advanced);
    advanced.setContentDescription("Advanced settings");
    bar.addView(advanced, new LinearLayout.LayoutParams(dp(34), dp(32)));
    root.addView(bar);
    LinearLayout routes = row();
    inputButton = button("", () -> pickDevice(true));
    outputButton = button("", () -> pickDevice(false));
    segment(routes, inputButton, 1, 33);
    segment(routes, outputButton, 1, 33);
    root.addView(routes);
    status = label(message, 10, MUTED);
    status.setSingleLine();
    status.setEllipsize(android.text.TextUtils.TruncateAt.END);
    root.addView(status);
    scope = new Scope(this, settings);
    LinearLayout before = row();
    before.addView(heading("Before filter"), new LinearLayout.LayoutParams(0, -2, 1));
    modeSpectrum = button("Spectrum", () -> displayMode(false));
    modeWave = button("Waveform", () -> displayMode(true));
    before.addView(modeSpectrum, new LinearLayout.LayoutParams(dp(68), dp(26)));
    before.addView(modeWave, new LinearLayout.LayoutParams(dp(68), dp(26)));
    displayMode(settings.viewWave);
    root.addView(before);
    root.addView(scope.before, new LinearLayout.LayoutParams(-1, 0, 1.05f));
    LinearLayout card = column();
    card.setPadding(dp(6), dp(4), dp(6), dp(2));
    card.setBackground(surface(0xff171c1f, 9));
    root.addView(card, new LinearLayout.LayoutParams(-1, 0, 1.27f));
    LinearLayout header = row();
    Switch sub = new Switch(this);
    sub.setText("FFT subtraction  ");
    sub.setTextSize(14);
    sub.setChecked(settings.subtract);
    sub.setOnCheckedChangeListener((b, on) -> settings.subtract = on);
    header.addView(sub, new LinearLayout.LayoutParams(0, -2, 1));
    learn =
        button(
            "Learn noise",
            () -> {
              if (session != null) session.dsp.learnRequested = true;
            });
    header.addView(learn, new LinearLayout.LayoutParams(dp(78), dp(28)));
    fft = button("FFT " + settings.fftSize, this::advanced);
    header.addView(fft, new LinearLayout.LayoutParams(dp(70), dp(28)));
    card.addView(header);
    profile = label("", 10, MUTED);
    card.addView(profile);
    LinearLayout strip = row();
    String[] tabNames = {"EQ", "Gate", "Band-pass", "Gain"};
    for (int i = 0; i < 4; i++) {
      int n = i;
      tabs[i] = button(tabNames[i], () -> showTab(n));
      segment(strip, tabs[i], 1, 25);
    }
    card.addView(strip);
    editor = column();
    card.addView(editor, new LinearLayout.LayoutParams(-1, 0, 1));
    showTab(0);
    Button filters = button("Filters", this::filters);
    LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-1, dp(30));
    flp.setMargins(0, dp(3), 0, dp(2));
    root.addView(filters, flp);
    root.addView(heading("After filter"));
    root.addView(scope.after, new LinearLayout.LayoutParams(-1, 0, 1.05f));
    LinearLayout monitor = row();
    monitor.setPadding(dp(5), dp(3), dp(5), dp(3));
    monitor.setBackground(surface(SURFACE, 8));
    monitor.addView(label("Monitor  ", 14, TEXT));
    String[] names = {"Mute", "Before", "After", "Diff"};
    for (int i = 0; i < monitors.length; i++) {
      int n = i;
      monitors[i] = button(names[i], () -> chooseMonitor(n));
      segment(monitor, monitors[i], 1, 29);
    }
    chooseMonitor(0);
    root.addView(monitor);
    refresh();
  }

  private void showTab(int n) {
    selectedTab = n;
    for (int i = 0; i < 4; i++) selectStyle(tabs[i], i == n, false);
    editor.removeAllViews();
    if (n == 0) {
      editor.addView(scope.eq, new LinearLayout.LayoutParams(-1, -1));
      return;
    }
    ScrollView sc = new ScrollView(this);
    LinearLayout box = column();
    sc.addView(box);
    editor.addView(sc);
    if (n == 1) gateControls(box);
    else if (n == 2) bandControls(box);
    else gainControls(box);
  }

  private final Runnable tick =
      new Runnable() {
        public void run() {
          refresh();
          if (visible) handler.postDelayed(this, 180);
        }
      };

  @Override
  protected void onResume() {
    super.onResume();
    visible = true;
    handler.post(tick);
    if (startOnResume) {
      startOnResume = false;
      begin();
    }
  }

  @Override
  protected void onPause() {
    SettingsStore.save(this, settings);
    visible = false;
    handler.removeCallbacks(tick);
    restart = false;
    stop();
    super.onPause();
  }

  private void updateLabel(TextView view, String value) {
    if (!value.contentEquals(view.getText())) view.setText(value);
  }

  void refresh() {
    Session s = session;
    boolean active = s != null && s.running;
    updateLabel(status, s == null ? message : active ? s.route : "Closing streams…");
    indicator.setTextColor(active ? MINT : MUTED);
    String in = deviceLabel(input), out = deviceLabel(output);
    if (active && s.route.contains("  →  ")) {
      String[] ends = s.route.split("  →  ", 2);
      in = ends[0];
      out = ends[1];
    }
    updateLabel(inputButton, "Input · " + in.split(" · ", 2)[0] + " ▾");
    updateLabel(outputButton, "Output · " + out.split(" · ", 2)[0] + " ▾");
    updateLabel(start, s == null ? "Start" : "Stop");
    start.setEnabled(s == null || active);
    learn.setEnabled(active && !s.route.startsWith("Opening") && s.dsp.remaining == 0);
    String msg = "Capture background only to learn its spectrum.";
    if (active && s.dsp.remaining > 0)
      msg =
          "Learning background   "
              + (100 - 100 * s.dsp.remaining / Math.max(1, s.dsp.learningFrames))
              + "%";
    else if (active && s.dsp.profiled)
      msg = "Noise profile ready   ·   " + settings.amount + "% subtraction strength";
    if (active && s.profileWriteFailed) msg = "Profile active · saving to device failed";
    updateLabel(profile, msg);
    updateLabel(fft, "FFT " + (s == null ? settings.fftSize : s.dsp.N));
  }

  private void toggle() {
    if (session == null) begin();
    else {
      restart = false;
      stop();
    }
  }

  private void stop() {
    if (session != null) {
      session.running = false;
      refresh();
    }
    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  }

  private void begin() {
    if (session != null || !visible) return;
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 1);
      return;
    }
    boolean sco =
        (input != null && input.getType() == 7) || (output != null && output.getType() == 7);
    if (sco
        && Build.VERSION.SDK_INT >= 31
        && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[] {Manifest.permission.BLUETOOTH_CONNECT}, 2);
      return;
    }
    scope.reset();
    session =
        new Session(
            this,
            input,
            output,
            scope,
            settings,
            (s, msg) ->
                runOnUiThread(
                    () -> {
                      if (session != s) return;
                      session = null;
                      message = msg;
                      getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                      refresh();
                      boolean again = restart && visible;
                      restart = false;
                      if (again) begin();
                    }));
    session.monitor = tap;
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    new Thread(session, "FieldProbe audio").start();
    refresh();
  }

  @Override
  public void onRequestPermissionsResult(int req, String[] p, int[] g) {
    super.onRequestPermissionsResult(req, p, g);
    if ((req == 1 || req == 2) && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) {
      if (visible) begin();
      else startOnResume = true;
    } else {
      message =
          req == 2
              ? "Nearby devices permission required for Bluetooth call audio"
              : "Microphone permission required";
      refresh();
    }
  }

  static String deviceLabel(AudioDeviceInfo d) {
    if (d == null) return "System default";
    String type;
    switch (d.getType()) {
      case 1:
        type = "Earpiece";
        break;
      case 2:
        type = "Speaker";
        break;
      case 3:
        type = "Wired headset";
        break;
      case 4:
        type = "Headphones";
        break;
      case 5:
        type = "Line analog";
        break;
      case 6:
        type = "Line digital";
        break;
      case 7:
        type = "Bluetooth call";
        break;
      case 8:
        type = "Bluetooth media";
        break;
      case 11:
        type = "USB audio";
        break;
      case 12:
        type = "USB accessory";
        break;
      case 15:
        type = "Phone mic";
        break;
      case 22:
        type = "USB headset";
        break;
      case 26:
        type = "BLE headset";
        break;
      default:
        type = "Audio type " + d.getType();
    }
    return type + " · " + d.getProductName() + " #" + d.getId();
  }

  private LinearLayout dialogBox() {
    LinearLayout box = column();
    box.setPadding(dp(20), dp(12), dp(20), dp(10));
    return box;
  }

  private void flag(
      LinearLayout box,
      String name,
      boolean val,
      android.widget.CompoundButton.OnCheckedChangeListener action) {
    Switch w = new Switch(this);
    w.setText(name);
    w.setTextSize(16);
    w.setChecked(val);
    w.setOnCheckedChangeListener(action);
    box.addView(w);
  }

  private SeekBar slider(
      LinearLayout box,
      String name,
      String unit,
      int low,
      int high,
      int value,
      boolean log,
      IntConsumer change) {
    TextView title = label(name + "   " + value + unit, 14, TEXT);
    box.addView(title);
    SeekBar bar = new SeekBar(this);
    bar.setMax(log ? 100 : high - low);
    bar.setProgress(
        log
            ? (int) Math.round(100 * Math.log(value / (double) low) / Math.log(high / (double) low))
            : value - low);
    bar.setContentDescription(name);
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar b, int p, boolean user) {
            int v =
                log ? (int) Math.round(low * Math.pow(high / (double) low, p / 100.0)) : low + p;
            title.setText(name + "   " + v + unit);
            change.accept(v);
          }

          public void onStartTrackingTouch(SeekBar b) {}

          public void onStopTrackingTouch(SeekBar b) {}
        });
    box.addView(bar);
    return bar;
  }

  private void choice(
      LinearLayout box,
      String title,
      String[] labels,
      int[] values,
      int current,
      IntConsumer change) {
    box.addView(label(title, 14, TEXT));
    Spinner pick = new Spinner(this);
    int index = 0;
    for (int i = 0; i < values.length; i++) if (values[i] == current) index = i;
    ArrayAdapter<String> a =
        new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels);
    pick.setAdapter(a);
    pick.setSelection(index, false);
    pick.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onItemSelected(AdapterView<?> parent, View view, int p, long id) {
            change.accept(values[p]);
          }

          public void onNothingSelected(AdapterView<?> parent) {}
        });
    box.addView(pick);
  }

  private void advanced() {
    int startingSize = settings.fftSize, startingOverlap = settings.overlapChoice;
    LinearLayout box = dialogBox();
    ScrollView scroll = new ScrollView(this);
    scroll.addView(box);
    Session live = session;
    if (live != null)
      box.addView(
          label(
              "Active · "
                  + live.dsp.N
                  + " points · "
                  + live.dsp.overlaps
                  + "× overlap · DSP "
                  + Math.round(live.load * 100)
                  + "% of hop · playback underruns "
                  + live.underruns,
              12,
              MINT));
    box.addView(heading("Audio engine"));
    choice(
        box,
        "FFT length",
        new String[] {
          "1024 · 46.9 Hz/bin", "2048 · 23.4 Hz/bin", "4096 · 11.7 Hz/bin", "8192 · 5.9 Hz/bin"
        },
        new int[] {1024, 2048, 4096, 8192},
        settings.fftSize,
        v -> settings.fftSize = v);
    choice(
        box,
        "Overlap",
        new String[] {
          "Automatic · timed on this device", "2× · economy", "4× · balanced", "8× · dense"
        },
        new int[] {0, 2, 4, 8},
        settings.overlapChoice,
        v -> settings.overlapChoice = v);
    box.addView(
        label(
            "Changing FFT length or overlap reopens audio when this panel closes. Different"
                + " analysis windows use separate profiles.",
            12,
            MUTED));
    box.addView(heading("Noise profile"));
    choice(
        box,
        "Removal method",
        new String[] {
          "Decision-directed Wiener", "Smoothed spectral subtraction", "Statistical spectral gate"
        },
        new int[] {0, 1, 2},
        settings.method,
        v -> settings.method = v);
    slider(box, "Strength", "%", 0, 250, settings.amount, false, v -> settings.amount = v);
    slider(
        box, "Maximum attenuation", " dB", 0, 48, settings.depth, false, v -> settings.depth = v);
    slider(
        box,
        "Learn duration",
        " ms",
        250,
        10000,
        settings.learnMs,
        true,
        v -> settings.learnMs = v);
    slider(
        box,
        "Neighbour smoothing radius",
        " bins",
        0,
        5,
        settings.smoothBins,
        false,
        v -> settings.smoothBins = v);
    slider(box, "Gain opening", " ms", 1, 200, settings.openMs, true, v -> settings.openMs = v);
    slider(box, "Gain closing", " ms", 1, 600, settings.closeMs, true, v -> settings.closeMs = v);
    slider(
        box,
        "Wiener estimate memory",
        " ms",
        1,
        500,
        settings.memoryMs,
        true,
        v -> settings.memoryMs = v);
    slider(
        box,
        "Statistical threshold (tenths of σ)",
        "",
        0,
        35,
        settings.thresholdTenths,
        false,
        v -> settings.thresholdTenths = v);
    slider(
        box,
        "Statistical gate soft knee",
        " dB",
        1,
        24,
        settings.kneeDb,
        false,
        v -> settings.kneeDb = v);
    flag(
        box,
        "Protect sudden onsets",
        settings.protectOnsets,
        (b, on) -> settings.protectOnsets = on);
    flag(
        box,
        "Follow slow background drift (±3 dB)",
        settings.trackNoise,
        (b, on) -> settings.trackNoise = on);
    slider(
        box,
        "Background tracking time",
        " s",
        2,
        120,
        settings.trackSeconds,
        true,
        v -> settings.trackSeconds = v);
    box.addView(heading("Waterfalls & spectra"));
    choice(
        box,
        "History",
        new String[] {"2 s", "4 s", "8 s", "16 s"},
        new int[] {2, 4, 8, 16},
        settings.historySec,
        v -> settings.historySec = v);
    choice(
        box,
        "Plot updates",
        new String[] {"Automatic · adapt to load", "10 Hz", "20 Hz", "30 Hz", "60 Hz"},
        new int[] {0, 10, 20, 30, 60},
        settings.updateHz,
        v -> settings.updateHz = v);
    choice(
        box,
        "Analysis window",
        new String[] {"Hann", "Hamming", "Blackman"},
        new int[] {0, 1, 2},
        settings.viewWindow,
        v -> settings.viewWindow = v);
    choice(
        box,
        "Waterfall palette",
        new String[] {"Violet", "Thermal", "Greyscale"},
        new int[] {0, 1, 2},
        settings.palette,
        v -> settings.palette = v);
    flag(box, "Log frequency axis", settings.logFreq, (b, on) -> settings.logFreq = on);
    slider(
        box,
        "Display range below 0 dBFS",
        " dB",
        30,
        140,
        settings.dbRange,
        false,
        v -> settings.dbRange = v);
    choice(
        box,
        "Frequency floor",
        new String[] {"5 Hz", "20 Hz", "50 Hz", "100 Hz"},
        new int[] {5, 20, 50, 100},
        settings.minHz,
        v -> settings.minHz = v);
    choice(
        box,
        "Frequency ceiling",
        new String[] {"250 Hz", "1 kHz", "4 kHz", "8 kHz", "16 kHz", "24 kHz"},
        new int[] {250, 1000, 4000, 8000, 16000, 24000},
        settings.maxHz,
        v -> settings.maxHz = v);
    box.addView(heading("Waveforms"));
    slider(box, "Time span", " ms", 8, 500, settings.waveMs, true, v -> settings.waveMs = v);
    flag(box, "Shared auto range", settings.autoWave, (b, on) -> settings.autoWave = on);
    slider(
        box, "Manual display gain", " dB", 0, 60, settings.waveDb, false, v -> settings.waveDb = v);
    new AlertDialog.Builder(this)
        .setTitle("Advanced")
        .setView(scroll)
        .setPositiveButton("Done", null)
        .setOnDismissListener(
            d -> {
              SettingsStore.save(this, settings);
              refresh();
              scope.redraw();
              if (session != null
                  && (startingSize != settings.fftSize
                      || startingOverlap != settings.overlapChoice)) {
                restart = true;
                stop();
              }
            })
        .show();
  }

  private void filters() {
    LinearLayout box = dialogBox();
    ScrollView scroll = new ScrollView(this);
    scroll.addView(box);
    slider(box, "Noise subtraction", "%", 0, 250, settings.amount, false, v -> settings.amount = v);
    choice(
        box,
        "Mains notch",
        new String[] {"Off", "50 Hz", "60 Hz"},
        new int[] {0, 50, 60},
        settings.mainsHz,
        v -> settings.mainsHz = v);
    slider(
        box,
        "Notch harmonic count",
        "",
        1,
        5,
        settings.harmonics,
        false,
        v -> settings.harmonics = v);
    slider(box, "Notch Q", "", 5, 80, settings.notchQ, false, v -> settings.notchQ = v);
    slider(
        box,
        "Rumble high-pass · 0 off",
        " Hz",
        0,
        250,
        settings.rumbleHz,
        false,
        v -> settings.rumbleHz = v);
    bandControls(box);
    eqControls(box);
    gateControls(box);
    gainControls(box);
    new AlertDialog.Builder(this)
        .setTitle("Filters")
        .setView(scroll)
        .setPositiveButton("Done", null)
        .setOnDismissListener(d -> showTab(selectedTab))
        .show();
  }

  private void bandControls(LinearLayout box) {
    flag(box, "Band-pass", settings.band, (b, on) -> settings.band = on);
    SeekBar[] edges = new SeekBar[2];
    edges[0] =
        slider(
            box,
            "Lower edge",
            " Hz",
            12,
            20000,
            settings.lower,
            true,
            v -> {
              settings.lower = v;
              if (v >= settings.upper && edges[1] != null)
                edges[1].setProgress(Math.min(100, edges[0].getProgress() + 1));
            });
    edges[1] =
        slider(
            box,
            "Upper edge",
            " Hz",
            12,
            20000,
            settings.upper,
            true,
            v -> {
              settings.upper = v;
              if (v <= settings.lower && edges[0] != null)
                edges[0].setProgress(Math.max(0, edges[1].getProgress() - 1));
            });
  }

  private void eqControls(LinearLayout box) {
    slider(box, "EQ · Low", " dB", -15, 15, settings.bass, false, v -> settings.bass = v);
    slider(box, "EQ · Mid", " dB", -15, 15, settings.mid, false, v -> settings.mid = v);
    slider(box, "EQ · High", " dB", -15, 15, settings.treble, false, v -> settings.treble = v);
  }

  private void gateControls(LinearLayout box) {
    slider(
        box, "Gate attack", " ms", 1, 100, settings.gateAttack, true, v -> settings.gateAttack = v);
    slider(
        box,
        "Gate release",
        " ms",
        5,
        500,
        settings.gateRelease,
        true,
        v -> settings.gateRelease = v);
    flag(box, "Noise gate", settings.gate, (b, on) -> settings.gate = on);
    slider(
        box,
        "Gate threshold",
        " dBFS",
        -90,
        0,
        settings.threshold,
        false,
        v -> settings.threshold = v);
  }

  private void gainControls(LinearLayout box) {
    slider(box, "Amplifier", " dB", -24, 36, settings.gain, false, v -> settings.gain = v);
  }
}
