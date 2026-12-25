package org.scalatest.mill.evaluation

import mill.api.Evaluator
import mill.api.EvaluatorProxy

/**
 * Build an `Evaluator` over a copy of the command's `mill.exec.Execution` with `failFast` set, so that whether one
 * `execute` stops dispatching tasks after a task fails does not depend on Mill's `--keep-going`.
 *
 * `mill.eval` and `mill.exec` are not on a build's compile class path, and `EvaluatorImpl.execution` is a
 * `private val`, so this uses reflection.
 */
private[mill] object FailFastEvaluator {

  def from(evaluator: Evaluator, failFast: Boolean): Evaluator = {
    val impl = withoutProxies(evaluator)
    val executionField = impl.getClass.getDeclaredField("execution")
    executionField.setAccessible(true)
    val executionCopy = MillExecution.copyWithFailFast(executionField.get(impl).asInstanceOf[Product], failFast)
    // `EvaluatorImpl`'s constructor is chosen by its parameter count, because some of its parameter types are in
    // packages this code cannot name. Its narrowest constructor takes `allowPositionalCommandArgs`,
    // `selectiveExecution` and `execution`, and builds its own `scriptModuleInit`.
    impl.getClass.getConstructors
      .minBy(_.getParameterCount)
      .newInstance(millPrivateValue(impl, "allowPositionalCommandArgs"), millPrivateValue(impl, "selectiveExecution"), executionCopy)
      .asInstanceOf[Evaluator]
  }

  private def withoutProxies(evaluator: Evaluator): Evaluator =
    evaluator match {
      case proxy: EvaluatorProxy => withoutProxies(proxy.delegate0())
      case impl => impl
    }

  // `private[mill]` members compile to public methods, which code outside package `mill` reaches only by reflection.
  private def millPrivateValue(evaluator: Evaluator, member: String): AnyRef = evaluator.getClass.getMethod(member).invoke(evaluator)
}
