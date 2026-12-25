package org.scalatest.mill.workers

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import mill.api.SystemStreams
import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.mill.DiscoveringJvmWorker
import org.scalatest.mill.SampleJvmTestModuleInputs
import org.scalatest.mill.SampleTaskCtx
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.wordspec.AnyWordSpec

final class TestDiscoverySpec extends AnyWordSpec with should.Matchers {

  private final class DiscoveryUnderTest(discoverInMill: () => Seq[String]) {

    private val module: ModuleName = ModuleName("core.test")

    private val consolidation = SelectedModulesConsolidation.start(Seq(module))

    private val inputs: JvmTestModuleInputs = SampleJvmTestModuleInputs.of(jvmWorker = new DiscoveringJvmWorker(getTestTasks = _ => discoverInMill()))

    def discover(): Set[TestClassName] =
      new TestDiscovery.Impl(inputs, Nil, new SampleTaskCtx(os.pwd)).discover(consolidation.module(module))

    def moduleOutput: Seq[CapturedIO] = consolidation.state.modules.flatMap(_.attachments.output)
  }

  "Discovering a module's test classes" when {
    "discovery finds a test class" should {
      "give that class" in {
        new DiscoveryUnderTest(() => Seq("samples.Noisy")).discover() shouldBe Set(TestClassName("samples.Noisy"))
      }
    }

    "discovery writes to Console and to Mill's streams" should {
      "attach each line to the module, tagged with its stream, in the order written" in {
        val underTest = new DiscoveryUnderTest(() => {
          Console.out.print("loading samples.Noisy\n")
          Console.err.print("warn: samples.Noisy is deprecated\n")
          SystemStreams.current.value.err.print("warn: slow discovery\n")
          SystemStreams.current.value.out.print("last line")
          Nil
        })
        underTest.discover()
        underTest.moduleOutput shouldBe Seq(
          CapturedIO.Stdout("loading samples.Noisy\n"),
          CapturedIO.Stderr("warn: samples.Noisy is deprecated\n"),
          CapturedIO.Stderr("warn: slow discovery\n"),
          CapturedIO.Stdout("last line")
        )
      }
    }

    "discovery throws after writing a line" should {
      "attach that line to the module and rethrow what discovery threw" in {
        val underTest = new DiscoveryUnderTest(() => {
          Console.out.print("loading samples.Noisy\n")
          throw new ExceptionInInitializerError("samples.Noisy failed to initialize")
        })
        val thrown = the[ExceptionInInitializerError] thrownBy underTest.discover()
        (thrown.getMessage, underTest.moduleOutput) shouldBe
          (("samples.Noisy failed to initialize", Seq(CapturedIO.Stdout("loading samples.Noisy\n"))))
      }
    }

    "a thread that discovery started writes after discovery returns" should {
      "attach nothing that thread writes to the module" in {
        val discoveryReturned = new CountDownLatch(1)
        val lateWriter = new CompletableFuture[Thread]
        val underTest = new DiscoveryUnderTest(() => {
          Console.out.print("during discovery\n")
          val writer = new Thread(() => {
            discoveryReturned.await()
            Console.out.print("after discovery\n")
            Console.err.print("after discovery\n")
          })
          writer.start()
          lateWriter.complete(writer)
          Nil
        })
        underTest.discover()
        discoveryReturned.countDown()
        lateWriter.get().join()
        underTest.moduleOutput shouldBe Seq(CapturedIO.Stdout("during discovery\n"))
      }
    }
  }
}
