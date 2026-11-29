package org.scalatest.mill

import java.nio.file.Path

/**
 * An `-f` output argument and the file it names.
 *
 * @param argument the argument as given, such as `-fHw`
 * @param path the path that follows the argument, resolved against the build's workspace root, with its `.` and `..`
 *   segments removed
 */
private[mill] final case class OutputFile(argument: String, characters: OutputCharacters, path: Path)
