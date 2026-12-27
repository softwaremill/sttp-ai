package sttp.ai.claude.unit.responses

import io.circe.parser.decode
import org.scalatest.EitherValues
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import sttp.ai.claude.json.ClaudeDerivedCodecs._
import sttp.ai.claude.responses.MessageStreamResponse
import sttp.ai.claude.responses.MessageStreamResponse.{MessageDelta, MessageDeltaData, MessageDeltaUsage}

class MessageStreamResponseSpec extends AnyFlatSpec with Matchers with EitherValues {

  "MessageStreamResponse" should "decode the top level usage of a message_delta event" in {
    val json = """{"type":"message_delta","delta":{"stop_reason":"end_turn","stop_sequence":null},"usage":{"output_tokens":15}}"""

    decode[MessageStreamResponse](json).value shouldBe MessageDelta(
      delta = MessageDeltaData(stopReason = Some("end_turn")),
      usage = Some(MessageDeltaUsage(outputTokens = 15))
    )
  }

  it should "decode input and cache token counts of a message_delta event" in {
    val json =
      """{
        |  "type": "message_delta",
        |  "delta": { "stop_reason": "end_turn", "stop_sequence": null },
        |  "usage": {
        |    "input_tokens": 10682,
        |    "cache_creation_input_tokens": 12,
        |    "cache_read_input_tokens": 34,
        |    "output_tokens": 510,
        |    "server_tool_use": { "web_search_requests": 1 }
        |  }
        |}""".stripMargin

    decode[MessageStreamResponse](json).value shouldBe MessageDelta(
      delta = MessageDeltaData(stopReason = Some("end_turn")),
      usage = Some(
        MessageDeltaUsage(
          outputTokens = 510,
          inputTokens = Some(10682),
          cacheCreationInputTokens = Some(12),
          cacheReadInputTokens = Some(34)
        )
      )
    )
  }
}
