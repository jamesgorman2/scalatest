package org.scalatest.mill

import java.nio.file.Path
import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

private[mill] final class TestCommandUnderTest(
    build: TestCommandBuild[Unit],
    outputTargetAt: (Path, OutputLetter) => ConsolidatedOutputTarget = new RecordingOutputTargets().at,
    clearedModuleFolder: ModuleName => Path = module => TestCommandUnderTest.modulesFolder.resolve(module.value)
) {

  private val stdoutLines = mutable.Buffer.empty[String]

  def execute(arguments: String*): Either[TestCommandFailure, Unit] =
    new TestCommandRun(
      build,
      TestCommandUnderTest.workspaceRoot,
      outputTargetAt,
      clearedModuleFolder,
      line => stdoutLines += line,
      BuildTool("Mill", "1.3.1"),
      TestCommandUnderTest.lineSeparator,
      () => Instant.EPOCH
    ).execute(arguments)

  def stdout: Seq[String] = stdoutLines.toSeq

  def stdoutWithoutColourOrIndent: Seq[String] = HumanReadableLines.withoutColourOrIndent(stdout)

  /** The human-readable output written to stdout, without colour, given `-oHw`, without its summary line. */
  def stdoutWithoutSummaryLine: Seq[String] = stdoutLines.toSeq.dropRight(1)

  /** The lines under the module's line in the human-readable output written to stdout, given `-oHw`. */
  def stdoutUnderModule(module: String): Seq[String] =
    stdoutLines.toSeq.dropWhile(_ != s"[$module]").drop(1).takeWhile(_.startsWith(" "))
}

private[mill] object TestCommandUnderTest {

  val workspaceRoot: Path = Path.of("workspace").toAbsolutePath

  val modulesFolder: Path = workspaceRoot.resolve("out").resolve("modules")

  val lineSeparator: String = "\n"
}
