package audio.fieldprobe;

import android.media.*;
import android.os.Build;
import java.text.DateFormat;
import java.util.Arrays;
import java.util.Date;

final class AudioStack {
  static String snapshot(
      Main main, Session session, AudioDeviceInfo input, AudioDeviceInfo output) {
    AudioManager manager = main.getSystemService(AudioManager.class);
    StringBuilder s = new StringBuilder(DateFormat.getDateTimeInstance().format(new Date()));
    s.append("\nRequested input: ")
        .append(Main.deviceLabel(input))
        .append("\nRequested output: ")
        .append(Main.deviceLabel(output))
        .append("\nAudio mode: ")
        .append(manager.getMode())
        .append("\nNative output: ")
        .append(manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE))
        .append(" Hz · ")
        .append(manager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER))
        .append(" frames/buffer");
    if (session != null)
      s.append("\n")
          .append(session.stackState)
          .append("\nFocus: ")
          .append(session.focusState)
          .append("\nRoute: ")
          .append(session.route)
          .append("\nPlayback underruns: ")
          .append(session.underruns);
    if (Build.VERSION.SDK_INT >= 31)
      try {
        AudioDeviceInfo comm = manager.getCommunicationDevice();
        s.append("\nCommunication device: ").append(comm == null ? "None" : Main.deviceLabel(comm));
      } catch (SecurityException e) {
        s.append("\nCommunication device: permission restricted");
      }
    for (boolean in : new boolean[] {true, false}) {
      s.append(in ? "\n\nInputs" : "\n\nOutputs");
      for (AudioDeviceInfo d :
          manager.getDevices(
              in ? AudioManager.GET_DEVICES_INPUTS : AudioManager.GET_DEVICES_OUTPUTS))
        s.append("\n")
            .append(Main.deviceLabel(d))
            .append("\n  Rates ")
            .append(list(d.getSampleRates()))
            .append(" · channels ")
            .append(list(d.getChannelCounts()))
            .append(" · encodings ")
            .append(list(d.getEncodings()));
    }
    return s.toString();
  }

  static AudioDeviceInfo resolve(AudioManager manager, AudioDeviceInfo old, boolean capture) {
    if (old == null) return null;
    AudioDeviceInfo candidate = null;
    int matches = 0;
    for (AudioDeviceInfo d :
        manager.getDevices(
            capture ? AudioManager.GET_DEVICES_INPUTS : AudioManager.GET_DEVICES_OUTPUTS)) {
      if (d.getType() != old.getType()
          || !d.getProductName().toString().contentEquals(old.getProductName())) continue;
      if (Build.VERSION.SDK_INT >= 28 && !old.getAddress().equals(d.getAddress())) continue;
      if (d.getId() == old.getId()) return d;
      candidate = d;
      matches++;
    }
    if (matches == 1) return candidate;
    throw new IllegalStateException(
        (capture ? "Input" : "Output") + " disconnected or ambiguous. Select the device again.");
  }

  private static String list(int[] a) {
    return a.length == 0 ? "unspecified" : Arrays.toString(a);
  }
}
