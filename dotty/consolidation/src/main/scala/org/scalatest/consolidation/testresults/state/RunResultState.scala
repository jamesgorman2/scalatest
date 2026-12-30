package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.Worker
import org.scalatest.events.{ Summary, TestClassName }

import java.time.Duration

/**
 * The result of one run at one moment. The run's closing event is its first `RunCompleted`, `RunStopped` or
 * `RunAborted` event.
 *
 * @param duration                        when the run started, from its first `RunStarting` event, and when it ended,
 *                                        from its closing event
 * @param outcome                         `Aborted` or `Stopped` if the run did not complete normally or has a failure
 *                                        attached. Otherwise empty.
 * @param number                          the run's number in its module. The numbers start at 1, in the order of
 *                                        [[ModuleResultState#runs]].
 * @param start                           what the run reported when it started, from its first `RunStarting` event
 * @param discovery                       when the run's test discovery started, from its first `DiscoveryStarting`
 *                                        event, and when it ended, from its first `DiscoveryCompleted` event. Empty if
 *                                        the run did not report a `DiscoveryStarting` event.
 * @param reportedDuration                the duration in the run's closing event. It can differ from the time between
 *                                        the start and end times in `duration`.
 * @param summary                         the summary in the run's closing event
 * @param suites                          the run's top-level suites, and a suite for each test class that the run started
 *                                        on and did not build a top-level suite from. They are ordered by name and then
 *                                        by start order.
 * @param output                          the captured output of the run's processes, and the run's messages that do not
 *                                        belong to a suite, scope or test, in the order in which they arrived
 * @param hasTestResult                   true if an event reported a test as succeeded, failed, ignored, pending or
 *                                        canceled, or a suite as aborted, even a suite that is not in the run's tree,
 *                                        such as a `DiscoverySuite`. An ignored test that is only in the run's
 *                                        structure does not count.
 * @param ranNoneOfItsAssignedTestClasses true if the run has assigned test classes, but did not start on any of them,
 *                                        and none of its suites is one of them or was built from one of them
 * @param testClassesNotRun               the test classes that the run did not start because it had halted on a
 *                                        failure, ordered by class name. Another run of the module can have run them.
 * @param complete                        true after the run has ended, even if it has no closing event
 */
final case class RunResultState private[consolidation](
  duration:                        TimeRange,
  outcome:                         Option[NodeResultState],
  number:                          RunNumber,
  worker:                          Option[Worker],
  start:                           Option[RunStart],
  discovery:                       Option[TimeRange],
  reportedDuration:                Option[Duration],
  summary:                         Option[Summary],
  suites:                          Vector[SuiteState],
  failures:                        Vector[String],
  output:                          Vector[RunOutput],
  hasTestResult:                   Boolean,
  ranNoneOfItsAssignedTestClasses: Boolean,
  testClassesNotRun:               Vector[TestClassName],
  complete:                        Boolean
) extends Node with Completable {

  def failed: Boolean = outcome.exists(_.isFailing) || suites.exists(_.failed)
}
