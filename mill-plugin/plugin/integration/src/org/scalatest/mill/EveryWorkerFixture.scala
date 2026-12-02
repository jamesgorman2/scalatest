package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.Suite
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should

trait EveryWorkerFixture extends SharedFixtureBuilds { this: Suite & should.Matchers & GivenWhenThen =>

  protected def ofForkGroup(moduleRuns: Seq[JsonNode], forkGroup: Int): Seq[JsonNode] = moduleRuns.filter(_.forkGroup.contains(forkGroup))

  protected def shouldRunEachForkGroupInItsOwnWorkers(moduleRuns: Seq[JsonNode], module: ModuleName): Unit = {
    Then(s"B1 and B2 ran only in the first fork group's runs of $module, and A1 and A2 only in the second's")
    ofForkGroup(moduleRuns, 0).flatMap(_.contentNames).distinct should contain theSameElementsAs Seq("B1", "B2")
    ofForkGroup(moduleRuns, 1).flatMap(_.contentNames).distinct should contain theSameElementsAs Seq("A1", "A2")

    And(s"each fork group of $module has one or two runs")
    moduleRuns.map(_.forkGroup).toSet shouldBe Set(Some(0), Some(1))
    Seq(0, 1).foreach(forkGroup => ofForkGroup(moduleRuns, forkGroup).size should (be >= 1 and be <= 2))
  }
}
