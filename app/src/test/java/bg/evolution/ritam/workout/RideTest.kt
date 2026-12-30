package bg.evolution.ritam.workout

import android.location.Location
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import bg.evolution.ritam.AppGraph
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.Phrases
import bg.evolution.ritam.data.AppSettings
import bg.evolution.ritam.sensors.BikeData
import bg.evolution.ritam.sensors.BikeState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Whole rides, with a bike that says what the test wants it to say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "bg")
class RideTest {
    private val graph by lazy { AppGraph.get(ApplicationProvider.getApplicationContext()) }
    private val bike by lazy { ReflectionHelpers.getField<MutableStateFlow<BikeState>>(graph.bike, "_state") }
    private val waiting by lazy { ReflectionHelpers.getField<AtomicInteger>(graph.voice, "recordedWaiting") }
    private val live get() = graph.workout.state.value
    private val active get() = live.activeMs(SystemClock.elapsedRealtime())

    private val heard = ArrayList<String>()
    private val speaker = ShadowAudioTrack.OnAudioDataWrittenListener { _, bytes, _ ->
        val said = graph.voice.state.value.speaking ?: return@OnAudioDataWrittenListener
        if (bytes.any { it != 0.toByte() }) synchronized(heard) { if (heard.lastOrNull() != said) heard += said }
    }

    private fun heardNow() = synchronized(heard) { heard.toList() }

    @Before fun start() {
        I18n.lang = Lang.BG
        set({ it.bikeAddress == null && it.autoPauseBike }) { graph.settings.resetAll() }
        ShadowAudioTrack.addAudioDataListener(speaker)
    }

    @After fun end() {
        graph.workout.leaveForGood()
        graph.voice.stop()
        // The next test begins with a new clock: a sentence still waiting on this one would never end.
        until { waiting.get() == 0 }
        ShadowAudioTrack.removeAudioDataListener(speaker)
        shadowOf(Looper.getMainLooper()).idleFor(11, TimeUnit.SECONDS)
    }

    private fun until(check: () -> Boolean): Boolean {
        repeat(8_000) {
            if (check()) return true
            shadowOf(Looper.getMainLooper()).idleFor(if (waiting.get() > 0) 1 else 50, TimeUnit.MILLISECONDS)
            Thread.sleep(2)
        }
        return check()
    }

    private fun set(done: (AppSettings) -> Boolean, change: suspend () -> Unit) {
        runBlocking { change() }
        if (!until { done(graph.settings.current) }) error("still ${graph.settings.current}")
    }

    private var odometer = 4_213_777L
    private var battery = 81
    /** What only some bikes tell, on top of the rest. */
    private var more: BikeData.() -> BikeData = { this }

    private fun tell(kmh: Double, watts: Int = 120, rpm: Int = 75) {
        bike.value = BikeState(BikeState.Link.LIVE, BikeData(kmh, if (kmh > 0) rpm else 0, if (kmh > 0) watts else 0, battery, odometer, kmh == 0.0).more(), "smart system eBike")
    }

    /** Lets the clock run on second by second, with the bike going [metres] in each. */
    private fun ride(seconds: Int, metres: Int, watts: Int = 120) = repeat(seconds) {
        odometer += metres
        tell(metres * 3.6, watts)
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        until { waiting.get() == 0 && graph.voice.state.value.speaking == null }
    }

    private fun gps(kmh: Double, lat: Double) = Location("gps").apply {
        latitude = lat; longitude = 23.33; accuracy = 5f; speed = (kmh / 3.6).toFloat()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos(); time = 1_800_000_000_000 + SystemClock.elapsedRealtime()
    }

    private fun located(l: Location) = ReflectionHelpers.callInstanceMethod<Unit>(graph.workout, "onLocation", ReflectionHelpers.ClassParameter.from(Location::class.java, l))

    private fun begin(autoPause: Boolean = true) {
        set({ it.bikeAddress == "AA:BB" && it.autoPauseBike == autoPause && it.announceFor(ActivityType.BIKE).distanceEveryM == 1000 }) {
            graph.settings.setBike("AA:BB", "smart system eBike")
            graph.settings.setAutoPauseBike(autoPause)
            graph.settings.setAnnounce(ActivityType.BIKE, graph.settings.current.announceFor(ActivityType.BIKE).copy(distanceEveryM = 1000))
        }
        graph.workout.start(ActivityType.BIKE)
        tell(0.0)
        assertThat(until { live.status == WorkoutStatus.RUNNING }).isTrue()
    }

    @Test fun aRideFromStartToJournal() {
        begin()
        // Standing at the start: the clock waits for nobody, but it isn't stopped either.
        ride(6, 0)
        assertThat(live.status).isEqualTo(WorkoutStatus.RUNNING)
        assertThat(heardNow()).contains("Велосипедът е свързан. Батерия: осемдесет и един процента.")
        assertThat(live.battery).isEqualTo(81)
        ride(150, 7, watts = 140)
        assertThat(live.distanceM).isEqualTo(1050.0)
        assertThat(live.speedNow!!).isWithin(0.01).of(25.2)
        assertThat(live.power).isEqualTo(140)
        assertThat(live.cadence).isEqualTo(75)
        assertThat(live.kilometres).hasSize(1)
        assertThat(heardNow().last { "километър" in it }).startsWith("Един километър. Време от старта: две минути")
        assertThat(heardNow().last { "километър" in it }).containsMatch("Средна скорост: .* километра в час\\.")

        // A traffic light: three seconds later the clock stands, and starts by itself with the bike.
        ride(5, 0)
        assertThat(live.status).isEqualTo(WorkoutStatus.PAUSED)
        assertThat(live.autoPaused).isTrue()
        assertThat(heardNow()).contains(Phrases.AUTO_PAUSE)
        val stopped = active
        ride(40, 0)
        assertThat(active).isEqualTo(stopped)
        ride(2, 2)
        assertThat(live.status).isEqualTo(WorkoutStatus.RUNNING)
        battery = 20
        ride(20, 8, watts = 300)
        assertThat(heardNow()).contains("Батерия: двадесет процента.")
        // Every metre of the way is counted, also the first ones after the light.
        assertThat(live.distanceM).isEqualTo(1050.0 + 4 + 160)

        graph.workout.finish()
        assertThat(until { live.savedId != null }).isTrue()
        assertThat(until { heardNow().any { "Средна мощност" in it } }).isTrue()
        val d = runBlocking { graph.repository.detail(live.savedId!!)!! }
        with(d.workout) {
            assertThat(activity).isEqualTo(ActivityType.BIKE)
            assertThat(distanceM).isEqualTo(1214.0)
            assertThat(maxSpeed!!).isWithin(0.01).of(28.8)
            assertThat(maxPower).isEqualTo(300)
            assertThat(avgPower).isIn(130..170)
            assertThat(avgCadence).isEqualTo(75)
            assertThat(batteryStart to batteryEnd).isEqualTo(81 to 20)
            assertThat(kcal).isGreaterThan(15)
            assertThat(steps).isEqualTo(0)
        }
        assertThat(d.ride.size).isIn(30..42)
        assertThat(d.ride.any { it.power == 140 && it.cadence == 75 }).isTrue()
        graph.workout.clearFinished()
    }

    @Test fun theMotorTheModesAndTheHill() {
        var mode = 2
        more = { copy(mode = mode, modeNames = listOf("OFF", "ECO", "TOUR+", "eMTB", "TURBO"), motorPower = if (speedKmh == 0.0) 0 else 180, charge = 81 - (odometer - 4_213_777) / 1000.0) }
        begin()
        ReflectionHelpers.setField(graph.gps, "seaLevel", 42.0)
        var lat = 42.68
        var height = 640.0
        // A percent for each kilometre, uphill by four metres in a hundred.
        fun climb(seconds: Int) = repeat(seconds) {
            lat += 10 / 111_195.0
            height += 0.4
            located(gps(36.0, lat).apply { altitude = height })
            ride(1, 10)
        }
        climb(100)
        mode = 4
        climb(60)
        assertThat(live.mode).isEqualTo("TURBO")
        assertThat(live.motorPower).isEqualTo(180)
        assertThat(live.riderShare).isEqualTo(40)
        assertThat(live.odometerM).isEqualTo(4_213_777 + 1_600)
        assertThat(live.modes.map { it.name }).containsExactly("TOUR+", "TURBO").inOrder()
        assertThat(live.rangeKm).isIn(78..82)
        assertThat(live.ascentM).isIn(48..66)
        assertThat(live.altitudeM).isIn(655..662)
        assertThat(live.gradient).isIn(3..5)
        graph.workout.finish()
        assertThat(until { live.savedId != null }).isTrue()
        val d = runBlocking { graph.repository.detail(live.savedId!!)!! }
        assertThat(d.workout.avgMotor).isIn(170..180)
        assertThat(d.workout.riderShare).isEqualTo(40)
        assertThat(d.workout.ascent).isIn(48..66)
        assertThat(d.workout.odometerM).isEqualTo(4_213_777 + 1_600)
        assertThat(d.modes.map { it.name }).containsExactly("TOUR+", "TURBO").inOrder()
        assertThat(d.modes.sumOf { it.metres }).isWithin(12.0).of(1_600.0)
        assertThat(d.route.last().altitude!!).isWithin(1.0).of(height - 42)
        graph.workout.clearFinished()
    }

    @Test fun whenTheLinkDropsTheGpsGoesOn() {
        begin()
        var lat = 42.68
        ride(30, 5)
        assertThat(live.distanceM).isEqualTo(150.0)
        bike.value = BikeState(BikeState.Link.SEARCHING, name = "smart system eBike")
        repeat(40) {
            lat += 5 / 111_195.0
            located(gps(18.0, lat))
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        }
        assertThat(live.bikeLink).isEqualTo(BikeState.Link.SEARCHING)
        assertThat(live.speedNow!!).isWithin(0.1).of(18.0)
        assertThat(live.power).isNull()
        assertThat(live.distanceM).isWithin(6.0).of(345.0)
        assertThat(until { Phrases.BIKE_LOST in heardNow() }).isTrue()
        // It is back, and knows how far it went meanwhile.
        odometer += 205
        ride(3, 5)
        assertThat(live.distanceM).isWithin(6.0).of(370.0)
        assertThat(until { heardNow().count { "Велосипедът е свързан" in it } == 2 }).isTrue()
        // Standing still, by the GPS alone.
        bike.value = BikeState(BikeState.Link.SEARCHING)
        repeat(12) {
            located(gps(0.0, lat))
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        }
        assertThat(live.autoPaused).isTrue()
    }

    @Test fun withoutAutomaticPause() {
        begin(autoPause = false)
        ride(10, 5)
        ride(20, 0)
        assertThat(live.status).isEqualTo(WorkoutStatus.RUNNING)
        // What is ridden while paused by hand isn't part of the way.
        graph.workout.pause()
        ride(10, 5)
        assertThat(live.status).isEqualTo(WorkoutStatus.PAUSED)
        graph.workout.resume()
        ride(10, 5)
        assertThat(live.distanceM).isEqualTo(100.0)
        graph.workout.pause()
        graph.workout.reset()
        assertThat(live.distanceM).isEqualTo(0.0)
        assertThat(live.bikeLink).isEqualTo(BikeState.Link.LIVE)
        graph.workout.resume()
        graph.workout.skipCountdown()
        ride(10, 5)
        assertThat(live.distanceM).isEqualTo(50.0)
        assertThat(live.kilometres).isEmpty()
    }

    /** Without a bike that tells anything it is an ordinary ride by GPS. */
    @Test fun anyBicycle() {
        graph.workout.start(ActivityType.BIKE)
        graph.workout.skipCountdown()
        var lat = 42.68
        repeat(60) {
            lat += 6 / 111_195.0
            located(gps(21.6, lat))
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        }
        assertThat(live.bikeLink).isEqualTo(BikeState.Link.IDLE)
        assertThat(live.distanceM).isWithin(7.0).of(354.0)
        assertThat(live.speedNow!!).isWithin(0.1).of(21.6)
        assertThat(live.battery).isNull()
        assertThat(heardNow().none { "елосипед" in it }).isTrue()
        shadowOf(Looper.getMainLooper()).idleFor(6, TimeUnit.SECONDS)
        assertThat(live.speedNow).isNull()
    }
}
