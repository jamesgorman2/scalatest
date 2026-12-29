/*
 * Copyright 2001-2013 Artima, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.scalatest.tools

import org.scalatest._
import org.scalatest.events._
import Suite.formatterForSuiteAborted
import Suite.formatterForSuiteCompleted
import Suite.formatterForSuiteStarting
import Suite.getSuiteClassName
import org.scalatest.exceptions.NotAllowedException
import scala.util.{Success, Failure}


private[scalatest] class SuiteRunner(
  suite: Suite,
  suiteArgs: Args,
  status: ScalaTestStatefulStatus,
  handOffToTestEventLog: Event => Unit,
  startOfSuite: (Suite, Filter, Reporter) => SuiteStart
) extends Runnable {

  def this(suite: Suite, args: Args, status: ScalaTestStatefulStatus, handOffToTestEventLog: Event => Unit) =
    this(suite, args, status, handOffToTestEventLog, TestEventLogHandOff.startInTheContextItFinds)

  def this(suite: Suite, args: Args, status: ScalaTestStatefulStatus) =
    this(suite, args, status, TestEventLogHandOff.none)

  import suiteArgs.stopper

  def run(): Unit = {

    if (!stopper.stopRequested) {
      val formatter = formatterForSuiteStarting(suite)
      val suiteClassName = getSuiteClassName(suite)
      val tracker = suiteArgs.tracker

      val suiteStartTime = System.currentTimeMillis

      // Inside the stop check, so that a suite that a requested stop keeps from starting gets no reporter of its own.
      val start = startOfSuite(suite, suiteArgs.filter, suiteArgs.reporter)
      val reporter = start.reporter
      val args = if (reporter eq suiteArgs.reporter) suiteArgs else suiteArgs.copy(reporter = reporter)
      def dispatch(event: Event): Unit = {
        handOffToTestEventLog(event)
        start.report(event)
      }

      if (!suite.isInstanceOf[DistributedTestRunnerSuite]) {
        dispatch(SuiteStart.suiteStartingReadInOrderOf3_2_20(start, suite, tracker) { (ordinal, theSuiteName, theSuiteId) =>
          SuiteStarting(ordinal, theSuiteName, theSuiteId, Some(suiteClassName), formatter, Some(TopOfClass(suite.getClass.getName)), suite.rerunner)
        })
      }

      try {
        val runStatus = start.run(suite.run(None, args))

        // Must wait until runStatus completed before dispatching SuiteCompleted, because if parallel test execution is mixed in,
        // the main thread will return before the tests are done. And the HTMLReporter uses SuiteCompleted to
        // determine when to write the page for that suite.
        runStatus.whenCompleted { tri =>
          val formatter = formatterForSuiteCompleted(suite)
          val duration = System.currentTimeMillis - suiteStartTime
          try {
            tri match {
              case Success(succeeded) => 
                if (!succeeded)
                  status.setFailed()
                if (!suite.isInstanceOf[DistributedTestRunnerSuite])
                  dispatch(SuiteCompleted(tracker.nextOrdinal(), suite.suiteName, suite.suiteId, Some(suiteClassName), Some(duration), formatter, Some(TopOfClass(suiteClassName)), suite.rerunner))
              case Failure(ue) =>
                status.setFailed() // Don't forward the unreportedException to the returned status, because reporting it here in this SuiteAborted
                if (!suite.isInstanceOf[DistributedTestRunnerSuite])
                  dispatch(SuiteAborted(tracker.nextOrdinal(), String.valueOf(ue.getMessage), suite.suiteName, suite.suiteId, Some(suiteClassName), Some(ue), Some(duration), formatter, Some(SeeStackDepthException), suite.rerunner))
            }
          }
          finally status.setCompleted()
        }
      }
      catch {
        case e: NotAllowedException =>
          val formatter = Suite.formatterForSuiteAborted(suite, e.getMessage)
          val duration = System.currentTimeMillis - suiteStartTime
          dispatch(SuiteAborted(tracker.nextOrdinal(), e.getMessage, suite.suiteName, suite.suiteId, Some(suite.getClass.getName), Some(e), Some(duration), formatter, Some(SeeStackDepthException), suite.rerunner))
          status.setFailed()
          status.setCompleted()
        case e: RuntimeException => // Do fire SuiteAborted even if a DistributedTestRunnerSuite
          val eMessage = e.getMessage
          val rawString =
            if (eMessage != null && eMessage.nonEmpty)
                Resources.executeExceptionWithMessage(eMessage)
              else
                Resources.executeException
          val formatter3 = formatterForSuiteAborted(suite, rawString)

          val duration = System.currentTimeMillis - suiteStartTime
          dispatch(SuiteAborted(tracker.nextOrdinal(), rawString, suite.suiteName, suite.suiteId, Some(suite.getClass.getName), Some(e), Some(duration), formatter3, Some(SeeStackDepthException), suite.rerunner))
          status.setFailed()
          status.setCompleted()
        case e: Throwable => 
          // SKIP-SCALATESTJS,NATIVE-START
          if (Suite.anExceptionThatShouldCauseAnAbort(e) && args.distributor.isDefined && args.distributor.get.isInstanceOf[ConcurrentDistributor]) 
            status.setFailedWith(e)  // If it is parallel test execution and an exception that should cause an abort, set it as unreported exception.
          else
          // SKIP-SCALATESTJS,NATIVE-END
            status.setFailed()  
          status.setCompleted()
          throw e
      }
    }
    // A thread has an invocation context only if the emitter is on. If it is off, the status stays incomplete, as in ScalaTest 3.2.20.
    else if (InvocationContext.get.isDefined)
      status.setCompleted()
  }
}
