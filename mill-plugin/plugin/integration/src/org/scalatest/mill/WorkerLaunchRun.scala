package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

final class WorkerLaunchRun private (build: FixtureBuild, val result: MillCommandResult, json: JsonNode) {

  private def moduleNode(module: ModuleName): JsonNode = json.node(NodeKind.Module, module.value)

  def runs(module: ModuleName): Seq[JsonNode] = moduleNode(module).contents

  def failureMessages(module: ModuleName): Seq[String] = moduleNode(module).failureMessages

  def workingDirectories(module: ModuleName): Seq[os.Path] = infoValues(module, "user.dir").map(os.Path(_))

  def launchedValues(module: ModuleName): Seq[String] = infoValues(module, "launched")

  private def infoValues(module: ModuleName, key: String): Seq[String] =
    runs(module).flatMap(_.infoMessagesInSubtree).filter(_.startsWith(s"$key=")).map(_.stripPrefix(s"$key="))

  private def moduleFolder(module: ModuleName): os.Path = build.modulesFolder / module.value

  def eventLogFolders(module: ModuleName): Seq[os.Path] = build.eventLogFiles.map(_ / os.up).filter(_.startsWith(moduleFolder(module)))

  def eventLogFoldersInWorkerFolders(module: ModuleName): Seq[os.Path] =
    // The workspace can itself sit in a `worker-<i>` folder of the build running these specs.
    eventLogFolders(module).filter(_.subRelativeTo(moduleFolder(module)).segments.exists(_.matches("worker-[0-9]+")))

  def millTestTaskFolders: Seq[os.Path] = os.walk(build.workspace / "out").filter(path => WorkerLaunchRun.millTestTaskFolderNames.contains(path.last))
}

object WorkerLaunchRun {

  val serialModule: ModuleName = ModuleName("serial.test")
  val parallelModule: ModuleName = ModuleName("parallel.test")
  val noClassesModule: ModuleName = ModuleName("noclasses.test")
  val batchModule: ModuleName = ModuleName("batch.test")
  val noGroupsModule: ModuleName = ModuleName("nogroups.test")

  val modules: Seq[ModuleName] = Seq(serialModule, parallelModule, noClassesModule, batchModule, noGroupsModule)

  val modulesRunningTests: Seq[ModuleName] = Seq(serialModule, parallelModule, batchModule)

  val modulesRunningNoTest: Seq[ModuleName] = Seq(noClassesModule, noGroupsModule)

  val modulesWithOneRunPerForkGroup: Seq[ModuleName] = Seq(serialModule, batchModule)

  val modulesUnderTestParallelism: Seq[ModuleName] = Seq(parallelModule, noClassesModule)

  val modulesWithoutTestParallelism: Seq[ModuleName] = modules.diff(modulesUnderTestParallelism)

  private val millTestTaskFolderNames: Set[String] = Set("testForked.dest", "testOnly.dest")

  def of(build: FixtureBuild): WorkerLaunchRun = {
    val arguments = modules.map(_.value) ++ Seq("-fJ", build.jsonOutputFile.toString, "--", "--", "-Dlaunched=yes")
    // With the ticker on, Mill shows each running task's ticker on the console, as it would at a user's console.
    val (result, json) = build.resultAndJsonOutput(build.runScalatestTestWithMillArguments(FixtureBuild.jobsArguments(4) ++ Seq("--ticker", "true"))(arguments*))
    new WorkerLaunchRun(build, result, json)
  }
}
