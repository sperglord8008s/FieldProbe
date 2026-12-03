package audio.fieldprobe;

final class HelpText {
  static String forOption(String name) {
    if (name.startsWith("Reset "))
      return "Restore the default settings for "
          + name.substring(6)
          + ". Other filters keep their settings.";
    if (name.startsWith("EQ ·"))
      return "Set the gain at this frequency. Neighbouring points define the response between"
                 + " bands. Zero dB is unity.";
    if (name.startsWith("FFT ") && !name.equals("FFT subtraction") && !name.equals("FFT length"))
      return "Open the FFT engine, denoiser, frequency axis and plot options.";
    switch (name) {
      case "Start":
        return "Open the selected capture and playback devices. Stop releases both and finalizes"
                   + " any recording.";
      case "Input":
        return "Choose the microphone, pickup or audio interface. System default follows Android"
                   + " routing.";
      case "Output":
        return "Choose the playback route. The active route is shown after audio starts.";
      case "⋮":
        return "Open the audio engine, noise removal and display settings.";
      case "Spectrum":
        return "Display level against frequency above each waterfall. Frequency increases to the"
                   + " right.";
      case "Waveform":
        return "Display the minimum and maximum sample amplitudes in each time interval.";
      case "FFT subtraction":
        return "Use the learned or manually drawn spectrum to reduce matching background energy."
                   + " Switch off to bypass noise removal.";
      case "Learn noise":
        return "Measure the background with the wanted sound absent. Tools also lets you build"
                   + " continuously and freeze the result.";
      case "Noise print ▾":
      case "Curve":
        return "Choose the noise reference, EQ gain, spectral gate threshold or compressor"
                   + " threshold to edit.";
      case "Tools":
      case "Curve editor":
        return "Draw continuously, add and drag straight or smooth points, or shift the whole line"
                   + " or one segment. Hold a point for exact Hz and dB, reset or delete. Green is"
                   + " the editable curve, blue input, gold output and violet the drift-tracked"
                   + " reference.";
      case "Freehand":
        return "Drag across frequencies to paint a continuous dB curve. The stroke replaces the"
                   + " portion you draw over.";
      case "Straight points":
        return "Tap to add a point. Drag a point to move it. Levels interpolate in straight lines"
                   + " on a log-frequency axis.";
      case "Smooth points":
        return "Drag control points to adjust level and frequency. Interpolation eases into each"
                   + " point.";
      case "Move whole curve":
        return "Drag up or down to shift every frequency by the same dB amount.";
      case "Move segment":
        return "Drag between two control points to move both levels together. Add at least two"
                   + " points first.";
      case "Expand":
        return "Open the same editor at full screen size for finer touch control.";
      case "Presets":
      case "EQ presets":
        return "Choose a factory EQ or save the current curve under a name. Noise presets can store"
                   + " a complete measured FFT.";
      case "Filters":
        return "Set levels, thresholds, EQ and other filter controls. Each section has its own"
                   + " reset.";
      case "Mute":
        return "Silence playback while capture, processing, meters and recording continue.";
      case "Before":
        return "Monitor the unfiltered input, delayed to match the processed stream.";
      case "After":
        return "Monitor the output of the complete filter chain.";
      case "Diff":
        return "Listen to the aligned input minus the final output to hear what the whole chain"
                   + " changed.";
      case "Audio stack":
      case "Refresh snapshot":
        return "Capture a fixed diagnostic snapshot of FieldProbe’s streams and the devices Android"
                   + " reports. Refresh to compare after a routing change.";
      case "Reinitialize audio":
        return "Finish the current take, release the streams and focus, then reopen both devices"
                   + " and apply the selected routes again.";
      case "Request audio focus":
        return "Ask Android to give FieldProbe playback focus when streams open. Losing focus mutes"
                   + " monitoring. Android controls the grant.";
      case "Delay between devices":
        return "After capture starts, wait this long before opening playback. Use a short delay if"
                   + " an interface glitches during startup. Takes effect on the next open.";
      case "Record":
        return "Record sample-aligned Before and After tracks together. Stop recording to finalize"
                   + " the WAV. Monitor mute and tap selection do not change the recording.";
      case "Recordings":
        return "Export a completed take as a stereo comparison, either mono channel, or a pair of"
                   + " separate mono files.";
      case "FFT length":
        return "Longer windows resolve closer frequencies and increase latency. Shorter windows"
                   + " localize transients in time.";
      case "Overlap":
        return "Overlapping FFT windows update gain more often. Automatic measures processing time"
                   + " on this device.";
      case "Reduce artifacts (FIR)":
        return "Design a tapered finite impulse response from each gain curve and apply it by"
                   + " linear convolution. This costs additional FFTs and broadens very narrow"
                   + " features.";
      case "Convolve L/R":
        return "Request stereo capture. The right-channel spectrum filters the left channel so"
                   + " shared frequencies pass more strongly. Output is mono. Requires a stereo"
                   + " input route.";
      case "Removal method":
        return "Wiener estimates wanted power, subtraction removes a scaled reference magnitude,"
                   + " and statistical gating tests each bin against background variability.";
      case "Strength":
      case "Noise subtraction":
        return "Scale the background reference used in the removal calculation. 100% uses the"
                   + " reference as measured and 0% bypasses removal.";
      case "Maximum attenuation":
        return "Limit how far noise removal can turn down a frequency bin.";
      case "Learn duration":
        return "Set the averaging interval for a timed noise capture. Continuous building runs"
                   + " until frozen.";
      case "Neighbour smoothing radius":
        return "Blend similar gain decisions across this many FFT bins to reduce isolated tones.";
      case "Gain opening":
        return "Time for spectral gain to rise when signal should pass. Short times preserve"
                   + " attacks.";
      case "Gain closing":
        return "Time for spectral gain to fall when suppression begins. Longer times smooth"
                   + " transitions.";
      case "Wiener estimate memory":
        return "Control how long the Wiener estimator retains its previous wanted-signal estimate.";
      case "Statistical threshold (tenths of σ)":
        return "Set the statistical gate margin above average background in tenths of a standard"
                   + " deviation.";
      case "Statistical gate soft knee":
        return "Set the dB interval over which the statistical gate changes from attenuation to"
                   + " passing the signal.";
      case "Protect sudden onsets":
        return "Let a strong, sudden rise open the Wiener filter quickly to preserve transients.";
      case "Follow slow background drift (±3 dB)":
        return "Track low-energy background changes within about 3 dB of the original print. The"
                   + " violet trace shows the tracking reference.";
      case "Background tracking time":
        return "Set how slowly eligible bins follow changes in background power.";
      case "Clear noise print":
        return "Remove the manual reference and the measured print associated with the current or"
                   + " most recent input and FFT setup.";
      case "History":
        return "Set the visible duration from newest at the top to oldest at the bottom of both"
                   + " waterfalls.";
      case "Plot updates":
        return "Limit plot refresh rate or let it adapt to workload. Audio continues"
                   + " independently.";
      case "Analysis window":
        return "Choose the window for the visual FFT. Window shape trades frequency resolution"
                   + " against spectral leakage.";
      case "Waterfall palette":
        return "Select colours used to represent sound levels in both waterfalls.";
      case "Log frequency axis":
        return "Use equal spacing per octave, or switch off for equal spacing per hertz.";
      case "Display range below 0 dBFS":
        return "Set the lower level shown by the waterfall colours and spectrum traces.";
      case "Frequency floor":
      case "Frequency ceiling":
        return "Set the visible low or high frequency limit for graphs. Processing still covers the"
                   + " full spectrum.";
      case "Time span":
        return "Choose how much recent audio each waveform trace shows.";
      case "Shared auto range":
        return "Scale both waveform panels together so their amplitudes can be compared directly.";
      case "Manual display gain":
        return "Magnify the waveform when auto range is off. Recorded and monitored levels are"
                   + " unaffected.";
      case "Mains notch":
        return "Suppress a narrow band at the selected mains frequency. Select Off to retain hum"
                   + " for diagnosis.";
      case "Notch harmonic count":
        return "Also notch integer multiples of the mains frequency, up to this total number of"
                   + " notches.";
      case "Notch Q":
        return "Higher Q makes each mains notch narrower.";
      case "Rumble high-pass · 0 off":
        return "Attenuate low frequencies below the cutoff. Zero disables the high-pass.";
      case "Band-pass":
        return "Attenuate frequencies below the lower edge and above the upper edge.";
      case "Lower edge":
      case "Upper edge":
        return "Set a cutoff of the band-pass in hertz.";
      case "Noise gate":
        return "Reduce the full-band output when its RMS level falls below the threshold.";
      case "Gate attack":
      case "Gate release":
        return "Set how quickly the full-band gate opens or closes in response to a threshold"
                   + " crossing.";
      case "Gate threshold":
        return "RMS level below which the full-band gate closes, in dB relative to full scale.";
      case "Spectral gate":
        return "Gate each FFT bin against the frequency-dependent threshold drawn on the Spectral"
                   + " gate graph.";
      case "Spectral gate floor":
        return "Set gain for bins below the spectral gate threshold. Zero dB passes the bin.";
      case "Spectral compressor":
        return "Apply independent gain above the compressor threshold drawn for each frequency.";
      case "Ratio (hundredths to one)":
        return "200 means 2:1 compression, 100 means unity, and values below 100 expand levels"
                   + " above threshold.";
      case "Amplifier":
        return "Set final digital output gain. Positive gain can clip loud signals.";
      case "Show input analysis":
      case "Show output analysis":
        return "Overlay the live input (blue) or output (gold) spectrum on the middle editor.";
      case "Lock point frequency":
        return "Allow vertical level changes while keeping the selected point at its existing"
                   + " frequency.";
      case "Analysis floor":
        return "Set the bottom of the live overlay scale independently of the editable curve. The"
                   + " top of the overlay is 0 dBFS.";
      case "Graph minimum":
      case "Graph maximum":
        return "Set the visible dB limits for curve editing. EQ has its own gain range.";
      case "?":
        return "Tap a question mark beside a control, or hold a main-screen button for its"
                   + " description.";
      default:
        return "Open " + name + " to adjust this part of the audio chain.";
    }
  }
}
