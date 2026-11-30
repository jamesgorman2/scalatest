package org.scalatest.mill

/** Reflective steps over Mill's `mill.exec.Execution`, which is not on a build's compile class path. */
private[mill] object MillExecution {

  /**
   * Copies an `Execution`, or any case class with a `failFast` field, with that field `false`.
   *
   * @throws IllegalStateException if the case class has no `failFast` field
   */
  def copyWithFailFastOff(execution: Product): AnyRef = {
    val failFastIndex = execution.productElementNames.indexOf("failFast")
    if (failFastIndex < 0) {
      throw new IllegalStateException(s"${execution.getClass.getName} has no failFast field")
    }
    val fields = execution.productIterator.map(_.asInstanceOf[AnyRef]).toArray
    fields(failFastIndex) = java.lang.Boolean.FALSE
    // The constructor is chosen by its parameter count, because some of `Execution`'s parameter types are in packages
    // this code cannot name. Its widest constructor is its primary one, the only one that takes every product field, in
    // product order; the other builds `profileLogger` itself. A Mill release breaks this if it gives `Execution` another
    // constructor at least as wide as its primary one.
    execution.getClass.getConstructors.maxBy(_.getParameterCount).newInstance(fields*).asInstanceOf[AnyRef]
  }
}
