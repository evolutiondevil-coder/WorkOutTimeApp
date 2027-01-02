"""What has to be recorded so that the coach can say every Bulgarian sentence.

The coach's sentences come from a small grammar (BgPhrases.kt): numbers with a noun, a few
headings and a few fixed sentences. Each unit is cut out of a whole sentence, where the voice
says it with the right melody, at places where a speaker pauses anyway.

A unit's key is its text in lower case and how it ends:
  .  the end of a sentence      !  the end of an exclamation      :  before a colon
  ,  a pause inside a sentence  ~  almost no pause, the next word follows at once

carriers() gives the sentences to record, with the units in square brackets. "|" ends a unit with
a pause that isn't written in the sentence (its key ends in ","), "~" one with no pause. "+" goes
before a stressed vowel, where the stress model would put the stress elsewhere.
"""

UNITS = "един два три четири пет шест седем осем девет".split()
TEENS = ("десет единадесет дванадесет тринадесет четиринадесет петнадесет шестнадесет "
         "седемнадесет осемнадесет деветнадесет").split()
TENS = "_ _ двадесет тридесет четиридесет петдесет шестдесет седемдесет осемдесет деветдесет".split()
HUNDREDS = "_ сто двеста триста четиристотин петстотин шестстотин седемстотин осемстотин деветстотин".split()
ORDINALS = "_ първи втори трети четвърти пети шести седми осми девети".split()


def unit(n, g):
    if n == 1:
        return {"m": "един", "f": "една", "n": "едно"}[g]
    if n == 2:
        return "два" if g == "m" else "две"
    return UNITS[n - 1]


def parts(n, g):
    out = []
    if n >= 100:
        out.append(HUNDREDS[n // 100])
    tu = n % 100
    if 0 < tu < 10:
        out.append(unit(tu, g))
    elif 10 <= tu < 20:
        out.append(TEENS[tu - 10])
    elif tu:
        out.append(TENS[tu // 10])
        if tu % 10:
            out.append(unit(tu % 10, g))
    return out


def join(p):
    return p[0] if len(p) == 1 else " ".join(p[:-1]) + " и " + p[-1]


def words(n, g):
    """0..999 in words."""
    return "нула" if n == 0 else join(parts(n, g))


def count(n, g, one, many):
    return words(n, g) + " " + (one if n == 1 else many)


def ordinal(n, feminine=False):
    if n < 10:
        w = ORDINALS[n]
    elif n < 20:
        w = TEENS[n - 10] + "и"
    elif n % 10 == 0:
        w = TENS[n // 10] + "и"
    else:
        w = TENS[n // 10] + " и " + ORDINALS[n % 10]
    return w[:-1] + "а" if feminine else w


def hours(n): return count(n, "m", "час", "часа")
def minutes(n): return count(n, "f", "минута", "минути")
def seconds(n): return count(n, "f", "секунда", "секунди")
def kilometres(n): return count(n, "m", "километър", "километра")
def speed(n): return kilometres(n) + " в час"
def percent(n): return count(n, "m", "процент", "процента")
def watts(n): return count(n, "m", "ват", "вата")
def metres(n): return count(n, "m", "метър", "метра")
def thousands(n): return "хиляда" if n == 1 else words(n, "f") + " хиляди"


FIXED = [
    # Very short sentences sound better among others like them than on their own.
    "Три. Две. Едно. [Старт!]", "Трети кръг от осем. [Бързо!]", "[Последен кръг!] Старт!",
    "[Половината!] Продължаваме.", "[Браво!] [Тренировката приключи.]", "Браво! [Дишането приключи.]",
    "[Почивка.] Тридесет секунди.", "[Бавно.] Тридесет секунди.", "[Загрявка.] Пет минути.",
    "[Разпускане.] Пет минути.", "[По-бързо.] Темпо шест и двадесет.", "[По-бавно.] Темпо шест и двадесет.",
    "[Добро темпо.]", "[Вдишай.] [Задръж.] [Издишай.]", "[Издишай докрай през устата.]",
    "[Вдишай тихо, през носа.] [Задръж, без да дишаш.] [Издишай през устата, с леко свити устни.]",
    "[Вдишай през носа.] [Издишай през устата, все едно духаш свещ.]", "[Вдишай дълбоко.] [Издишай докрай, колкото можеш.]",
    "[Вдишай леко, през носа.] [Задръж.] [Издишай силно, но не с всичка сила.] [Вдишай нормално.]",
    "[Вдишай, колкото можеш.] [Издишай целия въздух, все едно замъгляваш огледало.]",
    "[Пауза.] [Продължаваме.]", "[Автоматична пауза.]",
    "[Няма GPS сигнал.]", "[Връзката с пулсомера е прекъсната.]", "[Здравей!] [Аз съм твоят треньор.]",
    "[Ще ти казвам времето, разстоянието и темпото.]",
    # Headings before a number.
    "[Време от старта:] пет минути и дванадесет секунди.", "[Общо време:] пет минути и дванадесет секунди.",
    "[Средно темпо:] пет минути и двадесет секунди на километър.", "[Разстояние:] два километра и петстотин метра.",
    "[Последният километър:] пет минути и дванадесет секунди.",
    "[Последните двеста и петдесет метра:] една минута и дванадесет секунди.",
    "[Последните петстотин метра:] две минути и дванадесет секунди.",
    "[Последните два километра:] единадесет минути и десет секунди.",
    "[Последните пет километра:] тридесет минути и десет секунди.",
    "[Пулс:] сто и двадесет.", "[Каденс:] сто и седемдесет.", "[Обиколка:] сто и двадесет.",
    "[Кръг:] петдесет.", "[Цикли:] петдесет.", "[Време:] една минута и пет секунди.",
    # Bioenergetic exercises (PosePhrases.kt).
    "[Основна стойка.] [Стъпалата са успоредни, на една педя едно от друго.] [Свий леко коленете.]",
    "[Разпредели тежестта по цялото стъпало.] [Отпусни корема и раменете.]",
    "[Разтърсване.] [Отпусни коленете.] [Стъпалата остават на пода.]",
    "[Пружинирай леко и остав+и тялото да се тресе.]",
    "[Кръгове с таза.] [Разкрач+и се на ширината на раменете.]",
    "[Сложи ръце на кръста и свий леко коленете.] [Ще въртиш таза бавно, в широк кръг.]",
    "[На един крак.] [Пренеси тежестта на левия крак и свий коляното.]",
    "[Десният крак само докосва пода.] [Ако трябва, хвани се за стол.]",
    "[Смен+и крака.] [Сега тежестта е на десния крак.]",
    "[Лък.] Разкрач+и се на ширината на раменете. [Стъпалата сочат леко навътре.]",
    "[Опри юмруци отзад в кръста.] [Свий коленете, но дръж петите на пода.]",
    "[Избут+ай таза напред и се извий назад.]",
    "[Наклон напред.] [Събери стъпалата на една педя, леко навътре.]",
    "[Наведи се и отпусни главата надолу.] [Докосни пода с пръсти, без да се подпираш.]",
    "[Остав+и коленете леко свити.]",
    "[Крака нагоре.] [Легни по гръб.] [Вдигни краката и насоч+и петите към тавана.]",
    "[Коленете са леко свити, а кръстът е на пода.]",
    "[Ритане.] [Легни по гръб върху легло или дебел дюшек.] [Ще риташ с изпънати, отпуснати крака.]",
    "[Отпусни се.] Наклон напред.", "[Бавно се изправ+и.] Наклон напред.",
    "[Бавно се изправ+и, прешлен по прешлен.] Лък.", "[Бавно свали краката.] Ритане.",
    "[Отпусни краката.] Крака нагоре.", "[Обърни се настрани и стани бавно.] Основна стойка.",
    "[Остани така.] Една минута.", "[Започни.] Една минута.", "Диш+ай дълбоко. [Още десет секунди.]",
    "[Смен+и посоката.] Диш+ай дълбоко.", "[Диш+ай дълбоко, с корема.]", "[Издиш+ай със звук, ако ти се иска.]",
    "[Ако краката затреперят, остав+и ги.]", "[Отпусни челюстта.] Диш+ай дълбоко.",
    "[Усет+и пода под краката си.]", "[Отпусни ръцете и раменете.]", "[Нека цялото тяло се тресе.]",
    "[Раменете остават почти неподвижни.]", "[Усет+и цялото стъпало.]", "[Петите остават на пода.]",
    "[Отпусни врата.] Диш+ай дълбоко.", "[Бавно изправ+яй коленете, но не докрай.]",
    "[Насоч+и петите нагоре.]", "[Рит+ай с целия крак.]", "[С всеки ритник можеш да казваш не.]",
    "[Не спир+ай да дишаш.]", "[Постой така и усет+и краката си.]", "[Полежи малко и усет+и как дишаш.]",
    "Браво! [Упражненията приключиха.]",
    # On the bike.
    "[Последните десет километра:] тридесет минути и десет секунди.",
    "[Средна скорост:] двадесет километра в час.", "[Средна мощност:] сто и двадесет вата.",
    "[Батерия:] осемдесет процента.", "[Велосипедът е свързан.] Батерия: осемдесет процента.",
    "[Връзката с велосипеда е прекъсната.]", "[Продължаваме от данните на велосипеда.]",
    # For numbers that have no recording of their own.
    "[Изминаха~] пет минути.", "[Темпо~] тридесет минути.", "Средно темпо: тридесет минути [на километър.]",
    "Разстояние: сто [километра.]", "Пет хиляди [крачки.]", "Пет хиляди [скока.]", "Време от старта: тридесет [часа.]",
    "Средна мощност: петстотин [вата.]", "Средна скорост: седемдесет [километра в час.]",
]


def carriers():
    out = list(FIXED)
    down = [words(n, "n") for n in range(20, -1, -1)]
    for i in range(0, len(down), 3):
        out.append(" ".join(f"[{w.capitalize()}.]" for w in down[i:i + 3]))

    # Time.
    for n in range(1, 25):
        out.append(f"Време от старта: [{hours(n)}|], {minutes(n)} и десет секунди.")
        out.append(f"Време от старта: [{hours(n)}.]")
        if n <= 6:
            out.append(f"[{'Измина' if n == 1 else 'Изминаха'} {hours(n)}|] [и {minutes(n)}.]")
            out.append(f"[{'Измина' if n == 1 else 'Изминаха'} {hours(n)}.]")
    for n in range(1, 60):
        passed = "Измина" if n == 1 else "Изминаха"
        out.append(f"Време от старта: [{minutes(n)}|] [и {seconds(n)}.]")
        out.append(f"Време от старта: [{minutes(n)}.]")
        out.append(f"Време от старта: един час [и {minutes(n)}.]")
        out.append(f"[{passed} {minutes(n)}|] и двадесет секунди.")
        out.append(f"[{passed} {minutes(n)}.]")
        if n == 1 or n % 5 == 0:
            out.append(f"[{passed} {seconds(n)}.]")
        out.append(f"Време от старта: [{seconds(n)}.]")
        out.append(f"Средно темпо: пет минути [и {seconds(n)} на километър.]")
        if n <= 30:
            out.append(f"Средно темпо: [{minutes(n)} на километър.]")
    out.append("Време от старта: [нула секунди.]")
    out.append("Разстояние: [нула метра.]")
    out.append("[Изминаха нула секунди.]")
    for n in range(2, 31):
        out.append(f"По-бързо. [Темпо {words(n, 'f')}|] [и {words(5 + 5 * (n % 11), 'f')}.]")
        out.append(f"По-бързо. [Темпо {minutes(n)}.]")
    out.append("По-бързо. [Темпо една минута.]")
    for n in range(5, 60, 5):
        out.append(f"По-бързо. [Темпо една|] [и {words(n, 'f')}.]")

    # Distance.
    for n in range(1, 100):
        out.append(f"Разстояние: [{kilometres(min(n, 60))}|] [и {metres(n * 10)}.]")
        if n <= 60:
            out.append(f"Разстояние: [{kilometres(n)}.]")
        out.append(f"Разстояние: [{metres(n * 10)}.]")

    # Longer ways, speed, power and battery: on the bike.
    for n in [*range(61, 121), *range(130, 201, 10)]:
        out.append(f"Разстояние: [{kilometres(n)}.]")
    for n in range(1, 61):
        out.append(f"Средна скорост: [{speed(n)}.]")
    for n in range(10, 401, 10):
        out.append(f"Средна мощност: [{watts(n)}.]")
    for n in range(101):
        out.append(f"Батерия: [{percent(n)}.]")

    # Pulse and cadence.
    for n in range(1, 251):
        out.append(f"{'Пулс' if n < 150 else 'Каденс'}: [{words(n, 'm')}.]")

    # Steps and jumps, up to 99 999: thousands, hundreds, and the rest with the noun.
    for one, many, g, top in (("крачка", "крачки", "f", 0), ("скок", "скока", "m", 10)):
        for n in range(1, 100):
            p = parts(n, g)
            noun = one if n == 1 else many
            left = f"[{thousands(n)}|]" if g == "f" else "Хиляда"
            if len(p) == 1:
                out.append(f"[{p[0]} {noun}.]")
                out.append(f"{left} двеста [и {p[0]} {many}.]")
            else:
                out.append(f"{left} двеста [{join(p)} {many}.]")
        for h in range(1, 10):
            out.append(f"[{HUNDREDS[h]} {many}.]")
            out.append(f"Хиляда [и {HUNDREDS[h]} {many}.]")
            if g == "f":
                out.append(f"Пет хиляди [{HUNDREDS[h]}|] тридесет и четири крачки.")
        for n in range(1, top + 1):
            out.append(f"[{thousands(n)} {many}.]")

    # Rounds, laps, breathing cycles up to 40 (BgPhrases.ORDINALS); the first twelve rounds are
    # recorded whole. Above that they are said as "Кръг: петдесет и три."
    for n in range(1, 41):
        out.append(f"[{ordinal(n)} кръг~] [от {words(max(n, 2), 'm')}.] Старт!")
        out.append(f"[{ordinal(n, True)} обиколка:] една минута и пет секунди.")
        out.append(f"Дишането приключи. [{count(n, 'm', 'цикъл', 'цикъла')}.]")
        if n <= 12:
            out += [f"[{ordinal(k)} кръг от {words(n, 'm')}.] Старт!" for k in range(1, n)]
    return [cap(c) for c in out]


def cap(s):
    i = 1 if s[0] == "[" else 0
    return s[:i] + s[i].upper() + s[i + 1:]


def key(said):
    return said.lower().replace("+", "")


def parse(carrier):
    """-> the sentence to say, and its units as (key, first letter, last letter + 1)."""
    text, found, start = "", [], 0
    for ch in carrier:
        if ch == "[":
            start = len(text)
        elif ch in "|~":
            mark = {"|": ",", "~": "~"}[ch]
            found.append((key(text[start:]) + mark, start, len(text)))
        elif ch == "]":
            if not found or found[-1][1] != start or found[-1][0][-1] not in ",~":
                found.append((key(text[start:]), start, len(text)))
        else:
            text += ch
    return text, found


def units():
    """key -> (sentence, first letter, last letter + 1); the first sentence that has a unit gives it."""
    out = {}
    for c in carriers():
        text, found = parse(c)
        for key, a, b in found:
            out.setdefault(key, (text, a, b))
    return out


if __name__ == "__main__":
    u = units()
    print(len(u), "units in", len({t for t, _, _ in u.values()}), "sentences")
