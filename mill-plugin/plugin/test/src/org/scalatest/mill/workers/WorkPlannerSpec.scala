package org.scalatest.mill.workers

import java.io.File
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ModuleResultStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.arguments.SuiteMatcher
import org.scalatest.mill.arguments.SuiteMatchers
import org.scalatest.mill.arguments.TestMatchers
import org.scalatest.mill.workers.WorkPlanFailure.ForkGroupsShareFolders
import org.scalatest.wordspec.AnyWordSpec

final class WorkPlannerSpec extends AnyWordSpec with should.Matchers {

  private final class DiscoveryFinding(testClasses: Set[TestClassName]) extends TestDiscovery {
    def discover(module: ModuleResultStateBuilder): Set[TestClassName] = testClasses
  }

  private def classes(names: String*): Seq[TestClassName] = names.map(TestClassName(_))

  private val discovered: Set[String] = Set("samples.A1", "samples.A2", "samples.B1", "samples.B2")

  private val twoForkGroups: Seq[Seq[String]] = Seq(Seq("samples.B1", "samples.B2"), Seq("samples.A1", "samples.A2"))

  private def matching(matchers: SuiteMatcher*): SuiteMatchers = SuiteMatchers(matchers)

  private def suiteNamed(className: String): SuiteMatcher = SuiteMatcher.Suite(className, TestMatchers.none)

  private def plan(
      forkGroups: Seq[Seq[String]],
      suiteMatchers: SuiteMatchers,
      testDiscovery: Option[TestDiscovery],
      filesystemIgnoresCase: Boolean
  ): Either[WorkPlanFailure, WorkPlan] =
    new WorkPlanner.Impl(forkGroups.map(names => classes(names*)), suiteMatchers, testDiscovery, filesystemIgnoresCase)
      .plan(SelectedModulesConsolidation.start(Nil).module(ModuleName("core.test")))

  private def planOf(
      forkGroups: Seq[Seq[String]],
      discovered: Set[String] = discovered,
      suiteMatchers: SuiteMatchers = matching(),
      filesystemIgnoresCase: Boolean = false
  ): Either[WorkPlanFailure, WorkPlan] =
    plan(forkGroups, suiteMatchers, Some(new DiscoveryFinding(discovered.map(TestClassName(_)))), filesystemIgnoresCase)

  private def planWithoutDiscovery(forkGroups: Seq[Seq[String]], suiteMatchers: SuiteMatchers = matching()): Either[WorkPlanFailure, WorkPlan] =
    plan(forkGroups, suiteMatchers, testDiscovery = None, filesystemIgnoresCase = false)

  private def onlyForkGroup(position: Int, testClasses: String*): WorkPlan =
    WorkPlan(Seq(ForkGroupWork(ForkGroup.at(position), ForkGroupLabel.of(0, 1), os.sub, classes(testClasses*))))

  private val noWork: Either[WorkPlanFailure, WorkPlan] = Right(WorkPlan(Nil))

  private def foldersOf(planned: Either[WorkPlanFailure, WorkPlan]): Either[WorkPlanFailure, Seq[os.SubPath]] =
    planned.map(_.forkGroups.map(_.outputDirectory))

  private def testClassesOf(planned: Either[WorkPlanFailure, WorkPlan]): Either[WorkPlanFailure, Seq[Seq[TestClassName]]] =
    planned.map(_.forkGroups.map(_.testClasses))

  private def sharedFoldersOf(planned: Either[WorkPlanFailure, WorkPlan]): Seq[SharedFolder] =
    planned.left.toSeq.flatMap { case ForkGroupsShareFolders(sharing, _) => sharing }

  private def sharing(folder: os.SubPath, positions: Int*): Seq[SharedFolder] = Seq(SharedFolder(positions.map(ForkGroup.at), folder))

  "Planning a module's work" when {
    "the module has one fork group" should {
      "run the group's classes in the module directory" in {
        planOf(Seq(Seq("samples.A1", "samples.B1"))) shouldBe Right(onlyForkGroup(0, "samples.A1", "samples.B1"))
      }
    }

    "the module has two fork groups" should {
      "run each group in a folder named by the group's index and first class" in {
        planOf(twoForkGroups) shouldBe Right(
          WorkPlan(
            Seq(
              ForkGroupWork(ForkGroup.at(0), ForkGroupLabel.of(0, 2), os.sub / "group-0-samples.B1", classes("samples.B1", "samples.B2")),
              ForkGroupWork(ForkGroup.at(1), ForkGroupLabel.of(1, 2), os.sub / "group-1-samples.A1", classes("samples.A1", "samples.A2"))
            )
          )
        )
      }
    }

    "one of two fork groups holds one class" should {
      "name that group's folder by its class" in {
        foldersOf(planOf(Seq(Seq("samples.B1"), Seq("samples.A1", "samples.A2")))) shouldBe Right(Seq(os.sub / "samples.B1", os.sub / "group-1-samples.A1"))
      }
    }

    "the module has ten fork groups" should {
      "pad each group's label and folder index to two digits" in {
        val groups = (0 until 10).map(index => Seq(s"samples.S$index", s"samples.T$index"))
        val forkGroups = planOf(groups, groups.flatten.toSet).fold(failure => fail(failure.message), identity).forkGroups
        forkGroups.take(2).map(group => (group.label.value, group.outputDirectory)) shouldBe Seq(("00", os.sub / "group-00-samples.S0"), ("01", os.sub / "group-01-samples.S1"))
        forkGroups.last.outputDirectory shouldBe os.sub / "group-09-samples.S9"
      }
    }

    "a fork group holds no discovered class" should {
      "not run that group, and keep the position of every later group" in {
        planOf(Seq("samples.Gone") +: twoForkGroups).map(_.forkGroups.map(group => (group.forkGroup, group.outputDirectory))) shouldBe Right(
          Seq((ForkGroup.at(1), os.sub / "group-0-samples.B1"), (ForkGroup.at(2), os.sub / "group-1-samples.A1"))
        )
      }

      "run the one group left in the module directory" in {
        planOf(Seq(Seq("samples.Gone"), Seq("samples.A1"))) shouldBe Right(onlyForkGroup(1, "samples.A1"))
      }
    }

    "a fork group holds a class that was not discovered" should {
      "leave that class out of the group's work" in {
        testClassesOf(planOf(Seq(Seq("samples.A1", "samples.Gone")))) shouldBe Right(Seq(classes("samples.A1")))
      }
    }

    "no fork group has a discovered class" should {
      "give no work" in {
        planOf(Seq(Seq("samples.Gone"))) shouldBe noWork
      }
    }

    "the module has no fork group" should {
      "give no work" in {
        planOf(Nil) shouldBe noWork
      }
    }

    "suite matchers are given" when {
      "they keep classes of only the second of two fork groups" should {
        "run that group in the module directory, keeping the group's position" in {
          planOf(twoForkGroups, suiteMatchers = matching(SuiteMatcher.Wildcard("samples.A"))) shouldBe Right(onlyForkGroup(1, "samples.A1", "samples.A2"))
        }
      }

      "they keep some classes of each fork group" should {
        "run each group's kept classes only" in {
          testClassesOf(planOf(twoForkGroups, suiteMatchers = matching(suiteNamed("samples.B2"), suiteNamed("samples.A1")))) shouldBe Right(
            Seq(classes("samples.B2"), classes("samples.A1"))
          )
        }
      }

      "they keep a class that was not discovered" should {
        "leave that class out of its group's work" in {
          testClassesOf(planOf(Seq(Seq("samples.A1", "samples.Gone")), suiteMatchers = matching(SuiteMatcher.Wildcard("samples")))) shouldBe Right(
            Seq(classes("samples.A1"))
          )
        }
      }

      "they keep no class" should {
        "give no work" in {
          planOf(twoForkGroups, suiteMatchers = matching(SuiteMatcher.Wildcard("samples.Gamma"))) shouldBe noWork
        }
      }

      "they keep only classes that were not discovered" should {
        "give no work" in {
          planOf(Seq(Seq("samples.Gone")), suiteMatchers = matching(suiteNamed("samples.Gone"))) shouldBe noWork
        }
      }
    }

    "two fork groups each hold the same one class" should {
      "fail, naming the shared folder and the groups sharing it" in {
        sharedFoldersOf(planOf(Seq(Seq("samples.A1"), Seq("samples.A1")))) shouldBe sharing(os.sub / "samples.A1", 0, 1)
      }

      "fail, giving the test classes of every fork group, even one that has its own folder" in {
        planOf(Seq(Seq("samples.A1"), Seq("samples.A1"), Seq("samples.B1"))).left.map(_.testClasses) shouldBe
          Left(classes("samples.A1", "samples.B1").toSet)
      }
    }

    "two fork groups each hold one class, the classes differing only in case" when {
      val forkGroups = Seq(Seq("samples.A1"), Seq("samples.a1"))

      "the filesystem ignores case" should {
        "fail, naming the shared folder and the groups sharing it" in {
          sharedFoldersOf(planOf(forkGroups, forkGroups.flatten.toSet, filesystemIgnoresCase = true)) shouldBe sharing(os.sub / "samples.A1", 0, 1)
        }
      }

      "the filesystem is case-sensitive" should {
        "run each group in a folder of its own" in {
          foldersOf(planOf(forkGroups, forkGroups.flatten.toSet)) shouldBe Right(Seq(os.sub / "samples.A1", os.sub / "samples.a1"))
        }
      }
    }
  }

  "Planning a module's work without test discovery" when {
    "a fork group holds a class that does not exist" should {
      "keep that class in the group's work" in {
        testClassesOf(planWithoutDiscovery(Seq(Seq("samples.A1", "samples.Gone")), matching(SuiteMatcher.Wildcard("samples")))) shouldBe Right(
          Seq(classes("samples.A1", "samples.Gone"))
        )
      }
    }

    "a fork group holds no class" should {
      "not run that group, and keep the position of every later group" in {
        planWithoutDiscovery(Seq(Nil, Seq("samples.B1"), Seq("samples.A1"))).map(_.forkGroups.map(group => (group.forkGroup, group.outputDirectory))) shouldBe Right(
          Seq((ForkGroup.at(1), os.sub / "samples.B1"), (ForkGroup.at(2), os.sub / "samples.A1"))
        )
      }
    }

    "suite matchers keep no class" should {
      "give no work" in {
        planWithoutDiscovery(twoForkGroups, matching(SuiteMatcher.Wildcard("samples.Gamma"))) shouldBe noWork
      }
    }

    "the module has no fork group" should {
      "give no work" in {
        planWithoutDiscovery(Nil) shouldBe noWork
      }
    }
  }

  "The folder of a fork group named after its one class" when {
    def foldersOfForkGroupsLedBy(className: String): Either[WorkPlanFailure, Seq[os.SubPath]] =
      foldersOf(planWithoutDiscovery(Seq(Seq(className), Seq("samples.A1"))))

    "the class name would place the folder outside the module directory" should {
      "make planning throw an exception" in {
        for (className <- Seq("..", "../../elsewhere")) {
          an[IllegalArgumentException] should be thrownBy foldersOfForkGroupsLedBy(className)
        }
      }
    }

    "the class name names no folder" should {
      "make planning throw an exception" in {
        for (className <- Seq("", ".")) {
          an[IllegalArgumentException] should be thrownBy foldersOfForkGroupsLedBy(className)
        }
      }
    }

    "the class name holds a separator" should {
      "make planning throw an exception" in {
        for (separator <- Set("/", File.separator)) {
          an[IllegalArgumentException] should be thrownBy foldersOfForkGroupsLedBy(s"samples${separator}B1")
        }
      }

      "make planning throw an exception when the separator ends the class name" in {
        an[IllegalArgumentException] should be thrownBy foldersOfForkGroupsLedBy("samples.B1/")
      }
    }

    "the class name is an absolute path" should {
      "make planning throw an exception" in {
        an[IllegalArgumentException] should be thrownBy foldersOfForkGroupsLedBy((os.root / "elsewhere").toString)
      }
    }
  }
}
