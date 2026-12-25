package org.scalatest.arguments

import scala.util.control.Exception.catching

case class Address(host: String, port: Int) {
  lazy val args: Seq[String] = Seq(host, port.toString)
}

object Address {

  def parse(
    flag:      String,
    arguments: RawArguments,
    toResult:  Address => Arguments.Parsed
  ): ArgumentParseResult = {
    val values = arguments.takeWhile(!_.startsWith("-")).take(2)
    if (values.exists(ArgumentParser.isTooShort))
      ArgumentParser.tooShort(flag, flag, values)
    else {
      values match {
        case Seq(host, port) =>
          catching(classOf[NumberFormatException]).opt(port.toInt) match {
            case Some(portInt) if portInt > 9 && portInt <= 65535 =>
              Some(toResult(Address(host, portInt)) -> arguments.drop(2))
            case Some(_) =>
              ArgumentParser.invalid(flag, values, "Invalid port")
            case None =>
              ArgumentParser.invalid(flag, values, "port number must be an integer")
          }
        case _ =>
          ArgumentParser.invalid(flag, values, s"$flag needs to be followed by a host name and port number")
      }
    }
  }
}
