package org.scalatest.mill.arguments

import org.scalatest.arguments.SuiteAndTestSelectionArgument.TestSelector

private[mill] type TestMatcher = TestSelector

private[mill] val TestMatcher: TestSelector.type = TestSelector
