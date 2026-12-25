/*
 * Copyright 2001-2015 Artima, Inc.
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

import org.scalatest.{Resources, Tracker}
import org.scalatest.events.Summary
import sbt.testing.{Framework => BaseFramework, Event => SbtEvent, Status => SbtStatus, _}
import org.scalatest.prop.Seed

import scala.compat.Platform

class SlaveRunner(theArgs: Array[String], theRemoteArgs: Array[String], testClassLoader: ClassLoader, notifyServer: String => Unit) extends Runner {

  val sbtNoFormat = false   // System property not supported in scala-js
  private val arguments: JsNativeRunArguments = JsNativeRunArguments.parse(args)

  val reporterArgs: List[String] = arguments.reporterArgs
  val suiteArgs: List[String] = arguments.suiteArgs
  val tagsToIncludeArgs: List[String] = arguments.tagsToIncludeArgs
  val tagsToExcludeArgs: List[String] = arguments.tagsToExcludeArgs
  val membersOnlyArgs: List[String] = arguments.membersOnlyArgs
  val wildcardArgs: List[String] = arguments.wildcardArgs
  val seedArgs: List[String] = arguments.seedArgs

  val presentAllDurations: Boolean = arguments.presentAllDurations
  val presentInColor: Boolean = arguments.presentInColor && !sbtNoFormat
  val presentShortStackTraces: Boolean = arguments.presentShortStackTraces
  val presentFullStackTraces: Boolean = arguments.presentFullStackTraces
  val presentUnformatted: Boolean = arguments.presentUnformatted
  val presentReminder: Boolean = arguments.presentReminder
  val presentReminderWithShortStackTraces: Boolean = arguments.presentReminderWithShortStackTraces
  val presentReminderWithFullStackTraces: Boolean = arguments.presentReminderWithFullStackTraces
  val presentReminderWithoutCanceledTests: Boolean = arguments.presentReminderWithoutCanceledTests
  val presentFilePathname: Boolean = arguments.presentFilePathname
  val presentJson: Boolean = arguments.presentJson
  val configSet: Set[ReporterConfigParam] = arguments.configSet

  arguments.seed.foreach(seed => Seed.configuredRef.getAndSet(Some(seed)))

  val tagsToInclude: Set[String] = arguments.tagsToInclude
  val tagsToExclude: Set[String] = arguments.tagsToExclude
  val membersOnly: List[String] = arguments.membersOnly
  val wildcard: List[String] = arguments.wildcard

  val autoSelectors: List[Selector] = arguments.selectors

  val tracker = new Tracker

  def done(): String = ""

  def remoteArgs(): Array[String] = {
    theRemoteArgs
  }

  def args: Array[String] = {
    theArgs
  }

  def tasks(taskDefs: Array[TaskDef]): Array[Task] = {

    def filterWildcard(paths: List[String], taskDefs: Array[TaskDef]): Array[TaskDef] =
      taskDefs.filter(td => paths.exists(td.fullyQualifiedName().startsWith(_)))

    def filterMembersOnly(paths: List[String], taskDefs: Array[TaskDef]): Array[TaskDef] =
      taskDefs.filter { td =>
        paths.exists(path => td.fullyQualifiedName().startsWith(path) && td.fullyQualifiedName().substring(path.length).lastIndexOf('.') <= 0)
      }

    def createTask(t: TaskDef): Task =
      new TaskRunner(t, testClassLoader, tracker, tagsToInclude, tagsToExclude, t.selectors() ++ autoSelectors, t.explicitlySpecified(), presentAllDurations, presentInColor, presentShortStackTraces, presentFullStackTraces, presentUnformatted, presentReminder,
        presentReminderWithShortStackTraces, presentReminderWithFullStackTraces, presentReminderWithoutCanceledTests, presentFilePathname, presentJson, Some(notifyServer))

    (if (wildcard.isEmpty && membersOnly.isEmpty) taskDefs else (filterWildcard(wildcard, taskDefs) ++ filterMembersOnly(membersOnly, taskDefs)).distinct).map(createTask)
  }

  def receiveMessage(msg: String): Option[String] =
    None

  def serializeTask(task: Task, serializer: (TaskDef) => String): String =
    serializer(task.taskDef())

  def deserializeTask(task: String, deserializer: (String) => TaskDef): Task = {
    val taskDef = deserializer(task)
    new TaskRunner(taskDef, testClassLoader, tracker, tagsToInclude, tagsToExclude, taskDef.selectors() ++ autoSelectors, taskDef.explicitlySpecified(), presentAllDurations, presentInColor, presentShortStackTraces, presentFullStackTraces, presentUnformatted, presentReminder,
      presentReminderWithShortStackTraces, presentReminderWithFullStackTraces, presentReminderWithoutCanceledTests, presentFilePathname, presentJson, Some(notifyServer))
  }

}