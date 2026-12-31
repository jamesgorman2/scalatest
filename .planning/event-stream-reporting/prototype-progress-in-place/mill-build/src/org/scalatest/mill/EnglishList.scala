package org.scalatest.mill

private[mill] object EnglishList {

  private enum ListStyle(conjunction: String, serialComma: Boolean) {
    case And extends ListStyle("and", serialComma = false)
    case Or extends ListStyle("or", serialComma = true)

    def joined(items: Seq[String]): String =
      items match {
        case Seq() => ""
        case Seq(only) => only
        case Seq(first, second) => s"$first $conjunction $second"
        case _ =>
          val beforeLast = if (serialComma) s", $conjunction " else s" $conjunction "
          s"${items.init.mkString(", ")}$beforeLast${items.last}"
      }
  }

  def of(items: Seq[String]): String = ListStyle.And.joined(items)

  def ofAlternatives(items: Seq[String]): String = ListStyle.Or.joined(items)
}
