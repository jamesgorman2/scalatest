package org.scalatest.mill.evaluation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable

final class UpstreamTasksSpec extends AnyWordSpec with should.Matchers {

  private val twoPaths = Map(
    "core.test.compile" -> Seq("core.compile", "core.resources"),
    "core.compile" -> Seq("core.sources"),
    "core.resources" -> Seq("core.sources")
  )

  "The tasks at or upstream of a task" when {
    "an upstream task is reached by two paths" should {
      "hold the task and every task upstream of it" in {
        UpstreamTasks.atOrUpstreamOf(Seq("core.test.compile"), twoPaths.getOrElse(_, Nil)) shouldBe
          Set("core.test.compile", "core.compile", "core.resources", "core.sources")
      }
      "ask for the upstream task's inputs once" in {
        val asked = mutable.ListBuffer.empty[String]
        UpstreamTasks.atOrUpstreamOf(Seq("core.test.compile"), task => { asked += task; twoPaths.getOrElse(task, Nil) })
        asked.count(_ == "core.sources") shouldBe 1
      }
    }
  }
}
