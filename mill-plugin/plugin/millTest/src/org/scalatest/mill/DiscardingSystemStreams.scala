package org.scalatest.mill

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.PrintStream
import mill.api.SystemStreams

private[mill] object DiscardingSystemStreams {

  def apply(): SystemStreams = new SystemStreams(new PrintStream(new ByteArrayOutputStream), new PrintStream(new ByteArrayOutputStream), InputStream.nullInputStream())
}
