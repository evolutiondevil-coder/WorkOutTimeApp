"""Records the units of units.py with the six voices of Глас БГ (bgmtts3, MIT).

Usage (needs `pip install bgmtts3` and its model files):

    python tools/voice/record.py MODEL_DIR OUT_DIR woman [part of]

Records what OUT_DIR doesn't have yet, into OUT_DIR/<voice>-*.npz: unit key -> 16-bit sound at 24 kHz. pack.py puts them in the app.
"""

import re
import sys
import time
from pathlib import Path

import numpy as np

import units

RATE = 24000
HOP = 240  # 10 ms
MIN_GAP = 6  # model frames of 25 ms: every unit gets at least this much silence around it
# Words whose stress the stress model gets wrong in some sentences.
STRESS = {"каденс": "кад+енс", "часа": "ч+аса", "шестдесета": "шестдес+ета"}


def marked(text):
    def fix(m):
        w = STRESS.get(m.group(0).lower())
        return m.group(0) if w is None else (w.capitalize() if m.group(0)[0].isupper() else w)
    return re.sub(r"\w+", fix, text)


def spoken(text):
    """How many words the voice says: "петстотин" is read as two, "GPS" as three letters."""
    return sum(3 if w == "GPS" else 2 if w.lower().endswith("стотин") else 1 for w in re.findall(r"[^\W_]+", text.replace("+", "")))


def trim(x, db=-42, keep=0.02):
    """Cuts the silence off both ends, leaving 20 ms and a short fade."""
    nb = len(x) // HOP
    level = np.sqrt((x[:nb * HOP].reshape(nb, HOP) ** 2).mean(1))
    loud = np.nonzero(level > np.abs(x).max() * 10 ** (db / 20))[0]
    k = int(keep * RATE)
    y = x[max(0, loud[0] * HOP - k):min(len(x), (loud[-1] + 1) * HOP + k)].copy()
    n = min(len(y) // 2, int(0.006 * RATE))
    ramp = np.linspace(0, 1, n)
    y[:n] *= ramp
    y[-n:] *= ramp[::-1]
    return y


class Recorder:
    def __init__(self, model_dir, threads=1):
        from bgmtts3 import tts
        from bgmtts3.frontend.text import text_to_ipa
        self.lib, self.to_ipa = tts, text_to_ipa
        self.tts = tts.TTS(model_dir=model_dir, threads=threads)
        self.m = self.tts.model

    def cut(self, text, spans, voice):
        """Says [text] and cuts out the given (first letter, last letter + 1) spans."""
        lib, m = self.lib, self.m
        name = lib.VOICES[voice]
        tok = m.ids(self.to_ipa(self.tts._marked(marked(text))))
        sep = [k == 0 or m.sym[t] in " ,.:!?" for k, t in enumerate(tok)]
        words, k = [], 1  # token range of every spoken word
        while k < len(tok):
            if sep[k]:
                k += 1
                continue
            a = k
            while k < len(tok) and not sep[k]:
                k += 1
            words.append((a, k))
        assert spoken(text) == len(words), text

        t = np.array([tok], np.int64)
        h, ld, sent, wr, sr = m.text.run(None, {"tokens": t, "voice": np.array([m.text_ids[name]], np.int64)})
        dur = np.maximum(np.round(np.expm1(ld[0].astype(np.float64))), 0).astype(int)
        dur[0] = max(dur[0], 1)
        ranges = []
        for a, b in spans:
            i, j = spoken(text[:a]), spoken(text[:b]) - 1
            ranges.append((i, j))
            # At least MIN_GAP of silence on each side where the sentence goes on.
            for left, right in ((i - 1, i), (j, j + 1)):
                if 0 <= left and right < len(words):
                    p, q = words[left][1], words[right][0]
                    dur[q - 1] += max(0, MIN_GAP - dur[p:q].sum())

        # As Model.synth_ipa of bgmtts3, with these lengths.
        n, count = int(dur.sum()), len(tok)
        aln = np.zeros((1, count, n), np.float32)
        aln[0, np.repeat(np.arange(count), dur), np.arange(n)] = 1
        res, noise, uv = m.pros.run(None, {"h": h, "aln": aln})
        word, syl = lib.units(tok, m.sym)
        wo, so = lib._unit_mean(wr[0], word), lib._unit_mean(sr[0], syl)
        ft = np.repeat(np.repeat(np.arange(count), dur), 2)
        lf = sent[0, 0] + wo[ft] * (word[ft] >= 0) + so[ft] * (syl[ft] >= 0) + res[0]
        f0 = m.mean_hz[name] * np.power(2.0, lf / 12) * (1 / (1 + np.exp(-uv[0])) > 0.5)
        wav = m.dec.run(None, {
            "tokens": t, "voice": np.array([m.dec_ids[name]], np.int64), "aln": aln,
            "f0": f0[None].astype(np.float32), "n": noise.astype(np.float32),
        })[0].reshape(-1).astype(np.float32)
        wav = lib.de_ess(wav, 6.0) * 10 ** (lib.GAIN_DB[voice] / 20)

        at = np.r_[0, np.cumsum(dur)] * (len(wav) / n)

        def between(left, right):
            """The quietest place between two words: a sound such as "ш" may start before its time."""
            p, q = int(at[words[left][1]]), int(at[words[right][0]])
            power = np.convolve(wav[p:q] ** 2, np.ones(HOP) / HOP, "valid")
            return p + int(power.argmin()) + HOP // 2

        out = []
        for i, j in ranges:
            a = 0 if i == 0 else between(i - 1, i)
            b = len(wav) if j == len(words) - 1 else between(j, j + 1)
            out.append(trim(wav[a:b]))
        return out


def main():
    model, out, voice = sys.argv[1:4]
    part, of = (int(sys.argv[4]), int(sys.argv[5])) if len(sys.argv) > 5 else (0, 1)
    done = {k for f in Path(out).glob(f"{voice}-*.npz") for k in np.load(f).files}
    by_text = {}
    for key, (text, a, b) in units.units().items():
        if key not in done:
            by_text.setdefault(text, []).append((key, a, b))
    rec, clips, start = Recorder(model), {}, time.time()
    for text in sorted(by_text)[part::of]:
        found = by_text[text]
        for (key, _, _), x in zip(found, rec.cut(text, [(a, b) for _, a, b in found], voice)):
            clips[key] = (np.clip(x, -1, 1) * 32767).round().astype(np.int16)
    Path(out).mkdir(parents=True, exist_ok=True)
    np.savez(Path(out) / f"{voice}-{len(done)}-{part}.npz", **clips)
    print(voice, part, len(clips), "units", round(sum(map(len, clips.values())) / RATE), "s of sound in", round(time.time() - start), "s")


if __name__ == "__main__":
    main()
