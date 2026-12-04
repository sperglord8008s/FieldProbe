
<img width="1080" height="2238" alt="Screenshot_20261205-055142" src="https://github.com/user-attachments/assets/d84df461-146b-466f-b1c9-dae977098996" />
# FieldProbe 0.4.0

An offline Android listening instrument for mechanical stethoscopes, contact microphones and inductive pickups connected through a phone-compatible audio interface. Android 7 and newer. No network permission, accounts or plugin host.

## First listen
1. Connect the pickup and headphones. Choose **Input** and **Output** at the top. Tap **Start**. The route line reports the active Android devices.
2. With the wanted sound absent, keep the pickup coupling and input gain steady. Tap **Learn noise** for a two-second reference capture. Learning starts with the first complete FFT window captured after the request, so a sound that just stopped stays out of the profile. FieldProbe saves the result locally.
3. Choose **After** to listen to the processed signal or **Before** to hear the time-aligned input. **Diff** auditions input minus final output. With other filters flat, this lets you hear what noise removal took away. Switch **FFT subtraction** off and on for a direct comparison.
4. **Spectrum / Waveform** changes both gold traces together. Both waterfalls keep scrolling. Tap a waterfall to align the time cursor across panels. The middle panel opens on the actual noise print. Both waterfalls put the newest sample time at the top and frequency across the width. **Filters** sits immediately above the lower display. The top-right menu and the FFT button open **Advanced**.

## Editing a spectrum

The green line is the noise reference, EQ response, spectral gate threshold or compressor threshold selected in the middle panel. Input and output overlays use blue and gold. The violet trace shows the background estimate when drift tracking is enabled. Editor dB limits and the live analysis floor are independent. **Expand** gives the editor the screen.

**Tools** offers freehand drawing, straight or smooth points, segment nudging and whole-curve level shifts. Hold a point for numeric Hz/dB entry, deletion or reset. Enable frequency lock for vertical drags. EQ starts with ten octave bands and accepts extra points. Presets include Flat, Low vibration, Speech clarity, High-frequency detail and Midrange isolation. All four curve types support named local presets. **Tools → Processing presets** saves the whole filter chain, graph settings and current reference together. Recalling a setup reopens active streams and finalizes a running take. A manual noise print travels with the settings across inputs. Timed or continuous learning replaces the manual print with a device-specific measurement. Clear removes the manual print and the measurement for the selected running or last-used input/FFT combination.

Enable spectral gating and compression in **Filters**. The green curve sets a separate threshold for each FFT bin. The ratio control reads 200 for 2:1, 100 for unity and 50 for 0.5:1 expansion. A separate full-band RMS gate is available. The optional FIR path tapers and limits each measured impulse response before linear overlap-add convolution. **Convolve L/R** weights the left spectrum with the normalized right magnitude. This cross-synthesis mode requires a stereo capture route. These algorithms are FieldProbe implementations. ReaFIR binary presets, the historical 0.x algorithm and DAW automation are outside the app's file and host interfaces.

Tap **?** beside a setting or hold a main-screen button for help. Reset buttons in Filters affect one section at a time. Clear noise print is separate from resetting subtraction settings.

## Routes and recording

**Audio stack** takes a static snapshot of devices, reported rates/channel counts, requested and routed endpoints, stream sessions, focus and underruns. Refresh captures a new snapshot. Reinitialize releases the current streams, finalizes a recording, requests focus if enabled and reapplies preferred devices. Set the delay between capture and playback to 0–2000 ms. Android and attached hardware determine which routes and focus requests succeed.

Start audio and tap **Record**. **Stop rec**, session stop, reinitialization, or leaving the foreground finalizes a 48 kHz stereo PCM16 WAV. Left is the delay-aligned Before stream, right is After. Monitor selection and mute are independent. **Recordings** exports a stereo comparison, either mono channel, or both mono WAVs into one folder. Completed takes stay in the app until exported or app data is removed. Writer overload ends the take at the last continuous block. Each take is limited by the standard RIFF size field.

The Actions preview uses the separate application ID `audio.fieldprobe.preview`, so it can be installed alongside the original app. It has its own settings and recordings. The standard Gradle build continues to use `audio.fieldprobe`.

## Learning a profile
By default, the app estimates background power per frequency bin, freezes that reference, and uses a decision-directed Wiener gain. A rapid rise above the learned background can open a bin quickly to preserve an onset. Temporal gain smoothing, similarity-weighted neighbour smoothing, a configurable attenuation floor and overlap-add synthesis reduce abrupt gain changes. A frozen reference helps preserve new steady mechanical tones. A weak target sharing the background's spectrum can still be attenuated. Longer FFTs can spread brief events in time.

Three causal methods use the same measured profile:
- **Decision-directed Wiener** estimates wanted-to-background power using the current frame and the preceding estimate. This is the default for a first listen.
- **Smoothed spectral subtraction** subtracts the learned RMS magnitude scaled by the requested strength. This is a useful baseline for direct listening comparisons.
- **Statistical spectral gate** learns the mean and standard deviation of log magnitude per bin, opens above a configurable threshold, and uses a soft knee. This adapts the threshold to the variability of each part of the background.

The reference contains RMS magnitude, mean log magnitude and log-magnitude standard deviation. Optional slow tracking is bounded to ±3 dB around the original background power and updates only eligible low-energy bins. Tracking affects the current session. Relearn whenever you change the transducer, coupling or input gain. The saved profile key uses Android's input identity, FFT length and analysis-window family. Relearn after upgrading from 0.1 or 0.2.

The statistical gate builds on the approach described in [Sainburg and Gentner, 2025](https://doi.org/10.1038/s41598-025-13108-x). FieldProbe's causal gain smoothing and soft knee are implementation choices. For the decision-directed estimator and onset trade-offs, see [Cohen, 2004](https://israelcohen.com/wp-content/uploads/2018/05/icassp04.pdf). No neural model or speech classifier is involved.

## Filters and controls
The final signal path is noise-profile removal, editable frequency-curve EQ and optional band-pass in the spectral domain, inverse FFT, rumble high-pass, optional mains notches, RMS gate, digital gain and full-scale clamp. Digital gain cannot recover clipping at the input. The mains filter supports 50 Hz or 60 Hz, one to five harmonics and adjustable Q. It is off initially because those frequencies may be precisely what the coil is looking for.

**Advanced** exposes FFT length (128–32768), automatic or manual overlap (2×, 4×, 8×), denoising method, strength, depth, profile duration, transition times, bin smoothing, estimator memory, onset protection, statistical threshold/knee and drift tracking. The plots have adjustable frequency limits, linear/log scale, dB range, colour palette, history, analysis window and update rate. Waveform span, shared auto-range and manual display gain are adjustable. Filter settings persist. Mute is the initial listening mode.

## Timing and device behaviour
Audio uses 16-bit PCM at 48 kHz. Convolve L/R requests stereo input and monitors the left channel filtered by the right-channel magnitude spectrum. Baseline FFT length is 4096, giving 11.72 Hz bin spacing. At startup, automatic mode times representative DSP blocks and selects 8×, 4× or 2× overlap with a scheduling margin. More overlap gives more frequent gain updates. FFT length controls time/frequency resolution and can be set independently. The STFT alignment delay is (FFT length − hop length) / 48000 seconds, plus device and buffering latency. Both monitor taps share that alignment delay.

The plots run on a separate worker with a bounded audio-block queue. A busy display can drop visual data and reduce automatic refresh rate. Plot history is driven by sample time. A display queue gap clears stale history. Advanced reports the active transform, recent DSP processing load and Android's playback underrun count. Those figures help assess a particular handset.

Capture requests Android's unprocessed source when advertised, then voice recognition as the default alternative. Bluetooth call routing requires Android 12+ and uses the communication source. Device combinations depend on Android and the attached hardware. Changing devices reopens both streams. A detected route change stops the session. Leaving the foreground releases audio.

## Build and regression checks
Open the project in Android Studio, or use JDK 17, Android SDK 35 and the included Gradle 8.9 wrapper. Run `./gradlew assembleDebug`. The debug APK is written to `app/build/outputs/apk/debug/`. Installing over an existing copy requires the same signing key.

Run the pure Java DSP checks independently of Android:
```sh
mkdir -p build/check
javac -d build/check app/src/main/java/audio/fieldprobe/{Processor,Biquads,FirBank,SpectralCurve,WavTake}.java tests/*.java
java -cp build/check audio.fieldprobe.ProcessorCheck
java -cp build/check audio.fieldprobe.QualityCheck
java -cp build/check audio.fieldprobe.EditorCheck
```

At 4096 points and 4× overlap the mixed-signal check learns 50 Hz hum plus seeded white noise, then introduces a 997 Hz tone and repeated 10 ms damped 3.1 kHz bursts. Values below give output/input gain for each measured component. Burst gain uses projection against the known clean burst. The RMS measurement covers a background-only interval.

| Method | 50 Hz | Background RMS | 997 Hz | Burst |
|---|---:|---:|---:|---:|
| Decision-directed Wiener | −20.00 dB | −19.38 dB | −0.04 dB | −0.57 dB |
| Smoothed subtraction | −19.96 dB | −18.99 dB | −0.15 dB | −1.16 dB |
| Statistical gate | −20.00 dB | −19.89 dB | −0.02 dB | −0.69 dB |

Other checks cover bypass reconstruction for every supported FFT/overlap pair, notch selectivity, gain, EQ, gate and band-pass response. The synthetic tests do not establish freedom from audible artifacts, a comparison with ReaFIR, calibrated physical measurements or performance on a particular phone.
<img width="1080" height="2400" alt="Screenshot_20261205-055153" src="https://github.com/user-attachments/assets/ec88b2d0-884e-4327-9d84-ac2e8bf22f07" />
<img width="1080" height="2400" alt="Screenshot_20261205-055221" src="https://github.com/user-attachments/assets/96b547ea-2589-4a07-81bf-f49fab3ae2fb" />
<img width="1080" height="2400" alt="Screenshot_20261205-055234" src="https://github.com/user-attachments/assets/48cb575b-0653-4ac4-b16a-56ef43e9440e" />
<img width="1080" height="2400" alt="Screenshot_20261205-055246" src="https://github.com/user-attachments/assets/e7edb838-6505-4a9e-9e17-9f7c5f0a38ef" />
<img width="1080" height="2400" alt="Screenshot_20261205-055305" src="https://github.com/user-attachments/assets/993fa69b-776c-4a0c-9300-016bb2c42eea" />

