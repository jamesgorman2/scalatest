package org.scalatest.mill.modules.dependencies

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState

private[mill] final case class ResolvedDependency(organization: Organization, name: ArtifactName, version: LibraryVersion) {

  override def toString: String = s"${organization.value}:${name.value} at ${version.value}"
}

private[mill] object ResolvedDependency {

  /**
   * The ScalaTest version whose test event logs the plugin reads. Core stands for the whole version, because every style
   * and matcher artifact depends on it, and a module can depend on those without `scalatest` itself.
   */
  val pluginScalaTestVersion: ResolvedDependency =
    ResolvedDependency(Organization("com.edc"), ArtifactName("scalatest-core_3"), LibraryVersion(ConsolidatedTestResultState.scalaTestVersion))
}
