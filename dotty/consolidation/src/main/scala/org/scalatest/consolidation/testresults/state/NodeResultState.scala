package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.DecodedThrowable

/**
 * The outcome of the root, a module, a run, a suite, a scope or a test.
 *
 * Compare outcomes with pattern matching, not with `==`. A `DecodedThrowable` is equal only to itself, and so is an
 * outcome that contains one.
 */
enum NodeResultState {
  case Succeeded

  /**
   * The test failed.
   *
   * @param message   the message of the `TestFailed` event
   * @param throwable the error that the test threw, if the `TestFailed` event contains it
   * @param analysis  the lines of the analysis in the `TestFailed` event
   */
  case Failed(message: String, throwable: Option[DecodedThrowable], analysis: IndexedSeq[String])

  case Ignored

  case Pending

  /**
   * The test was canceled.
   *
   * @param message   the message of the `TestCanceled` event
   * @param throwable the error that the test threw, if the `TestCanceled` event contains it
   */
  case Canceled(message: String, throwable: Option[DecodedThrowable])

  /** The node did not end normally, or has a failure attached. */
  case Aborted(cause: AbortCause)

  /** The node did not start. This is a failing outcome unless the reason is `HaltOnFailure`. */
  case NotRun(reason: NotRunReason)

  /** The run reported that it stopped. Only a run has this outcome. */
  case Stopped

  /** The filter arguments left the module without a test result. Only a module has this outcome. */
  case NoTestsMatched

  def isAbortedOrNotRun: Boolean =
    this match {
      case _: (Aborted | NotRun) => true
      case _                     => false
    }

  def notRunReason: Option[NotRunReason] =
    this match {
      case NotRun(reason) => Some(reason)
      case _              => None
    }

  def isFailing: Boolean =
    this match {
      case Succeeded | Ignored | Pending | NoTestsMatched => false
      case NotRun(NotRunReason.HaltOnFailure)             => false
      case _                                              => true
    }
}

object NodeResultState {

  enum NotRunReason {

    /** The build tool or the run halted on a failure before the node started. This is not a failing outcome. */
    case HaltOnFailure

    /**
     * The node did not start for any other reason. Only a suite, scope or test has this reason. It is a failing
     * outcome.
     */
    case Other
  }

  enum AbortCause {

    /**
     * An event reported the abort:
     *
     *  - for a suite, its `SuiteAborted` event;
     *  - for a test, the `SuiteAborted` event of the suite that ran it;
     *  - for a run, its `RunAborted` event, or its `RunEnded` event if that is the only event to report the abort.
     *
     * @param message   the event's message. Present even if there is a throwable, because output can show both. Empty
     *                  for a `RunEnded` event, which does not have a message.
     * @param throwable the error in the event, if the event contains one
     */
    case Reported(message: Option[String], throwable: Option[DecodedThrowable])

    /**
     * The run ended, but a suite, scope or test that started has no closing event. None of its outer suites reported
     * that it aborted.
     */
    case NoClosingEvent

    /**
     * The run ended, but a nested suite, scope or test has no closing event. One of its outer suites reported that it
     * aborted.
     */
    case SuiteAbortedAround

    /** The run ended, but a suite has no opening or closing event, because its `run` method was called directly. */
    case NeverOpened

    /** The run's event stream does not record how the run ended, such as when the run's process dies. */
    case RunNotEnded

    /**
     * The node's parent ended before the node did. The node is one of:
     *
     *  - a run whose module or consolidation ended first;
     *  - a module whose consolidation ended first;
     *  - a suite, scope or test that started but has no closing event, in a run that did not end. If it did not start,
     *    its outcome is `NotRun` instead.
     */
    case NotEnded

    /** The run reported that it completed, but its test worker ended without writing its result. */
    case NoWorkerResult

    /**
     * The run reported that it completed, but one of its suites, scopes or tests is aborted with the cause
     * `NoClosingEvent`.
     */
    case NodeNotClosed

    /**
     * A failure is attached to the root, to the module, or to a run that has no other reason to be aborted or stopped.
     */
    case FailureAttached

    /** True if the cause aborts a suite, scope or test because it has no closing event. */
    def hasNoClosingEvent: Boolean =
      this match {
        case NoClosingEvent | SuiteAbortedAround | NeverOpened => true
        case _                                                 => false
      }
  }

}
