package org.scalatest.mill

import java.nio.file.Path
import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

/** @param console receives each stdout line once it is recorded, and can fail the write as a broken console does */
private[mill] final class TestCommandUnderTest(
    build: TestCommandBuild[Unit],
    outputTargetAt: (Path, OutputLetter) => ConsolidatedOutputTarget = new RecordingOutputTargets().at,
    clearedModuleFolder: ModuleName => Path = module => TestCommandUnderTest.modulesFolder.resolve(module.value),
    now: () => Instant = () => Instant.EPOCH,
    console: String => Unit = _ => ()
) {

  private val stdoutLines = mutable.Buffer.empty[String]

  /** Runs the test command, whose stdout then holds only the lines this run writes to it. */
  def execute(arguments: String*): Either[TestCommandFailure, Unit] = {
    stdoutLines.clear()
    new TestCommandRun(
      build,
      TestCommandUnderTest.workspaceRoot,
      outputTargetAt,
      clearedModuleFolder,
      line => {
        stdoutLines += line
        console(line)
      },
      BuildTool("Mill", "1.3.1"),
      TestCommandUnderTest.lineSeparator,
      now
    ).execute(arguments)
  }

  def stdout: Seq[String] = stdoutLines.toSeq

  def stdoutWithoutColourOrIndent: Seq[String] = HumanReadableLines.withoutColourOrIndent(stdout)

  def stdoutWithoutSummaryLine: Seq[String] = stdoutLines.toSeq.dropRight(1)
}

private[mill] object TestCommandUnderTest {

  val workspaceRoot: Path = Path.of("workspace").toAbsolutePath

  val modulesFolder: Path = workspaceRoot.resolve("out").resolve("modules")

  val lineSeparator: String = "\n"
}
