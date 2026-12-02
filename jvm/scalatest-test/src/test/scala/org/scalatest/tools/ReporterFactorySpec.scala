package org.scalatest.tools

import org.scalactic.Prettifier
import org.scalatest.Resources
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class ReporterFactorySpec extends AnyWordSpec with Matchers {

  private val classLoaderWithNoClasses: ClassLoader =
    new ClassLoader(null) {
      override def loadClass(name: String): Class[_] = throw new ClassNotFoundException(name)
    }

  "ReporterFactory.getCustomReporter" when {
    "given a reporter class that does not exist" should {
      "explain the failure and the problem argument on lines joined with the platform line separator" in {
        val missingReporter = "com.example.MissingReporter"
        val argument = "-C " + missingReporter

        val caught =
          the [IllegalArgumentException] thrownBy {
            ReporterFactory.getCustomReporter(missingReporter, classLoaderWithNoClasses, argument)
          }

        caught.getMessage shouldBe (
          Resources.cantLoadReporterClass(missingReporter) + Prettifier.lineSeparator + Resources.probarg(argument)
        )
      }
    }
  }
}
