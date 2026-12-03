package audio.fieldprobe;

import android.content.Context;
import android.media.*;
import android.os.Build;
import java.util.Arrays;
import java.text.DateFormat;
import java.util.Date;

final class AudioStack {
  static String snapshot(Main main,Session session,AudioDeviceInfo input,AudioDeviceInfo output) {
    AudioManager manager=main.getSystemService(AudioManager.class);
    StringBuilder s=new StringBuilder(DateFormat.getDateTimeInstance().format(new Date()));
    s.append("\nRequested input: ").append(Main.deviceLabel(input))
     .append("\nRequested output: ").append(Main.deviceLabel(output))
     .append("\nAudio mode: ").append(manager.getMode())
     .append("\nNative output: ").append(manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE))
     .append(" Hz · ").append(manager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)).append(" frames/buffer");
    if(session!=null) s.append("\n").append(session.stackState).append("\nFocus: ").append(session.focusState)
      .append("\nRoute: ").append(session.route).append("\nPlayback underruns: ").append(session.underruns);
    if(Build.VERSION.SDK_INT>=31) s.append("\nCommunication device: ").append(manager.getCommunicationDevice()==null?"None":Main.deviceLabel(manager.getCommunicationDevice()));
    for(boolean in:new boolean[]{true,false}){
      s.append(in?"\n\nInputs":"\n\nOutputs");
      for(AudioDeviceInfo d:manager.getDevices(in?AudioManager.GET_DEVICES_INPUTS:AudioManager.GET_DEVICES_OUTPUTS))
        s.append("\n").append(Main.deviceLabel(d)).append("\n  Rates ").append(list(d.getSampleRates()))
         .append(" · channels ").append(list(d.getChannelCounts())).append(" · encodings ").append(list(d.getEncodings()));
    }
    return s.toString();
  }
  private static String list(int[] a){return a.length==0?"unspecified":Arrays.toString(a);}
}
