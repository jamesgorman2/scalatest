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
 * @param worker                          the test worker of the run, if it has one
 * @param start                           what the run reported when it started, from its first `RunStarting` event
 * @param discovery                       when the run's test discovery started, from its first `DiscoveryStarting`
 *                                        event, and when it ended, from its first `DiscoveryCompleted` event. Empty if
 *                                        the run did not report a `DiscoveryStarting` event.
 * @param reportedDuration                the duration in the run's closing event. It can differ from the time between
 *                                        the start and end times in `duration`.
 * @param summary                         the summary in the run's closing event
 * @param suites                          the run's top-level suites, ordered by name and then by start order
 * @param failures                        the failures attached to the run, in the order in which they were attached
 * @param output                          the captured output of the run's processes, and the run's messages that do not
 *                                        belong to a suite, scope or test, in the order in which they arrived
 * @param hasTestResult                   true if an event reported a test as succeeded, failed, ignored, pending or
 *                                        canceled, or a suite as aborted. The suite does not need to be in the run's
 *                                        tree. An example is a `DiscoverySuite` that aborted. A test or suite does not
 *                                        count if no event reported its outcome, such as an ignored test that is only
 *                                        in the run's structure.
 * @param ranNoneOfItsAssignedTestClasses true if the run has assigned test classes, but its event stream does not
 *                                        contain a suite of any of them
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
