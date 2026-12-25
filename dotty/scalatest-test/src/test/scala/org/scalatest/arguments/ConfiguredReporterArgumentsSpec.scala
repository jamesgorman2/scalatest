package org.scalatest.arguments

import org.scalactic.Prettifier
import org.scalatest.arguments.ReporterConfiguration.{ DroppedEvent, Formatting, Reminder, StackTraces }
import org.scalatest.matchers.should.Matchers
import org.scalatest.tools.{
  FilterTestStarting,
  FilterTestSucceeded,
  PresentAllDurations,
  PresentFilePathname,
  PresentFullStackTraces,
  PresentJson,
  PresentReminderWithFullStackTraces,
  PresentReminderWithoutCanceledTests,
  PresentUnformatted,
  PresentWithoutColor
}
import org.scalatest.wordspec.AnyWordSpec

final class ConfiguredReporterArgumentsSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  private val lineSeparator = Prettifier.lineSeparator

  private def invalidConfigurationMessage(character: String, argument: String): String =
    s"Invalid configuration option: $character${lineSeparator}Problem arg: $argument$lineSeparator"

  private def withFormatting(formatting: Formatting): ReporterConfiguration = ReporterConfiguration.default.copy(formatting = formatting)

  private def withReminder(reminder: Reminder): ReporterConfiguration = ReporterConfiguration.default.copy(reminder = Some(reminder))

  private def standardOutConfiguration(argument: String): ReporterConfiguration =
    parsed(argument).standardOutReporterArgument.fold(fail(s"$argument gave no -o"))(_.configuration)

  private final case class ConsoleReporter(flag: String, configurationOf: Arguments.Parsed => Option[ReporterConfiguration])

  private val consoleReporters = List(
    ConsoleReporter("-o", _.standardOutReporterArgument.map(_.configuration)),
    ConsoleReporter("-e", _.standardErrReporterArgument.map(_.configuration))
  )

  "Reporter configuration" when {

    "given every configuration character" should {
      "give every part, the full stack traces winning" in {
        standardOutConfiguration("-oITGKNCXEHLOPQRMWFSDUVJ") shouldBe ReporterConfiguration(
          DroppedEvent.values.toSet,
          Formatting(inColor = false, allDurations = true, StackTraces.Full, unformatted = true, filePathname = true, json = true),
          Some(Reminder(StackTraces.Full, withoutCanceledTests = true))
        )
      }

      "convert to one parameter for each part, the full stack traces winning" in {
        standardOutConfiguration("-oITGKNCXEHLOPQRMWFSDUVJ").toSet shouldBe
          (DroppedEvent.values.map(_.param).toSet ++ Set(
            PresentWithoutColor,
            PresentAllDurations,
            PresentFullStackTraces,
            PresentUnformatted,
            PresentFilePathname,
            PresentJson,
            PresentReminderWithFullStackTraces,
            PresentReminderWithoutCanceledTests
          ))
      }
    }

    "given an event character" should {
      List(
        "N" -> DroppedEvent.TestStarting,
        "C" -> DroppedEvent.TestSucceeded,
        "X" -> DroppedEvent.TestIgnored,
        "E" -> DroppedEvent.TestPending,
        "H" -> DroppedEvent.SuiteStarting,
        "L" -> DroppedEvent.SuiteCompleted,
        "O" -> DroppedEvent.InfoProvided,
        "P" -> DroppedEvent.ScopeOpened,
        "Q" -> DroppedEvent.ScopeClosed,
        "R" -> DroppedEvent.ScopePending,
        "M" -> DroppedEvent.MarkupProvided
      ).foreach { case (character, event) =>
        s"drop $event for $character" in {
          standardOutConfiguration(s"-o$character") shouldBe ReporterConfiguration.default.copy(droppedEvents = Set(event))
        }
      }
    }

    "given a formatting character" should {
      List(
        "W" -> Formatting.default.copy(inColor = false),
        "D" -> Formatting.default.copy(allDurations = true),
        "S" -> Formatting.default.copy(stackTraces = StackTraces.Short),
        "F" -> Formatting.default.copy(stackTraces = StackTraces.Full),
        "U" -> Formatting.default.copy(unformatted = true),
        "V" -> Formatting.default.copy(filePathname = true),
        "J" -> Formatting.default.copy(json = true)
      ).foreach { case (character, formatting) =>
        s"give the formatting $character asks for" in {
          standardOutConfiguration(s"-o$character") shouldBe withFormatting(formatting)
        }
      }

      "give full stack traces for S and F, in either order" in {
        List("-oSF", "-oFS").map(standardOutConfiguration) shouldBe
          List.fill(2)(withFormatting(Formatting.default.copy(stackTraces = StackTraces.Full)))
      }
    }

    "given a reminder character" should {
      List(
        "I" -> StackTraces.Hidden,
        "T" -> StackTraces.Short,
        "G" -> StackTraces.Full,
        "IT" -> StackTraces.Short,
        "TG" -> StackTraces.Full,
        "IG" -> StackTraces.Full,
        "GTI" -> StackTraces.Full
      ).foreach { case (characters, stackTraces) =>
        s"give a reminder with $stackTraces stack traces for $characters" in {
          standardOutConfiguration(s"-o$characters") shouldBe withReminder(Reminder(stackTraces, withoutCanceledTests = false))
        }
      }

      "give a reminder without canceled tests for K with a reminder" in {
        standardOutConfiguration("-oKI") shouldBe withReminder(Reminder(StackTraces.Hidden, withoutCanceledTests = true))
      }

      "give no reminder for K alone" in {
        standardOutConfiguration("-oK") shouldBe ReporterConfiguration.default
      }

      "convert K alone to no parameters" in {
        standardOutConfiguration("-oK").toSet shouldBe empty
      }
    }

    "rendered" should {
      "give the dropped events, then the formatting, then the reminder" in {
        parsed("-oKTJDN").standardOutReporterArgument.map(_.args) shouldBe Some(Seq("-oNDJTK"))
      }

      List("-oITGKNCXEHLOPQRMWFSDUVJ", "-oSF", "-oTI", "-oK").foreach { argument =>
        s"parse $argument back to the same argument" in {
          rendersArgsThatParseBack(argument)
        }
      }
    }

    "given a character removed in ScalaTest 1.5" should {
      List("Y", "Z", "B", "A").foreach { removed =>
        s"reject $removed" in {
          parse(s"-oD$removed") shouldBe Arguments.Invalid(
            "-o",
            Seq(s"D$removed"),
            s"Use of $removed was deprecated in ScalaTest 1.0 and removed in 1.5. Please check the Scaladoc documentation " +
              "of org.scalatest.Runner for information on valid Reporter config parameters."
          )
        }
      }
    }

    "given a character that is not a configuration character" should {
      "reject it, naming the argument" in {
        parse("-oDq") shouldBe Arguments.Invalid("-o", Seq("Dq"), invalidConfigurationMessage("q", "-oDq"))
      }
    }

    "given a character the reporter does not support and one that is not a configuration character" should {
      "reject the one that is not a configuration character" in {
        parse("-gSq") shouldBe Arguments.Invalid("-g", Seq("Sq"), invalidConfigurationMessage("q", "-gSq"))
      }
    }

    "given two characters the reporter does not support" should {
      "reject the one the reporter checks first" in {
        parse("-gDS") shouldBe Arguments.Invalid(
          "-g",
          Seq("DS"),
          "Cannot specify an S (present short stack traces) configuration parameter for the graphic reporter (because it shows them anyway): -gDS"
        )
      }
    }
  }

  consoleReporters.foreach { reporter =>
    val flag = reporter.flag

    s"The $flag reporter argument" when {

      "given no configuration" should {
        "give no parameters" in {
          reporter.configurationOf(parsed(flag)) shouldBe Some(ReporterConfiguration.default)
        }
      }

      "given configuration" should {
        "give its parameters" in {
          reporter.configurationOf(parsed(s"${flag}DW")) shouldBe
            Some(withFormatting(Formatting.default.copy(inColor = false, allDurations = true)))
        }
      }

      "repeated" should {
        "reject the repeat" in {
          parse(flag, s"${flag}D") shouldBe Arguments.Invalid(flag, Seq("D"), s"Only one $flag allowed")
        }
      }

      "rendered" should {
        "parse back to the same argument" in {
          rendersArgsThatParseBack(s"${flag}DWJ")
        }
      }
    }
  }

  "The graphic reporter argument" when {

    "given configuration it supports" should {
      "give its parameters" in {
        parsed("-gN").graphicReporterArgument shouldBe Some(GraphicReporterArgument(Seq(FilterTestStarting)))
      }
    }

    "given configuration it does not support" should {
      List(
        "S" -> "Cannot specify an S (present short stack traces) configuration parameter for the graphic reporter (because it shows them anyway): -gS",
        "F" -> "Cannot specify an F (present full stack traces) configuration parameter for the graphic reporter (because it shows them anyway): -gF",
        "W" -> "Cannot specify a W (present without color) configuration parameter for the graphic reporter: -gW",
        "D" -> "Cannot specify a D (present all durations) configuration parameter for the graphic reporter (because it shows them all anyway): -gD",
        "U" -> "Cannot specify a U (present unformatted) configuration parameter for the graphic reporter: -gU",
        "V" -> "Cannot specify a V (present file pathname) configuration parameter for the graphic reporter: -gV"
      ).foreach { case (character, message) =>
        s"reject $character" in {
          parse(s"-g$character") shouldBe Arguments.Invalid("-g", Seq(character), message)
        }
      }
    }

    "repeated" should {
      "reject the repeat" in {
        parse("-g", "-gN") shouldBe Arguments.Invalid("-g", Seq("N"), "Only one -g allowed")
      }
    }

    "given after the test event log argument" should {
      "reject the graphic reporter" in {
        parse("--test-event-log", "events.log", "-g") shouldBe
          Arguments.Invalid("-g", Seq(""), "The graphic reporter (-g) is not supported with --test-event-log.")
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-gNC")
      }
    }
  }

  "The file reporter argument" when {

    "given a file name of two characters and no configuration" should {
      "give the file name with no parameters" in {
        parsed("-f", "ab").fileReporterArgument shouldBe Some(FileReporterArgument(Seq(FileReporterArgument.Reporter(ReporterConfiguration.default, "ab"))))
      }
    }

    "given configuration and a file name" should {
      "give its parameters and the file name" in {
        parsed("-fDJ", "out.json").fileReporterArgument shouldBe Some(
          FileReporterArgument(Seq(FileReporterArgument.Reporter(withFormatting(Formatting.default.copy(allDurations = true, json = true)), "out.json")))
        )
      }
    }

    "given a file name of one character" should {
      "reject it" in {
        parse("-fD", "a") shouldBe Arguments.Invalid("-f", Seq("a"), "an arg String was less than 2 in length: List(-fD, a)")
      }
    }

    "given no file name" should {
      "reject it" in {
        parse("-f") shouldBe Arguments.Invalid("-f", Seq.empty, "-f needs to be followed by a file name arg: ")
      }
    }

    "given a character that is not a configuration character" should {
      "reject it" in {
        parse("-fq", "out.txt") shouldBe Arguments.Invalid("-f", Seq("q"), invalidConfigurationMessage("q", "-fq"))
      }
    }

    "repeated" should {
      "keep every reporter, in order" in {
        parsed("-fD", "first.txt", "-f", "second.txt").fileReporterArgument shouldBe Some(
          FileReporterArgument(
            Seq(
              FileReporterArgument.Reporter(withFormatting(Formatting.default.copy(allDurations = true)), "first.txt"),
              FileReporterArgument.Reporter(ReporterConfiguration.default, "second.txt")
            )
          )
        )
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-fD", "first.txt", "-fJ", "second.json")
      }
    }
  }

  "The custom reporter argument" when {

    "given a class name of two characters and no configuration" should {
      "give the class name with no parameters" in {
        parsed("-C", "ab").customReporterArgument shouldBe Some(
          CustomReporterArgument(Seq(CustomReporterArgument.Reporter(Seq.empty, "ab")))
        )
      }
    }

    "given configuration it supports and a class name" should {
      "give its parameters and the class name" in {
        parsed("-CNC", "my.Reporter").customReporterArgument shouldBe Some(
          CustomReporterArgument(Seq(CustomReporterArgument.Reporter(Seq(FilterTestStarting, FilterTestSucceeded), "my.Reporter")))
        )
      }
    }

    "given a class name of one character" should {
      "reject it" in {
        parse("-CN", "a") shouldBe Arguments.Invalid("-C", Seq("a"), "an arg String was less than 2 in length: List(-CN, a)")
      }
    }

    "given no class name" should {
      "reject it" in {
        parse("-C") shouldBe Arguments.Invalid("-C", Seq.empty, "-C needs to be followed by a reporter class name arg: ")
      }
    }

    "given configuration it does not support" should {
      List(
        "S" -> "Cannot specify an S (present short stack traces) configuration parameter for a custom reporter: -CS my.Reporter",
        "F" -> "Cannot specify an F (present full stack traces) configuration parameter for a custom reporter: -CF my.Reporter",
        "W" -> "Cannot specify a W (without color) configuration parameter for a custom reporter: -CW my.Reporter",
        "D" -> "Cannot specify a D (present all durations) configuration parameter for a custom reporter: -CD my.Reporter",
        "U" -> "Cannot specify a U (present unformatted) configuration parameter for a custom reporter: -CU my.Reporter",
        "V" -> "Cannot specify a V (present file pathname) configuration parameter for a custom reporter: -CV my.Reporter"
      ).foreach { case (character, message) =>
        s"reject $character" in {
          parse(s"-C$character", "my.Reporter") shouldBe Arguments.Invalid("-C", Seq(character), message)
        }
      }
    }

    "repeated" should {
      "keep every reporter, in order" in {
        parsed("-CN", "my.FirstReporter", "-C", "my.SecondReporter").customReporterArgument shouldBe Some(
          CustomReporterArgument(
            Seq(
              CustomReporterArgument.Reporter(Seq(FilterTestStarting), "my.FirstReporter"),
              CustomReporterArgument.Reporter(Seq.empty, "my.SecondReporter")
            )
          )
        )
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("-CN", "my.FirstReporter", "-CXE", "my.SecondReporter")
      }
    }
  }

  "Console reporter parsers that ignore repeats" when {

    "repeated" should {
      "keep the first of each, without reading the configuration of the rest" in {
        val parser = new ArgumentParser(
          new StandardOutReporterArgument.Parser(ignoresRepeats = true),
          new StandardErrReporterArgument.Parser(ignoresRepeats = true)
        )
        parser.split(List("-oD", "-oZ", "-eW", "-eq")) shouldBe Arguments.Parsed(
          standardOutReporterArgument = Some(StandardOutReporterArgument(withFormatting(Formatting.default.copy(allDurations = true)))),
          standardErrReporterArgument = Some(StandardErrReporterArgument(withFormatting(Formatting.default.copy(inColor = false))))
        )
      }
    }
  }
}
