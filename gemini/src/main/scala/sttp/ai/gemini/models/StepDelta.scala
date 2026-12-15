package sttp.ai.gemini.models

import io.circe.Json

/** An incremental fragment of a step in a streamed interaction, carried by `step.delta` events. Discriminated on the wire by a `type`
  * field.
  */
sealed trait StepDelta

object StepDelta {

  /** A fragment of the text of a `model_output` step. */
  case class Text(text: String) extends StepDelta

  /** A thought summary of a `thought` step; non-streamed, it is an item of [[Step.Thought.summary]]. */
  case class ThoughtSummary(content: Content) extends StepDelta

  /** A signature fragment of a `thought` step. */
  case class ThoughtSignature(signature: String) extends StepDelta

  /** A fragment of the JSON arguments of a `function_call` step; the fragments of a step concatenate to the arguments document. */
  case class ArgumentsDelta(arguments: String) extends StepDelta

  /** Fallback for delta types this client does not know yet; carries the raw JSON so a new delta type never fails the stream. */
  case class Unknown(raw: Json) extends StepDelta
}
