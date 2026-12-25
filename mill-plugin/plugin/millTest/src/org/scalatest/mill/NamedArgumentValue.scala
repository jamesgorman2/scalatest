package org.scalatest.mill

import org.scalatest.mill.Scalatest.Consolidation.Arguments

private[mill] final case class NamedArgumentValue(name: ArgumentValueName, arguments: Arguments) {

  def changed(call: Arguments => Arguments): NamedArgumentValue = copy(arguments = call(arguments))
}
