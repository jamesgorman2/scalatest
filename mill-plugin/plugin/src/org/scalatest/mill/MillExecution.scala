package org.scalatest.mill

/** Copies Mill's `mill.exec.Execution` by reflection, because it is not on a build's compile class path. */
private[mill] object MillExecution {

  def copyWithFailFastOff(execution: Product): AnyRef = {
    val failFastIndex = execution.productElementNames.indexOf("failFast")
    if (failFastIndex < 0) {
      throw new IllegalStateException(s"${execution.getClass.getName} does not have a failFast field")
    }
    val fields = execution.productIterator.map(_.asInstanceOf[AnyRef]).toArray.updated(failFastIndex, java.lang.Boolean.FALSE)
    // The constructor is chosen by its parameter count, because some of `Execution`'s parameter types are in packages
    // this code cannot name. `Execution`'s widest constructor is its primary one, the only one that takes every product
    // field in product order. A Mill release breaks this if it gives `Execution` another constructor at least as wide as
    // its primary one.
    execution.getClass.getConstructors.maxBy(_.getParameterCount).newInstance(fields*).asInstanceOf[AnyRef]
  }
}
