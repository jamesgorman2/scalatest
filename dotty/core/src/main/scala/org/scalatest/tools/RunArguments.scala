package org.scalatest.tools

import java.io.File
import java.util.regex.Pattern

import org.scalatest.ConfigMap
import org.scalatest.Suite
import org.scalatest.arguments.{ ArgumentParser, Arguments, ParallelRunArgument }
import org.scalatest.arguments.ParallelRunArgument.ThreadCount
import org.scalatest.arguments.SuiteAndTestSelectionArgument
import org.scalatest.arguments.SuiteAndTestSelectionArgument.TestSelector
import org.scalatest.time.{ Seconds, Span }

private[tools] final class RunArguments(parsed: Arguments.Parsed) {

  def hasReporterArgument: Boolean =
    Seq(
      parsed.customReporterArgument,
      parsed.fileReporterArgument,
      parsed.graphicReporterArgument,
      parsed.htmlReporterArgument,
      parsed.javaObjectSocketReporterArgument,
      parsed.junitXmlReporterArgument,
      parsed.memoryReporterArgument,
      parsed.standardErrReporterArgument,
      parsed.standardOutReporterArgument,
      parsed.xmlSocketReporterArgument
    ).exists(_.isDefined)

  def reporterConfigurations: ReporterConfigurations =
    new ReporterConfigurations(
      parsed.graphicReporterArgument.map(argument => GraphicReporterConfiguration(argument.configuration.toSet)),
      parsed.fileReporterArgument.toList.flatMap(_.reporters).map { reporter =>
        FileReporterConfiguration(reporter.configuration.toSet, reporter.fileName)
      },
      parsed.memoryReporterArgument.toList.flatMap(_.fileNames).map(MemoryReporterConfiguration(_)),
      parsed.junitXmlReporterArgument.toList.flatMap(_.directories).map(JunitXmlReporterConfiguration(Set.empty, _)),
      parsed.standardOutReporterArgument.map(argument => StandardOutReporterConfiguration(argument.configuration.toSet)),
      parsed.standardErrReporterArgument.map(argument => StandardErrReporterConfiguration(argument.configuration.toSet)),
      parsed.htmlReporterArgument.toList.flatMap(_.reporters).map { reporter =>
        HtmlReporterConfiguration(reporter.configuration.toSet, reporter.directory, reporter.cssFileName.map(new File(_).toURI.toURL))
      },
      parsed.customReporterArgument.toList.flatMap(_.reporters).map { reporter =>
        CustomReporterConfiguration(reporter.configuration.toSet, reporter.className)
      },
      parsed.xmlSocketReporterArgument.toList.flatMap(_.addresses).map(address => XmlSocketReporterConfiguration(address.host, address.port)),
      parsed.javaObjectSocketReporterArgument.toList.flatMap(_.addresses).map(address => SocketReporterConfiguration(address.host, address.port))
    )

  def createJunitXmlDirectories(): Unit =
    parsed.junitXmlReporterArgument.toList.flatMap(_.directories).map(new File(_)).filterNot(_.isDirectory).foreach(createDirectory)

  def runpath: List[String] = parsed.runpathArgument.map(_.paths.toList).getOrElse(Nil)

  def tryAgainFiles: List[String] = parsed.tryAgainArgument.toList.flatMap(_.fileNames)

  def junitClasses: List[String] = parsed.junitClassArgument.toList.flatMap(_.classNames)

  def membersOnlyPackages: List[String] = parsed.membersOnlyArgument.toList.flatMap(_.packageNames)

  def wildcardPackages: List[String] = parsed.wildcardArgument.toList.flatMap(_.packageNames)

  def testNgXmlFiles: List[String] = parsed.testNgXmlArgument.toList.flatMap(_.fileNames)

  def tagsToInclude: Set[String] = parsed.tagsToIncludeArgument.map(_.tags).getOrElse(Set.empty)

  def tagsToExclude: Set[String] = parsed.tagsToExcludeArgument.map(_.tags).getOrElse(Set.empty)

  def chosenStyles: Set[String] = parsed.chosenStyleArgument.toList.flatMap(_.styles).toSet

  def configMap: ConfigMap = {
    val properties: Map[String, Any] = parsed.configMapEntryArgument.map(_.values).getOrElse(Map.empty)
    if (properties.contains(Suite.CHOSEN_STYLES))
      throw new IllegalArgumentException("Property name '" + Suite.CHOSEN_STYLES + "' is used by ScalaTest, please choose other property name.")
    if (chosenStyles.isEmpty)
      new ConfigMap(properties)
    else
      new ConfigMap(properties + (Suite.CHOSEN_STYLES -> chosenStyles))
  }

  def isConcurrent: Boolean = parsed.parallelRunArgument.isDefined

  def concurrentConfig: ConcurrentConfig = parsed.parallelRunArgument.map(concurrentConfigOf).getOrElse(ConcurrentConfig(0, false))

  def slowpokeConfig: Option[SlowpokeConfig] =
    parsed.slowpokeArgument.map(argument => SlowpokeConfig(argument.delaySeconds.toLong * 1000, argument.periodSeconds.toLong * 1000))

  def suffixPattern: Option[Pattern] = {
    val suffixes = parsed.suiteSuffixArgument.toList.flatMap(_.suffixes) ++ parsed.specOrSuiteSuffixArgument.map(_ => "Spec|Suite")
    if (suffixes.isEmpty)
      None
    else
      Some(Pattern.compile(".*(" + suffixes.mkString("|") + ")$"))
  }

  def spanScaleFactor: Double = parsed.spanScaleFactorArgument.map(_.factor).getOrElse(1.0)

  def testSortingReporterTimeout: Span =
    Span(parsed.testSortingReporterTimeoutArgument.map(_.seconds).getOrElse(Suite.defaultTestSortingReporterTimeoutInSeconds), Seconds)

  def seed: Option[Long] = parsed.seedArgument.map(_.seed)

  def testEventLogFile: Option[String] = parsed.testEventLogFileArgument.map(_.fileName)

  def shouldHaltOnFailure: Boolean = parsed.workerHaltOnFailureArgument.isDefined

  def standaloneTests: List[TestSelector] = parsed.suiteAndTestSelectionArgument.toList.flatMap(_.tests)

  def testsOfSuites: Map[String, List[TestSelector]] =
    parsed.suiteTestArgument.toList.flatMap(_.tests).groupMap(_.suiteClassName)(_.test)

  def testSpecs: List[TestSpec] =
    standaloneTests.map {
      case TestSelector.Name(name) => TestSpec(name, false)
      case TestSelector.NameSubstring(substring) => TestSpec(substring, true)
    }

  def suiteParams: List[SuiteParam] = parsed.suiteAndTestSelectionArgument.toList.flatMap(_.suites).map(suiteParamOf)

  private def createDirectory(directory: File): Unit = {
    val created =
      try {
        directory.mkdirs()
        directory.exists
      }
      catch {
        case _: SecurityException => false
      }
    if (!created)
      throw new IllegalArgumentException("Unable to create directory: " + directory.getAbsolutePath)
  }

  private def concurrentConfigOf(argument: ParallelRunArgument): ConcurrentConfig =
    argument.threadCount match {
      case ThreadCount.Unbounded => ConcurrentConfig(-1, argument.sortsSuites)
      case ThreadCount.Fixed(count) => ConcurrentConfig(count, argument.sortsSuites)
      case ThreadCount.Default => ConcurrentConfig(0, argument.sortsSuites)
    }

  private def suiteParamOf(suite: SuiteAndTestSelectionArgument.Suite): SuiteParam =
    SuiteParam(
      suite.name,
      namesIn(suite.tests),
      substringsIn(suite.tests),
      suite.nestedSuites.map(nested => NestedSuiteParam(nested.id, namesIn(nested.tests), substringsIn(nested.tests))).toArray
    )

  private def namesIn(tests: Seq[TestSelector]): Array[String] = tests.collect { case TestSelector.Name(name) => name }.toArray

  private def substringsIn(tests: Seq[TestSelector]): Array[String] =
    tests.collect { case TestSelector.NameSubstring(substring) => substring }.toArray
}

private[tools] object RunArguments {

  def parse(args: Array[String], parser: ArgumentParser, rejectUnrecognised: String => Nothing): RunArguments =
    parser.split(args.toSeq) match {
      case parsed: Arguments.Parsed => new RunArguments(parsed)
      case invalid: Arguments.Invalid => throw new IllegalArgumentException(invalid.message)
      case Arguments.Unrecognised(argument) => rejectUnrecognised(argument)
    }

  def rejectUnrecognised(argument: String): Nothing =
    throw new IllegalArgumentException("Argument unrecognized by ScalaTest's Runner: " + argument)
}
