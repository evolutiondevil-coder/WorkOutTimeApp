package bg.evolution.ritam.core

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BgNumbersTest {
    @Test fun smallNumbersAgreeWithGender() {
        assertThat(BgNumbers.count(1, Noun.MINUTE)).isEqualTo("една минута")
        assertThat(BgNumbers.count(2, Noun.MINUTE)).isEqualTo("две минути")
        assertThat(BgNumbers.count(1, Noun.KILOMETER)).isEqualTo("един километър")
        assertThat(BgNumbers.count(2, Noun.KILOMETER)).isEqualTo("два километра")
        assertThat(BgNumbers.count(5, Noun.KILOMETER)).isEqualTo("пет километра")
        assertThat(BgNumbers.count(0, Noun.SECOND)).isEqualTo("нула секунди")
        assertThat(BgNumbers.words(1, Gender.NEUTER)).isEqualTo("едно")
    }

    @Test fun teensAndTens() {
        assertThat(BgNumbers.words(11)).isEqualTo("единадесет")
        assertThat(BgNumbers.words(19)).isEqualTo("деветнадесет")
        assertThat(BgNumbers.words(20)).isEqualTo("двадесет")
        assertThat(BgNumbers.count(21, Noun.SECOND)).isEqualTo("двадесет и една секунди")
        assertThat(BgNumbers.count(32, Noun.JUMP)).isEqualTo("тридесет и два скока")
        assertThat(BgNumbers.words(60)).isEqualTo("шестдесет")
    }

    @Test fun andGoesBeforeTheLastPart() {
        assertThat(BgNumbers.words(100)).isEqualTo("сто")
        assertThat(BgNumbers.words(105)).isEqualTo("сто и пет")
        assertThat(BgNumbers.words(120)).isEqualTo("сто и двадесет")
        assertThat(BgNumbers.words(125)).isEqualTo("сто двадесет и пет")
        assertThat(BgNumbers.words(250)).isEqualTo("двеста и петдесет")
        assertThat(BgNumbers.words(500)).isEqualTo("петстотин")
        assertThat(BgNumbers.words(1000)).isEqualTo("хиляда")
        assertThat(BgNumbers.words(1500)).isEqualTo("хиляда и петстотин")
        assertThat(BgNumbers.words(1520)).isEqualTo("хиляда петстотин и двадесет")
        assertThat(BgNumbers.words(2000)).isEqualTo("две хиляди")
        assertThat(BgNumbers.words(2021, Gender.FEMININE)).isEqualTo("две хиляди двадесет и една")
        assertThat(BgNumbers.words(21_500)).isEqualTo("двадесет и една хиляди и петстотин")
    }

    @Test fun ordinals() {
        assertThat(BgNumbers.ordinal(1)).isEqualTo("първи")
        assertThat(BgNumbers.ordinal(3)).isEqualTo("трети")
        assertThat(BgNumbers.ordinal(11)).isEqualTo("единадесети")
        assertThat(BgNumbers.ordinal(20)).isEqualTo("двадесети")
        assertThat(BgNumbers.ordinal(23)).isEqualTo("двадесет и трети")
        assertThat(BgNumbers.ordinal(2, Gender.FEMININE)).isEqualTo("втора")
        assertThat(BgNumbers.ordinal(4, Gender.FEMININE)).isEqualTo("четвърта")
    }
}

class PhrasesTest {
    @Test fun durations() {
        assertThat(Phrases.duration(30_000)).isEqualTo("тридесет секунди")
        assertThat(Phrases.duration(90_000)).isEqualTo("една минута и тридесет секунди")
        assertThat(Phrases.duration(120_000)).isEqualTo("две минути")
        assertThat(Phrases.duration(3_600_000)).isEqualTo("един час")
        assertThat(Phrases.duration(3_725_000)).isEqualTo("един час, две минути и пет секунди")
        assertThat(Phrases.duration(0)).isEqualTo("нула секунди")
    }

    @Test fun elapsedUsesTheRightVerb() {
        assertThat(Phrases.elapsed(60_000)).isEqualTo("Измина една минута.")
        assertThat(Phrases.elapsed(150_000)).isEqualTo("Изминаха две минути и тридесет секунди.")
        assertThat(Phrases.elapsed(30_000)).isEqualTo("Изминаха тридесет секунди.")
    }

    @Test fun distances() {
        assertThat(Phrases.distance(500.0)).isEqualTo("петстотин метра")
        assertThat(Phrases.distance(1000.0)).isEqualTo("един километър")
        assertThat(Phrases.distance(1500.0)).isEqualTo("един километър и петстотин метра")
        assertThat(Phrases.distance(2000.0)).isEqualTo("два километра")
        assertThat(Phrases.distanceRounded(1234.0)).isEqualTo("един километър и двеста и тридесет метра")
    }

    @Test fun firstDistanceMarkHasNoSplit() {
        val s = Phrases.distanceMark(500, 500, 150_000, 150_000, SpeechStats(150_000), SpeechContent(pace = false))
        assertThat(s).isEqualTo("Петстотин метра. Време от старта: две минути и тридесет секунди.")
    }

    @Test fun laterDistanceMarkSaysTotalAndSplit() {
        val s = Phrases.distanceMark(1000, 500, 312_000, 157_000, SpeechStats(312_000, avgPaceSecPerKm = 312.0), SpeechContent())
        assertThat(s).isEqualTo(
            "Един километър. Време от старта: пет минути и дванадесет секунди. " +
                "Последните петстотин метра: две минути и тридесет и седем секунди. " +
                "Средно темпо: пет минути и дванадесет секунди на километър.",
        )
    }

    @Test fun kilometreStepSaysLastKilometre() {
        val s = Phrases.distanceMark(2000, 1000, 600_000, 290_000, SpeechStats(600_000, heartRate = 152), SpeechContent(pace = false))
        assertThat(s).isEqualTo(
            "Два километра. Време от старта: десет минути. Последният километър: четири минути и петдесет секунди. Пулс: сто петдесет и два.",
        )
    }

    @Test fun timeMarkForRope() {
        val s = Phrases.timeMark(SpeechStats(120_000, jumps = 210), ActivityType.ROPE, SpeechContent())
        assertThat(s).isEqualTo("Изминаха две минути. Двеста и десет скока.")
    }

    @Test fun timeMarkForRunMentionsDistance() {
        val s = Phrases.timeMark(SpeechStats(600_000, distanceM = 1804.0), ActivityType.RUN, SpeechContent(pace = false))
        assertThat(s).isEqualTo("Изминаха десет минути. Разстояние: един километър и осемстотин метра.")
    }

    @Test fun intervals() {
        assertThat(Phrases.workStart(3, 10, ActivityType.ROPE)).isEqualTo("Трети кръг от десет. Старт!")
        assertThat(Phrases.workStart(43, 50, ActivityType.ROPE)).isEqualTo("Кръг: четиридесет и три. Старт!")
        assertThat(Phrases.workStart(10, 10, ActivityType.ROPE)).isEqualTo("Последен кръг! Старт!")
        assertThat(Phrases.restStart(30_000, ActivityType.ROPE)).isEqualTo("Почивка. Тридесет секунди.")
        assertThat(Phrases.restStart(60_000, ActivityType.RUN)).isEqualTo("Бавно. Една минута.")
        assertThat(Phrases.lap(3, 65_000, 0.0, false)).isEqualTo("Трета обиколка: една минута и пет секунди.")
        assertThat(Phrases.lap(3, 65_000, 1200.0, true)).isEqualTo("Трета обиколка: една минута и пет секунди. Разстояние: един километър и двеста метра.")
        assertThat(Phrases.lap(120, 65_000, 0.0, false)).isEqualTo("Обиколка: сто и двадесет. Време: една минута и пет секунди.")
        assertThat(Phrases.countdown(1)).isEqualTo("Едно")
    }

    /** On the bike speed is told, not pace, and at the end how hard it was. */
    @Test fun aRide() {
        val stats = SpeechStats(1_500_000, distanceM = 10_000.0, avgPaceSecPerKm = 150.0, avgPower = 124)
        assertThat(BgPhrases.distanceMark(10_000, 5000, 1_500_000, 730_000, stats, SpeechContent(), ActivityType.BIKE)).isEqualTo(
            "Десет километра. Време от старта: двадесет и пет минути. Последните пет километра: дванадесет минути и десет секунди. Средна скорост: двадесет и четири километра в час.",
        )
        assertThat(BgPhrases.finished(stats, ActivityType.BIKE, true)).endsWith("Разстояние: десет километра. Средна скорост: двадесет и четири километра в час. Средна мощност: сто и двадесет вата.")
        // The same numbers on foot.
        assertThat(BgPhrases.finished(stats.copy(avgPower = null), ActivityType.RUN, true)).endsWith("Средно темпо: две минути и тридесет секунди на километър.")
        assertThat(BgPhrases.bikeConnected(81)).isEqualTo("Велосипедът е свързан. Батерия: осемдесет и един процента.")
        assertThat(BgPhrases.bikeConnected(null)).isEqualTo("Велосипедът е свързан.")
        assertThat(BgPhrases.battery(1)).isEqualTo("Батерия: един процент.")
        // Too little to mention.
        assertThat(stats.copy(avgPower = 4).avgPowerTens).isNull()
        assertThat(stats.copy(avgPaceSecPerKm = 20_000.0).avgSpeedKmh).isNull()
    }
}

class FmtTest {
    @Test fun clock() {
        assertThat(Fmt.clock(0)).isEqualTo("0:00")
        assertThat(Fmt.clock(65_400)).isEqualTo("1:05")
        assertThat(Fmt.clock(3_723_000)).isEqualTo("1:02:03")
        assertThat(Fmt.countdown(29_100)).isEqualTo("0:30")
    }

    @Test fun numbers() {
        assertThat(Fmt.km(2346.0)).isEqualTo("2,35")
        assertThat(Fmt.pace(312.4)).isEqualTo("5:12")
        assertThat(Fmt.pace(null)).isEqualTo("–:––")
        assertThat(Fmt.timeStep(90)).isEqualTo("1:30")
        assertThat(Fmt.timeStep(120)).isEqualTo("2 мин")
        assertThat(Fmt.distanceStep(500)).isEqualTo("500 м")
    }
}
