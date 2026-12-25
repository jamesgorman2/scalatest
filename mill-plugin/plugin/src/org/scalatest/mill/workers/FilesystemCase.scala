package org.scalatest.mill.workers

private[mill] object FilesystemCase {

  /**
   * Whether two names that differ only in case name one file, on the filesystem of `testWith`.
   *
   * @param testWith an existing directory whose name contains a letter
   */
  def ignored(testWith: os.Path): Boolean =
    os.exists(testWith / os.up / swapCase(testWith.last))

  private def swapCase(name: String): String =
    name.map(letter => if (letter.isUpper) letter.toLower else letter.toUpper)
}
