package sttp.ai.gemini.unit.responses

import io.circe.parser.decode
import org.scalatest.{EitherValues, OptionValues}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import sttp.ai.gemini.json.GeminiDerivedCodecs._
import sttp.ai.gemini.models.{Content, InteractionStatus, Step, StepDelta}
import sttp.ai.gemini.responses.InteractionStreamEvent

class InteractionStreamEventSpec extends AnyFlatSpec with Matchers with EitherValues with OptionValues {

  "InteractionStreamEvent" should "decode a completed event with an interaction snapshot" in {
    val event = decode[InteractionStreamEvent](
      """{"event_type":"interaction.completed","event_id":"ev_1",
        |"interaction":{"id":"int_1","status":"completed","steps":[{"type":"model_output","content":[{"type":"text","text":"hi"}]}]}}""".stripMargin
    ).value

    event.eventType shouldBe "interaction.completed"
    event.interaction.flatMap(_.id) shouldBe Some("int_1")
  }

  it should "decode an error event" in {
    val event = decode[InteractionStreamEvent](
      """{"event_type":"error","error":{"code":"internal","message":"boom"}}"""
    ).value

    event.eventType shouldBe "error"
    event.error.flatMap(_.message) shouldBe Some("boom")
  }

  it should "decode an unknown event type without failing (open envelope)" in {
    val event = decode[InteractionStreamEvent]("""{"event_type":"interaction.step.delta","event_id":"ev_2"}""").value
    event.eventType shouldBe "interaction.step.delta"
    event.interaction shouldBe None
  }

  // The frames below are taken from live streams of the Interactions API, with shortened ids and signatures, except the unknown delta type, which is invented.

  it should "decode an interaction.created event whose snapshot has no status" in {
    val event = decode[InteractionStreamEvent](
      """{"interaction":{"id":"v1_abc","object":"interaction","model":"gemini-3.8-flash"},"event_type":"interaction.created"}"""
    ).value

    event.eventType shouldBe "interaction.created"
    event.interaction.map(_.status) shouldBe Some(InteractionStatus.InProgress)
    event.interaction.flatMap(_.id) shouldBe Some("v1_abc")
  }

  it should "decode an interaction.status_update event" in {
    val event = decode[InteractionStreamEvent](
      """{"interaction_id":"v1_abc","status":"in_progress","event_type":"interaction.status_update"}"""
    ).value

    event.status shouldBe Some(InteractionStatus.InProgress)
    event.interactionId shouldBe Some("v1_abc")
  }

  it should "decode the step of a step.start event, before its content arrives" in {
    def startedStep(json: String): Option[Step] = decode[InteractionStreamEvent](json).value.step

    startedStep("""{"index":0,"step":{"type":"thought"},"event_type":"step.start"}""") shouldBe Some(Step.Thought())
    startedStep("""{"index":1,"step":{"type":"model_output"},"event_type":"step.start"}""") shouldBe Some(Step.ModelOutput())
    startedStep(
      """{"index":2,"step":{"id":"call_1","type":"function_call","name":"get_weather","arguments":{}},"event_type":"step.start"}"""
    ) shouldBe Some(Step.FunctionCall("call_1", "get_weather"))
  }

  it should "decode the index and the delta of step.delta events" in {
    def delta(json: String): (Option[Int], StepDelta) = {
      val event = decode[InteractionStreamEvent](json).value
      (event.index, event.delta.value)
    }

    val (index, text) = delta("""{"index":1,"delta":{"text":"The ball costs 0.05.","type":"text"},"event_type":"step.delta"}""")
    index shouldBe Some(1)
    text shouldBe StepDelta.Text("The ball costs 0.05.")
    delta(
      """{"index":0,"delta":{"content":{"text":"**Solving the bat problem**","type":"text"},"type":"thought_summary"},"event_type":"step.delta"}"""
    )._2 shouldBe StepDelta.ThoughtSummary(Content.Text("**Solving the bat problem**"))
    delta("""{"index":0,"delta":{"signature":"EqwBCqkBAVjVB3vf","type":"thought_signature"},"event_type":"step.delta"}""")._2 shouldBe
      StepDelta.ThoughtSignature("EqwBCqkBAVjVB3vf")
    delta("""{"index":2,"delta":{"arguments":"{\"city\":\"Lisbon\"}","type":"arguments_delta"},"event_type":"step.delta"}""")._2 shouldBe
      StepDelta.ArgumentsDelta("""{"city":"Lisbon"}""")
  }

  it should "decode an unknown delta type without failing" in {
    val event = decode[InteractionStreamEvent]("""{"index":0,"delta":{"type":"image","data":"AAAA"},"event_type":"step.delta"}""").value

    event.delta shouldBe Some(StepDelta.Unknown(io.circe.parser.parse("""{"type":"image","data":"AAAA"}""").value))
  }

  it should "decode an interaction.completed event that carries usage but no steps" in {
    val event = decode[InteractionStreamEvent](
      """{"interaction":{"id":"v1_abc","status":"requires_action","usage":{"total_tokens":327,"total_input_tokens":80,"total_output_tokens":45,"total_thought_tokens":202},"created":"2026-12-15T09:29:44Z","updated":"2026-12-15T09:29:44Z","service_tier":"standard","object":"interaction","model":"gemini-3.8-flash"},"event_type":"interaction.completed"}"""
    ).value

    event.interaction.map(_.status) shouldBe Some(InteractionStatus.RequiresAction)
    event.interaction.map(_.steps) shouldBe Some(Nil)
    event.interaction.flatMap(_.usage).flatMap(_.totalTokens) shouldBe Some(327L)
  }

  it should "fail to decode an event other than interaction.created whose snapshot has no status" in {
    decode[InteractionStreamEvent](
      """{"interaction":{"id":"v1_abc","object":"interaction","model":"gemini-3.8-flash"},"event_type":"interaction.completed"}"""
    ).isLeft shouldBe true
  }
}
