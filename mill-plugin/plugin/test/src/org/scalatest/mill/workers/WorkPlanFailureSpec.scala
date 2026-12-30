package org.scalatest.mill.workers

import org.scalatest.consolidation.ForkGroup
import org.scalatest.matchers.should
import org.scalatest.mill.workers.WorkPlanFailure.ForkGroupsShareFolders
import org.scalatest.wordspec.AnyWordSpec

final class WorkPlanFailureSpec extends AnyWordSpec with should.Matchers {

  "Fork groups that share folders" should {
    "be described by the groups sharing each folder, and the folder" in {
      ForkGroupsShareFolders(
        Seq(
          SharedFolder(Seq(ForkGroup.at(0), ForkGroup.at(1)), os.sub / "samples.A1"),
          SharedFolder(Seq(ForkGroup.at(2), ForkGroup.at(3), ForkGroup.at(4)), os.sub / "samples.B1")
        ),
        testClasses = Set.empty
      ).message shouldBe "fork groups 0 and 1 share the folder samples.A1; fork groups 2, 3 and 4 share the folder samples.B1"
    }

    "fail their module with that description, after saying that its tests could not run" in {
      val sharedFolder = SharedFolder(Seq(ForkGroup.at(0), ForkGroup.at(1)), os.sub / "samples.A1")
      ForkGroupsShareFolders(Seq(sharedFolder), testClasses = Set.empty).moduleMessage shouldBe
        "Could not run the tests: fork groups 0 and 1 share the folder samples.A1"
    }
  }
}
