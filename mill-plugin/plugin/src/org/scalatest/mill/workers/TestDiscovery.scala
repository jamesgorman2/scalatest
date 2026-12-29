package org.scalatest.mill.workers

import mill.api.{SystemStreams, TaskCtx}
import org.scalatest.consolidation.testresults.state.ModuleResultStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.mill.output.RunnerOutputCapture

import java.nio.charset.Charset

private[mill] trait TestDiscovery {

  /**
   * Find a module's test classes.
   *
   * @param module the module, which takes the output of discovery
   */
  def discover(module: ModuleResultStateBuilder): Set[TestClassName]
}

private[mill] object TestDiscovery {

  /**
   * @param inputs    the module's settings
   * @param arguments the ScalaTest arguments of the module's runs
   * @param ctx       the context that Mill runs discovery in
   */
  final class Impl(inputs: JvmTestModuleInputs, arguments: Seq[String], ctx: TaskCtx) extends TestDiscovery {

    def discover(module: ModuleResultStateBuilder): Set[TestClassName] = {
      // Mill's JVM encodes discovery's writes with its default charset, even where discovery runs in a subprocess.
      val output = new RunnerOutputCapture(Charset.defaultCharset())
      output.addTo(module)
      try {
        // With `javaHome`, discovery runs in a subprocess, whose output Mill writes to this thread's `Console`. Without
        // it, discovery runs on this thread and writes to `SystemStreams.current`. `SystemStreamsUtils.withStreams` would
        // also bind `os.Inherit`, and so capture the subprocess's stderr for the rest of the subprocess's life.
        Console.withOut(output.stdout) {
          Console.withErr(output.stderr) {
            SystemStreams.current.withValue(new SystemStreams(output.stdout, output.stderr, SystemStreams.current.value.in)) {
              inputs.discoverTestClasses(arguments, ctx)
            }
          }
        }
      } finally {
        // A thread that discovery started inherits these streams, and may write after discovery ends.
        output.flushAndStop()
      }
    }
  }
}
