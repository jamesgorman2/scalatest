package org.scalatest.mill.output.lines

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable

final class LineSplitterSpec extends AnyWordSpec with should.Matchers {

  private final class SplitterUnderTest(charset: Charset = StandardCharsets.UTF_8) {
    private val split = mutable.ArrayBuffer.empty[Array[Byte]]
    private val splitter = new LineSplitter(line => split += line)

    def lines: Seq[String] = split.toSeq.map(new String(_, charset))

    def append(bytes: Array[Byte]): Unit = splitter.append(bytes)

    def append(bytes: Array[Byte], offset: Int, length: Int): Unit = splitter.append(bytes, offset, length)

    def append(text: String): Unit = append(text.getBytes(charset))

    def flush(): Unit = splitter.flush()
  }

  private def bytes(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)

  private def split(text: String): Seq[String] = LineSplitter.split(bytes(text)).map(new String(_, StandardCharsets.UTF_8))

  "A line splitter" when {
    "given bytes holding whole lines" should {
      "pass on each line with its line ending" in {
        val splitter = new SplitterUnderTest
        splitter.append("first\nsecond\n")
        splitter.lines shouldBe Seq("first\n", "second\n")
      }

      "keep each carriage return before a line ending" in {
        val splitter = new SplitterUnderTest
        splitter.append("first\r\nsecond\r\r\n")
        splitter.lines shouldBe Seq("first\r\n", "second\r\r\n")
      }

      "keep a lone carriage return in the line" in {
        val splitter = new SplitterUnderTest
        splitter.append("50%\r100%\n")
        splitter.lines shouldBe Seq("50%\r100%\n")
      }

      "pass on an empty line" in {
        val splitter = new SplitterUnderTest
        splitter.append("\n\r\n")
        splitter.lines shouldBe Seq("\n", "\r\n")
      }
    }

    "given a line in several chunks" should {
      "pass it on once its line ending arrives" in {
        val splitter = new SplitterUnderTest
        splitter.append("fir")
        splitter.lines shouldBe empty
        splitter.append("st\nsec")
        splitter.lines shouldBe Seq("first\n")
        splitter.append("ond\n")
        splitter.lines shouldBe Seq("first\n", "second\n")
      }

      "keep whole a character whose bytes the chunks split" in {
        val splitter = new SplitterUnderTest
        val text = bytes("café\n")
        splitter.append(text.take(4))
        splitter.append(text.drop(4))
        splitter.lines shouldBe Seq("café\n")
      }

      "keep whole a character of a multi-byte charset other than UTF-8 whose bytes the chunks split" in {
        val shiftJis = Charset.forName("MS932")
        val splitter = new SplitterUnderTest(shiftJis)
        val text = "表示\n".getBytes(shiftJis)
        splitter.append(text.take(1))
        splitter.append(text.drop(1))
        splitter.lines shouldBe Seq("表示\n")
      }

      "keep a carriage return and line feed that the chunks split as one line ending" in {
        val splitter = new SplitterUnderTest
        splitter.append("first\r")
        splitter.append("\n")
        splitter.lines shouldBe Seq("first\r\n")
      }
    }

    "given part of an array" should {
      "split only the bytes of that part" in {
        val splitter = new SplitterUnderTest
        splitter.append(bytes("[one\n]two\n"), 1, 4)
        splitter.flush()
        splitter.lines shouldBe Seq("one\n")
      }
    }

    "flushed" should {
      "pass on the line it still holds, with no line ending" in {
        val splitter = new SplitterUnderTest
        splitter.append("first\nlast")
        splitter.flush()
        splitter.lines shouldBe Seq("first\n", "last")
      }

      "pass on nothing when it holds no byte" in {
        val splitter = new SplitterUnderTest
        splitter.append("first\n")
        splitter.flush()
        splitter.lines shouldBe Seq("first\n")
      }

      "keep a carriage return ending the line it still holds" in {
        val splitter = new SplitterUnderTest
        splitter.append("last\r")
        splitter.flush()
        splitter.lines shouldBe Seq("last\r")
      }
    }
  }

  "Splitting a whole text into lines" when {
    "its lines have different line endings" should {
      "keep each line's own line ending" in {
        split("first\r\nsecond\n") shouldBe Seq("first\r\n", "second\n")
      }
    }

    "its last line has no line ending" should {
      "give that line with no line ending" in {
        split("first\nlast") shouldBe Seq("first\n", "last")
      }
    }

    "a line ending is next to a multi-byte character" should {
      "keep the character whole on each side of the line ending" in {
        split("café\n€uro\n") shouldBe Seq("café\n", "€uro\n")
      }
    }

    "it has no bytes" should {
      "give no line" in {
        split("") shouldBe empty
      }
    }
  }
}
