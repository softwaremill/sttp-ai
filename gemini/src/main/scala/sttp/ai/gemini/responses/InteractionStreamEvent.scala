package sttp.ai.gemini.responses

import sttp.ai.gemini.models.{InteractionStatus, Step, StepDelta, Usage}

/** SSE event envelope for streamed interactions.
  *
  * `eventType` is deliberately an open String, not an enum: the API documents `interaction.completed` and `error`, but emits additional
  * incremental event types; unknown types must not fail deserialization. Match on the value and ignore what you don't handle.
  *
  * A stream sends `interaction.created`, `interaction.status_update`, then `step.start`, its `step.delta` events and `step.stop` for each
  * step, then `interaction.completed`. The completed snapshot carries no steps: rebuild them from `step` (on `step.start`) and the
  * `delta`s, both keyed by `index`. The `interaction.created` snapshot has no `status`; it decodes as [[InteractionStatus.InProgress]].
  */
case class InteractionStreamEvent(
    eventType: String,
    eventId: Option[String] = None,
    interaction: Option[InteractionResponse] = None,
    error: Option[StreamError] = None,
    metadata: Option[StreamMetadata] = None,
    index: Option[Int] = None,
    step: Option[Step] = None,
    delta: Option[StepDelta] = None,
    status: Option[InteractionStatus] = None,
    interactionId: Option[String] = None
)

object InteractionStreamEvent {

  /** The Interactions API does not document a terminating sentinel, but OpenAI-style SSE endpoints commonly emit one; adapters skip it
    * defensively so a non-JSON `[DONE]` frame never fails the stream.
    */
  val DoneEvent = "[DONE]"
}

case class StreamError(code: Option[String] = None, message: Option[String] = None)

case class StreamMetadata(totalUsage: Option[Usage] = None)
