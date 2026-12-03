package audio.fieldprobe;

import android.content.Context;
import android.media.*;
import android.os.*;
import android.util.AtomicFile;
import java.io.*;
import java.util.Arrays;

final class Session implements Runnable {
  interface Listener {
    void ended(Session s, String message);
  }

  volatile Processor dsp;
  volatile double load;
  volatile int underruns;
  private DisplayWorker display;
  final AudioDeviceInfo input, output;
  final Scope scope;
  final Listener listener;
  final AudioManager manager;
  final Context context;
  volatile boolean running = true;
  volatile int monitor = 0; // 0 silent, 1 aligned input, 2 full chain, 3 input minus output
  volatile String route = "Opening streams…";
  private int inputId = -1, outputId = -1;
  private volatile AtomicFile profile;
  volatile String stackState = "Opening", focusState = "Not requested", recordStatus = "";
  volatile boolean wantRecording;
  volatile WavTake recorder;
  private AudioFocusRequest focusRequest;
  private volatile boolean focusLost;
  private final AudioManager.OnAudioFocusChangeListener focusListener =
      change -> {
        focusState = change > 0 ? "Granted" : "Lost (" + change + ")";
        focusLost = change <= 0;
      };

  private void acquireFocus(boolean sco) {
    if (!dsp.settings.requestFocus) {
      focusState = "Disabled";
      return;
    }
    int result;
    if (Build.VERSION.SDK_INT >= 26) {
      focusRequest =
          new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
              .setAudioAttributes(
                  new AudioAttributes.Builder()
                      .setUsage(
                          sco
                              ? AudioAttributes.USAGE_VOICE_COMMUNICATION
                              : AudioAttributes.USAGE_MEDIA)
                      .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                      .build())
              .setOnAudioFocusChangeListener(focusListener, new Handler(Looper.getMainLooper()))
              .build();
      result = manager.requestAudioFocus(focusRequest);
    } else
      result =
          manager.requestAudioFocus(
              focusListener,
              sco ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC,
              AudioManager.AUDIOFOCUS_GAIN);
    focusLost = result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    focusState = focusLost ? "Denied · monitoring muted" : "Granted";
  }

  void clearNoise() {
    if (running) {
      dsp.clearRequested = true;
      deleteSaved();
    } else {
      dsp.measured = null;
      dsp.effective = null;
      dsp.profiled = false;
      deleteSaved();
    }
  }

  private void deleteSaved() {
    AtomicFile target = profile;
    if (target != null) writer.execute(target::delete);
  }

  private void updateRecording() {
    WavTake take = recorder;
    if (take != null && !take.isAlive()) {
      wantRecording = false;
      recordStatus = take.error == null ? "WAV saved" : take.error;
      recorder = null;
      return;
    }
    if (wantRecording && take == null) {
      try {
        take = new WavTake(new File(context.getFilesDir(), "takes"), dsp.H);
        recorder = take;
        take.start();
        recordStatus = "Recording";
      } catch (IOException e) {
        wantRecording = false;
        recordStatus = e.getMessage();
      }
    }
    if (take != null) {
      if (wantRecording) take.offer(dsp.raw, dsp.out);
      else take.finishTake();
    }
  }

  Session(
      Context ctx,
      AudioDeviceInfo in,
      AudioDeviceInfo out,
      Scope scope,
      Processor.Settings settings,
      Listener listener) {
    context = ctx;
    manager = ctx.getSystemService(AudioManager.class);
    input = in;
    output = out;
    this.scope = scope;
    this.listener = listener;
    dsp = new Processor(settings);
  }

  private void checkRoute(AudioDeviceInfo in, AudioDeviceInfo out) throws IOException {
    if (in == null || out == null) throw new IOException("Route unavailable");
    if (input != null && input.getId() != in.getId())
      throw new IOException("Requested input unavailable");
    if (output != null && output.getId() != out.getId())
      throw new IOException("Requested output unavailable");
    if (inputId != -1 && (inputId != in.getId() || outputId != out.getId()))
      throw new IOException("Audio route changed");
    if (inputId != -1) return;
    inputId = in.getId();
    outputId = out.getId();
    route = Main.deviceLabel(in) + "  →  " + Main.deviceLabel(out);
    String address = Build.VERSION.SDK_INT >= 28 ? in.getAddress() : "";
    String key =
        in.getType()
            + "|"
            + in.getProductName()
            + "|"
            + address
            + "|stats-v3|"
            + dsp.N
            + "|"
            + (dsp.overlaps == 2 ? "sqrt" : "hann");
    profile =
        new AtomicFile(
            new File(context.getFilesDir(), "profile-" + Integer.toHexString(key.hashCode())));
    // Observe all completed writes/deletes from the preceding session before loading its profile.
    try {
      writer.submit(() -> {}).get();
    } catch (Exception e) {
      throw new IOException("Profile storage unavailable", e);
    }
    try (DataInputStream data = new DataInputStream(profile.openRead())) {
      for (int k = 0; k < dsp.B; k++) {
        dsp.noise[k] = data.readDouble();
        dsp.meanDb[k] = data.readDouble();
        dsp.stdDb[k] = data.readDouble();
        if (!Double.isFinite(dsp.meanDb[k]) || !Double.isFinite(dsp.stdDb[k]) || dsp.stdDb[k] < 0)
          throw new IOException();
        if (!Double.isFinite(dsp.noise[k]) || dsp.noise[k] < 0) throw new IOException();
      }
      dsp.profiled = true;
      dsp.publishProfile();
    } catch (IOException e) {
      Arrays.fill(dsp.noise, 0);
    }
  }

  private static final java.util.concurrent.ExecutorService writer =
      java.util.concurrent.Executors.newSingleThreadExecutor();
  volatile boolean profileWriteFailed;

  private void save() {
    AtomicFile target = profile;
    double[] rms = dsp.noise.clone(), mean = dsp.meanDb.clone(), sd = dsp.stdDb.clone();
    writer.execute(
        () -> {
          FileOutputStream file = null;
          try {
            file = target.startWrite();
            DataOutputStream data = new DataOutputStream(new BufferedOutputStream(file));
            for (int i = 0; i < rms.length; i++) {
              data.writeDouble(rms[i]);
              data.writeDouble(mean[i]);
              data.writeDouble(sd[i]);
            }
            data.flush();
            target.finishWrite(file);
            profileWriteFailed = false;
          } catch (IOException e) {
            if (file != null) target.failWrite(file);
            profileWriteFailed = true;
          }
        });
  }

  private int chooseOverlap(Processor.Settings s) {
    // Exercise the denoiser and leave room for scheduling jitter, plots and audio I/O.
    for (int overlap : new int[] {8, 4}) {
      Processor p = new Processor(s, overlap);
      p.profiled = true;
      Arrays.fill(p.noise, 2);
      short[] block = new short[p.H];
      java.util.Random random = new java.util.Random(47);
      for (int i = 0; i < block.length; i++) block[i] = (short) random.nextInt();
      long[] timings = new long[15];
      for (int j = -5; j < timings.length; j++) {
        long start = System.nanoTime();
        p.process(block);
        if (j >= 0) timings[j] = System.nanoTime() - start;
        if (!running) return 2;
      }
      Arrays.sort(timings);
      if (timings[13] < .42e9 * p.H / Processor.RATE) return overlap;
    }
    return 2;
  }

  public void run() {
    AudioRecord rec = null;
    AudioTrack track = null;
    boolean communication = false;
    String result = "Stopped";
    try {
      android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
      if (dsp.settings.overlapChoice == 0)
        dsp = new Processor(dsp.settings, chooseOverlap(dsp.settings));
      scope.configure(dsp);
      display = new DisplayWorker(dsp, scope);
      display.start();
      boolean sco =
          (input != null && input.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
              || (output != null && output.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
      if (sco) {
        if (Build.VERSION.SDK_INT < 31)
          throw new IOException("Bluetooth call audio requires Android 12 or newer in FieldProbe");
        manager.setMode(AudioManager.MODE_IN_COMMUNICATION);
        communication = true;
        AudioDeviceInfo peer = null;
        for (AudioDeviceInfo dev : manager.getAvailableCommunicationDevices())
          if (dev.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
              && (output == null || dev.getId() == output.getId())
              && (input == null
                  || input.getType() != AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                  || input.getProductName().toString().equals(dev.getProductName().toString())))
            peer = dev;
        if (peer == null || !manager.setCommunicationDevice(peer))
          throw new IOException("Bluetooth call route unavailable");
      }
      acquireFocus(sco);
      int source = MediaRecorder.AudioSource.VOICE_RECOGNITION;
      if ("true"
          .equals(manager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)))
        source = MediaRecorder.AudioSource.UNPROCESSED;
      if (sco) source = MediaRecorder.AudioSource.VOICE_COMMUNICATION;
      int rate = Processor.RATE, pcm = AudioFormat.ENCODING_PCM_16BIT;
      boolean stereo = dsp.settings.stereoFilter;
      int inputMask = stereo ? AudioFormat.CHANNEL_IN_STEREO : AudioFormat.CHANNEL_IN_MONO;
      int ib = AudioRecord.getMinBufferSize(rate, inputMask, pcm);
      int ob = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, pcm);
      if (ib <= 0 || ob <= 0)
        throw new IOException("48 kHz PCM unavailable for the requested channel count");
      rec = new AudioRecord(source, rate, inputMask, pcm, Math.max(ib * 2, 8192));
      if (rec.getState() != AudioRecord.STATE_INITIALIZED || stereo && rec.getChannelCount() != 2)
        throw new IOException("Requested capture format unavailable");
      if (input != null && !rec.setPreferredDevice(input)) throw new IOException("Input rejected");
      rec.startRecording();
      stackState = "Capture started · waiting for playback";
      long openAt = SystemClock.elapsedRealtime() + dsp.settings.startupDelay;
      while (running && SystemClock.elapsedRealtime() < openAt) SystemClock.sleep(10);
      if (!running) return;
      AudioFormat format =
          new AudioFormat.Builder()
              .setSampleRate(rate)
              .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
              .setEncoding(pcm)
              .build();
      track =
          new AudioTrack.Builder()
              .setAudioAttributes(
                  new AudioAttributes.Builder()
                      .setUsage(
                          sco
                              ? AudioAttributes.USAGE_VOICE_COMMUNICATION
                              : AudioAttributes.USAGE_MEDIA)
                      .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                      .build())
              .setAudioFormat(format)
              .setBufferSizeInBytes(Math.max(ob, 8192))
              .setTransferMode(AudioTrack.MODE_STREAM)
              .build();
      if (rec.getState() != AudioRecord.STATE_INITIALIZED
          || track.getState() != AudioTrack.STATE_INITIALIZED)
        throw new IOException("Stream initialization failed");

      if (output != null && !track.setPreferredDevice(output))
        throw new IOException("Output rejected");
      short[] samples = new short[dsp.H], playback = new short[dsp.H];
      short[] capture = stereo ? new short[2 * dsp.H] : samples,
          right = stereo ? new short[dsp.H] : null;
      track.play();
      stackState =
          "AudioRecord session "
              + rec.getAudioSessionId()
              + " · source "
              + rec.getAudioSource()
              + " · "
              + rec.getChannelCount()
              + " ch · "
              + rec.getSampleRate()
              + " Hz · buffer "
              + rec.getBufferSizeInFrames()
              + " frames"
              + "\nAudioTrack session "
              + track.getAudioSessionId()
              + " · "
              + track.getChannelCount()
              + " ch · "
              + track.getSampleRate()
              + " Hz · buffer "
              + track.getBufferSizeInFrames()
              + " frames · PCM16";
      long started = SystemClock.elapsedRealtime();
      double dry = 0, wet = 0;
      while (running) {
        int filled = 0;
        long captureDeadline = SystemClock.elapsedRealtime() + 3500;
        while (running && filled < capture.length) {
          int n = rec.read(capture, filled, capture.length - filled, AudioRecord.READ_NON_BLOCKING);
          if (n < 0 || SystemClock.elapsedRealtime() > captureDeadline)
            throw new IOException("Capture stalled (" + n + ")");
          if (n == 0) {
            SystemClock.sleep(2);
            continue;
          }
          filled += n;
        }
        if (!running) break;
        AudioDeviceInfo in = rec.getRoutedDevice(), out = track.getRoutedDevice();
        boolean ready =
            in != null
                && out != null
                && (input == null || input.getId() == in.getId())
                && (output == null || output.getId() == out.getId());
        if (ready || inputId != -1 || SystemClock.elapsedRealtime() - started > 3500)
          checkRoute(in, out);
        if (stereo)
          for (int i = 0; i < samples.length; i++) {
            samples[i] = capture[2 * i];
            right[i] = capture[2 * i + 1];
          }
        int previous = dsp.profileRevision;
        long workStart = System.nanoTime();
        dsp.process(samples, right);
        if (previous != dsp.profileRevision && profile != null) {
          if (dsp.profiled) save();
          else deleteSaved();
        }
        updateRecording();
        display.offer(dsp.raw, dsp.out);
        double fraction = (System.nanoTime() - workStart) * 1e-9 * Processor.RATE / dsp.H;
        load = .95 * load + .05 * fraction;
        underruns = track.getUnderrunCount();
        int tap = ready && !focusLost ? monitor : 0;
        for (int i = 0; i < samples.length; i++) {
          dry += ((tap == 1 || tap == 3 ? 1 : 0) - dry) * .01;
          wet += ((tap == 2 ? 1 : tap == 3 ? -1 : 0) - wet) * .01;
          playback[i] =
              (short)
                  Math.max(
                      -32768,
                      Math.min(32767, Math.round(32768 * (dry * dsp.raw[i] + wet * dsp.out[i]))));
        }
        int offset = 0;
        long deadline = SystemClock.elapsedRealtime() + 1500;
        while (running && offset < playback.length) {
          int n =
              track.write(
                  playback, offset, playback.length - offset, AudioTrack.WRITE_NON_BLOCKING);
          if (n < 0 || SystemClock.elapsedRealtime() > deadline)
            throw new IOException("Playback stalled (" + n + ")");
          if (n == 0) {
            SystemClock.sleep(2);
            continue;
          }
          offset += n;
        }
      }
    } catch (Exception e) {
      result =
          "Stopped · " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
    } finally {
      running = false;
      if (dsp.clearRequested) {
        dsp.clearRequested = false;
        dsp.measured = null;
        dsp.effective = null;
        dsp.profiled = false;
        deleteSaved();
      }
      if (recorder != null) {
        recorder.finishTake();
        try {
          recorder.join();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
        recordStatus = recorder.error == null ? "WAV saved" : recorder.error;
      }
      if (display != null) display.finish();
      if (track != null) {
        try {
          track.pause();
          track.flush();
        } catch (Exception ignored) {
        }
        track.release();
      }
      if (rec != null) {
        try {
          rec.stop();
        } catch (Exception ignored) {
        }
        rec.release();
      }
      if (communication && Build.VERSION.SDK_INT >= 31) {
        try {
          manager.clearCommunicationDevice();
          manager.setMode(AudioManager.MODE_NORMAL);
        } catch (RuntimeException ignored) {
        }
      }
      if (focusRequest != null && Build.VERSION.SDK_INT >= 26)
        manager.abandonAudioFocusRequest(focusRequest);
      else if (!"Disabled".equals(focusState) && !"Not requested".equals(focusState))
        manager.abandonAudioFocus(focusListener);
      stackState = "Streams released";
      focusState = "Released";
      listener.ended(this, recordStatus.isEmpty() ? result : result + " · " + recordStatus);
    }
  }
}
