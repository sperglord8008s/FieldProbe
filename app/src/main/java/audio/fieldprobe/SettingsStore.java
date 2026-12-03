package audio.fieldprobe;

import android.content.*;

final class SettingsStore {
  static String encode(SpectralCurve c) {
    if (c == null) return null;
    try {
      return android.util.Base64.encodeToString(c.bytes(), android.util.Base64.NO_WRAP);
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e);
    }
  }

  static SpectralCurve decode(String s, SpectralCurve fallback) {
    if (s == null) return fallback;
    try {
      return SpectralCurve.read(android.util.Base64.decode(s, android.util.Base64.DEFAULT));
    } catch (IllegalArgumentException | java.io.IOException e) {
      return fallback;
    }
  }

  static void load(Context c, Processor.Settings s) {
    read(c.getSharedPreferences("dsp-options", 0), s);
  }

  static void read(SharedPreferences p, Processor.Settings s) {
    s.spectralGate = p.getBoolean("spectralGate", s.spectralGate);
    s.compress = p.getBoolean("compress", s.compress);
    s.stereoFilter = p.getBoolean("stereoFilter", s.stereoFilter);
    s.fir = p.getBoolean("fir", s.fir);
    s.analysisIn = p.getBoolean("analysisIn", s.analysisIn);
    s.analysisOut = p.getBoolean("analysisOut", s.analysisOut);
    s.lockHz = p.getBoolean("lockHz", s.lockHz);
    s.requestFocus = p.getBoolean("requestFocus", s.requestFocus);
    s.gateFloor = p.getInt("gateFloor", s.gateFloor);
    s.ratio100 = p.getInt("ratio100", s.ratio100);
    s.startupDelay = p.getInt("startupDelay", s.startupDelay);
    s.analysisFloor = p.getInt("analysisFloor", s.analysisFloor);
    s.graphLow = p.getInt("graphLow", s.graphLow);
    s.graphHigh = p.getInt("graphHigh", s.graphHigh);
    s.eqLow = p.getInt("eqLow", s.eqLow);
    s.eqHigh = p.getInt("eqHigh", s.eqHigh);
    s.eq = decode(p.getString("eq", null), null);
    s.manualNoise = decode(p.getString("manualNoise", null), null);
    s.gateCurve = decode(p.getString("gateCurve", null), s.gateCurve);
    s.compCurve = decode(p.getString("compCurve", null), s.compCurve);
    s.subtract = p.getBoolean("subtract", s.subtract);
    s.band = p.getBoolean("band", s.band);
    s.gate = p.getBoolean("gate", s.gate);
    s.amount = p.getInt("amount", s.amount);
    s.lower = p.getInt("lower", s.lower);
    s.upper = p.getInt("upper", s.upper);
    s.threshold = p.getInt("threshold", s.threshold);
    s.bass = p.getInt("bass", s.bass);
    s.mid = p.getInt("mid", s.mid);
    s.treble = p.getInt("treble", s.treble);
    s.gain = p.getInt("gain", s.gain);
    s.thresholdTenths = p.getInt("thresholdTenths", s.thresholdTenths);
    s.kneeDb = p.getInt("kneeDb", s.kneeDb);
    s.viewWave = p.getBoolean("viewWave", false);
    s.method = p.getInt("method", s.method);
    s.memoryMs = p.getInt("memoryMs", s.memoryMs);
    s.protectOnsets = p.getBoolean("protectOnsets", s.protectOnsets);
    s.trackNoise = p.getBoolean("trackNoise", s.trackNoise);
    s.trackSeconds = p.getInt("trackSeconds", s.trackSeconds);
    s.fftSize = p.getInt("fftSize", s.fftSize);
    s.overlapChoice = p.getInt("overlapChoice", s.overlapChoice);
    s.depth = p.getInt("depth", s.depth);
    s.smoothBins = p.getInt("smoothBins", s.smoothBins);
    s.closeMs = p.getInt("closeMs", s.closeMs);
    s.openMs = p.getInt("openMs", s.openMs);
    s.learnMs = p.getInt("learnMs", s.learnMs);
    s.mainsHz = p.getInt("mainsHz", s.mainsHz);
    s.harmonics = p.getInt("harmonics", s.harmonics);
    s.notchQ = p.getInt("notchQ", s.notchQ);
    s.rumbleHz = p.getInt("rumbleHz", s.rumbleHz);
    s.gateAttack = p.getInt("gateAttack", s.gateAttack);
    s.gateRelease = p.getInt("gateRelease", s.gateRelease);
    s.dbRange = p.getInt("dbRange", s.dbRange);
    s.minHz = p.getInt("minHz", s.minHz);
    s.maxHz = p.getInt("maxHz", s.maxHz);
    s.historySec = p.getInt("historySec", s.historySec);
    s.waveMs = p.getInt("waveMs", s.waveMs);
    s.waveDb = p.getInt("waveDb", s.waveDb);
    s.updateHz = p.getInt("updateHz", s.updateHz);
    s.palette = p.getInt("palette", s.palette);
    s.viewWindow = p.getInt("viewWindow", s.viewWindow);
    s.autoWave = p.getBoolean("autoWave", s.autoWave);
    s.logFreq = p.getBoolean("logFreq", s.logFreq);
  }

  static void save(Context c, Processor.Settings s) {
    write(c.getSharedPreferences("dsp-options", 0).edit(), s, s.manualNoise);
  }

  static void write(SharedPreferences.Editor p, Processor.Settings s, SpectralCurve print) {
    p.putBoolean("subtract", s.subtract);
    p.putBoolean("band", s.band);
    p.putBoolean("gate", s.gate);
    p.putInt("amount", s.amount);
    p.putInt("lower", s.lower);
    p.putInt("upper", s.upper);
    p.putInt("threshold", s.threshold);
    p.putInt("bass", s.bass);
    p.putInt("mid", s.mid);
    p.putInt("treble", s.treble);
    p.putInt("gain", s.gain);
    p.putInt("thresholdTenths", s.thresholdTenths);
    p.putInt("kneeDb", s.kneeDb);
    p.putBoolean("viewWave", s.viewWave);
    p.putInt("method", s.method);
    p.putInt("memoryMs", s.memoryMs);
    p.putBoolean("protectOnsets", s.protectOnsets);
    p.putBoolean("trackNoise", s.trackNoise);
    p.putInt("trackSeconds", s.trackSeconds);
    p.putInt("fftSize", s.fftSize);
    p.putInt("overlapChoice", s.overlapChoice);
    p.putInt("depth", s.depth);
    p.putInt("smoothBins", s.smoothBins);
    p.putInt("closeMs", s.closeMs);
    p.putInt("openMs", s.openMs);
    p.putInt("learnMs", s.learnMs);
    p.putInt("mainsHz", s.mainsHz);
    p.putInt("harmonics", s.harmonics);
    p.putInt("notchQ", s.notchQ);
    p.putInt("rumbleHz", s.rumbleHz);
    p.putInt("gateAttack", s.gateAttack);
    p.putInt("gateRelease", s.gateRelease);
    p.putInt("dbRange", s.dbRange);
    p.putInt("minHz", s.minHz);
    p.putInt("maxHz", s.maxHz);
    p.putInt("historySec", s.historySec);
    p.putInt("waveMs", s.waveMs);
    p.putInt("waveDb", s.waveDb);
    p.putInt("updateHz", s.updateHz);
    p.putInt("palette", s.palette);
    p.putInt("viewWindow", s.viewWindow);
    p.putBoolean("autoWave", s.autoWave);
    p.putBoolean("logFreq", s.logFreq);
    p.putBoolean("spectralGate", s.spectralGate);
    p.putBoolean("compress", s.compress);
    p.putBoolean("stereoFilter", s.stereoFilter);
    p.putBoolean("fir", s.fir);
    p.putBoolean("analysisIn", s.analysisIn);
    p.putBoolean("analysisOut", s.analysisOut);
    p.putBoolean("lockHz", s.lockHz);
    p.putBoolean("requestFocus", s.requestFocus);
    p.putInt("gateFloor", s.gateFloor);
    p.putInt("ratio100", s.ratio100);
    p.putInt("startupDelay", s.startupDelay);
    p.putInt("analysisFloor", s.analysisFloor);
    p.putInt("graphLow", s.graphLow);
    p.putInt("graphHigh", s.graphHigh);
    p.putInt("eqLow", s.eqLow);
    p.putInt("eqHigh", s.eqHigh);
    p.putString("eq", encode(s.eq));
    p.putString("manualNoise", encode(print));
    p.putString("gateCurve", encode(s.gateCurve));
    p.putString("compCurve", encode(s.compCurve));
    p.apply();
  }
}
