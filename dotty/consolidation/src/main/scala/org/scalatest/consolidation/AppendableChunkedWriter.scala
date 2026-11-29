package org.scalatest.consolidation

final class AppendableChunkedWriter(write: String => Unit, maxChunkLength: Int = 8192) extends Appendable {

  private val buffer = new java.lang.StringBuilder

  def append(char: Char): Appendable = {
    val holdSurrogatePairUntilAfterFlush = 
      buffer.length == maxChunkLength -1 && Character.isHighSurrogate(char)
    
    if (holdSurrogatePairUntilAfterFlush) {
      flush()
      buffer.append(char)
    } else {
      buffer.append(char)
      if (buffer.length >= maxChunkLength) flush()
    }
    this
  }

  def append(text: CharSequence): Appendable = append(text, 0, text.length)

  def append(text: CharSequence, start: Int, end: Int): Appendable = {
    (start until end).foreach(index => append(text.charAt(index)))
    this
  }

  def flush(): Unit =
    if (buffer.length > 0) {
      write(buffer.toString)
      buffer.setLength(0)
    }
}
