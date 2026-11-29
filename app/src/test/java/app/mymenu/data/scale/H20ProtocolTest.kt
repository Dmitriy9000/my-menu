package app.mymenu.data.scale

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class H20ProtocolTest {

    @Test
    fun personalInfoFrameMatchesOriginalAlgorithm() {
        // Hand-built reference frame: male, 34 years, 178.0 cm
        val ref = byteArrayOf(2, 72, 16, 10, 72, 67, 1, 34, 0, 0, 0, 3)
        val h = 1780
        ref[8] = (h shr 8).toByte(); ref[9] = h.toByte()
        var sum: Byte = 0
        for (i in 1 until 10) sum = (sum + ref[i]).toByte()
        ref[10] = ((sum.toInt() and 63) + 10).toByte()

        assertArrayEquals(ref, H20Protocol.personalInfoFrame(male = true, age = 34, heightCm = 178.0))
    }

    @Test
    fun initFrameHasNoHeight() {
        val f = H20Protocol.personalInfoFrame(male = false, age = 25, heightCm = null)
        assertEquals(0, f[6].toInt())
        assertEquals(25, f[7].toInt())
        assertEquals(0, f[8].toInt())
        assertEquals(0, f[9].toInt())
        assertEquals(12, f.size)
        assertEquals(6, H20Protocol.decodeLength(f[2], f[3]))
    }

    @Test
    fun parsesSampleResult() {
        val frame = H20Protocol.sampleResultFrame(weightKg = 76.4, pbf = 18.6, smm = 35.2, visceral = 6)
        val msg = H20Protocol.classify(frame)
        assertTrue(msg is H20Protocol.Message.Result)
        val r = (msg as H20Protocol.Message.Result).result
        assertEquals(76.4, r.values["WT"]!!, 0.001)
        assertEquals(178.0, r.values["HT"]!!, 0.001)
        assertEquals(18.6, r.values["PBF"]!!, 0.001)
        assertEquals(35.2, r.values["SMM"]!!, 0.001)
        assertEquals(6.0, r.values["VFALevel"]!!, 0.001)
        assertEquals(0.381, r.values["WED"]!!, 0.0001)
        assertEquals("H20N000001", r.serial)
        assertTrue(r.values.containsKey("IDLM"))
    }

    @Test
    fun ackIsRecognised() {
        // "HC" with one data byte (country code '1')
        val f = ByteArray(9)
        f[0] = 2; f[1] = 72
        val (a, b) = H20Protocol.encodeLength(3)
        f[2] = a; f[3] = b; f[4] = 72; f[5] = 67; f[6] = '1'.code.toByte()
        f[7] = H20Protocol.checksum(f, 7); f[8] = 3
        assertEquals(H20Protocol.Message.Ack('1'), H20Protocol.classify(f))
    }

    @Test
    fun assemblesFrameFromTwentyByteChunksWithJunk() {
        val frame = H20Protocol.sampleResultFrame()
        val stream = byteArrayOf(0x55, 0x00) + frame
        val asm = FrameAssembler()
        val frames = stream.toList().chunked(20).flatMap { asm.feed(it.toByteArray()) }
        assertEquals(1, frames.size)
        assertArrayEquals(frame, frames[0])
    }

    @Test
    fun restartedFrameIsDropped() {
        val frame = H20Protocol.sampleResultFrame()
        val stream = frame.copyOfRange(0, 30) + frame
        val asm = FrameAssembler()
        val frames = stream.toList().chunked(20).flatMap { asm.feed(it.toByteArray()) }
        assertEquals(1, frames.size)
        assertArrayEquals(frame, frames[0])
    }
}
