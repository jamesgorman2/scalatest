package org.scalatest.mill

import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

import javax.xml.parsers.DocumentBuilderFactory

object JUnitXmlReports {

  def in(folder: os.Path): Seq[os.Path] = os.walk(folder).filter(os.isFile).filter(isReport)

  private def isReport(file: os.Path): Boolean = {
    val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
    // The default error handler writes each parse error to stderr.
    builder.setErrorHandler(new DefaultHandler)
    // A file that cannot be read fails the scenario; only one that is not XML is not a report.
    try {
      val root = builder.parse(file.toIO).getDocumentElement.getTagName
      root == "testsuites" || root == "testsuite"
    } catch {
      case _: SAXException => false
    }
  }
}
