package org.scalatest.consolidation.testresults.state

import java.time.Instant

/**
 * How a run reported that it started, as its first `RunStarting` event gives.
 *
 * @param testCount the number of tests the run expected to run
 */
final case class RunStart(at: Instant, testCount: Int, configMap: Map[String, String])
