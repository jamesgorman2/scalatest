package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class TestClassesInTheConsolidatedOutputSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers {

  private val samples: ModuleName = ModuleName("samples")

  private val invoice: InMemoryTestClass = InMemoryTestClass(TestClassName("samples.InvoiceSuite"), tests = Seq(TestName("the only test")))

  Feature("Test classes in the consolidated output") {

    Rule("A run that ran none of its test classes is shown") {

      Scenario("A run that completed without running any of its test classes is shown") {
        // Mill's test discovery leaves a `@DoNotDiscover` class out of the queue, but does not run for a worker that receives
        // all its test classes at once.
        val module = InMemoryTestModule(samples, forkGroups = Seq(Seq(invoice.copy(isDiscoverable = false))), testBatchFrameworkTasks = true)
        InMemoryBuild.within(module) { build =>
          Given("a test worker of `samples` received only `InvoiceSuite`")
          build.startScalatestTest(samples.value)
          build.runChecks()
          val worker = build.launchTestWorkers(samples).head
          worker.start()
          worker.testClassesTaken shouldBe Set(invoice.name)

          And("`InvoiceSuite` has the annotation `@DoNotDiscover`")

          When("the run of that test worker completes")
          worker.runToEnd()

          Then("the human-readable output should show the line of that run")
          build.finish().stdoutWithoutColourOrIndent should contain("Run 1:")
        }
      }
    }
  }
}
