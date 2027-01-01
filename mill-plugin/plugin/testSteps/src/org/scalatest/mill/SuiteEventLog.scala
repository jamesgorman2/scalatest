package org.scalatest.mill

import org.scalatest.events.JsonValue
import org.scalatest.events.JsonWriter
import org.scalatest.events.TestClassName

/** @param tests the name of each test, without the name of the scope */
private[mill] final case class TestScope(name: String, tests: Seq[String])

private[mill] final case class NestedSuite(className: String, tests: Seq[String])

/**
 * The lines of an event log that describe one suite. The line of an event takes the event's time, in milliseconds.
 *
 * @param className    the suite's class name, such as `samples.StackSuite`
 * @param testClass    the class that the run built the suite from, if the suite is a wrapper
 * @param ignoredTests those of `tests` that the suite marks as ignored
 */
private[mill] final class SuiteEventLog(
    className: String,
    tests: Seq[String],
    scopes: Seq[TestScope] = Nil,
    nested: Seq[NestedSuite] = Nil,
    outer: Option[SuiteEventLog] = None,
    testClass: Option[TestClassName] = None,
    ignoredTests: Set[String] = Set.empty
) {

  private val name: String = className.split('.').last

  private val places: Seq[String] = outer.toSeq.flatMap(_.places) :+ s"""{"suiteId":${ quoted(className) },"index":0}"""

  private val id: String = nodeId(places)

  val nestedSuites: Seq[SuiteEventLog] = nested.map(suite => new SuiteEventLog(suite.className, suite.tests, outer = Some(this)))

  def structure: String = s"""{"item":"structure","nodes":[${ nodes(positionInOuter = 0).mkString(",") }]}"""

  def suiteStarting(timeStamp: Long): String = suiteEvent(""""event":"SuiteStarting"""", timeStamp)

  def suiteCompleted(timeStamp: Long): String = suiteEvent(""""event":"SuiteCompleted"""", timeStamp)

  def suiteAborted(message: String)(timeStamp: Long): String = {
    val thrown = s"""{"id":1,"className":"java.lang.IllegalStateException","message":${ quoted(message) },"stackTrace":[]}"""
    suiteEvent(s""""event":"SuiteAborted","message":${ quoted(message) },"throwable":$thrown""", timeStamp)
  }

  def suiteStopping(timeStamp: Long): String =
    suiteEvent(""""event":"InfoProvided","message":"The run method of a Suite is returning because a stop was requested."""", timeStamp)

  def scopeOpened(scope: TestScope)(timeStamp: Long): String = scopeEvent(scope, "ScopeOpened", timeStamp)

  def scopeClosed(scope: TestScope)(timeStamp: Long): String = scopeEvent(scope, "ScopeClosed", timeStamp)

  def testStarting(test: String, scope: Option[TestScope] = None)(timeStamp: Long): String =
    testEvent(test, """"event":"TestStarting"""", timeStamp, scope)

  def testSucceeded(test: String, scope: Option[TestScope] = None)(timeStamp: Long): String =
    testEvent(test, """"event":"TestSucceeded"""", timeStamp, scope)

  def testPending(test: String)(timeStamp: Long): String = testEvent(test, """"event":"TestPending"""", timeStamp)

  def testIgnored(test: String)(timeStamp: Long): String = testEvent(test, """"event":"TestIgnored"""", timeStamp)

  def testFailed(test: String, message: String)(timeStamp: Long): String = testEndedBy("TestFailedException", "TestFailed", test, message, timeStamp)

  def testCanceled(test: String, message: String)(timeStamp: Long): String =
    testEndedBy("TestCanceledException", "TestCanceled", test, message, timeStamp)

  private def nodes(positionInOuter: Int): Seq[String] = {
    val parentOfSuite = outer.fold("")(suite => s""""parent":${ suite.id },"position":$positionInOuter,""")
    val builtFrom = testClass.fold("")(wrappedClass => s""","testClass":${ quoted(wrappedClass.value) }""")
    val suiteNode =
      s"""{"id":$id,"kind":"suite",$parentOfSuite"name":${ quoted(name) },"suiteId":${ quoted(className) },"className":${ quoted(className) }$builtFrom}"""
    val testNodes = tests.zipWithIndex.map((test, position) => testNode(test, fullName = test, parent = id, position, ignored = ignoredTests(test)))
    val scopeNodes = scopes.zipWithIndex.flatMap { (scope, index) =>
      s"""{"id":${ scopeId(scope) },"kind":"scope","parent":$id,"position":${ tests.size + index },"name":${ quoted(scope.name) },"label":${ quoted(scope.name) }}""" +:
        scope.tests.zipWithIndex.map((test, position) => testNode(test, testNameIn(scope, test), scopeId(scope), position, ignored = false))
    }
    val nestedNodes = nestedSuites.zipWithIndex.flatMap((suite, index) => suite.nodes(tests.size + scopes.size + index))
    (suiteNode +: testNodes) ++ scopeNodes ++ nestedNodes
  }

  private def testNode(test: String, fullName: String, parent: String, position: Int, ignored: Boolean): String = {
    val ignoredField = if (ignored) ""","ignored":true""" else ""
    s"""{"id":${ testId(fullName) },"kind":"test","parent":$parent,"position":$position,"name":${ quoted(test) },"label":${ quoted(s"- $test") }$ignoredField}"""
  }

  private def testNameIn(scope: TestScope, test: String): String = s"${ scope.name } $test"

  // A test's id does not contain a place for the test's scope, because `fullName` already contains the scope's name.
  private def testId(fullName: String): String = nodeId(places :+ s"""{"test":${ quoted(fullName) }}""")

  private def scopeId(scope: TestScope): String = nodeId(places :+ s"""{"scope":${ quoted(scope.name) },"index":0}""")

  private def nodeId(places: Seq[String]): String = places.mkString("[", ",", "]")

  private def suiteEvent(fields: String, timeStamp: Long): String = eventOf(id, depth = places.size, fields, timeStamp)

  private def scopeEvent(scope: TestScope, event: String, timeStamp: Long): String =
    eventOf(scopeId(scope), depth = places.size + 1, s""""event":"$event"""", timeStamp)

  /** @param exception the name of the ScalaTest exception that the test throws, at line 1 of the suite's source file */
  private def testEndedBy(exception: String, event: String, test: String, message: String, timeStamp: Long): String = {
    val stackDepth = s"""{"fileName":${ quoted(s"$name.scala") },"lineNumber":1}"""
    val thrown =
      s"""{"id":1,"className":"org.scalatest.exceptions.$exception","message":${ quoted(message) },"stackDepth":$stackDepth,"stackTrace":[]}"""
    testEvent(test, s""""event":"$event","message":${ quoted(message) },"throwable":$thrown""", timeStamp)
  }

  private def testEvent(test: String, fields: String, timeStamp: Long, scope: Option[TestScope] = None): String =
    eventOf(testId(scope.fold(test)(testNameIn(_, test))), depth = places.size + scope.size + 1, fields, timeStamp)

  /** @param depth the number of nodes from the top-level suite down to this node, including both */
  private def eventOf(node: String, depth: Int, fields: String, timeStamp: Long): String =
    EventLogs.event(s""""node":$node,"executions":${ Seq.fill(depth)(1).mkString("[", ",", "]") },$fields""", timeStamp)

  private def quoted(text: String): String = JsonWriter.write(JsonValue.Text(text))
}
