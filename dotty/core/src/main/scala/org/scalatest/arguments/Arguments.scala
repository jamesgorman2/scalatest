package org.scalatest.arguments

sealed trait Arguments

object Arguments {
  case class Unrecognised(flag: String) extends Arguments

  case class Invalid(flag: String, values: Seq[String], message: String) extends Arguments

  case class Parsed(
    chosenStyleArgument: Option[ChosenStyleArgument] = None,
    configMapEntryArgument: Option[ConfigMapEntryArgument] = None,
    customReporterArgument: Option[CustomReporterArgument] = None,
    fileReporterArgument: Option[FileReporterArgument] = None,
    graphicReporterArgument: Option[GraphicReporterArgument] = None,
    htmlReporterArgument: Option[HtmlReporterArgument] = None,
    javaObjectSocketReporterArgument: Option[SocketReporterArgument] = None,
    junitClassArgument: Option[JunitClassArgument] = None,
    junitXmlReporterArgument: Option[JunitXmlReporterArgument] = None,
    membersOnlyArgument: Option[MembersOnlyArgument] = None,
    memoryReporterArgument: Option[MemoryReporterArgument] = None,
    parallelRunArgument: Option[ParallelRunArgument] = None,
    runpathArgument: Option[RunpathArgument] = None,
    seedArgument: Option[SeedArgument] = None,
    slowpokeArgument: Option[SlowpokeArgument] = None,
    spanScaleFactorArgument: Option[SpanScaleFactorArgument] = None,
    specOrSuiteSuffixArgument: Option[SpecOrSuiteSuffixArgument] = None,
    standardErrReporterArgument: Option[StandardErrReporterArgument] = None,
    standardOutReporterArgument: Option[StandardOutReporterArgument] = None,
    suiteAndTestSelectionArgument: Option[SuiteAndTestSelectionArgument] = None,
    suiteSuffixArgument: Option[SuiteSuffixArgument] = None,
    suiteTestArgument: Option[SuiteTestArgument] = None,
    tagsToExcludeArgument: Option[TagsToExcludeArgument] = None,
    tagsToIncludeArgument: Option[TagsToIncludeArgument] = None,
    testEventLogFileArgument: Option[TestEventLogFileArgument] = None,
    testNgXmlArgument: Option[TestNgXmlArgument] = None,
    testSortingReporterTimeoutArgument: Option[TestSortingReporterTimeoutArgument] = None,
    tryAgainArgument: Option[TryAgainArgument] = None,
    wildcardArgument: Option[WildcardArgument] = None,
    workerHaltOnFailureArgument: Option[WorkerHaltOnFailureArgument] = None,
    xmlSocketReporterArgument: Option[SocketReporterArgument] = None,
  ) extends Arguments {
    lazy val args: Seq[String] =
      Seq[Option[Argument]](
        chosenStyleArgument,
        configMapEntryArgument,
        customReporterArgument,
        fileReporterArgument,
        graphicReporterArgument,
        htmlReporterArgument,
        javaObjectSocketReporterArgument,
        junitClassArgument,
        junitXmlReporterArgument,
        membersOnlyArgument,
        memoryReporterArgument,
        parallelRunArgument,
        runpathArgument,
        seedArgument,
        slowpokeArgument,
        spanScaleFactorArgument,
        specOrSuiteSuffixArgument,
        standardErrReporterArgument,
        standardOutReporterArgument,
        suiteAndTestSelectionArgument,
        suiteSuffixArgument,
        suiteTestArgument,
        tagsToExcludeArgument,
        tagsToIncludeArgument,
        testEventLogFileArgument,
        testNgXmlArgument,
        testSortingReporterTimeoutArgument,
        tryAgainArgument,
        wildcardArgument,
        workerHaltOnFailureArgument,
        xmlSocketReporterArgument,
      ).flatten.flatMap(_.args)
  }
}
