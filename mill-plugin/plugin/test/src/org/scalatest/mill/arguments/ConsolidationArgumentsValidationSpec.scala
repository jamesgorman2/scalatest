package org.scalatest.mill.arguments

import org.scalatest.matchers.should
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Json
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Noop
import org.scalatest.wordspec.AnyWordSpec

final class ConsolidationArgumentsValidationSpec extends AnyWordSpec with should.Matchers {

  private val coreTest: ConsolidationArguments = ConsolidationArguments(moduleSelectorArguments = Seq(ModuleSelectorArgument("core.test")))

  private val nothingOnTheConsole: Option[ConsoleOutputArgument] = Some(ConsoleOutputArgument(Noop))

  "Validating scalatest/test's own arguments" when {
    "no module selector is given" should {
      "fail" in {
        ConsolidationArguments().validate shouldBe Left(ScalatestCommandException.NoModuleSelector)
      }
    }

    "a module selector and no output argument are given" should {
      "succeed" in {
        coreTest.validate shouldBe Right(())
      }
    }

    "an -o alone is given beside an -f" should {
      "succeed" in {
        coreTest.copy(consoleOutputArgument = nothingOnTheConsole).withFileOutput(Json(Set.empty), os.sub / "report.json").validate shouldBe Right(())
      }
    }

    "an -o alone is given without an -f" should {
      "fail, because nothing would be written" in {
        coreTest.copy(consoleOutputArgument = nothingOnTheConsole).validate shouldBe Left(ScalatestCommandException.NoOutput)
      }
    }
  }
}
