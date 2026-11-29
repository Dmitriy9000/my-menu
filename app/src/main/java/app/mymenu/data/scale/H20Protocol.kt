package app.mymenu.data.scale

import java.util.UUID
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * InBody H20 / H20B / H20N serial protocol, carried over a Nordic-UART-style BLE service.
 *
 * Independent implementation written for interoperability. See docs/PROTOCOL.md and LEGAL.md.
 *
 * Frame layout:
 *   [0]    STX 0x02
 *   [1]    device id 'H'
 *   [2..3] payload length (CMD + DATA), 6 bits per byte, each +10
 *   [4..5] command, e.g. "HC"
 *   [6..]  data
 *   [n-2]  checksum = (sum of bytes 1..n-3) & 0x3F + 10
 *   [n-1]  ETX 0x03
 */
object H20Protocol {
    const val STX: Byte = 0x02
    const val ETX: Byte = 0x03
    private const val ID_H: Byte = 0x48 // 'H'
    private const val CMD_C: Byte = 0x43 // 'C'
    private const val CMD_R: Byte = 0x52 // 'R' (re-test)

    val NUS_SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
    val NUS_RX_WRITE: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
    val NUS_TX_NOTIFY: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")

    /** Alternative UART used by some "InBodyH" units (ST BlueNRG serial port). */
    val ALT_SERVICE: UUID = UUID.fromString("53544d54-4552-494f-5345-525631303030")
    val ALT_CHAR: UUID = UUID.fromString("53544f55-4152-5449-4e20-205630303031")

    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    /** BLE advertised names used by H20-family scales. */
    fun isH20Name(name: String?): Boolean {
        val n = name?.trim() ?: return false
        return n == "InBodyH20" || n == "InBodyH" || n.contains("InBodyH20New")
    }

    fun checksum(frame: ByteArray, end: Int): Byte {
        var sum = 0
        for (i in 1 until end) sum += frame[i]
        return ((sum and 0x3F) + 10).toByte()
    }

    fun encodeLength(len: Int): Pair<Byte, Byte> =
        ((len and 63) + 10).toByte() to (((len shr 6) and 63) + 10).toByte()

    fun decodeLength(b2: Byte, b3: Byte): Int =
        ((b2 - 10) and 63) + (((b3 - 10) and 63) shl 6)

    /**
     * "HC" frame carrying the user's sex, age and height, which the scale needs for its
     * body-composition maths. It is sent twice: first without height, then one
     * second later with height.
     */
    fun personalInfoFrame(male: Boolean, age: Int, heightCm: Double?, retest: Boolean = false): ByteArray {
        val f = byteArrayOf(STX, ID_H, 16, 10, ID_H, CMD_C, 0, 35, 0, 0, 0, ETX)
        if (retest) f[5] = CMD_R
        if (male) f[6] = 1
        f[7] = age.coerceIn(1, 99).toByte()
        if (heightCm != null) {
            val h = (heightCm * 10).roundToInt()
            f[8] = (h shr 8).toByte()
            f[9] = h.toByte()
        }
        f[10] = checksum(f, 10)
        return f
    }

    /** Big-endian unsigned 16-bit value scaled by 10^-decimals. */
    fun word(f: ByteArray, off: Int, decimals: Int): Double {
        val hi = f[off].toInt() and 0xFF
        val lo = f[off + 1].toInt() and 0xFF
        // Integer fields (visceral fat level) are encoded as hi*10 + lo.
        if (decimals == 0) return (hi * 10 + lo).toDouble()
        return ((hi shl 8) or lo) / 10.0.pow(decimals)
    }

    sealed interface Message {
        /** Scale accepted the personal info; measurement is starting. */
        data class Ack(val countryCode: Char?) : Message
        data class Result(val result: ScaleResult) : Message
        data class Other(val command: String) : Message
    }

    fun classify(frame: ByteArray): Message {
        val cmd = "${(frame[4].toInt() and 0xFF).toChar()}${(frame[5].toInt() and 0xFF).toChar()}"
        if (frame[4] != ID_H || frame[5] != CMD_C) return Message.Other(cmd)
        val len = decodeLength(frame[2], frame[3])
        return if (len <= 3) {
            Message.Ack(if (frame.size > 8) (frame[6].toInt() and 0xFF).toChar() else null)
        } else {
            Message.Result(parseResult(frame))
        }
    }

    private data class Field(val key: String, val offset: Int, val decimals: Int)

    private val baseFields = listOf(
        Field(Keys.HEIGHT, 6, 1),
        Field(Keys.WEIGHT, 8, 1),
        Field(Keys.PBF, 10, 1),
        Field(Keys.SMM, 12, 1),
        Field(Keys.VISCERAL_LEVEL, 14, 0),
        Field(Keys.TBW, 16, 1),
        Field(Keys.WHR, 22, 2),
        // Segmental lean mass, kg
        Field("LRA", 24, 1), Field("LLA", 26, 1), Field("LT", 28, 1), Field("LRL", 30, 1), Field("LLL", 32, 1),
        // Segmental fat mass, kg
        Field("FRA", 34, 1), Field("FLA", 36, 1), Field("FT", 38, 1), Field("FRL", 40, 1), Field("FLL", 42, 1),
        // Segmental ECW/TBW ratio
        Field("WEDRA", 48, 3), Field("WEDLA", 50, 3), Field("WEDT", 52, 3), Field("WEDRL", 54, 3), Field("WEDLL", 56, 3),
        Field("IFFM", 76, 1),
        // Impedance (ohm) at 20 kHz and 100 kHz per segment
        Field("IRA20", 78, 1), Field("ILA20", 80, 1), Field("IT20", 82, 1), Field("IRL20", 84, 1), Field("ILL20", 86, 1),
        Field("IRA100", 88, 1), Field("ILA100", 90, 1), Field("IT100", 92, 1), Field("IRL100", 94, 1), Field("ILL100", 96, 1),
    )

    /** Present only on newer firmware (longer frames). */
    private val extendedFields = listOf(
        Field("ICW", 110, 1), Field("ICW_MIN", 112, 1), Field("ICW_MAX", 114, 1), Field("IICW", 116, 1),
        Field("ECW", 118, 1), Field("ECW_MIN", 120, 1), Field("ECW_MAX", 122, 1), Field("IECW", 124, 1),
        Field("DM", 126, 1), Field("INDRY_MIN", 128, 1), Field("INDRY_MAX", 130, 1), Field("IDLM", 132, 1),
    )

    fun parseResult(frame: ByteArray): ScaleResult {
        require(frame.size >= 100) { "Result frame too short (${frame.size} bytes)" }
        val values = LinkedHashMap<String, Double>()
        for (f in baseFields) values[f.key] = word(frame, f.offset, f.decimals)

        // Overall ECW/TBW ratio and serial number position depend on frame length.
        val serialStart: Int
        val serialLen: Int
        when {
            frame.size >= 112 -> { values[Keys.ECW_RATIO] = word(frame, 98, 3); serialStart = 100; serialLen = 10 }
            frame.size == 111 -> { values[Keys.ECW_RATIO] = word(frame, 98, 3); serialStart = 100; serialLen = 9 }
            frame.size == 109 || frame.size == 110 -> { serialStart = 98; serialLen = 9 }
            else -> { serialStart = 0; serialLen = 0 }
        }
        val serial = if (serialLen > 0) {
            buildString {
                for (i in serialStart until minOf(serialStart + serialLen, frame.size)) {
                    val c = (frame[i].toInt() and 0xFF).toChar()
                    if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9') append(c)
                }
            }.ifEmpty { null }
        } else null

        val lastDataIndex = frame.size - 3 // exclude checksum + ETX
        for (f in extendedFields) {
            if (f.offset + 1 <= lastDataIndex) values[f.key] = word(frame, f.offset, f.decimals)
        }
        return ScaleResult(values, serial, frame.toHex())
    }

    object Keys {
        const val HEIGHT = "HT"
        const val WEIGHT = "WT"
        const val PBF = "PBF"
        const val SMM = "SMM"
        const val VISCERAL_LEVEL = "VFALevel"
        const val TBW = "TBW"
        const val WHR = "WHR"
        const val ECW_RATIO = "WED"
    }

    /** Builds a plausible result frame; used by unit tests and the debug "simulate" button. */
    fun sampleResultFrame(
        heightCm: Double = 178.0,
        weightKg: Double = 76.4,
        pbf: Double = 18.6,
        smm: Double = 35.2,
        visceral: Int = 6,
        serial: String = "H20N000001",
    ): ByteArray {
        val size = 136
        val f = ByteArray(size)
        f[0] = STX; f[1] = ID_H
        val (l0, l1) = encodeLength(size - 6)
        f[2] = l0; f[3] = l1
        f[4] = ID_H; f[5] = CMD_C
        fun put(off: Int, v: Double, dec: Int) {
            if (dec == 0) {
                f[off] = (v.toInt() / 10).toByte(); f[off + 1] = (v.toInt() % 10).toByte()
            } else {
                val raw = (v * 10.0.pow(dec)).roundToInt()
                f[off] = (raw shr 8).toByte(); f[off + 1] = raw.toByte()
            }
        }
        val fat = weightKg * pbf / 100
        val lean = weightKg - fat
        put(6, heightCm, 1); put(8, weightKg, 1); put(10, pbf, 1); put(12, smm, 1)
        put(14, visceral.toDouble(), 0); put(16, lean * 0.73, 1); put(22, 0.86, 2)
        listOf(0.057, 0.056, 0.46, 0.165, 0.163).forEachIndexed { i, share -> put(24 + i * 2, lean * share, 1) }
        listOf(0.06, 0.06, 0.5, 0.14, 0.14).forEachIndexed { i, share -> put(34 + i * 2, fat * share, 1) }
        listOf(0.379, 0.380, 0.381, 0.382, 0.382).forEachIndexed { i, r -> put(48 + i * 2, r, 3) }
        listOf(310.0, 315.0, 25.0, 270.0, 268.0, 280.0, 284.0, 21.0, 244.0, 242.0)
            .forEachIndexed { i, ohm -> put(78 + i * 2, ohm, 1) }
        put(98, 0.381, 3)
        serial.take(10).forEachIndexed { i, c -> f[100 + i] = c.code.toByte() }
        put(110, lean * 0.45, 1); put(118, lean * 0.28, 1); put(126, lean * 0.27, 1)
        f[size - 2] = checksum(f, size - 2)
        f[size - 1] = ETX
        return f
    }
}

data class ScaleResult(
    val values: Map<String, Double>,
    val serial: String?,
    val rawHex: String,
)

fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

/**
 * Reassembles frames from BLE notification chunks (max 20 bytes each).
 * Skips leading noise and restarted frames.
 */
class FrameAssembler {
    private var buf = ByteArray(0)

    fun feed(chunk: ByteArray): List<ByteArray> {
        buf += chunk
        val out = mutableListOf<ByteArray>()
        while (true) {
            val start = buf.indexOf(H20Protocol.STX)
            if (start < 0) { buf = ByteArray(0); break }
            if (start > 0) buf = buf.copyOfRange(start, buf.size)
            if (buf.size < 4) break
            if (buf[1] < 0x41) { buf = buf.copyOfRange(1, buf.size); continue }

            val len = H20Protocol.decodeLength(buf[2], buf[3])
            val etxIndex = len + 5

            // The scale sometimes restarts a frame mid-transmission: drop the partial one.
            var restart = -1
            for (j in 4 until minOf(buf.size - 3, etxIndex)) {
                if (buf[j] == H20Protocol.STX && buf[j + 1] == buf[1] && buf[j + 2] == buf[2] && buf[j + 3] == buf[3]) {
                    restart = j; break
                }
            }
            if (restart > 0) { buf = buf.copyOfRange(restart, buf.size); continue }

            var end = -1
            for (i in etxIndex until buf.size) if (buf[i] == H20Protocol.ETX) { end = i; break }
            if (end < 0) {
                if (buf.size > etxIndex + 256) { buf = buf.copyOfRange(1, buf.size); continue }
                break
            }
            out += buf.copyOfRange(0, end + 1)
            buf = buf.copyOfRange(end + 1, buf.size)
        }
        if (buf.size > 4096) buf = ByteArray(0)
        return out
    }
}
