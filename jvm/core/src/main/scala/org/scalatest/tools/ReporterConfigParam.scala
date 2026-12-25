/*
 * Copyright 2001-2013 Artima, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.scalatest.tools


private[scalatest] sealed abstract class ReporterConfigParam(val character: String) extends Product with Serializable

private[scalatest] case object FilterTestStarting extends ReporterConfigParam("N")
private[scalatest] case object FilterTestSucceeded extends ReporterConfigParam("C")
private[scalatest] case object FilterTestIgnored extends ReporterConfigParam("X")
private[scalatest] case object FilterTestPending extends ReporterConfigParam("E")
private[scalatest] case object FilterTestCanceled extends ReporterConfigParam("A")
private[scalatest] case object FilterSuiteStarting extends ReporterConfigParam("H")
private[scalatest] case object FilterSuiteCompleted extends ReporterConfigParam("L")
private[scalatest] case object FilterInfoProvided extends ReporterConfigParam("O")
private[scalatest] case object FilterAlertProvided extends ReporterConfigParam("A")
private[scalatest] case object FilterNoteProvided extends ReporterConfigParam("B")
private[scalatest] case object FilterScopeOpened extends ReporterConfigParam("P")
private[scalatest] case object FilterScopeClosed extends ReporterConfigParam("Q")
private[scalatest] case object FilterScopePending extends ReporterConfigParam("R")
private[scalatest] case object FilterMarkupProvided extends ReporterConfigParam("M")
private[scalatest] case object PresentShortStackTraces extends ReporterConfigParam("S")
private[scalatest] case object PresentFullStackTraces extends ReporterConfigParam("F")
private[scalatest] case object PresentWithoutColor extends ReporterConfigParam("W")
private[scalatest] case object PresentAllDurations extends ReporterConfigParam("D")
private[scalatest] case object PresentUnformatted extends ReporterConfigParam("U")
private[scalatest] case object PresentReminderWithoutStackTraces extends ReporterConfigParam("I")
private[scalatest] case object PresentReminderWithShortStackTraces extends ReporterConfigParam("T")
private[scalatest] case object PresentReminderWithFullStackTraces extends ReporterConfigParam("G")
private[scalatest] case object PresentReminderWithoutCanceledTests extends ReporterConfigParam("K")
private[scalatest] case object PresentFilePathname extends ReporterConfigParam("V")
private[scalatest] case object PresentJson extends ReporterConfigParam("J")
