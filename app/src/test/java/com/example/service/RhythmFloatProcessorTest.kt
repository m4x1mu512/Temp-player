package com.example.service

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.service.audio.RhythmSpatializationProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The sink may negotiate PCM float output on some devices/files. The rhythm processors
 * work on 16-bit samples internally, so the base class must accept float input and
 * convert transparently instead of throwing UnhandledAudioFormatException.
 */
class RhythmFloatProcessorTest {

    @Test
    fun `spatialization accepts and processes a float buffer`() {
        val processor = RhythmSpatializationProcessor()
        val format = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_FLOAT)
        processor.configure(format)
        processor.setEnabled(true)
        processor.setStrength(1000) // widest setting: width 3.0

        // Frame 1: L=0.5, R=0.25 -> mid=0.375, side=0.125, wide side=0.375
        //          -> L=0.75, R=0.0 (below the soft-clip threshold, no clipping)
        // Frame 2: L=-0.5, R=0.25 -> mid=-0.125, side=-0.375, wide side=-1.125
        //          -> both outputs clip softly and must stay within [-1, 1]
        val input = ByteBuffer.allocateDirect(4 * 4).order(ByteOrder.nativeOrder())
        val inputFloats = input.asFloatBuffer()
        inputFloats.put(floatArrayOf(0.5f, 0.25f, -0.5f, 0.25f))
        input.position(0)
        input.limit(16)

        processor.queueInput(input)
        val output = processor.getOutput()
        val outputFloats = FloatArray(4)
        output.asFloatBuffer().get(outputFloats)

        assertEquals(0.75f, outputFloats[0], 0.01f)
        assertEquals(0f, outputFloats[1], 0.01f)
        assertTrue("clipped sample out of range: ${outputFloats[2]}", outputFloats[2] in -1f..1f)
        assertTrue("clipped sample out of range: ${outputFloats[3]}", outputFloats[3] in -1f..1f)
        assertTrue("expected a loud clipped left sample, was ${outputFloats[2]}", outputFloats[2] < -0.8f)
        assertTrue("expected a loud clipped right sample, was ${outputFloats[3]}", outputFloats[3] > 0.8f)
    }
}
