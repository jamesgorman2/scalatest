package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.DecodedThrowable

/**
 * The outcome of a suite, scope, test, run, module or the root.
 *
 * Compare outcomes by pattern: an outcome that holds a `DecodedThrowable` is equal only to itself.
 */
enum NodeResultState {
  case Succeeded

  /**
   * A test reported as failed.
   *
   * @param message   the message of the test's `TestFailed`
   * @param throwable what the test threw, where its `TestFailed` carries it
   * @param analysis  the lines of the `TestFailed`'s analysis
   */
  case Failed(message: String, throwable: Option[DecodedThrowable], analysis: IndexedSeq[String])

  case Ignored

  case Pending

  /**
   * A test reported as canceled.
   *
   * @param message   the message of the test's `TestCanceled`
   * @param throwable what the test threw, where its `TestCanceled` carries it
   */
  case Canceled(message: String, throwable: Option[DecodedThrowable])

  /** The node aborted. */
  case Aborted(cause: AbortCause)

  /** The node did not start. Whether that is a failing outcome depends on the reason. */
  case NotRun(reason: NotRunReason)

  /** The run reported that it stopped. Only a run takes this outcome. */
  case Stopped

  /** Only a module takes this outcome. */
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

    /** Nothing more was started after a failure, by the build tool or by the run itself. This is not a failing outcome. */
    case HaltOnFailure

    /** Any other reason. Only a suite, scope or test of a run has this reason, and it is a failing outcome. */
    case Other
  }

  enum AbortCause {

    /**
     * An event reported the abort: a suite's own `SuiteAborted`, the `SuiteAborted` of the suite that ran a test, or a
     * run's `RunAborted`, or, with no `RunAborted` before it, a run's `RunEnded` that records that the run aborted.
     *
     * @param message   the event's message, kept even where there is a throwable, because output can show both; absent
     *                  where a `RunEnded` reported the abort, because it carries no message
     * @param throwable what the event carries, where it carries one
     */
    case Reported(message: Option[String], throwable: Option[DecodedThrowable])

    /**
     * In a run that ended, a suite, scope or test that started has no closing event, and no suite above it reported that
     * it aborted.
     */
    case NoClosingEvent

    /**
     * In a run that ended, a nested suite, scope or test has no closing event, and a suite above it reported that it
     * aborted.
     */
    case SuiteAbortedAround

    /** In a run that ended, a suite has no opening or closing event, because its `run` was called directly. */
    case NeverOpened

    /** The run ended without its event stream recording how, as when its process dies. */
    case RunNotEnded

    /**
     * Its parent ended before it did: a run whose module or the consolidation ended first, a module whose consolidation
     * ended first, or a suite, scope or test that started, and has no outcome, in a run that never ended. A suite, scope or
     * test in such a run that did not start is `NotRun`.
     */
    case NotEnded

    /** The run reported that it completed, and its test worker then ended without writing its result. */
    case NoWorkerResult

    /** The run reported that it completed while a suite, scope or test in it is aborted with cause `NoClosingEvent`. */
    case NodeNotClosed

    /** A failure is attached to the root, to the module, or to a run that has no other cause to be aborted or stopped. */
    case FailureAttached

    /** True for the causes that abort a suite, scope or test for having no closing event. */
    def hasNoClosingEvent: Boolean =
      this match {
        case NoClosingEvent | SuiteAbortedAround | NeverOpened => true
        case _                                                 => false
      }
  }

}
