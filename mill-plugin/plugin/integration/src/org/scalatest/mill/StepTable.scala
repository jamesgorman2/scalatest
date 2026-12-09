package org.scalatest.mill

// A Gherkin data table for a GivenWhenThen step, which does not have a table of its own: one `|` row per line, columns
// aligned.
object StepTable {

  def of(header: Seq[String], rows: Seq[String]*): String = {
    val table = header +: rows
    val widths = header.indices.map(column => table.map(_(column).length).max)
    table.map(row => row.zip(widths).map((cell, width) => cell.padTo(width, ' ')).mkString("\n    | ", " | ", " |")).mkString
  }
}
