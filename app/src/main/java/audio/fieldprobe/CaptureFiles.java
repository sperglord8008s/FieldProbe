package audio.fieldprobe;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import java.io.*;
import java.util.Arrays;
import java.util.Collections;

final class CaptureFiles {
  private static final int EXPORT = 81, PAIR = 82;
  private final Main main;
  private final File directory;
  private File selected;
  private int channel;

  CaptureFiles(Main main, Bundle state) {
    this.main = main;
    directory = new File(main.getFilesDir(), "takes");
    if (state != null && state.getString("take") != null) {
      selected = new File(directory, new File(state.getString("take")).getName());
      channel = state.getInt("channel");
    }
  }

  void save(Bundle state) {
    if (selected != null) {
      state.putString("take", selected.getName());
      state.putInt("channel", channel);
    }
  }

  void choose() {
    File[] takes = directory.listFiles((d, n) -> n.endsWith(".wav"));
    if (takes == null || takes.length == 0) {
      main.notice("Start audio, tap Record, then Stop rec to finish a take.");
      return;
    }
    Arrays.sort(takes, Collections.reverseOrder());
    String[] names = new String[takes.length];
    for (int i = 0; i < takes.length; i++)
      names[i] =
          takes[i].getName()
              + " · "
              + String.format(java.util.Locale.US, "%.1f s", (takes[i].length() - 44) / 192000.);
    new AlertDialog.Builder(main)
        .setTitle("Recordings · 48 kHz PCM")
        .setItems(
            names,
            (d, i) -> {
              selected = takes[i];
              new AlertDialog.Builder(main)
                  .setTitle("Export recording")
                  .setItems(
                      new String[] {
                        "Stereo WAV · Before L / After R",
                        "Before only · mono WAV",
                        "After only · mono WAV",
                        "Both mono WAVs to a folder"
                      },
                      (x, j) -> {
                        channel = j - 1;
                        Intent intent =
                            j == 3
                                ? new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                                : new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                    .addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("audio/wav")
                                    .putExtra(Intent.EXTRA_TITLE, name(selected, channel));
                        main.startActivityForResult(intent, j == 3 ? PAIR : EXPORT);
                      })
                  .show();
            })
        .show();
  }

  private static String name(File file, int ch) {
    return file.getName()
        .replace(".wav", (ch < 0 ? "-comparison" : ch == 0 ? "-before" : "-after") + ".wav");
  }

  void result(int req, int result, Intent data) {
    if ((req != EXPORT && req != PAIR)
        || result != Activity.RESULT_OK
        || data == null
        || data.getData() == null
        || selected == null) return;
    final File take = selected;
    final int ch = channel;
    final Uri uri = data.getData();
    ContentResolver resolver = main.getContentResolver();
    new Thread(
            () -> {
              String message;
              try {
                if (req == PAIR) {
                  Uri parent =
                      DocumentsContract.buildDocumentUriUsingTree(
                          uri, DocumentsContract.getTreeDocumentId(uri));
                  for (int i = 0; i < 2; i++) {
                    Uri child =
                        DocumentsContract.createDocument(
                            resolver, parent, "audio/wav", name(take, i));
                    if (child == null) throw new IOException("Could not create " + name(take, i));
                    export(take, child, i);
                  }
                } else export(take, uri, ch);
                message = req == PAIR ? "Exported Before and After WAVs" : "Exported WAV";
              } catch (Exception e) {
                message = "Export incomplete. Original take retained. " + e.getMessage();
              }
              final String status = message;
              main.runOnUiThread(() -> main.notice(status));
            },
            "FieldProbe WAV export")
        .start();
  }

  private void export(File take, Uri dest, int ch) throws IOException {
    OutputStream out = main.getContentResolver().openOutputStream(dest, "wt");
    if (out == null) throw new IOException("Destination unavailable");
    WavTake.export(take, out, ch);
  }
}
