package org.scalatest.consolidation.testresults.state

import org.scalatest.events.{ DecodedThrowable, Location, TestEvent }

import java.time.Instant

enum MessageKind(val word: String) {
  case Info extends MessageKind("info")
  case Note extends MessageKind("note")
  case Alert extends MessageKind("alert")
  case Markup extends MessageKind("markup")
}

final case class Message(
  kind:       MessageKind,
  text:       String,
  at:         Instant,
  location:   Option[Location],
  throwable:  Option[DecodedThrowable],
  threadName: String
)

object Message {

  private[state] def of(event: TestEvent.Message): Message =
    event match {
      case info: TestEvent.InfoMessage   => from(MessageKind.Info, info.message, info.throwable, info)
      case note: TestEvent.Note          => from(MessageKind.Note, note.message, note.throwable, note)
      case alert: TestEvent.AlertMessage => from(MessageKind.Alert, alert.message, alert.throwable, alert)
      case markup: TestEvent.Markup      => from(MessageKind.Markup, markup.text, None, markup)
    }

  private def from(kind: MessageKind, text: String, throwable: Option[DecodedThrowable], event: TestEvent): Message =
    Message(kind, text, Instant.ofEpochMilli(event.timeStamp), event.location, throwable, event.threadName)
}

/**
 * @param childrenBefore how many of the node's children come before the message
 */
final case class ExecutionMessage(message: Message, childrenBefore: Int)
