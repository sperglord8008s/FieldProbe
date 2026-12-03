"""Exercise the installed preview through its visible controls on an Android emulator."""
import re
import subprocess
import time
import wave
import xml.etree.ElementTree as ET
from io import BytesIO

APP = "audio.fieldprobe.preview"


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True).strip()


def screen():
    adb("shell", "uiautomator", "dump", "/sdcard/fieldprobe-ui.xml")
    return ET.fromstring(adb("shell", "cat", "/sdcard/fieldprobe-ui.xml"))


def locate(text, attr="text", timeout=20):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        nodes = list(screen().iter("node"))
        for node in nodes:
            if node.get(attr, "").casefold() == text.casefold() and node.get("enabled") == "true":
                return list(map(int, re.findall(r"\d+", node.get("bounds"))))
        time.sleep(.25)
    raise RuntimeError(f"{text!r} unavailable: {[n.get('text') for n in nodes if n.get('text')]}")


def tap(text, attr="text"):
    print("Tap", text, flush=True)
    x1, y1, x2, y2 = locate(text, attr)
    adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))


def main():
    adb("shell", "pm", "grant", APP, "android.permission.RECORD_AUDIO")
    adb("shell", "am", "start", "-n", APP + "/audio.fieldprobe.Main")
    tap("Expand")
    tap("Tools")
    tap("Freehand")
    description = "Editable frequency curve. Hold a point for exact frequency and level. Editor tools are available below."
    x1, y1, x2, y2 = locate(description, "content-desc")
    adb("shell", "input", "swipe", str((x1+x2)//2), str((y1+y2)//2),
        str((x1+3*x2)//4), str((y1+2*y2)//3), "400")
    tap("Done")
    tap("Noise print ▾")
    tap("Equalizer")
    tap("Tools")
    tap("Presets")
    tap("Low vibration")
    tap("Filters")
    tap("Explain Noise subtraction", "content-desc")
    tap("Got it")
    tap("Reset Subtraction")
    tap("Done")
    tap("Audio stack")
    tap("Refresh snapshot")
    tap("Done")
    tap("Start")
    tap("Record")
    time.sleep(1)
    tap("Stop rec")
    tap("Audio stack")
    tap("Reinitialize audio")
    tap("Done")
    locate("Record")
    tap("Stop")
    tap("Recordings")
    # Read the private test take from this debuggable installation.
    names = adb("shell", "run-as", APP, "ls", "files/takes").splitlines()
    take = next(n for n in names if n.endswith(".wav"))
    data = subprocess.check_output(["adb", "exec-out", "run-as", APP, "cat", "files/takes/" + take])
    with wave.open(BytesIO(data)) as wav:
        assert (wav.getnchannels(), wav.getframerate(), wav.getsampwidth()) == (2, 48000, 2)
        assert wav.getnframes() >= 24000
    print("Android touch editing, preset, reset, help, audio snapshot, reopen and stereo recording passed.")


if __name__ == "__main__":
    try:
        main()
    except Exception:
        print(adb("logcat","-d","-t","400","AndroidRuntime:E","AudioRecord:E","AudioTrack:E","*:S"))
        raise
