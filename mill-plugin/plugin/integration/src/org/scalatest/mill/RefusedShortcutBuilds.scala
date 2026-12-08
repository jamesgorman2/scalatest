package org.scalatest.mill

import org.scalatest.Suite
import org.scalatest.matchers.should

trait RefusedShortcutBuilds extends TestCommandShortcutBuilds with SharedFixtureBuilds { this: Suite & should.Matchers =>

  private val argumentsSelectingCoreIt: String = "Consolidation.select(core.it)"

  protected val refusalBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.testCommandShortcut, WorkspaceReset.onlyTheBuildFile)(requireShortcutsLikeTheRefusedOnesCompile)

  protected def defineShortcutWithChildModule(build: FixtureBuild, shortcut: ShortcutName, child: ChildName): Unit =
    TestCommandShortcutDefinition.appendTo(build, shortcut, argumentsSelectingCoreIt, ShortcutMember.childModule(child))

  protected def defineShortcutWithTask(build: FixtureBuild, shortcut: ShortcutName, task: ChildName): Unit =
    TestCommandShortcutDefinition.appendTo(build, shortcut, argumentsSelectingCoreIt, ShortcutMember.task(task))

  protected def defineShortcutWithCommand(build: FixtureBuild, shortcut: ShortcutName, command: ChildName): Unit =
    TestCommandShortcutDefinition.appendTo(build, shortcut, argumentsSelectingCoreIt, ShortcutMember.commandWithoutParameters(command))

  protected def defineShortcutWithCommandTakingAParameter(build: FixtureBuild, shortcut: ShortcutName, command: ChildName): Unit =
    TestCommandShortcutDefinition.appendTo(build, shortcut, argumentsSelectingCoreIt, ShortcutMember.commandTakingAParameter(command))

  protected def defineTestModuleThatIsAShortcut(build: FixtureBuild, shortcut: ShortcutName, order: TestModuleTraitOrder): Unit =
    defineShortcutInAScalaModule(build, shortcut, ShortcutParents.withSampleTests(order))

  // The fixture's test module trait `SampleTests` belongs to `SampleModule`, so only a child of a module extending
  // `SampleModule` can mix it in.
  private def defineShortcutInAScalaModule(build: FixtureBuild, shortcut: ShortcutName, parents: ShortcutParents): Unit =
    build.appendToBuild(
      Seq(
        "object reporting extends SampleModule {",
        indented(1)(TestCommandShortcutDefinition.code(shortcut, parents, Nil, argumentsSelectingCoreIt)),
        "}"
      ).mkString("\n")
    )

  // Each refused definition is one of these, with a reserved name in place of its child's name or with a test module
  // trait added. Its shortcut name differs too, but nothing else in the build uses either name. So a refused definition
  // fails to compile only because of the reserved name or the test module trait.
  private def requireShortcutsLikeTheRefusedOnesCompile(build: FixtureBuild): Unit = {
    val unchanged = build.buildText
    defineShortcutWithChildModule(build, ShortcutName("withChildModule"), ChildName("reports"))
    defineShortcutWithTask(build, ShortcutName("withTask"), ChildName("summary"))
    defineShortcutWithCommand(build, ShortcutName("withCommand"), ChildName("summarise"))
    defineShortcutInAScalaModule(build, ShortcutName("withoutTestModuleTrait"), ShortcutParents.onlyTheShortcutTrait)
    build.compile()
    build.editBuild(_ => unchanged)
  }

  // Matches Mill's report that the build's own `compile` task failed, not the compiler's message.
  protected def shouldFailToCompile(result: MillCommandResult): Unit =
    withClue(result.debugString) {
      result.succeeded shouldBe false
      result.consoleText should include("[error] compile Compilation failed")
    }
}
