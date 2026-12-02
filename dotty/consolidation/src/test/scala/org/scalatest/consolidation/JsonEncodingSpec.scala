package org.scalatest.consolidation

import java.io.StringWriter
import org.scalatest.events.JsonValue
import org.scalatest.events.JsonWriter
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class JsonEncodingSpec extends AnyWordSpec with should.Matchers {

  private val textJsonMustEscape = "tab\t quote\" slash\\ bell\u0007 é 😀 lone\uD800 end"

  private def encoded(text: String): String = JsonWriter.write(JsonValue.Text(text))

  "The JSON output's encoder" when {

    "writing a string" should {
      "escape a quote and a backslash" in {
        encoded("quote\" slash\\") shouldBe "\"quote\\\" slash\\\\\""
      }

      "escape control characters" in {
        encoded("tab\t line\n return\r bell\u0007 nul\u0000") shouldBe "\"tab\\t line\\n return\\r bell\\u0007 nul\\u0000\""
      }

      "write non-ASCII text, a surrogate pair included, verbatim" in {
        encoded("é 😀") shouldBe "\"é 😀\""
      }
    }

    "writing to a writer" should {
      "write the same text as writing to a string" in {
        val value = JsonValue.Object(
          Vector(
            "text" -> JsonValue.Text(textJsonMustEscape),
            "integer" -> JsonValue.Integer(-42L),
            "flag" -> JsonValue.Bool(true),
            "items" -> JsonValue.Array(Vector(JsonValue.Bool(false), JsonValue.Object(Vector.empty), JsonValue.Array(Vector.empty)))
          )
        )
        val writer = new StringWriter
        JsonWriter.write(value, writer)
        writer.toString shouldBe JsonWriter.write(value)
      }
    }
  }
}
