package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.events.DecodedThrowable

/**
 * Compare outcomes with pattern matching, not with `==`. A `DecodedThrowable` is equal only to itself, and so is an
 * outcome that contains one.
 */
enum NodeResultState {
  case Succeeded

  case Failed(message: String, throwable: Option[DecodedThrowable], analysis: IndexedSeq[String])

  case Ignored

  case Pending

  case Canceled(message: String, throwable: Option[DecodedThrowable])

  /** The node did not end normally, or has a failure attached. */
  case Aborted(cause: AbortCause)

  case NotRun(reason: NotRunReason)

  /** Only a run has this outcome. */
  case Stopped

  /** Only a module has this outcome. */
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
      case Succeeded | Ignored | Pending | NoTestsMatched | _: NotRun => false
      case _                                                          => true
    }
}

object NodeResultState {

  enum NotRunReason {

    /** The build tool or the run had halted on a failure. */
    case HaltOnFailure

    /**
     * A failure, such as a test worker that died or a suite that aborted, kept the node from starting. A module never has
     * this reason.
     */
    case CouldNotStart

    /** The run stopped before the node started. A module never has this reason. */
    case RunStopped
  }

  enum AbortCause {

    /**
     * An event reported the abort:
     *
     *  - for a suite, its `SuiteAborted` event;
     *  - for a test, the `SuiteAborted` event of the suite that ran it;
     *  - for a run, its `RunAborted` event, or its `RunEnded` event if that is the only event to report the abort.
     *
     * @param message present even if there is a throwable, because output can show both. Empty for a `RunEnded` event,
     *                which does not have a message.
     */
    case Reported(message: Option[String], throwable: Option[DecodedThrowable])

    /** A suite, scope or test ran, but has no closing event. Its run, its module or the consolidation has ended. */
    case Incomplete

    /**
     * A suite, scope or test never ran because its own suite skipped it, not because a failure, a stop or
     * `--halt-on-failure` kept it from starting.
     */
    case NotRun

    /** The run's event stream does not record how the run ended, such as when the run's process dies. */
    case RunNotEnded

    /** A run whose module or consolidation ended first, or a module whose consolidation ended first. */
    case NotEnded

    /** The run reported that it completed, but its test worker ended without writing its result. */
    case NoWorkerResult

    /**
     * The run reported that it completed, but one of its suites, scopes or tests is aborted with the cause `Incomplete`.
     * A suite that was never opened does not count, nor does a node below a suite that reported that it aborted.
     */
    case NodeNotClosed

    /**
     * A failure is attached to the root, to the module, or to a run that has no other reason to be aborted or stopped.
     */
    case FailureAttached
  }

}
