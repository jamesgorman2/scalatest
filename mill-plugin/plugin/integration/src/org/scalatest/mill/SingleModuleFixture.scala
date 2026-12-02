package org.scalatest.mill

import org.scalatest.matchers.should

trait SingleModuleFixture extends FixtureBuilds { this: should.Matchers =>

  protected def withOneMarkingSuiteUnderMillsDaemon[A](test: FixtureBuild => A): A =
    withFixtureBuild(FixtureName.oneMarkingSuite, daemonMode = true) { build =>
      os.makeDir.all(build.markersFolder)
      test(build)
    }

  protected def moduleNode(json: JsonNode): JsonNode = json.node(NodeKind.Module, "core.test")

  protected def infoMessages(json: JsonNode): Seq[String] = moduleNode(json).infoMessagesInSubtree

  protected def makeAlpha1FastSendInfo(build: FixtureBuild, messageExpression: String): Unit =
    build.replaceInSample(
      "Alpha1.scala",
      SampleTest.Fast.source.withEmptyBody,
      s"""override def withFixture(test: NoArgTest): org.scalatest.Outcome = {
         |    if (test.name == "fast") info($messageExpression)
         |    super.withFixture(test)
         |  }
         |
         |  ${SampleTest.Fast.source.withEmptyBody}""".stripMargin
    )
}
