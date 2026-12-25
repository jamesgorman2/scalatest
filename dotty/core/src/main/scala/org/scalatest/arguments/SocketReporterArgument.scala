package org.scalatest.arguments

case class SocketReporterArgument(private val flag: String, addresses: Seq[Address]) extends Argument {
  lazy val args: Seq[String] = addresses.flatMap(flag +: _.args)

  def append(address: Address): SocketReporterArgument = SocketReporterArgument(flag, addresses :+ address)
}
