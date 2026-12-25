package org.scalatest.consolidation.testresults.state

/** The build tool that started the runs, and its running version. */
final case class BuildTool(name: String, version: String)
