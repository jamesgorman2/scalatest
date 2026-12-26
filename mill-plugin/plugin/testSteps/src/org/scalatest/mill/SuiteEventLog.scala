package org.scalatest.mill

import org.scalatest.events.JsonValue
import org.scalatest.events.JsonWriter

/**
 * The lines of an event log that describe one suite. The line of an event takes the event's time, in milliseconds.
 *
 * @param className the suite's class name, such as `samples.StackSuite`
 * @param tests     the name of each test
 */
private[mill] final class SuiteEventLog(className: String, tests: Seq[String]) {

  private val name: String = className.split('.').last

  private val place: String = s"""{"suiteId":${ quoted(name) },"index":0}"""

  private val id: String = s"[$place]"

  def structure: String = {
    val suiteNode = s"""{"id":$id,"kind":"suite","name":${ quoted(name) },"suiteId":${ quoted(name) },"className":${ quoted(className) }}"""
    val testNodes = tests.zipWithIndex.map { (test, position) =>
      s"""{"id":${ idOf(test) },"kind":"test","parent":$id,"position":$position,"name":${ quoted(test) },"label":${ quoted(s"- $test") }}"""
    }
    s"""{"item":"structure","nodes":[${ (suiteNode +: testNodes).mkString(",") }]}"""
  }

  def suiteStarting(timeStamp: Long): String = suiteEvent(""""event":"SuiteStarting"""", timeStamp)

  def suiteCompleted(timeStamp: Long): String = suiteEvent(""""event":"SuiteCompleted"""", timeStamp)

  def suiteAborted(message: String)(timeStamp: Long): String =
    suiteEvent(s""""event":"SuiteAborted","message":${ quoted(message) }""", timeStamp)

  def testStarting(test: String)(timeStamp: Long): String = testEvent(test, """"event":"TestStarting"""", timeStamp)

  def testSucceeded(test: String)(timeStamp: Long): String = testEvent(test, """"event":"TestSucceeded"""", timeStamp)

  def testPending(test: String)(timeStamp: Long): String = testEvent(test, """"event":"TestPending"""", timeStamp)

  /** The test fails at line 1 of the suite's source file. */
  def testFailed(test: String, message: String)(timeStamp: Long): String = {
    val stackDepth = s"""{"fileName":${ quoted(s"$name.scala") },"lineNumber":1}"""
    val thrown =
      s"""{"id":1,"className":"org.scalatest.exceptions.TestFailedException","message":${ quoted(message) },"stackDepth":$stackDepth,"stackTrace":[]}"""
    testEvent(test, s""""event":"TestFailed","message":${ quoted(message) },"throwable":$thrown""", timeStamp)
  }

  private def idOf(test: String): String = s"""[$place,{"test":${ quoted(test) }}]"""

  private def suiteEvent(fields: String, timeStamp: Long): String =
    EventLogs.event(s""""node":$id,"executions":[1],$fields""", timeStamp)

  private def testEvent(test: String, fields: String, timeStamp: Long): String =
    EventLogs.event(s""""node":${ idOf(test) },"executions":[1,1],$fields""", timeStamp)

  private def quoted(text: String): String = JsonWriter.write(JsonValue.Text(text))
}
