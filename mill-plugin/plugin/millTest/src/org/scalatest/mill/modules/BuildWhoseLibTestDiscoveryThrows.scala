package org.scalatest.mill.modules

import mill.api.Discover
import mill.util.TokenReaders.*
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleModule

private final class BuildWhoseLibTestDiscoveryThrows(workspace: os.Path) extends SampleBuild(workspace) {

  object lib extends SampleModule {
    object test extends SampleTests {
      override def discoveryFailure: Option[String] = Some("discovery broke")
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}
