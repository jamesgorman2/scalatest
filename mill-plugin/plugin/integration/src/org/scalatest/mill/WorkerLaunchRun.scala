package org.scalatest.mill

final class WorkerLaunchRun private (build: FixtureBuild, val result: TestCommandResult, json: JsonNode) {

  private def moduleNode(module: String): JsonNode = json.node(NodeKind.Module, module)

  def runs(module: String): Seq[JsonNode] = moduleNode(module).contents

  def failureMessages(module: String): Seq[String] = moduleNode(module).failureMessages

  def workingDirectories(module: String): Seq[os.Path] = infoValues(module, "user.dir").map(os.Path(_))

  def launchedValues(module: String): Seq[String] = infoValues(module, "launched")

  private def infoValues(module: String, key: String): Seq[String] =
    runs(module).flatMap(_.infoMessagesInSubtree).filter(_.startsWith(s"$key=")).map(_.stripPrefix(s"$key="))

  private def moduleFolder(module: String): os.Path = build.modulesFolder / module

  def eventLogFolders(module: String): Seq[os.Path] = build.eventLogFiles.map(_ / os.up).filter(_.startsWith(moduleFolder(module)))

  // The workspace can itself sit in a `worker-<i>` folder of the build running these specs.
  def eventLogFoldersUnderTheModuleFolder(module: String): Seq[os.SubPath] = eventLogFolders(module).map(_.subRelativeTo(moduleFolder(module)))

  def millTestTaskFolders: Seq[os.Path] = os.walk(build.workspace / "out").filter(path => WorkerLaunchRun.millTestTaskFolderNames.contains(path.last))
}

object WorkerLaunchRun {

  val serialModule: String = "serial.test"
  val parallelModule: String = "parallel.test"
  val noClassesModule: String = "noclasses.test"
  val batchModule: String = "batch.test"
  val noGroupsModule: String = "nogroups.test"

  val modules: Seq[String] = Seq(serialModule, parallelModule, noClassesModule, batchModule, noGroupsModule)

  private val millTestTaskFolderNames: Set[String] = Set("testForked.dest", "testOnly.dest")

  def of(build: FixtureBuild): WorkerLaunchRun = {
    val arguments = modules ++ Seq("-fJ", build.jsonOutputFile.toString, "--", "--", "-Dlaunched=yes")
    // With the ticker on, Mill shows each running task's ticker on the console, as it would at a user's console.
    val (result, json) = build.resultAndJsonOutput(build.runTestCommandWithMillArguments(FixtureBuild.jobsArguments(4) ++ Seq("--ticker", "true"))(arguments*))
    new WorkerLaunchRun(build, result, json)
  }
}
