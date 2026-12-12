"""Builds the pronunciation table of the Dimitar voice (Piper, bg_BG-dimitar-medium).

The voice was trained on espeak-ng phonemes. espeak-ng is GPL and large, so the app does not
carry it: everything the coach says is made of a few hundred words, and this script reads every
one of them with espeak-ng once, here. The app then reads sentences with the table and three
rules (see PiperText.kt):

- "на", "с" and "за" are said together with the word after them;
- a word ending in an "i" sound runs into a stressed vowel after it with a glide (ʲ);
- punctuation ends a clause, and ". ! ?" a sentence.

Usage (needs `pip install piper-tts`):

    RITAM_CORPUS=/tmp/corpus.txt ./gradlew :app:testDebugUnitTest --tests '*VoiceCorpusTest*'
    python3 tools/voice/build_lexicon.py /tmp/corpus.txt

It writes app/src/main/assets/voice/dimitar-lexicon.tsv and the test data in
app/src/test/resources/voice/, and prints how many sentences the rules read differently from
espeak-ng (a handful of very slow paces, where espeak-ng adds a glide the rules don't).
"""
import collections
import json
import random
import re
import sys
from pathlib import Path

from piper_tts import espeakbridge
from piper_tts.phoneme_ids import phonemes_to_ids
from piper_tts.phonemize_espeak import ESPEAK_DATA_DIR, EspeakPhonemizer

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets/voice"
TEST_DATA = ROOT / "app/src/test/resources/voice"

PUNCT = re.compile(r"([.,!?:;])")
CLITICS = ("на", "с", "за")
VOWELS = set("aeiouɐəɛɔɤ")
STRESS = "ˈˌ"

espeakbridge.initialize(str(ESPEAK_DATA_DIR))
espeakbridge.set_voice("bg")


# espeak-ng stresses a few of the coach's words on the wrong syllable: these are said the way
# Bulgarians say them (задръ́ж, докра́й, ци́къла, ди́шането).
STRESS_FIXES = {
    "zˈadrəʃ": "zɐdrˈəʃ",
    "dˈokrɐj": "dokrˈaj",
    "tsikˈəɫɐ": "tsˈikəɫɐ",
    "dˌiʃanˈeto": "dˈiʃɐneto",
}


def espeak(text):
    out = []
    for p, t, e in espeakbridge.get_phonemes(text):
        p = re.sub(r"\([^)]+\)", "", p)
        out.append((" ".join(STRESS_FIXES.get(w, w) for w in p.split(" ")), t, e))
    return out


def fixed(text):
    """Whether espeak-ng's own reading of [text] differs from ours by a stress fix."""
    return any(w in STRESS_FIXES for p, _, _ in espeakbridge.get_phonemes(text) for w in re.sub(r"\([^)]+\)", "", p).split(" "))


def clauses(text):
    out, cur = [], ""
    for p in PUNCT.split(text):
        if p and p in ".,!?:;":
            out.append((cur.strip(), p))
            cur = ""
        else:
            cur += p
    if cur.strip():
        out.append((cur.strip(), ""))
    return out


def units_of(words):
    out, i = [], 0
    while i < len(words):
        if words[i] in CLITICS and i + 1 < len(words):
            out.append(words[i] + " " + words[i + 1])
            i += 2
        else:
            out.append(words[i])
            i += 1
    return out


def build(lines):
    seen = collections.defaultdict(collections.Counter)
    for text in lines:
        for (tc, _), (ph, _, _) in zip(clauses(text), espeak(text)):
            us, pw = units_of(tc.lower().split()), ph.split(" ")
            if len(us) != len(pw):
                seen[tc.lower()][ph] += 1  # read as a whole, e.g. "няма gps сигнал"
                continue
            for u, p in zip(us, pw):
                seen[u][p[:-1] if p.endswith("ʲ") else p] += 1
    return {u: c.most_common(1)[0][0] for u, c in seen.items()}


def read(text, table):
    """What the app does (PiperText.kt): sentences of phonemes."""
    sentences, cur = [], ""
    for tc, tt in clauses(text):
        clause = tc.lower()
        if clause in table:
            phs = [table[clause]]
        else:
            phs = []
            for u in units_of(clause.split()):
                if u not in table:
                    return None
                phs.append(table[u])
        for i in range(len(phs) - 1):
            nxt = phs[i + 1]
            if re.search(r"iː?$", phs[i]) and len(nxt) > 1 and nxt[0] in STRESS and nxt[1] in VOWELS:
                phs[i] += "ʲ"
        cur += " ".join(phs) + tt
        if tt in (",", ":", ";"):
            cur += " "
        if tt in (".", "!", "?", ""):
            sentences.append(cur)
            cur = ""
    if cur:
        sentences.append(cur)
    return sentences


def truth(text):
    sentences, cur = [], ""
    for ph, term, eos in espeak(text):
        cur += ph + term
        if term in (",", ":", ";"):
            cur += " "
        if eos:
            sentences.append(cur)
            cur = ""
    if cur:
        sentences.append(cur)
    return sentences


def main():
    lines = [l.strip() for l in open(sys.argv[1], encoding="utf-8") if l.strip()]
    lines = [l for l in lines if not re.search(r"\d", l)]
    table = build(lines)
    differ = [t for t in lines if read(t, table) != truth(t)]
    print(f"{len(lines)} sentences, {len(table)} words, {len(differ)} read differently")
    for t in differ[:5]:
        print("  ", t)

    ASSETS.mkdir(parents=True, exist_ok=True)
    TEST_DATA.mkdir(parents=True, exist_ok=True)
    with open(ASSETS / "dimitar-lexicon.tsv", "w", encoding="utf-8") as f:
        f.write("# Generated by tools/voice/build_lexicon.py from espeak-ng (bg). Do not edit.\n")
        for u in sorted(table):
            f.write(f"{u}\t{table[u]}\n")

    # Sentences with espeak-ng's reading, for the app's test of its own reading.
    rnd = random.Random(7)
    sample = sorted(set(rnd.sample(lines, 1500)) | {t for t in lines if not any(c.isdigit() for c in t) and len(t) > 60 and rnd.random() < 0.02})
    sample = [t for t in sample if t not in differ]
    with open(TEST_DATA / "dimitar-truth.tsv", "w", encoding="utf-8") as f:
        for t in sample:
            f.write(t + "\t" + " | ".join(truth(t)) + "\n")

    # Phoneme ids exactly as Piper makes them, for a few sentences.
    config = json.load(open(ASSETS / "dimitar.onnx.json", encoding="utf-8"))
    clusters = {tuple(c) for c in config.get("vowel_clusters", [])}
    phonemizer = EspeakPhonemizer()
    with open(TEST_DATA / "dimitar-ids.tsv", "w", encoding="utf-8") as f:
        # Piper reads these with espeak-ng itself, so the sentences with a stress fix are left out.
        plain = [t for t in sample if not fixed(t)]
        for t in plain[:: max(1, len(plain) // 25)]:
            ids = [phonemes_to_ids(s, config["phoneme_id_map"]) for s in phonemizer.phonemize("bg", t, vowel_clusters=clusters)]
            f.write(t + "\t" + " | ".join(",".join(map(str, s)) for s in ids) + "\n")


if __name__ == "__main__":
    main()
