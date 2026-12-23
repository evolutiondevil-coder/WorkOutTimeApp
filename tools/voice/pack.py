"""Puts the recordings of record.py in the app, as Opus. Needs numpy and libopus.

Usage: python tools/voice/pack.py REC_DIR BITRATE [voice...]

Writes app/src/main/assets/voice: units.txt (the phrases, one per line) and one <voice>.bank for
every voice; VoiceBank.kt describes the format.
"""

import ctypes
import ctypes.util
import struct
import sys
from pathlib import Path

import numpy as np

import units

RATE, FRAME = 24000, 480
ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets/voice"
# The voice of Глас БГ -> the name of its file in the app.
NAMES = {"woman": "iva", "woman2": "viktoria", "woman3": "raya", "man": "boris", "man2": "kaloyan", "man3": "martin"}
# opus_defines.h
AUDIO, SET_BITRATE, SET_VBR, SET_COMPLEXITY, SET_SIGNAL, GET_LOOKAHEAD, RESET, VOICE = 2049, 4002, 4006, 4010, 4024, 4027, 4028, 3001


LEVEL = -14.0  # dB, how loud speech is in a phrase: the coach has to be heard over music
EVEN = 0.5  # how much of a phrase's difference from LEVEL is taken away: sentences end quietly
CEILING = 0.85  # Opus goes a little over it


def level(x):
    """How loud [x] is where there is speech, in dB."""
    n = RATE // 50
    power = (x[:len(x) // n * n].reshape(-1, n).astype(np.float64) ** 2).mean(1) / 32768 ** 2
    return 10 * np.log10(power[power > power.max() / 1000].mean())


def louder(x, gain):
    """[x] raised by [gain] dB, with the peaks turned down smoothly (over 5 ms) instead of cut."""
    x = x.astype(np.float64) / 32768 * 10 ** (gain / 20)
    reach = RATE // 200
    peak = np.lib.stride_tricks.sliding_window_view(np.pad(np.abs(x), reach), 2 * reach + 1).max(1)
    need = np.minimum(1, CEILING / np.maximum(peak, 1e-9))
    window = np.hanning(2 * reach + 1)
    smooth = np.convolve(np.pad(need, reach, mode="edge"), window / window.sum(), "valid")
    return np.round(np.clip(x * smooth, -CEILING, CEILING) * 32767).astype(np.int16)


class Encoder:
    def __init__(self, bitrate):
        self.lib = ctypes.CDLL(ctypes.util.find_library("opus") or "libopus.so.0")
        self.lib.opus_encoder_create.restype = ctypes.c_void_p
        err = ctypes.c_int()
        self.enc = ctypes.c_void_p(self.lib.opus_encoder_create(RATE, 1, AUDIO, ctypes.byref(err)))
        assert err.value == 0
        for request, value in ((SET_BITRATE, bitrate), (SET_VBR, 1), (SET_COMPLEXITY, 10), (SET_SIGNAL, VOICE)):
            assert self.lib.opus_encoder_ctl(self.enc, request, ctypes.c_int(value)) == 0
        delay = ctypes.c_int()
        self.lib.opus_encoder_ctl(self.enc, GET_LOOKAHEAD, ctypes.byref(delay))
        self.delay = delay.value
        self.buf = ctypes.create_string_buffer(255)

    def packets(self, x):
        self.lib.opus_encoder_ctl(self.enc, RESET)
        x = np.pad(x, (0, -(len(x) + self.delay) % FRAME + self.delay)).astype(np.int16)
        out = bytearray()
        for i in range(0, len(x), FRAME):
            frame = x[i:i + FRAME].tobytes()
            n = self.lib.opus_encode(self.enc, frame, FRAME, self.buf, 255)
            assert n > 0
            out += bytes([n]) + self.buf.raw[:n]
        return bytes(out)


def main():
    rec, bitrate = Path(sys.argv[1]), int(sys.argv[2])
    keys = sorted(units.units())
    ASSETS.mkdir(parents=True, exist_ok=True)
    (ASSETS / "units.txt").write_text("\n".join(keys) + "\n", encoding="utf-8")
    enc = Encoder(bitrate)
    for voice in sys.argv[3:] or NAMES:
        name = NAMES[voice]
        clips = {}
        for part in rec.glob(f"{voice}-*.npz"):
            clips.update(np.load(part))
        if set(keys) - set(clips):
            print(voice, "is not recorded yet")
            continue
        usual = float(np.median([level(x) for x in clips.values()]))
        at, index, body = 12 + 8 * len(keys), bytearray(), bytearray()
        for k in keys:
            index += struct.pack("<ii", at + len(body), len(clips[k]))
            gain = LEVEL - usual + EVEN * (usual - level(clips[k]))
            body += enc.packets(louder(clips[k], gain))
        (ASSETS / f"{name}.bank").write_bytes(b"RVB1" + struct.pack("<ii", len(keys), enc.delay) + index + body)
        seconds = sum(len(clips[k]) for k in keys) / RATE
        print(f"{name}: {seconds:.0f} s, {len(body) / 1e6:.2f} MB, {len(body) * 8 / seconds / 1000:.1f} kbit/s, {LEVEL - usual:+.1f} dB")


if __name__ == "__main__":
    main()
