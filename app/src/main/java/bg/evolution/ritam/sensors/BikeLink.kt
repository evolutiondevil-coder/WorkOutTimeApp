package bg.evolution.ritam.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** How the link with the bike is doing, and what the bike last told over it. */
data class BikeState(
    val link: Link = Link.IDLE,
    val data: BikeData = BikeData(),
    val name: String? = null,
    /** The version of the bike's software, e.g. "21.11.0". Only asked for when the numbers don't come. */
    val software: String? = null,
    /** No numbers so far, but the bike could be asked over the channel of eBike Flow, if the rider agrees. */
    val offersMore: Boolean = false,
) {
    enum class Link {
        /** Nobody needs the bike right now. */
        IDLE,
        UNSUPPORTED,
        NO_PERMISSION,
        BLUETOOTH_OFF,
        /** The phone isn't paired with a bike. */
        NOT_PAIRED,
        /** Paired, but the bike is off or too far away. */
        SEARCHING,
        /** The bike answers; its numbers aren't here yet. */
        CONNECTING,
        /** Connected, but the bike has nothing to tell, or has stopped telling. It is asked again and again. */
        QUIET,
        /** The bike answers, but its software is too old to tell its numbers ([BikeState.software], when known). */
        NO_LIVE_DATA,
        LIVE,
    }

    val live: Boolean get() = link == Link.LIVE
}

/** A device this phone is paired with; [likely] when its name is that of a Bosch bike. */
data class PairedDevice(val address: String, val name: String, val likely: Boolean)

/**
 * The numbers of a Bosch bike of the smart system (Purion 200, Kiox, LED Remote…), live over
 * Bluetooth, by the Live Data Interface Bosch has published.
 *
 * Some bikes leave that interface empty. Then Ritam listens in on what the bike sends to the phone for
 * eBike Flow ([BikeBus]), which takes nothing but listening. That is only as much as Flow has asked
 * for. When the rider has agreed ([mayAsk]), Ritam also asks the bike there itself and needs no Flow.
 * Then it also has to answer what the bike asks the phone when it is turned on ([BikeBus.reply]).
 *
 * The phone must already be paired with the bike by Bosch's own app, eBike Flow: Ritam connects
 * over that pairing and only reads. It never pairs with the bike itself and never offers itself as
 * an accessory for the bike to connect to. Phones change their Bluetooth address all the time, and
 * bikes have been reported to keep such an accessory for good without ever finding it again.
 */
class BikeLink(
    private val context: Context,
    /** The address of the bike in use, null before one was found. */
    private val chosen: () -> String?,
    /** Whether the bike may be asked over the channel of eBike Flow, too. */
    private val mayAsk: () -> Boolean = { false },
    /** A bike told its numbers for the first time: its address and name. */
    private val onFound: (String, String) -> Unit,
) {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(BikeState())
    val state: StateFlow<BikeState> = _state.asStateFlow()

    private val users = LinkedHashSet<Any>()
    private val sessions = ArrayList<Session>()
    private var receiver: BroadcastReceiver? = null

    /** What has passed between the phone and the bike lately, line by line, for when something goes wrong. */
    private val _notes = MutableStateFlow<List<String>>(emptyList())
    val notes: StateFlow<List<String>> = _notes.asStateFlow()
    private var notesFrom = 0L
    private var lastNote = ""
    private var sameNotes = 0

    private fun note(text: String) {
        val now = SystemClock.elapsedRealtime()
        if (_notes.value.isEmpty()) notesFrom = now
        val old = if (text == lastNote) { sameNotes++; _notes.value.dropLast(1) } else { sameNotes = 1; lastNote = text; _notes.value }
        val sec = (now - notesFrom) / 100
        // The first lines tell how it began, the last ones how it is now.
        val kept = if (old.size < MAX_NOTES) old else old.take(MAX_NOTES / 2) + old.takeLast(MAX_NOTES / 2 - 1)
        _notes.value = kept + ("${sec / 10}.${sec % 10}  $text" + if (sameNotes > 1) "  ×$sameNotes" else "")
    }

    val supported: Boolean get() = manager?.adapter != null && context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    val enabled: Boolean get() = runCatching { manager?.adapter?.isEnabled }.getOrNull() == true

    /** Only connecting: nothing is searched for and nothing is offered. */
    val permission: String? get() = if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_CONNECT else null

    fun hasPermission() = permission?.let { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED } ?: true

    /** Keeps the link up for [owner]; it stays while at least one owner needs it. */
    fun hold(owner: Any) {
        main.removeCallbacksAndMessages(LINGER)
        val first = users.isEmpty()
        users += owner
        if (first && sessions.isEmpty()) begin()
    }

    /** [owner] doesn't need it any more. The link lingers a little: the next screen may want it again. */
    fun release(owner: Any) {
        if (!users.remove(owner) || users.isNotEmpty()) return
        main.postAtTime(::end, LINGER, SystemClock.uptimeMillis() + LINGER_MS)
    }

    /** Looks at everything again: after a permission was given, Bluetooth turned on or another bike chosen. */
    fun restart() {
        if (users.isEmpty()) return
        closeAll()
        begin()
    }

    private fun end() {
        closeAll()
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
        _state.value = BikeState()
    }

    private fun closeAll() {
        sessions.toList().forEach(Session::close)
        sessions.clear()
    }

    private fun show(link: BikeState.Link, name: String? = null, software: String? = null, offersMore: Boolean = false) {
        _state.value = BikeState(link, name = name, software = software, offersMore = offersMore)
    }

    private fun begin() {
        listen()
        when {
            !supported -> return show(BikeState.Link.UNSUPPORTED)
            !hasPermission() -> return show(BikeState.Link.NO_PERMISSION)
            !enabled -> return show(BikeState.Link.BLUETOOTH_OFF)
        }
        val paired = bonded()
        val mine = chosen()
        val targets = paired.filter { it.address == mine }.ifEmpty { paired.filter { isBike(nameOf(it)) }.take(MAX_AT_ONCE) }
        if (targets.isEmpty()) return show(BikeState.Link.NOT_PAIRED)
        show(BikeState.Link.SEARCHING, nameOf(targets.first()))
        targets.forEach { d -> sessions += Session(d).also(Session::open) }
    }

    /** Bluetooth turned on or off, or the phone was just paired with something. */
    private fun listen() {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED -> when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                        BluetoothAdapter.STATE_ON, BluetoothAdapter.STATE_OFF -> restart()
                    }
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED ->
                        if (_state.value.link == BikeState.Link.NOT_PAIRED && i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1) == BluetoothDevice.BOND_BONDED) restart()
                }
            }
        }
        val what = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply { addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED) }
        // Only the system can send these two, so nobody else gets in through "exported".
        runCatching { ContextCompat.registerReceiver(context, r, what, ContextCompat.RECEIVER_EXPORTED) }.onSuccess { receiver = r }
    }

    @SuppressLint("MissingPermission")
    private fun bonded(): List<BluetoothDevice> = runCatching { manager?.adapter?.bondedDevices }.getOrNull().orEmpty()
        .filter { it.type != BluetoothDevice.DEVICE_TYPE_CLASSIC }

    @SuppressLint("MissingPermission")
    private fun nameOf(d: BluetoothDevice): String = runCatching { d.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: d.address

    /** Everything the phone is paired with, the likely bikes first, to choose from by hand. */
    fun paired(): List<PairedDevice> =
        if (!supported || !hasPermission() || !enabled) emptyList()
        else bonded().map { PairedDevice(it.address, nameOf(it), isBike(nameOf(it))) }.sortedWith(compareBy({ !it.likely }, { it.name }))

    /** One paired device, from connecting to the numbers, over and over until closed. */
    private inner class Session(private val device: BluetoothDevice) {
        private val token = Any()
        private var gatt: BluetoothGatt? = null
        private var step = Step.CLOSED
        private var misses = 0
        private var refusals = 0
        private var data = BikeData()

        /** When the bike was last heard to tell a number, and when it last told a whole message. */
        private var heardAt = 0L
        private var wholeAt = 0L
        /** Since when it hasn't told anything, 0 while it does; and what was done about it. */
        private var quietAt = 0L
        private var renewed = false
        private var readFailures = 0
        /** How much fits in one message; what the bike tells by itself is cut there without a word. */
        private var mtu = SMALLEST_MTU
        private var patience = RECONNECT_MS
        private var settle = SETTLE_MS
        private val seen = HashSet<String>()
        /** What is still to be asked about the bike itself, and the version of its software once known. */
        private val about = ArrayDeque<BluetoothGattCharacteristic>()
        private var software: String? = null

        /** The channel of eBike Flow: what comes over it, when something last did, and what was done to hear more. */
        private var bus = BikeBus()
        private var busOut: BluetoothGattCharacteristic? = null
        private var busIn: BluetoothGattCharacteristic? = null
        private var busListening = false
        private var busAt = 0L
        /** What the bike waits for, before anything else is sent. */
        private val replies = ArrayDeque<ByteArray>()
        private val answering = Any()
        /** Whether Ritam has turned the channel on; how often it did something about its silence, and whether it is off just now for that. */
        private var busOn = false
        private var busTurns = 0
        private var busOff = false
        /** Which numbers the bike has agreed to tell, and how often and when it was last asked to. */
        private val taken = HashSet<Int>()
        private var orders = 0
        private var orderedAt = 0L
        /** The same for what is good to have, but not told by every bike; and what this one has turned down for good. */
        private var extraOrders = 0
        private var extraOrderedAt = 0L
        private val without = HashSet<Int>()
        /** When the motor was last heard of. */
        private var motorAt = 0L
        /** What is still to be sent there, one after the other. */
        private val outbox = ArrayDeque<ByteArray>()
        private var turn = 0
        /** When each number was last told and last asked for, and how often it was since then. */
        private val toldAt = HashMap<Int, Long>()
        private val askedAt = HashMap<Int, Long>()
        private val unanswered = HashMap<Int, Int>()
        /** The numbers come over that channel; and when the bike was last seen to roll. */
        private var byBus = false
        private var rolledAt = 0L
        private var speedTold: Double? = null

        private fun later(ms: Long, what: () -> Unit) { main.postAtTime(what, token, SystemClock.uptimeMillis() + ms) }

        @SuppressLint("MissingPermission")
        fun open() {
            forget()
            if (runCatching { device.bondState }.getOrNull() != BluetoothDevice.BOND_BONDED) {
                // The pairing was removed meanwhile. Only eBike Flow can make a new one.
                if (sessions.none { it !== this && it.step != Step.CLOSED }) show(BikeState.Link.NOT_PAIRED)
                return
            }
            data = BikeData()
            quietAt = 0
            renewed = false
            readFailures = 0
            mtu = SMALLEST_MTU
            seen.clear()
            about.clear()
            busOut = null
            busIn = null
            busListening = false
            busOn = false
            startBusOver()
            step = Step.OPENING
            // Once straight away; then the phone waits by itself for the bike to be turned on.
            val wait = misses > 0
            // With the link already up, held by eBike Flow, closing ours doesn't make the bike start afresh.
            val up = runCatching { manager?.getConnectionState(device, BluetoothProfile.GATT) }.getOrNull() == BluetoothProfile.STATE_CONNECTED
            settle = if (!up && mayAsk()) SOON_MS else SETTLE_MS
            note("connect" + (if (up) ", link already up" else "") + if (wait) ", waiting" else "")
            gatt = runCatching {
                device.connectGatt(context, wait, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, main)
            }.getOrNull()
            if (gatt == null) again()
        }

        private fun startBusOver() {
            bus = BikeBus()
            busAt = 0
            busTurns = 0
            busOff = false
            taken.clear()
            orders = 0
            extraOrders = 0
            without.clear()
            motorAt = 0
            outbox.clear()
            replies.clear()
            toldAt.clear()
            askedAt.clear()
            unanswered.clear()
            byBus = false
            speedTold = null
        }

        @SuppressLint("MissingPermission")
        private fun forget() {
            main.removeCallbacksAndMessages(token)
            main.removeCallbacksAndMessages(answering)
            gatt?.let { g -> runCatching { g.disconnect() }; runCatching { g.close() } }
            gatt = null
            step = Step.CLOSED
        }

        fun close() = forget()

        /** Starts over after a while, longer after each miss. */
        private fun again() {
            forget()
            if (_state.value.link != BikeState.Link.NO_LIVE_DATA) show(BikeState.Link.SEARCHING, nameOf(device))
            misses++
            later((1_000L * misses).coerceAtMost(20_000), ::open)
        }

        /** The next step was asked for; if its answer never comes, everything starts over. */
        private fun expect(next: Step, asked: Boolean) {
            step = next
            main.removeCallbacksAndMessages(token)
            if (asked) later(ANSWER_MS, ::again) else again()
        }

        private val callback = object : BluetoothGattCallback() {
            @SuppressLint("MissingPermission")
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (g != gatt) return
                note((if (newState == BluetoothProfile.STATE_CONNECTED) "connected" else "disconnected") + " ($status)")
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    if (step != Step.OPENING) return
                    if (_state.value.link == BikeState.Link.SEARCHING) show(BikeState.Link.CONNECTING, nameOf(device))
                    step = Step.SETTLING
                    // eBike Flow, too, talks to the bike as soon as it sees it, and it goes first. But a bike that has
                    // just been turned on soon asks who is there, and if nobody has answered, it stays silent.
                    later(settle) {
                        // Without a larger message size the bike's messages arrive cut off.
                        if (step == Step.SETTLING) {
                            if (g.requestMtu(MTU)) { expect(Step.SIZING, true) } else expect(Step.DISCOVERING, g.discoverServices())
                        }
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    again()
                }
            }

            /** The bike's software was updated under way: its services are to be looked up again. */
            override fun onServiceChanged(g: BluetoothGatt) { if (g == gatt) again() }

            @SuppressLint("MissingPermission")
            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                if (g != gatt) return
                note("mtu $mtu ($status)")
                if (status == BluetoothGatt.GATT_SUCCESS) this@Session.mtu = mtu
                if (step != Step.SIZING) return
                expect(Step.DISCOVERING, g.discoverServices())
            }

            @SuppressLint("MissingPermission")
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                if (g != gatt || step != Step.DISCOVERING) return
                note("services ($status) " + runCatching { g.services }.getOrNull().orEmpty().joinToString(" ") { shortOf(it.uuid) })
                if (status != BluetoothGatt.GATT_SUCCESS) return again()
                val ch = g.getService(SERVICE)?.getCharacteristic(LIVE_DATA)
                val ccc = ch?.getDescriptor(HeartRateMonitor.CCC)
                if (ch == null || ccc == null) return noLiveData()
                g.getService(ABOUT)?.let { s -> about += ABOUT_WHAT.keys.mapNotNull(s::getCharacteristic) }
                if (about.none { it.uuid == SOFTWARE }) note("no software version")
                g.getService(BUS)?.let { s -> busOut = s.getCharacteristic(BUS_OUT); busIn = s.getCharacteristic(BUS_IN) }
                if (mayAsk() && busOut != null && turnBusOn(g)) expect(Step.JOINING, true) else subscribe(g, ch, ccc)
            }

            @SuppressLint("MissingPermission")
            private fun subscribe(g: BluetoothGatt, ch: BluetoothGattCharacteristic, ccc: BluetoothGattDescriptor, tries: Int = 0) {
                g.setCharacteristicNotification(ch, true)
                if (write(g, ccc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)) return expect(Step.SUBSCRIBING, true)
                if (tries >= MAX_TRIES) return again()
                // An answer to the bike is just on its way.
                step = Step.SUBSCRIBING
                main.removeCallbacksAndMessages(token)
                later(RETRY_MS) { if (step == Step.SUBSCRIBING) subscribe(g, ch, ccc, tries + 1) }
            }

            @SuppressLint("MissingPermission")
            override fun onDescriptorWrite(g: BluetoothGatt, ccc: BluetoothGattDescriptor, status: Int) {
                if (g != gatt) return
                if (ccc.characteristic.uuid == BUS_OUT) {
                    note((if (busOff) "bus unsubscribed" else "bus subscribed") + " ($status)")
                    if (step == Step.JOINING) {
                        val ch = g.getService(SERVICE)?.getCharacteristic(LIVE_DATA)
                        subscribe(g, ch ?: return noLiveData(), ch.getDescriptor(HeartRateMonitor.CCC) ?: return noLiveData())
                    } else if (busOff) {
                        turnBusOn(g)
                    } else {
                        // Nothing has come so far.
                        if (busAt == 0L) { outbox.clear(); outbox += BikeBus.OPENING }
                        // It can answer now: whatever was asked before is asked again.
                        askedAt.clear()
                        unanswered.clear()
                        seen.remove("ask")
                        askBus(g)
                        post(g)
                    }
                    return
                }
                if (step == Step.RENEWING) {
                    note("unsubscribed ($status)")
                    return subscribe(g, ccc.characteristic, ccc)
                }
                if (step != Step.SUBSCRIBING) return
                note("subscribed ($status)")
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    // Refused until the link is encrypted, which the phone sees to meanwhile.
                    if (refusals++ >= MAX_REFUSALS) { refusals = 0; return again() }
                    step = Step.SUBSCRIBING
                    main.removeCallbacksAndMessages(token)
                    later(1_000) { if (step == Step.SUBSCRIBING) subscribe(g, ccc.characteristic, ccc) }
                    return
                }
                refusals = 0
                // From now on it tells what changes; how things are now it has to be asked.
                step = Step.LISTENING
                wholeAt = 0
                main.removeCallbacksAndMessages(token)
                ask(g, ccc.characteristic)
            }

            override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                if (g != gatt) return
                ABOUT_WHAT[ch.uuid]?.let { what ->
                    val text = if (status == BluetoothGatt.GATT_SUCCESS) clean(value) else "($status)"
                    note("$what $text")
                    if (ch.uuid == SOFTWARE && status == BluetoothGatt.GATT_SUCCESS) software = text.ifEmpty { null }
                    if (!askAbout(g)) post(g)
                    return
                }
                if (ch.uuid != LIVE_DATA) return
                if (step != Step.LISTENING && step != Step.LIVE) return
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    readFailures = 0
                    told("read", value, full = false)
                    if (step == Step.LISTENING) {
                        listenIn(g)
                        askBus(g)
                        if (!askAbout(g)) post(g)
                    }
                } else {
                    note("read ($status)")
                    if (++readFailures >= MAX_REFUSALS) again()
                }
            }

            @Deprecated("Deprecated in Java")
            @Suppress("DEPRECATION")
            override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
                if (Build.VERSION.SDK_INT < 33) onCharacteristicRead(g, ch, ch.value ?: ByteArray(0), status)
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
                if (g != gatt) return
                if (replies.isNotEmpty()) answer(g)
                if (outbox.isNotEmpty()) later(BETWEEN_MS) { post(g) }
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
                if (g != gatt) return
                if (ch.uuid == LIVE_DATA) told("told", value, full = value.size >= mtu - 3)
                if (ch.uuid == BUS_OUT) overheard(value)
            }

            @Deprecated("Deprecated in Java")
            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
                if (Build.VERSION.SDK_INT < 33) onCharacteristicChanged(g, ch, ch.value ?: return)
            }
        }

        /**
         * No numbers in the answer: is the bike's software too old for them? The next question about
         * the bike itself goes out right after an answer, when nothing else is being asked.
         */
        @SuppressLint("MissingPermission")
        private fun askAbout(g: BluetoothGatt): Boolean {
            val ch = about.firstOrNull() ?: return false
            return g.readCharacteristic(ch).also { if (it) about.removeFirst() }
        }

        /** Why no numbers come. The service for them is there long before the software fills it. */
        private fun showQuiet() =
            show(if (tooOld(software)) BikeState.Link.NO_LIVE_DATA else BikeState.Link.QUIET, nameOf(device), software, offersMore = busOut != null && !mayAsk())

        /**
         * No numbers where they should be. Whatever the bike sends to this phone for eBike Flow can be
         * heard by Ritam, too: this is only said to the phone, nothing goes out to the bike.
         */
        @SuppressLint("MissingPermission")
        private fun listenIn(g: BluetoothGatt) {
            if (busListening) return
            busListening = g.setCharacteristicNotification(busOut ?: return, true)
        }

        /** Something for eBike Flow. */
        private fun overheard(packet: ByteArray) {
            val t = bus.merge(data, packet)
            t.asks.forEach(::asked)
            if (step != Step.LISTENING && !(step == Step.LIVE && byBus)) return
            if (t.messages == 0 && t.refused.isEmpty()) return
            val now = SystemClock.uptimeMillis()
            if (busAt == 0L) note("bus ${packet.size} B")
            busAt = now
            for ((id, why) in t.refused) {
                if (seen.add("no $id")) note("bus ${id.toString(16)} refused ($why)")
                if (id !in ORDERS && why != BikeBus.NOT_READY) without += id
            }
            taken += t.taken
            if (t.messages == 0) return
            if (t.numbers.isEmpty()) {
                // The bike never stops talking there while it is on, even with nothing new for the rider.
                if (step == Step.LIVE) heardAt = now
                return
            }
            for ((id, value) in t.numbers) {
                toldAt[id] = now
                unanswered.remove(id)
                // The two charges are written down each time they change, to compare them with the bike.
                val what = "bus ${id.toString(16)}" + if (id == BikeBus.BATTERY || id == BikeBus.BATTERY_SHOWN || id == BikeBus.MODE) " $value" else ""
                val names = if (id == BikeBus.MODE_NAMES || id == BikeBus.MODE_SHORT_NAMES) " " + t.data.modeNames.joinToString("/") else ""
                if (seen.add(what)) note("bus ${id.toString(16)} $value$names")
            }
            if (BikeBus.MOTOR_POWER in t.numbers) motorAt = now
            // Without speed, battery and the like the rest is of no use.
            if (step != Step.LIVE && t.numbers.keys.none { it in ORDERS || it == BikeBus.BATTERY || it == BikeBus.SPEED_TRUE }) {
                data = t.data
                return
            }
            // There the last speed may stay on after the bike has stopped, and may even be repeated.
            if (t.data.odometerM != data.odometerM || t.speed && t.data.speedKmh != speedTold) rolledAt = now
            if (t.speed) speedTold = t.data.speedKmh
            data = rolling(t.data, now)
            heardAt = now
            live(overBus = true)
            // Now that it is heard, the rest needn't wait for the next round.
            gatt?.takeIf { orders == 0 }?.let { askBus(it); post(it) }
        }

        /** The bike wants something from the phone. eBike Flow, if it runs, gets a moment to say it first. */
        private fun asked(ask: BikeBus.Ask) {
            val what = "bus asks ${ask.id.toString(16)}" + (ask.value?.let { " $it" } ?: "")
            if (seen.add(what)) note(what)
            if (!mayAsk()) return
            if (ask.started) {
                // What it was asked while it was starting may have been lost.
                taken.clear()
                orders = 0
                extraOrders = 0
                askedAt.clear()
                unanswered.clear()
            }
            replies += BikeBus.reply(ask) ?: return
            main.postAtTime({ gatt?.let(::answer) }, answering, SystemClock.uptimeMillis() + FLOW_MS)
        }

        private fun answer(g: BluetoothGatt) {
            main.removeCallbacksAndMessages(answering)
            val next = replies.firstOrNull() ?: return
            if (send(g, busIn ?: return, next)) replies.removeFirst()
            // The rest when this one is out; or the phone is busy with something else for a moment.
            if (replies.isNotEmpty()) main.postAtTime({ answer(g) }, answering, SystemClock.uptimeMillis() + RETRY_MS)
        }

        private fun rolling(d: BikeData, now: Long): BikeData {
            val r = if ((d.speedKmh ?: 0.0) == 0.0 || now - rolledAt <= ROLL_MS) d
            else d.copy(speedKmh = 0.0, cadence = d.cadence?.let { 0 }, riderPower = d.riderPower?.let { 0 }, standing = true)
            // Bikes don't always say that the motor has stopped. It only ever helps a rider who pedals.
            val rests = r.cadence == 0 || r.mode == 0 || r.standing == true || now - motorAt > MOTOR_MS
            return if (rests && (r.motorPower ?: 0) != 0) r.copy(motorPower = 0) else r
        }

        /**
         * With the rider's consent: asks for the numbers and orders them, so that they come without
         * eBike Flow, too. Without an answer, the channel itself is turned on.
         */
        @SuppressLint("MissingPermission")
        private fun askBus(g: BluetoothGatt) {
            if (busOut == null || !busListening || !mayAsk()) return
            if (busOff) {
                turnBusOn(g)
                return
            }
            if (busAt == 0L) {
                val quiet = if (quietAt == 0L) 0 else SystemClock.uptimeMillis() - quietAt
                // Too early, while the bike is starting, this would silence the channel for eBike Flow as well.
                // Later on nobody hears anything there anyway, so it can be turned off and on again.
                if (quiet >= BUS_MS * (1 + 2 * busTurns)) {
                    val ccc = busOut?.getDescriptor(HeartRateMonitor.CCC) ?: return
                    if (!busOn) { if (turnBusOn(g)) busTurns++ }
                    else if (write(g, ccc, BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE)) { busOff = true; busTurns++ }
                    return
                }
                // It is mostly on already, since the last time or thanks to eBike Flow: then this is answered at once.
                return ask(BikeBus.BATTERY_SHOWN, ASK_MS)
            }
            val now = SystemClock.uptimeMillis()
            val open = ORDERS.filter { it !in taken }
            // A bike that is just starting may refuse, or not hear it at all.
            if (open.isNotEmpty() && outbox.isEmpty() && (orders == 0 || orders < MAX_QUESTIONS && now - orderedAt >= SLOW_MS)) {
                orders++
                orderedAt = now
                note("bus order " + open.joinToString(" ") { it.toString(16) })
                open.forEach {
                    outbox += BikeBus.order(it, turn++)
                    // The answer to an order is the number as it is now.
                    askedAt[it] = now
                }
            }
            // What changes is told by itself. A bike that stands has nothing to tell, though: this shows it is still there.
            ask(BikeBus.SPEED, ASK_MS / 2)
            ask(BikeBus.BATTERY_SHOWN, if (data.battery == null) ASK_MS else REFRESH_MS)
            ask(BikeBus.ODOMETER, if (data.odometerM == null) ASK_MS else REFRESH_MS)
            if (data.battery == null && (unanswered[BikeBus.BATTERY_SHOWN] ?: 0) >= 2) ask(BikeBus.BATTERY, ASK_MS)
            if (step == Step.LIVE && outbox.size < EXTRAS.size) askExtras(now)
        }

        /** What not every bike tells. It comes after the rest, and a bike that doesn't tell it is soon left in peace. */
        private fun askExtras(now: Long) {
            val open = EXTRAS.filter { it !in taken && it !in without }
            if (open.isNotEmpty() && extraOrders < MAX_QUESTIONS && now - (if (extraOrders == 0) orderedAt else extraOrderedAt) >= if (extraOrders == 0) ASK_MS / 2 else SLOW_MS) {
                extraOrders++
                extraOrderedAt = now
                note("bus order " + open.joinToString(" ") { it.toString(16) })
                // Where the bike's own ride began is told only when asked. With it, what came before the app is complete.
                if (extraOrders == 1) listOf(BikeBus.TRIP_FROM, BikeBus.TRIP_START).forEach {
                    outbox += BikeBus.question(it, turn++)
                    askedAt[it] = now
                }
                open.forEach { outbox += BikeBus.order(it, turn++) }
                return
            }
            if (extraOrders == 0) return
            fun may(id: Int) = id !in without && (unanswered[id] ?: 0) < MAX_EXTRA
            // The time is told by itself; when it begins anew, everything else about the ride is forgotten and asked for again.
            if (may(BikeBus.TRIP_FROM)) ask(BikeBus.TRIP_FROM, if (data.trip.fromM == null) ASK_MS else SELDOM_MS)
            if (may(BikeBus.TRIP_TIME)) ask(BikeBus.TRIP_TIME, if (data.trip.movingSec == null) ASK_MS else if (data.standing == true) SELDOM_MS else REFRESH_MS)
            if (data.trip.startedAt == null && may(BikeBus.TRIP_START)) ask(BikeBus.TRIP_START, ASK_MS)
            // Told with the order or when it changes; until then it isn't known.
            if (data.mode == null && may(BikeBus.MODE)) ask(BikeBus.MODE, ASK_MS)
            if (may(BikeBus.ENERGY)) ask(BikeBus.ENERGY, if (data.charge == null) ASK_MS else REFRESH_MS)
            // Needed to work out how much a percent is.
            if (data.charge == null && BikeBus.ENERGY in toldAt && may(BikeBus.BATTERY)) ask(BikeBus.BATTERY, ASK_MS)
            if (data.modeNames.isEmpty()) listOf(BikeBus.MODE_NAMES, BikeBus.MODE_SHORT_NAMES).firstOrNull(::may)?.let { ask(it, ASK_MS) }
        }

        /** Asks for a number that was neither told nor asked for within [every]; less often when it never comes. */
        private fun ask(id: Int, every: Long) {
            val now = SystemClock.uptimeMillis()
            val times = unanswered[id] ?: 0
            val last = maxOf(toldAt[id] ?: -SLOW_MS, askedAt[id] ?: -SLOW_MS)
            if (outbox.size >= ORDERS.size || now - last < if (times < MAX_QUESTIONS) every else maxOf(every, SLOW_MS)) return
            askedAt[id] = now
            unanswered[id] = times + 1
            outbox += BikeBus.question(id, turn++)
            if (seen.add(if (busAt == 0L) "ask" else "ask $id")) note("bus ask " + id.toString(16))
        }

        /** Sends the next request; while something else is under way, it has to wait. */
        private fun post(g: BluetoothGatt) {
            if (replies.isNotEmpty()) return
            val next = outbox.firstOrNull() ?: return
            if (send(g, busIn ?: return, next)) outbox.removeFirst()
        }

        @SuppressLint("MissingPermission")
        private fun turnBusOn(g: BluetoothGatt): Boolean {
            listenIn(g)
            val ccc = busOut?.getDescriptor(HeartRateMonitor.CCC) ?: return false
            return write(g, ccc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE).also { if (it) { busOff = false; busOn = true } }
        }

        @SuppressLint("MissingPermission")
        private fun send(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray): Boolean = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(ch, value, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == BluetoothStatusCodes.SUCCESS
        } else {
            ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            @Suppress("DEPRECATION")
            ch.value = value
            @Suppress("DEPRECATION")
            g.writeCharacteristic(ch)
        }

        private fun noLiveData() {
            forget()
            if (sessions.none { it !== this && it.step != Step.CLOSED }) show(BikeState.Link.NO_LIVE_DATA, nameOf(device))
            // The bike may be updated while the screen is open.
            misses = 1
            later(60_000, ::open)
        }

        @SuppressLint("MissingPermission")
        private fun write(g: BluetoothGatt, ccc: BluetoothGattDescriptor, value: ByteArray): Boolean = if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(ccc, value) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            ccc.value = value
            @Suppress("DEPRECATION")
            g.writeDescriptor(ccc)
        }

        /**
         * Asks the bike for everything it knows, over and over, unless it has just told it by
         * itself. Once isn't enough: the first answer has been seen to come back empty, and a
         * silent bike looks the same as one with nothing new to say.
         */
        @SuppressLint("MissingPermission")
        private fun ask(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            val now = SystemClock.uptimeMillis()
            if (step == Step.LIVE && now - heardAt > STALE_MS) {
                // Old numbers are worse than none: the GPS takes over.
                note("silent")
                step = Step.LISTENING
                startBusOver()
                data = BikeData()
                showQuiet()
            }
            if (step == Step.LIVE && byBus) {
                data = rolling(data, now)
                _state.value = BikeState(BikeState.Link.LIVE, data, nameOf(device))
                askBus(g)
                post(g)
                return later(ASK_MS) { ask(g, ch) }
            }
            if (step == Step.LISTENING) {
                if (quietAt == 0L) quietAt = now
                val quiet = now - quietAt
                if (quiet >= QUIET_MS && sessions.none { it !== this && it.step == Step.LIVE }) showQuiet()
                if (quiet >= RENEW_MS && !renewed) {
                    val ccc = ch.getDescriptor(HeartRateMonitor.CCC)
                    // Refused while another question is still open; then it is done the next time.
                    renewed = ccc == null || write(g, ccc, BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE)
                    if (renewed && ccc != null) return expect(Step.RENEWING, true)
                }
                // While it is heard to talk to eBike Flow, starting over wouldn't bring anything.
                if (quiet >= patience && now - busAt > STALE_MS) {
                    // Nothing helps but to start over, less and less often: the bike may just be asleep.
                    patience = (patience * 2).coerceAtMost(MAX_PATIENCE_MS)
                    forget()
                    misses = 0
                    return later(1_500, ::open)
                }
            }
            // What is to be sent goes out after the answer, or now when nothing is asked here.
            if (!((now - wholeAt >= ASK_MS || data.battery == null || data.speedKmh == null) && g.readCharacteristic(ch))) post(g)
            later(ASK_MS) { ask(g, ch) }
        }

        /** [full]: there was no room for more, so there may have been more. */
        private fun told(how: String, message: ByteArray, full: Boolean) {
            if (step != Step.LISTENING && step != Step.LIVE) return
            val what = BikeLiveData.describe(message)
            // Once a second would fill the notes: only what is new about a message is written down.
            if (seen.add(how + what.replace(Regex("=[^ ]*"), "")) || step == Step.LISTENING) note("$how ${message.size} B  $what".trim())
            val t = BikeLiveData.merge(data, message) ?: return
            val now = SystemClock.uptimeMillis()
            if (t.numbers == 0) return
            data = t.data
            heardAt = now
            if (t.whole && !full) wholeAt = now
            live(overBus = false)
        }

        /** The bike has told a number. */
        private fun live(overBus: Boolean) {
            byBus = overBus
            if (step != Step.LIVE) {
                step = Step.LIVE
                misses = 0
                quietAt = 0
                renewed = false
                patience = RECONNECT_MS
                sessions.filter { it !== this }.forEach(Session::close)
                sessions.retainAll { it === this }
                if (chosen() != device.address) onFound(device.address, nameOf(device))
            }
            _state.value = BikeState(BikeState.Link.LIVE, data, nameOf(device))
        }
    }

    private enum class Step { CLOSED, OPENING, SETTLING, SIZING, DISCOVERING, JOINING, SUBSCRIBING, RENEWING, LISTENING, LIVE }

    companion object {
        val SERVICE: UUID = UUID.fromString("0000eb20-eaa2-11e9-81b4-2a2ae2dbcce4")
        val LIVE_DATA: UUID = UUID.fromString("0000eb21-eaa2-11e9-81b4-2a2ae2dbcce4")
        const val MTU = 247

        /** The channel of eBike Flow: what the bike says, and where it is asked. */
        val BUS: UUID = UUID.fromString("00000010-eaa2-11e9-81b4-2a2ae2dbcce4")
        val BUS_OUT: UUID = UUID.fromString("00000011-eaa2-11e9-81b4-2a2ae2dbcce4")
        val BUS_IN: UUID = UUID.fromString("00000012-eaa2-11e9-81b4-2a2ae2dbcce4")
        /** How long the bike has to be silent, long after it has started, before that channel is touched. */
        internal const val BUS_MS = 8_000L
        /** A bike that rolls counts a metre at least this often. */
        internal const val ROLL_MS = 8_000L
        /** The numbers that Ritam shows, the most important one first. */
        private val ORDERS = listOf(BikeBus.BATTERY_SHOWN, BikeBus.SPEED, BikeBus.ODOMETER, BikeBus.CADENCE, BikeBus.RIDER_POWER)
        /** Only with the numbers above, and not from every bike. */
        private val EXTRAS = listOf(
            BikeBus.TRIP_AVG_SPEED, BikeBus.TRIP_MAX_SPEED, BikeBus.TRIP_AVG_POWER, BikeBus.TRIP_MAX_POWER, BikeBus.TRIP_AVG_CADENCE, BikeBus.TRIP_SHARE,
            // After the others, so that they are known when the ride is taken over.
            BikeBus.TRIP_TIME,
            BikeBus.MODE, BikeBus.MOTOR_POWER, BikeBus.ENERGY,
        )
        private const val MAX_EXTRA = 3
        /** While it works, the motor's power changes all the time. */
        internal const val MOTOR_MS = 6_000L
        private const val MAX_QUESTIONS = 6
        /** How often a number is asked for that doesn't come, and one that is known but may have been missed. */
        internal const val SLOW_MS = 10_000L
        internal const val REFRESH_MS = 20_000L
        private const val SELDOM_MS = 60_000L
        /** The bike answers within this time; it isn't asked faster than that. */
        internal const val BETWEEN_MS = 150L

        /** The standard service in which a device tells what it is. Its serial number is left alone. */
        val ABOUT: UUID = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
        val SOFTWARE: UUID = UUID.fromString("00002a28-0000-1000-8000-00805f9b34fb")
        private val ABOUT_WHAT = linkedMapOf(
            SOFTWARE to "software",
            UUID.fromString("00002a26-0000-1000-8000-00805f9b34fb") to "firmware",
            UUID.fromString("00002a24-0000-1000-8000-00805f9b34fb") to "model",
        )
        /** The first software with the Live Data Interface, May 2026. */
        private const val FIRST_WITH_LIVE_DATA = 19
        private const val SMALLEST_MTU = 23
        internal const val SETTLE_MS = 2_500L
        internal const val SOON_MS = 300L
        private const val FLOW_MS = 100L
        private const val RETRY_MS = 50L
        private const val MAX_TRIES = 20
        internal const val ANSWER_MS = 12_000L
        internal const val LINGER_MS = 10_000L
        /** How often the bike is asked when it doesn't tell by itself, and what is done when it stays silent. */
        internal const val ASK_MS = 2_000L
        internal const val QUIET_MS = 4_000L
        internal const val RENEW_MS = 12_000L
        internal const val RECONNECT_MS = 30_000L
        private const val MAX_PATIENCE_MS = 240_000L
        internal const val STALE_MS = 10_000L
        private const val MAX_NOTES = 60
        private const val MAX_REFUSALS = 4
        private const val MAX_AT_ONCE = 3
        private val LINGER = Any()
        private val NAMES = listOf("smart system", "ebike", "e-bike", "bosch", "purion", "kiox", "brc3")

        /** "eb20" for the long number of Bosch's own service, "180a" for a standard one. */
        private fun shortOf(id: UUID) = id.toString().substring(4, 8)

        private fun clean(text: ByteArray) = text.toString(Charsets.UTF_8).filter { it in ' '..'~' }.trim().take(24)

        /** Only when the version is sure to be an older one: "18.4.0", but not "" or "BRC3800". */
        internal fun tooOld(software: String?): Boolean =
            software != null && Regex("""(\d{1,2})(\.\d+)+""").matchEntire(software)?.groupValues?.get(1)?.toInt()?.let { it in 1 until FIRST_WITH_LIVE_DATA } == true

        internal fun isBike(name: String): Boolean = name.lowercase().let { n -> NAMES.any { it in n } }
    }
}
