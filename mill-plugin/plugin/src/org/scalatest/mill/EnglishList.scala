package org.scalatest.mill

private[mill] object EnglishList {

  def of(items: Seq[String]): String = joined(items, conjunction = "and", serialComma = false)

  def ofAlternatives(items: Seq[String]): String = joined(items, conjunction = "or", serialComma = true)

  private def joined(items: Seq[String], conjunction: String, serialComma: Boolean): String =
    items match {
      case Seq() => ""
      case Seq(only) => only
      case Seq(first, second) => s"$first $conjunction $second"
      case _ =>
        val beforeLast = if (serialComma) s", $conjunction " else s" $conjunction "
        s"${items.init.mkString(", ")}$beforeLast${items.last}"
    }
}
