package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait ScalatestCommandInvocationSteps extends ScalatestTestSteps { this: GivenWhenThen & should.Matchers =>

  protected def whenInvokedWith(world: ScalatestCommandWorld)(arguments: String*): CommandRun = {
    val commandArguments = "core.test" +: arguments
    When(s"mill scalatest/test ${ commandArguments.mkString(" ") } is invoked")
    world.build.scalatestTest(commandArguments*)
  }

  protected def whenInvokedWithTheModuleSelectors(world: ScalatestCommandWorld, report: String, millFlags: MillFlags = MillFlags.NotNamed)(selectors: String*): CommandRun = {
    When(s"scalatest/test is invoked with ${ millFlags.inTheStep }the module selector${ if (selectors.size == 1) "" else "s" } ${ selectors.mkString(" ") }")
    world.scalatestTestWritingJsonOutput(report, selectors, keepGoing = millFlags == MillFlags.KeepGoing)
  }

  protected def whenInvokedWithTheArguments(world: ScalatestCommandWorld, report: String, selectors: Seq[String])(arguments: String*): CommandRun = {
    When(s"scalatest/test is invoked with ${ arguments.mkString(" ") }")
    world.scalatestTestWritingJsonOutput(report, selectors, arguments)
  }

  protected def whenPriyaRunsScalatestTestOn(world: ScalatestCommandWorld, report: String, modules: String*): CommandRun = {
    When(s"Priya runs `scalatest/test` on ${ JvmTestModulesSteps.named(modules) }")
    world.scalatestTestWritingJsonOutput(report, modules)
  }

  protected def theTestsOfTheModuleHaveNotStarted(keyword: String => Unit, world: ScalatestCommandWorld, module: String): Unit = {
    keyword(s"the tests of `$module` have not started")
    world.leaveTestsNotStarted(module)
  }

  protected def theTestsOfTheModuleHaveEnded(keyword: String => Unit, world: ScalatestCommandWorld, module: String): Unit = {
    keyword(s"the tests of `$module` have ended")
    world.endTestsFirst(module)
  }

  /** @param thrown see `ScalatestCommandWorld.finishScalatestTestWithTheEvaluationThrowing` */
  protected def whenMillsEvaluationThrows(world: ScalatestCommandWorld, report: String, description: String, thrown: Throwable): CommandRun = {
    When(s"Mill's evaluation of the selected modules' tests throws $description")
    world.finishScalatestTestWithTheEvaluationThrowing(report, thrown)
  }

  protected def failureMessageOf(run: CommandRun): String = run.result.left.getOrElse(fail("scalatest/test succeeded"))

  protected def millShouldReportScalatestTestFailed(keyword: String => Unit, run: CommandRun, messageDescription: String, messageTexts: String*): Unit = {
    keyword(s"Mill should report that scalatest/test failed, with a message $messageDescription")
    failureMessageShouldInclude(run, messageTexts)
  }

  protected def millReportsScalatestTestFailed(keyword: String => Unit, run: CommandRun, messageDescription: String, messageTexts: String*): Unit = {
    keyword(s"Mill reports that scalatest/test failed, with a message $messageDescription")
    failureMessageShouldInclude(run, messageTexts)
  }

  protected def scalatestTestSucceeds(keyword: String => Unit, run: CommandRun): Unit = {
    keyword("scalatest/test succeeds")
    run.result shouldBe Right(())
  }

  protected def scalatestTestFails(keyword: String => Unit, run: CommandRun): Unit = {
    keyword("scalatest/test fails")
    failureShouldBeOfTheTests(run)
  }

  protected def millsReportShouldNameTheRootAsFailed(keyword: String => Unit, run: CommandRun): Unit = {
    keyword("Mill's report that scalatest/test failed should name the root as failed")
    failureMessageOf(run) should (startWith("scalatest/test: The root") and endWith("failed"))
  }

  protected def millsReportShouldNotNameTheRoot(keyword: String => Unit, run: CommandRun): Unit = {
    keyword("Mill's report that scalatest/test failed should not name the root")
    failureShouldBeOfTheTests(run)
    failureMessageOf(run) should not include "root"
  }

  /**
   * The failure is that of a consolidation with failures, not an error in the arguments or the selected modules, or an
   * exception that escapes `scalatest/test`.
   */
  private def failureShouldBeOfTheTests(run: CommandRun): Unit =
    failureMessageOf(run) should (startWith("scalatest/test: The ") and endWith("failed"))

  private def failureMessageShouldInclude(run: CommandRun, texts: Seq[String]): Unit = {
    val message = failureMessageOf(run)
    texts.foreach(text => message should include(text))
  }
}

/** The flags of `mill` itself, as a step names them. */
private[mill] enum MillFlags(val inTheStep: String) {
  case NotNamed extends MillFlags("")
  case NoFlags extends MillFlags("no flags and ")
  case KeepGoing extends MillFlags("the flags --keep-going and ")
}
