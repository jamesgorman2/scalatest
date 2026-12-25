package org.scalatest.mill

private[mill] object TemporaryFolder {

  def within[A](prefix: String)(test: os.Path => A): A = {
    val folder = os.temp.dir(prefix = prefix, deleteOnExit = false)
    try {
      test(folder)
    } finally {
      os.remove.all(folder)
    }
  }
}
