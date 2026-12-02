package org.scalatest.tools

private[tools] object ReportersAreTold {

  def inOrder(events: Seq[String]): String = s"the run's reporters are told, in order: ${listed(events)}"

  def inOrderAmongOthers(events: Seq[String]): String = s"the run's reporters are told, in order and among others: ${listed(events)}"

  def inOrderWithoutTheArgument(events: Seq[String]): String = s"the run's reporters are told, in order, without the argument: ${listed(events)}"

  def inOrderWithoutTheArgumentEitherOf(alternatives: Seq[Seq[String]]): String =
    s"the run's reporters are told, in order, without the argument, either: ${alternatives.map(events => s"[${listed(events)}]").mkString(" or ")}"

  private def listed(events: Seq[String]): String = events.mkString("; ")
}
