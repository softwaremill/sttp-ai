package sttp.ai.gemini.models

import io.circe.Json

/** A single execution step of an interaction — both in request `input` (conversation replay) and response `steps`. Discriminated on the
  * wire by a `type` field (`user_input`, `model_output`, `function_call`, `function_result`).
  */
sealed trait Step

object Step {
  case class UserInput(content: List[Content]) extends Step
  case class ModelOutput(content: List[Content] = List.empty) extends Step
  case class FunctionCall(id: String, name: String, arguments: Json = Json.obj()) extends Step
  case class FunctionResult(callId: String, name: String, result: Json) extends Step

  /** A model reasoning step. `signature` is an opaque server token. The API sends the thought summaries in `summary`; `content` is kept for
    * source compatibility.
    */
  case class Thought(signature: Option[String] = None, content: Option[List[Content]] = None, summary: Option[List[Content]] = None)
      extends Step

  /** Fallback for step types this client does not know yet; carries the raw JSON so decoding a response never fails on a new step type. */
  case class Unknown(raw: io.circe.Json) extends Step

  def userText(text: String): Step = UserInput(List(Content.Text(text)))
}
