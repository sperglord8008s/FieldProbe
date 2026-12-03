package audio.fieldprobe;

import java.io.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * One frame contains matched Before (left) and After (right) samples. Disk I/O belongs to the
 * writer.
 */
final class WavTake extends Thread {
  private final ArrayBlockingQueue<byte[]> free, ready;
  private final File directory;
  private final int hop;
  private volatile boolean closing;
  volatile String error;
  volatile long frames;

  WavTake(File directory, int hop) throws IOException {
    super("FieldProbe WAV writer");
    this.directory = directory;
    this.hop = hop;
    int blocks = Math.max(4, (48000 + hop - 1) / hop);
    free = new ArrayBlockingQueue<>(blocks);
    ready = new ArrayBlockingQueue<>(blocks);
    for (int i = 0; i < blocks; i++) free.add(new byte[hop * 4]);
  }

  static int pcm(float value) {
    return Math.max(-32768, Math.min(32767, Math.round(value * 32768)));
  }

  void offer(float[] before, float[] after) {
    if (closing) return;
    byte[] b = free.poll();
    if (b == null) {
      error = "Storage too slow. Recording stopped at the last continuous block.";
      closing = true;
      return;
    }
    for (int i = 0; i < hop; i++) {
      int a = pcm(before[i]), z = pcm(after[i]), k = i * 4;
      b[k] = (byte) a;
      b[k + 1] = (byte) (a >> 8);
      b[k + 2] = (byte) z;
      b[k + 3] = (byte) (z >> 8);
    }
    ready.add(b);
  }

  // Called by the sole producer after its last offer.
  void finishTake() {
    closing = true;
  }

  static void header(DataOutput d, long frames, int channels) throws IOException {
    long size = frames * 2 * channels;
    d.writeBytes("RIFF");
    d.writeInt(Integer.reverseBytes((int) (36 + size)));
    d.writeBytes("WAVEfmt ");
    d.writeInt(Integer.reverseBytes(16));
    d.writeShort(Short.reverseBytes((short) 1));
    d.writeShort(Short.reverseBytes((short) channels));
    d.writeInt(Integer.reverseBytes(48000));
    d.writeInt(Integer.reverseBytes(48000 * channels * 2));
    d.writeShort(Short.reverseBytes((short) (channels * 2)));
    d.writeShort(Short.reverseBytes((short) 16));
    d.writeBytes("data");
    d.writeInt(Integer.reverseBytes((int) size));
  }

  public void run() {
    try {
      if (!directory.isDirectory() && !directory.mkdirs())
        throw new IOException("Cannot open recordings directory");
      File temporary =
          File.createTempFile(
              "FieldProbe-"
                  + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                      .format(new java.util.Date())
                  + "-",
              ".partial",
              directory);
      File destination = new File(directory, temporary.getName().replace(".partial", ".wav"));
      try (RandomAccessFile f = new RandomAccessFile(temporary, "rw")) {
        header(f, 0, 2);
        try {
          while (!closing || !ready.isEmpty()) {
            byte[] b = ready.poll(50, TimeUnit.MILLISECONDS);
            if (b == null) continue;
            if ((frames + hop) * 4 > 0xffffffffL - 36) {
              error = "WAV size limit reached";
              closing = true;
              break;
            }
            f.write(b);
            frames += hop;
            free.add(b);
          }
        } finally {
          f.setLength(44 + 4 * frames);
          f.seek(0);
          header(f, frames, 2);
        }
      }
      if (!temporary.renameTo(destination)) throw new IOException("Cannot finalize WAV");
    } catch (Exception e) {
      error = "Recording stopped: " + e.getMessage();
    } finally {
      closing = true;
    }
  }

  static void export(File take, OutputStream destination, int channel) throws IOException {
    try (RandomAccessFile f = new RandomAccessFile(take, "r");
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(destination))) {
      long bytes = f.length() - 44;
      if (bytes < 0 || bytes % 4 != 0) throw new IOException("Incomplete stereo recording");
      f.seek(44);
      header(out, bytes / 4, channel < 0 ? 2 : 1);
      byte[] block = new byte[32768];
      while (bytes > 0) {
        int n = (int) Math.min(block.length, bytes);
        f.readFully(block, 0, n);
        if (channel >= 0)
          for (int i = 0; i < n / 4; i++) {
            block[2 * i] = block[4 * i + 2 * channel];
            block[2 * i + 1] = block[4 * i + 2 * channel + 1];
          }
        out.write(block, 0, channel < 0 ? n : n / 2);
        bytes -= n;
      }
    }
  }
}
