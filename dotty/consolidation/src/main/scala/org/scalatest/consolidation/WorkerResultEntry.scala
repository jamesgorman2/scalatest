package org.scalatest.consolidation

import org.scalatest.events.TestClassName

/**
 * One entry of a worker's result: a test that reported an outcome or a suite that aborted.
 *
 * @param testClass the test class that Mill gave the worker, even if the entry is for a nested suite, a wrapper suite
 *                  or one of their tests
 * @param text      Mill's text for the test or suite. For a test of the top-level suite, it is the test name. For a test
 *                  of a nested suite, it is the nested suite's suite ID, a full stop and the test name. The text does
 *                  not say which form it has.
 */
final case class WorkerResultEntry(testClass: TestClassName, text: String)
