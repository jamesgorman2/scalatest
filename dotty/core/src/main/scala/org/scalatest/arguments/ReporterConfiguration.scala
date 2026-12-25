package org.scalatest.arguments

import org.scalatest.tools.{
  FilterInfoProvided,
  FilterMarkupProvided,
  FilterScopeClosed,
  FilterScopeOpened,
  FilterScopePending,
  FilterSuiteCompleted,
  FilterSuiteStarting,
  FilterTestIgnored,
  FilterTestPending,
  FilterTestStarting,
  FilterTestSucceeded,
  PresentAllDurations,
  PresentFilePathname,
  PresentFullStackTraces,
  PresentJson,
  PresentReminderWithFullStackTraces,
  PresentReminderWithShortStackTraces,
  PresentReminderWithoutCanceledTests,
  PresentReminderWithoutStackTraces,
  PresentShortStackTraces,
  PresentUnformatted,
  PresentWithoutColor,
  ReporterConfigParam
}

final case class ReporterConfiguration(
  droppedEvents: Set[ReporterConfiguration.DroppedEvent],
  formatting:    ReporterConfiguration.Formatting,
  reminder:      Option[ReporterConfiguration.Reminder]
) {

  /** The parameters the runner's reporter factory reads, giving the same reporter as the characters this was parsed from. */
  def toSet: Set[ReporterConfigParam] = params.toSet

  def characters: String = ReporterConfigParams.characters(params)

  private def params: Seq[ReporterConfigParam] =
    ReporterConfiguration.DroppedEvent.values.toSeq.filter(droppedEvents.contains).map(_.param) ++
      formatting.params ++
      reminder.toSeq.flatMap(_.params)
}

object ReporterConfiguration {

  enum DroppedEvent(val param: ReporterConfigParam) {
    case TestStarting extends DroppedEvent(FilterTestStarting)
    case TestSucceeded extends DroppedEvent(FilterTestSucceeded)
    case TestIgnored extends DroppedEvent(FilterTestIgnored)
    case TestPending extends DroppedEvent(FilterTestPending)
    case SuiteStarting extends DroppedEvent(FilterSuiteStarting)
    case SuiteCompleted extends DroppedEvent(FilterSuiteCompleted)
    case InfoProvided extends DroppedEvent(FilterInfoProvided)
    case ScopeOpened extends DroppedEvent(FilterScopeOpened)
    case ScopeClosed extends DroppedEvent(FilterScopeClosed)
    case ScopePending extends DroppedEvent(FilterScopePending)
    case MarkupProvided extends DroppedEvent(FilterMarkupProvided)
  }

  enum StackTraces {
    case Hidden
    case Short
    case Full
  }

  final case class Formatting(
    inColor:      Boolean,
    allDurations: Boolean,
    stackTraces:  StackTraces,
    unformatted:  Boolean,
    filePathname: Boolean,
    json:         Boolean
  ) {

    private[ReporterConfiguration] def params: Seq[ReporterConfigParam] =
      Seq(
        Option.when(!inColor)(PresentWithoutColor),
        Option.when(allDurations)(PresentAllDurations),
        stackTracesParam,
        Option.when(unformatted)(PresentUnformatted),
        Option.when(filePathname)(PresentFilePathname),
        Option.when(json)(PresentJson)
      ).flatten

    private def stackTracesParam: Option[ReporterConfigParam] =
      stackTraces match {
        case StackTraces.Hidden => None
        case StackTraces.Short => Some(PresentShortStackTraces)
        case StackTraces.Full => Some(PresentFullStackTraces)
      }
  }

  object Formatting {
    val default: Formatting =
      Formatting(inColor = true, allDurations = false, StackTraces.Hidden, unformatted = false, filePathname = false, json = false)
  }

  final case class Reminder(stackTraces: StackTraces, withoutCanceledTests: Boolean) {

    private[ReporterConfiguration] def params: Seq[ReporterConfigParam] =
      stackTracesParam +: Option.when(withoutCanceledTests)(PresentReminderWithoutCanceledTests).toSeq

    private def stackTracesParam: ReporterConfigParam =
      stackTraces match {
        case StackTraces.Hidden => PresentReminderWithoutStackTraces
        case StackTraces.Short => PresentReminderWithShortStackTraces
        case StackTraces.Full => PresentReminderWithFullStackTraces
      }
  }

  val default: ReporterConfiguration = ReporterConfiguration(Set.empty, Formatting.default, None)

  /**
   * Validates `characters` as `ReporterConfigParams.parse` does. F wins over S, and G over T over I. K takes effect
   * only with a reminder, so K alone gives no reminder.
   */
  def from(flag: String, characters: String): Either[ArgumentParseResult, ReporterConfiguration] =
    ReporterConfigParams.parse(flag, characters, Seq.empty).map(params => from(params.toSet))

  private def from(params: Set[ReporterConfigParam]): ReporterConfiguration =
    ReporterConfiguration(
      DroppedEvent.values.toSet.filter(event => params.contains(event.param)),
      Formatting(
        inColor = !params.contains(PresentWithoutColor),
        allDurations = params.contains(PresentAllDurations),
        stackTraces = stackTracesFrom(params, short = PresentShortStackTraces, full = PresentFullStackTraces),
        unformatted = params.contains(PresentUnformatted),
        filePathname = params.contains(PresentFilePathname),
        json = params.contains(PresentJson)
      ),
      reminderFrom(params)
    )

  private def reminderFrom(params: Set[ReporterConfigParam]): Option[Reminder] =
    Option.when(params.exists(reminderParams.contains)) {
      Reminder(
        stackTracesFrom(params, short = PresentReminderWithShortStackTraces, full = PresentReminderWithFullStackTraces),
        withoutCanceledTests = params.contains(PresentReminderWithoutCanceledTests)
      )
    }

  private val reminderParams: Set[ReporterConfigParam] =
    Set(PresentReminderWithoutStackTraces, PresentReminderWithShortStackTraces, PresentReminderWithFullStackTraces)

  private def stackTracesFrom(params: Set[ReporterConfigParam], short: ReporterConfigParam, full: ReporterConfigParam): StackTraces =
    if (params.contains(full))
      StackTraces.Full
    else if (params.contains(short))
      StackTraces.Short
    else
      StackTraces.Hidden
}
