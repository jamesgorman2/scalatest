package org.scalatest.consolidation

private[consolidation] object DataTable {

  def of(header: String*)(rows: Seq[String]*): String = {
    val headerAndRows = header +: rows
    val columnWidths = header.indices.map(column => headerAndRows.map(row => row(column).length).max)
    headerAndRows.map(row => paddedRow(row, columnWidths)).mkString("\n")
  }

  private def paddedRow(cells: Seq[String], columnWidths: Seq[Int]): String =
    cells.zip(columnWidths).map((cell, width) => cell.padTo(width, ' ')).mkString("| ", " | ", " |")
}
