package sttp.ai.gemini.json

import io.circe.{Codec, Decoder, Encoder, Json, JsonObject}
import io.circe.derivation.ConfiguredCodec
import io.circe.syntax._
import sttp.ai.gemini.models._
import sttp.ai.gemini.requests.InteractionRequest
import sttp.ai.gemini.responses._
import sttp.ai.core.json.CirceConfiguration.jsonConfiguration
import GeminiManualCodecs._

object GeminiDerivedCodecs {

  implicit val usageCodec: Codec[Usage] = ConfiguredCodec.derived
  implicit val generationConfigCodec: Codec[GenerationConfig] = ConfiguredCodec.derived
  implicit val safetySettingCodec: Codec[SafetySetting] = ConfiguredCodec.derived

  // NOTE: keep this block in lockstep with its scala-2/scala-3 sibling file. The wrappers are duplicated here (not shared) deliberately:
  // GeminiManualCodecs must never reference this object, so class initialization is strictly one-way (this object -> manual codecs),
  // preventing the mutual <clinit> deadlock fixed for OpenAI in commit 55da3fc.

  private val KnownContentTypes = Set("text", "image", "audio", "video", "document")

  private val contentBaseCodec: Codec[Content] = ConfiguredCodec.derived
  implicit val contentCodec: Codec[Content] = Codec.from(
    Decoder.instance { c =>
      c.get[Option[Json]]("type").map(_.flatMap(_.asString)).flatMap {
        case Some(t) if KnownContentTypes.contains(t) => contentBaseCodec(c)
        case _                                        => Right(Content.Unknown(c.value))
      }
    },
    Encoder.instance {
      case Content.Unknown(raw) => raw
      case other                => contentBaseCodec(other)
    }
  )

  private val KnownStepTypes = Set("user_input", "model_output", "function_call", "function_result", "thought")

  private val stepBaseCodec: Codec[Step] = ConfiguredCodec.derived
  implicit val stepCodec: Codec[Step] = Codec.from(
    Decoder.instance { c =>
      c.get[Option[Json]]("type").map(_.flatMap(_.asString)).flatMap {
        case Some(t) if KnownStepTypes.contains(t) => stepBaseCodec(c) // real field-level failures propagate loudly
        case _                                     => Right(Step.Unknown(c.value))
      }
    },
    Encoder.instance {
      case Step.Unknown(raw) => raw
      case other             => stepBaseCodec(other)
    }
  )

  private val KnownStepDeltaTypes = Set("text", "thought_summary", "thought_signature", "arguments_delta")

  private val stepDeltaBaseCodec: Codec[StepDelta] = ConfiguredCodec.derived
  implicit val stepDeltaCodec: Codec[StepDelta] = Codec.from(
    Decoder.instance { c =>
      c.get[Option[Json]]("type").map(_.flatMap(_.asString)).flatMap {
        case Some(t) if KnownStepDeltaTypes.contains(t) => stepDeltaBaseCodec(c)
        case _                                          => Right(StepDelta.Unknown(c.value))
      }
    },
    Encoder.instance {
      case StepDelta.Unknown(raw) => raw
      case other                  => stepDeltaBaseCodec(other)
    }
  )

  implicit val interactionInputCodec: Codec[InteractionInput] = Codec.from(
    Decoder.instance { c =>
      c.value.asString match {
        case Some(text) => Right(InteractionInput.TextInput(text))
        case None       => c.as[List[Step]].map(InteractionInput.StepsInput.apply)
      }
    },
    Encoder.instance {
      case InteractionInput.TextInput(text)   => Json.fromString(text)
      case InteractionInput.StepsInput(steps) => Json.fromValues(steps.map(_.asJson(using stepCodec)))
    }
  )

  implicit val interactionRequestCodec: Codec[InteractionRequest] = ConfiguredCodec.derived

  implicit val interactionResponseCodec: Codec[InteractionResponse] = ConfiguredCodec.derived
  implicit val errorResponseCodec: Codec[ErrorResponse] = ConfiguredCodec.derived
  implicit val streamErrorCodec: Codec[StreamError] = ConfiguredCodec.derived
  implicit val streamMetadataCodec: Codec[StreamMetadata] = ConfiguredCodec.derived

  private val interactionStreamEventBaseCodec: Codec[InteractionStreamEvent] = ConfiguredCodec.derived

  private def withInProgressStatus(event: JsonObject): JsonObject =
    event("interaction").flatMap(_.asObject) match {
      case Some(interaction) if !interaction.contains("status") =>
        event.add("interaction", Json.fromJsonObject(interaction.add("status", Json.fromString(InteractionStatus.InProgress.value))))
      case _ => event
    }

  /** The `interaction.created` snapshot has no `status`; filling it here, for that event only, keeps `InteractionResponse.status` required
    * everywhere else.
    */
  implicit val interactionStreamEventCodec: Codec[InteractionStreamEvent] = Codec.from(
    interactionStreamEventBaseCodec.prepare { c =>
      if (c.get[String]("event_type").contains("interaction.created")) c.withFocus(_.mapObject(withInProgressStatus)) else c
    },
    interactionStreamEventBaseCodec
  )
}
