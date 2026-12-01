package org.scalatest.mill

import mill.testkit.IntegrationTester

final class FixtureBuild(tester: IntegrationTester) {

  import org.scalatest.matchers.should.Matchers.{include, should, shouldBe, withClue}

  private val buildFile: os.Path = tester.workspacePath / "build.mill"

  private val scalaVersion: String = "3.3.8"

  private val testModuleDependencies: String = """    def mvnDeps = Seq(mvn"com.edc::scalatest::3.2.20")"""

  def workspace: os.Path = tester.workspacePath

  def workspaceEntries: WorkspaceEntries = new WorkspaceEntries(workspace)

  def fixtureSource: os.Path = tester.workspaceSourcePath

  def filesDifferingFromTheFixture(path: os.SubPath): Seq[os.SubPath] = {
    val inWorkspace = FixtureBuild.contents(workspace / path)
    val inFixture = FixtureBuild.contents(fixtureSource / path)
    (inWorkspace.keySet ++ inFixture.keySet).filter(file => inWorkspace.get(file) != inFixture.get(file)).toSeq.map(path / _).sortBy(_.toString)
  }

  private val coreModule: String = "core"

  private val coreModuleDefinition: String = s"object $coreModule extends "

  def samples: os.Path = samplesOf(coreModule)

  def samplesOf(module: String): os.Path = testSourcesOf(module) / "samples"

  private def testSourcesOf(module: String): os.Path = workspace / module / "test" / "src"

  def jsonOutputFile: os.Path = workspace / "report.json"

  def markersFolder: os.Path = workspace / "markers"

  def markers: Seq[String] = os.list(markersFolder).map(_.last).sorted

  def markerFile(marker: TestMarker): os.Path = markersFolder / marker.fileName

  // Unlike `markers`, this does not fail where the markers folder does not exist, e.g. where no test ran and no set-up
  // created it.
  def hasMarker(marker: TestMarker): Boolean = os.exists(markerFile(marker))

  def modulesFolder: os.Path = workspace / "out" / "org.scalatest.mill.TestCommandModule" / "modules"

  def moduleFolder: os.Path = modulesFolder / "core.test"

  def buildText: String = FixtureBuild.textOf(buildFile)

  def editBuild(edit: String => String): Unit = FixtureBuild.edit(buildFile)(edit)

  def replaceInBuild(from: String, to: String): Unit = replaceIn(buildFile, "the build file")(from, to)

  def replaceInSample(fileName: String, from: String, to: String): Unit = replaceIn(samples / fileName, fileName)(from, to)

  def replaceInSource(source: os.Path, from: String, to: String): Unit = replaceIn(source, source.last)(from, to)

  private def replaceIn(file: os.Path, description: String)(from: String, to: String): Unit =
    FixtureBuild.edit(file) { text =>
      withClue(s"$description holds no $from:\n$text\n") {
        text should include(from)
      }
      text.replace(from, to)
    }

  def addPlugin(): Unit =
    editBuild { build =>
      require(
        !build.linesIterator.exists(isHeaderMvnDepsLine),
        s"the build already holds a header line //| mvnDeps:\n$build"
      )
      s"${IntegrationEnvironment.pluginHeaderLine}\n$build"
    }

  def removePlugin(): Unit = removeBuildLines("header line //| mvnDeps:")(isHeaderMvnDepsLine)

  private def isHeaderMvnDepsLine(line: String): Boolean = line.startsWith("//| mvnDeps:")

  def addToTestModule(members: String*): Unit =
    editBuild { build =>
      val coreModuleStart = build.indexOf(coreModuleDefinition)
      // The search stops at the next top-level definition, so it never finds a dependency line of a module defined
      // before core, such as a shared trait, or of one appended after it.
      val coreModuleEnd =
        if (coreModuleStart < 0) -1
        else
          Seq("\nobject ", "\ntrait ")
            .map(build.indexOf(_, coreModuleStart + coreModuleDefinition.length))
            .filter(_ >= 0)
            .minOption
            .getOrElse(build.length)
      val dependencies =
        if (coreModuleStart < 0) -1
        else build.slice(coreModuleStart, coreModuleEnd).indexOf(testModuleDependencies) match {
          case -1 => -1
          case offset => coreModuleStart + offset
        }
      require(dependencies >= 0, s"the build file holds no $coreModule module whose test module's dependency line is $testModuleDependencies:\n$build")
      val afterDependencies = dependencies + testModuleDependencies.length
      build.take(afterDependencies) + members.map("\n    " + _).mkString + build.drop(afterDependencies)
    }

  def turnOnTestParallelism(): Unit = replaceInBuild("def testParallelism = false", "def testParallelism = true")

  def setModuleArguments(moduleArguments: Seq[String]): Unit =
    addToTestModule(moduleArguments.map(argument => s"\"$argument\"").mkString("def testArgsDefault = Seq(", ", ", ")"))

  private def removeBuildLines(description: String)(matches: String => Boolean): Unit =
    editBuild { build =>
      withClue(s"the build file holds no $description:\n$build\n") {
        build.linesIterator.exists(matches) shouldBe true
      }
      build.linesIterator.filterNot(matches).mkString("\n")
    }

  def appendToBuild(definition: String): Unit = editBuild(build => s"$build\n$definition\n")

  def addMunitTestModule(): Unit =
    appendToBuild(
      Seq(
        "object munit extends ScalaModule {",
        s"  def scalaVersion = \"$scalaVersion\"",
        "",
        "  object test extends ScalaTests, TestModule.Munit {",
        "    def mvnDeps = Seq(mvn\"org.scalameta::munit::1.2.4\")",
        "  }",
        "}"
      ).mkString("\n")
    )

  def addScalaTestModule(module: String, testModuleMembers: String*): Unit =
    appendToBuild(
      (Seq(
        s"object $module extends ScalaModule {",
        s"  def scalaVersion = \"$scalaVersion\"",
        "",
        "  object test extends ScalaTests, TestModule.ScalaTest {",
        testModuleDependencies
      ) ++ testModuleMembers.map("    " + _) ++ Seq("  }", "}")).mkString("\n")
    )

  def addSuites(suites: String*): Unit = addSuitesTo(coreModule, suites*)

  def addSuiteFiles(sources: Seq[os.Path]): Unit = sources.foreach(addSuiteFileTo(coreModule, _))

  def addSuiteFile(source: os.Path, fileName: String): Unit = copySuiteFile(coreModule, source, fileName)

  def addSuitesTo(module: String, suites: String*): Unit = suites.foreach(suite => addSuiteFileTo(module, workspace / "suites" / s"$suite.scala"))

  def addSuiteFileTo(module: String, source: os.Path): Unit = copySuiteFile(module, source, source.last)

  private def copySuiteFile(module: String, source: os.Path, fileName: String): Unit = os.copy(source, samplesOf(module) / fileName, createFolders = true)

  def humanReadableOutputFile(file: os.SubPath): HumanReadableOutputFile = new HumanReadableOutputFile(workspace / file)

  def eval(arguments: Seq[String]): IntegrationTester.EvalResult = tester.eval(arguments)

  def runTestCommand(arguments: String*): TestCommandResult = runTestCommandWithMillArguments(Nil)(arguments*)

  def runTestCommandWithColour(arguments: String*): TestCommandResult = runTestCommandWithMillArguments(Seq("--color", "true"))(arguments*)

  def runTestCommandWithTicker(arguments: String*): TestCommandResult =
    // The tester turns Mill's ticker off, and with it the prefix Mill puts on each line a task writes.
    runTestCommandWithMillArguments(Seq("--ticker", "true"))(arguments*)

  def runTestCommandWithTickerAndColour(arguments: String*): TestCommandResult =
    runTestCommandWithMillArguments(Seq("--ticker", "true", "--color", "true"))(arguments*)

  def runTestCommandWithMillArguments(millArguments: Seq[String], environment: Map[String, String] = Map.empty)(
      arguments: String*
  ): TestCommandResult =
    TestCommandResult(tester.eval(millArguments ++ testCommandLine(arguments), env = environment))

  def runTestCommandWritingJsonOutput(millArguments: Seq[String] = Nil): TestCommandResult = runTestCommandWritingJsonOutputWith(millArguments)()

  def runTestCommandWritingJsonOutputWith(millArguments: Seq[String], environment: Map[String, String] = Map.empty)(
      arguments: String*
  ): TestCommandResult =
    runTestCommandWithMillArguments(millArguments, environment)(writingJsonOutput(arguments)*)

  def runTestCommandThroughMillBatWritingJsonOutputWith(millArguments: Seq[String])(arguments: String*): TestCommandResult =
    TestCommandResult(evalThroughMillBat(millArguments ++ testCommandLine(writingJsonOutput(arguments))))

  private def testCommandLine(arguments: Seq[String]): Seq[String] = "scalatest/test" +: arguments

  private def writingJsonOutput(arguments: Seq[String]): Seq[String] = "core.test" +: "-fJ" +: jsonOutputFile.toString +: arguments

  private def evalThroughMillBat(arguments: Seq[String]): IntegrationTester.EvalResult = {
    // `mill.bat` runs the Mill in its download folder named after `MILL_VERSION`, so a copy of the tester's Mill
    // executable under that name runs without a download.
    val downloadFolder = workspace / "mill-download"
    os.copy.over(IntegrationEnvironment.millExecutable, downloadFolder / s"${FixtureBuild.millBatVersion}.bat", createFolders = true)
    // `mill.bat` is called directly, not through the tester, whose own arguments such as `--ticker false` would
    // reach `MILL_PARAMS`. `mill.bat` leaves a leading `--no-daemon` out of `MILL_PARAMS`.
    val daemonArguments = if (tester.daemonMode) Nil else Seq("--no-daemon")
    val result = os.call(
      cmd = (IntegrationEnvironment.millBootstrapScript, daemonArguments, arguments),
      env = tester.millTestSuiteEnv ++ Map("MILL_VERSION" -> FixtureBuild.millBatVersion, "MILL_FINAL_DOWNLOAD_FOLDER" -> downloadFolder.toString),
      cwd = workspace,
      stderr = os.Pipe,
      check = false
    )
    IntegrationTester.EvalResult(result)
  }

  def jsonOutput: JsonNode = JsonNode.read(jsonOutputFile)

  def resultAndJsonOutput(result: TestCommandResult): (TestCommandResult, JsonNode) = {
    withClue(result.debugString) {
      os.exists(jsonOutputFile) shouldBe true
    }
    (result, jsonOutput)
  }

  def resultAndJsonOutputOfTestCommand(millArguments: Seq[String] = Nil): (TestCommandResult, JsonNode) = {
    os.remove(jsonOutputFile)
    resultAndJsonOutput(runTestCommandWritingJsonOutput(millArguments))
  }

  def jsonOutputOfTestCommand(): JsonNode = {
    val (_, json) = resultAndJsonOutputOfTestCommand()
    json
  }

  def anyTestWorkerStarted: Boolean = anyTestWorkerStartedIn(workspace / "out")

  def anyTestWorkerStartedIn(folder: os.Path): Boolean =
    // Mill writes a `testargs` file for each worker it starts.
    os.exists(folder) && os.walk(folder).exists(_.last == "testargs")

  def eventLogFiles: Seq[os.Path] = {
    val out = workspace / "out"
    if (os.exists(out)) os.walk(out).filter(_.last == JvmTestModuleRun.eventLogFileName) else Nil
  }

  // `resolve _` compiles the build, so a later command's output holds no compile messages.
  def compile(): Unit = requireCompiled(tester.eval(compilingArguments))

  def compileThroughMillBat(): Unit = requireCompiled(evalThroughMillBat(compilingArguments))

  private val compilingArguments: Seq[String] = Seq("resolve", "_")

  private def requireCompiled(result: IntegrationTester.EvalResult): Unit =
    require(result.isSuccess, s"the build did not compile:\n${result.debugString}")

  def removeModuleOutput(): Unit = os.remove.all(workspace / "out" / "core")

  def removeProcessIdFile(): Unit = tester.removeProcessIdFile()

  def resultWithBspNotifications[A](stderrLog: os.Path)(use: BspClientSession => A): WithNotifications[A] =
    BspClientSession.resultWithNotifications(tester, IntegrationEnvironment.millExecutable, stderrLog)(use)
}

object FixtureBuild {

  def jobsArguments(jobs: Int): Seq[String] = Seq("-j", jobs.toString)

  private val lineFeed: String = "\n"

  private val carriageReturnLineFeed: String = "\r\n"

  private def textOf(file: os.Path): String = withLineFeeds(os.read(file))

  private def withLineFeeds(text: String): String = text.replace(carriageReturnLineFeed, lineFeed)

  // Git checks a fixture file out with the platform's line endings, so on Windows its lines can end in CRLF. The
  // edits search for text written with LF.
  private def edit(file: os.Path)(change: String => String): Unit = {
    val text = os.read(file)
    val lineEnding = if (text.contains(carriageReturnLineFeed)) carriageReturnLineFeed else lineFeed
    val changed = change(withLineFeeds(text))
    // A replacement written as a multi-line literal has the line endings its own source file was checked out with.
    val changedWithLineFeeds = withLineFeeds(changed)
    os.write.over(file, changedWithLineFeeds.replace(lineFeed, lineEnding))
  }

  private def contents(path: os.Path): Map[os.SubPath, Seq[Byte]] =
    if (os.isFile(path))
      Map(os.sub -> os.read.bytes(path).toSeq)
    else if (os.isDir(path))
      os.walk(path).filter(os.isFile).map(file => file.subRelativeTo(path) -> os.read.bytes(file).toSeq).toMap
    else
      Map.empty

  // The `-jvm` suffix has `mill.bat` run a `.bat` file rather than a native executable.
  private val millBatVersion: String = "1.3.1-jvm"
}
