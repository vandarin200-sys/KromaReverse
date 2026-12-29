package com.example

import com.example.engine.model.TextAlignMode
import com.example.engine.parser.AdobeDescriptorParser
import com.example.engine.parser.BinaryReader
import com.example.engine.parser.DescriptorValue
import com.example.engine.parser.PsdTextMapper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PsdTextMapperTest {

  @Test
  fun `places photoshop text on its layer bounds with clockwise rotation`() {
    val angle = Math.toRadians(30.0)
    val cos = kotlin.math.cos(angle)
    val sin = kotlin.math.sin(angle)
    val state = PsdTextMapper.map(
      text = "Halo\rDunia\r",
      engineData = null,
      xx = cos, xy = sin, yx = -sin, yy = cos,
      left = 100, top = 600, right = 500, bottom = 800,
      docWidth = 1000, docHeight = 1000,
      vertical = false
    ).state

    assertEquals("Halo\nDunia", state.text)
    assertEquals(30f, state.rotationDeg, 0.01f)
    assertEquals(0.3f, state.centerNormX, 0.001f)
    assertEquals(0.7f, state.centerNormY, 0.001f)
    assertEquals(0.4f, state.boxWidthNorm, 0.001f)
    assertEquals(400, state.fontWeight)
    assertEquals(TextAlignMode.LEFT, state.align)
  }

  @Test
  fun `descriptor keeps tdta bytes under a long key`() {
    val payload = byteArrayOf(1, 2, 3, 4, 5)
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).apply {
      writeInt(0) // name
      writeInt(0); writeBytes("TxLr")
      writeInt(1) // item count
      writeInt("EngineData".length); writeBytes("EngineData")
      writeBytes("tdta")
      writeInt(payload.size)
      write(payload)
    }
    val descriptor = AdobeDescriptorParser.readDescriptor(BinaryReader(bytes.toByteArray()))
    val raw = descriptor?.entries?.get("EngineData") as DescriptorValue.RawVal
    assertArrayEquals(payload, raw.data)
  }
}
