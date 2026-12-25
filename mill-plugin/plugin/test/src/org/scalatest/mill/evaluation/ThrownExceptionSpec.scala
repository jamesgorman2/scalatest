package org.scalatest.mill.evaluation

import mill.api.daemon.Result
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ThrownExceptionSpec extends AnyWordSpec with should.Matchers {

  private val cause = ThrownException("java.lang.IllegalStateException", Some("samples.Throwing fails to load"), None)

  "A thrown exception's error" when {
    "the exception has a message and no cause" should {
      "be the message alone" in {
        ThrownException("java.lang.RuntimeException", Some("generatedSources throws"), None).error shouldBe "generatedSources throws"
      }
    }

    "the exception has no message" should {
      "name its class, then each cause by class and message" in {
        ThrownException("java.lang.ExceptionInInitializerError", None, Some(cause)).error shouldBe
          "java.lang.ExceptionInInitializerError, caused by java.lang.IllegalStateException: samples.Throwing fails to load"
      }
    }

    "the exception has a message and causes" should {
      "give the message, then each cause outermost first, naming a cause without a message by its class alone" in {
        val innermost = ThrownException("java.io.IOException", None, None)
        ThrownException("java.lang.RuntimeException", Some("wrapped"), Some(cause.copy(cause = Some(innermost)))).error shouldBe
          "wrapped, caused by java.lang.IllegalStateException: samples.Throwing fails to load, caused by java.io.IOException"
      }
    }
  }

  "The error of a task that threw" should {
    "be the exception's error, stripped of leading and trailing line breaks" in {
      ThrownException.errorOf(new RuntimeException("\nResolution failed for 1 modules\n")) shouldBe "Resolution failed for 1 modules"
    }
  }

  "A thrown exception made from a throwable" when {
    "the throwable is one Mill has replaced" should {
      "keep the original's class name and message, and each cause's" in {
        val serializedCause =
          new Result.SerializedException(Result.Failure.ExceptionInfo("java.lang.IllegalStateException", "samples.Throwing fails to load", Nil), null)
        val serialized = new Result.SerializedException(Result.Failure.ExceptionInfo("java.lang.ExceptionInInitializerError", null, Nil), serializedCause)
        ThrownException.from(serialized) shouldBe ThrownException("java.lang.ExceptionInInitializerError", None, Some(cause))
      }
    }

    "the throwable is the original" should {
      "keep its class name and message, and each cause's" in {
        val original = new ExceptionInInitializerError(new IllegalStateException("samples.Throwing fails to load"))
        ThrownException.from(original) shouldBe ThrownException("java.lang.ExceptionInInitializerError", None, Some(cause))
      }
    }
  }
}
