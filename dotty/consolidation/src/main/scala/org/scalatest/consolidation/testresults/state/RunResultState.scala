package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.Worker
import org.scalatest.events.{ Summary, TestClassName }

import java.time.Duration

/**
 * The state of one run's result at one moment.
 *
 * @param duration                        when the run started, as its `RunStarting` gives, and when it ended, as its
 *                                        first closing event gives
 *
 * @param outcome                         `Aborted` or `Stopped` where the run did not complete normally, or has a failure
 *                                        attached
 *
 * @param number                          the run's number in its module, counted from 1 in the module's run order (see
 *                                        [[ModuleResultState#runs]])
 *
 * @param start                           how the run reported that it started, as its first `RunStarting` gives
 * @param discovery                       when the run's discovery started, as its first `DiscoveryStarting` gives, and
 *                                        when it ended, as its first `DiscoveryCompleted` gives. Present from the first
 *                                        `DiscoveryStarting`, with `endedAt` empty until the first
 *                                        `DiscoveryCompleted`. Absent where the run reported no `DiscoveryStarting`,
 *                                        even if it reported a `DiscoveryCompleted`.
 * @param reportedDuration                the duration that the run's first closing event reported. Unlike the
 *                                        duration measured from `duration`, never computed from times
 *
 * @param summary                         the summary that the run's first closing event reported
 * @param suites                          the run's top-level suites, in name and start order
 * @param failures                        the failures attached to the run, in the order in which they were attached
 * @param output                          the run's messages that belong to no node, and the lines captured from its
 *                                        processes, in the order in which they arrived
 *
 * @param hasTestResult                   true where the run's event stream reported a test as succeeded, failed,
 *                                        ignored, pending or canceled, or a suite as aborted. This includes a suite
 *                                        that is no node of the run, such as a `DiscoverySuite` that reported that it
 *                                        aborted. A suite or test aborted with any cause other than `Reported` is not a
 *                                        test result, nor is a test its structure marks ignored, with no event.
 *
 * @param ranNoneOfItsAssignedTestClasses true where the run has assigned test classes, and none of them is the class
 *                                        of a suite in the run's event stream
 *
 * @param testClassesNotRun               the test classes that the run recorded as not run because it had halted on a
 *                                        failure, ordered by class name. Another run of the module can have run them.
 *
 * @param complete                        true once the run has ended, with or without a closing event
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
