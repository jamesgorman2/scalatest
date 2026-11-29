package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class AppendableChunkedWriterSpec extends AnyWordSpec with should.Matchers {

  private val grinningFaceCodePoint = 0x1f600

  private val grinningFace = Character.toString(grinningFaceCodePoint)

  private final class WrittenChunks {

    var chunks: Vector[String] = Vector.empty

    def writer(maxChunkLength: Int): AppendableChunkedWriter = new AppendableChunkedWriter(chunk => chunks :+= chunk, maxChunkLength)
  }

  private def chunksOfCharAppends(text: String, maxChunkLength: Int): Vector[String] =
    chunksAfter(maxChunkLength)(writer => text.foreach(char => writer.append(char)))

  private def chunksAfter(maxChunkLength: Int)(appendTo: AppendableChunkedWriter => Unit): Vector[String] = {
    val written = new WrittenChunks
    val writer = written.writer(maxChunkLength)
    appendTo(writer)
    writer.flush()
    written.chunks
  }

  private def textsWithPairsStraddlingABoundary(maxChunkLength: Int): Vector[String] =
    (0 to 2 * maxChunkLength).toVector.map(prefixLength => "x" * prefixLength + grinningFace * 3 + "y")

  private def endsWithHighSurrogate(chunk: String): Boolean = Character.isHighSurrogate(chunk.last)

  "An appendable chunked writer" when {

    "given text without surrogate pairs" should {
      "write chunks no longer than the maximum chunk length" in {
        for (maxChunkLength <- 1 to 5) {
          chunksOfCharAppends("abcdefghijklm", maxChunkLength).map(_.length).max should be <= maxChunkLength
        }
      }

      "write chunks that join to the text" in {
        for (maxChunkLength <- 1 to 5) {
          chunksOfCharAppends("abcdefghijklm", maxChunkLength).mkString shouldBe "abcdefghijklm"
        }
      }

      "write each chunk as soon as it holds the maximum chunk length" in {
        val written = new WrittenChunks
        val writer = written.writer(maxChunkLength = 3)
        "abcd".foreach(char => writer.append(char))
        written.chunks shouldBe Vector("abc")
      }
    }

    "given no maximum chunk length" should {
      "write chunks of 8192 chars" in {
        var chunks = Vector.empty[String]
        val writer = new AppendableChunkedWriter(chunk => chunks :+= chunk)
        ("x" * 10000).foreach(char => writer.append(char))
        writer.flush()
        chunks.map(_.length) shouldBe Vector(8192, 1808)
      }
    }

    "given surrogate pairs that straddle a chunk boundary" should {
      "end no chunk with a high surrogate" in {
        for (maxChunkLength <- 1 to 5; text <- textsWithPairsStraddlingABoundary(maxChunkLength)) {
          chunksOfCharAppends(text, maxChunkLength).filter(endsWithHighSurrogate) shouldBe empty
        }
      }

      "write chunks no longer than a maximum chunk length of 2 or more" in {
        for (maxChunkLength <- 2 to 5; text <- textsWithPairsStraddlingABoundary(maxChunkLength)) {
          chunksOfCharAppends(text, maxChunkLength).map(_.length).max should be <= maxChunkLength
        }
      }

      "write chunks that join to the text" in {
        for (maxChunkLength <- 1 to 5; text <- textsWithPairsStraddlingABoundary(maxChunkLength)) {
          chunksOfCharAppends(text, maxChunkLength).mkString shouldBe text
        }
      }
    }

    "given a maximum chunk length of 1 and a surrogate pair" should {
      "write the pair as one chunk" in {
        chunksOfCharAppends("a" + grinningFace + "b", maxChunkLength = 1) shouldBe Vector("a", grinningFace, "b")
      }
    }

    "appended a char sequence" should {
      "write the chunks that appending each of its chars writes" in {
        val text = "ab" + grinningFace + "cd" + grinningFace * 2 + "e"
        for (maxChunkLength <- 1 to 5) {
          chunksAfter(maxChunkLength)(_.append(text)) shouldBe chunksOfCharAppends(text, maxChunkLength)
        }
      }
    }

    "appended part of a char sequence" should {
      "write the chunks that appending each char from its start to before its end writes" in {
        val text = "ab" + grinningFace + "cd" + grinningFace * 2 + "e"
        for (maxChunkLength <- 1 to 5; start <- 0 to text.length; end <- start to text.length) {
          chunksAfter(maxChunkLength)(_.append(text, start, end)) shouldBe chunksOfCharAppends(text.substring(start, end), maxChunkLength)
        }
      }
    }

    "flushed" should {
      "write the chars appended since the last chunk" in {
        val written = new WrittenChunks
        val writer = written.writer(maxChunkLength = 3)
        writer.append("abcde")
        writer.flush()
        written.chunks shouldBe Vector("abc", "de")
      }

      "write nothing when no char has been appended since the last chunk" in {
        val written = new WrittenChunks
        val writer = written.writer(maxChunkLength = 3)
        writer.append("abc")
        writer.flush()
        writer.flush()
        written.chunks shouldBe Vector("abc")
      }

      "write nothing when no char has been appended" in {
        val written = new WrittenChunks
        written.writer(maxChunkLength = 3).flush()
        written.chunks shouldBe empty
      }
    }
  }
}
