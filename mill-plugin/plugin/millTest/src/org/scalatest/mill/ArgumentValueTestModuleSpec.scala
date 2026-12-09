package org.scalatest.mill

import java.nio.file.Path
import mill.api.Discover
import mill.api.internal.RootModule0
import mill.javalib.JavaModule
import mill.javalib.TestModule
import mill.util.TokenReaders.*
import org.scalatest.matchers.should
import org.scalatest.mill.Scalatest.Consolidation
import org.scalatest.wordspec.AnyWordSpec

final class ArgumentValueTestModuleSpec extends AnyWordSpec with should.Matchers {

  "An argument value given test modules by their references in a later select" should {
    "add each test module, in call order, after the module selectors it holds" in {
      val argumentValue = Consolidation.select("__.test").select(TestModuleBuild.core.it, TestModuleBuild.util.it)

      argumentValue.forTestCommand(Path.of("out", "smokeTests")) shouldBe Seq("__.test", "core.it", "util.it")
    }
  }
}

private object TestModuleBuild extends RootModule0(os.pwd) {

  object core extends JavaModule {
    object it extends JavaTests, TestModule.Junit4
  }

  object util extends JavaModule {
    object it extends JavaTests, TestModule.Junit4
  }

  lazy val millDiscover: Discover = Discover[this.type]
}
