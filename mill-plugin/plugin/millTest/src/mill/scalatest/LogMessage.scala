package mill.scalatest

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

object LogMessage {

  def from(text: String): ByteArrayOutputStream = {
    val bytes = new ByteArrayOutputStream
    bytes.write(text.getBytes(StandardCharsets.UTF_8))
    bytes
  }
}
