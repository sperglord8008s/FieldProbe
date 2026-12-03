package audio.fieldprobe;

/** A bounded single-producer/single-consumer queue isolates drawing and visual FFTs from audio. */
final class DisplayWorker extends Thread {
  private final Processor dsp;
  private final Scope scope;
  private final float[][] raw, out;
  private final long[] indices = new long[8];
  private volatile long written, read;
  private long clock;
  private volatile boolean active = true;

  DisplayWorker(Processor dsp, Scope scope) {
    super("FieldProbe plots");
    this.dsp = dsp;
    this.scope = scope;
    raw = new float[8][dsp.H];
    out = new float[8][dsp.H];
  }

  void offer(float[] a, float[] b) {
    clock += dsp.H;
    if (written - read >= 8) return;
    int slot = (int) (written % 8);
    System.arraycopy(a, 0, raw[slot], 0, dsp.H);
    System.arraycopy(b, 0, out[slot], 0, dsp.H);
    indices[slot] = clock;
    written++;
  }

  void finish() {
    active = false;
    interrupt();
    try {
      join(1000);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Override
  public void run() {
    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
    while (active) {
      if (read == written) {
        try {
          Thread.sleep(2);
        } catch (InterruptedException e) {
          return;
        }
        continue;
      }
      int slot = (int) (read % 8);
      scope.accept(dsp, raw[slot], out[slot], indices[slot], written - read > 3);
      read++;
    }
  }
}
