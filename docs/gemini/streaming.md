# Streaming

Every effect system supported by sttp-ai exposes the same extension method — `createStreamedInteraction` — added to `GeminiClient`, taking an `InteractionRequest`. It turns on server-sent-event streaming (`stream = true`) and decodes each event into an `InteractionStreamEvent`.

| Effect System | Import | Element type |
|---------------|--------|--------------|
| **fs2** (cats-effect) | `sttp.ai.gemini.streaming.fs2.GeminiFs2Streaming.*` | `Stream[F, InteractionStreamEvent]` |
| **ZIO** | `sttp.ai.gemini.streaming.zio.GeminiZioStreaming.*` | `Stream[Throwable, InteractionStreamEvent]` |
| **Akka Streams** (Scala 2.13 only) | `sttp.ai.gemini.streaming.akka.GeminiAkkaStreaming.*` | `Source[InteractionStreamEvent, Any]` |
| **Pekko Streams** | `sttp.ai.gemini.streaming.pekko.GeminiPekkoStreaming.*` | `Source[InteractionStreamEvent, Any]` |
| **Ox** (Scala 3 only) | `sttp.ai.gemini.streaming.ox.*` | `Flow[Either[Exception, InteractionStreamEvent]]` |

`InteractionStreamEvent.eventType` is deliberately an open `String`, not an enum: the API documents `interaction.completed` and `error`, plus additional incremental event types that may be added over time. Match on the value you care about and ignore the rest — an unrecognized `eventType` must not break your consumer.

```scala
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
```

A stream sends `interaction.created`, `interaction.status_update`, then `step.start`, its `step.delta` events and `step.stop` for each step, then `interaction.completed`. The snapshot in `interaction.completed` has the status and usage, but no steps: to get the steps, start each one from the `step` of its `step.start` event and add the `delta`s of its `step.delta` events, both keyed by `index`. A `StepDelta` is a fragment of model text (`Text`), a thought summary (`ThoughtSummary`), a thought signature (`ThoughtSignature`), a fragment of the function-call arguments JSON (`ArgumentsDelta`: concatenate the fragments of a step and parse them; they replace the `arguments` of the `step.start` step), or `Unknown` for a delta type this client does not know yet.

## Using fs2 (cats-effect)

```scala mdoc:compile-only
//> using dep com.softwaremill.sttp.ai::gemini:@VERSION@
//> using dep com.softwaremill.sttp.ai::fs2:@VERSION@

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import sttp.ai.gemini.GeminiClient
import sttp.ai.gemini.models.StepDelta
import sttp.ai.gemini.requests.InteractionRequest
import sttp.ai.gemini.streaming.fs2.GeminiFs2Streaming.*
import sttp.client4.httpclient.fs2.HttpClientFs2Backend

object FS2StreamingExample:
  def main(args: Array[String]): Unit =
    val client = GeminiClient.fromEnv
    val request = InteractionRequest.simple("gemini-3.6-flash", "Write a haiku about the sea.")

    val program = HttpClientFs2Backend.resource[IO]().use { backend =>
      client
        .createStreamedInteraction[IO](request)
        .send(backend)
        .map(_.body)
        .flatMap {
          case Left(error) => IO.println(s"Error: ${error.getMessage}")
          case Right(stream) =>
            stream
              .evalTap { event =>
                IO.whenA(event.eventType == "step.delta") {
                  event.delta match
                    case Some(StepDelta.Text(text)) => IO.print(text)
                    case _                          => IO.unit
                }
              }
              .compile
              .drain
        }
    }

    program.unsafeRunSync()
```

## Using Ox (Scala 3)

The Ox extension is defined directly on `GeminiClient`, returning a plain `Request` (not a `StreamRequest`, since Ox streams from a blocking `InputStream` rather than a stream capability type) whose body is a `Flow[Either[Exception, InteractionStreamEvent]]` — deserialization failures of individual events surface per-element as a `Left`, instead of failing the whole flow. Any sttp4 backend works, e.g. the plain blocking `DefaultSyncBackend`.

```scala mdoc:compile-only
//> using dep com.softwaremill.sttp.ai::gemini:@VERSION@
//> using dep com.softwaremill.sttp.ai::ox:@VERSION@

import sttp.ai.gemini.GeminiClient
import sttp.ai.gemini.requests.InteractionRequest
import sttp.ai.gemini.streaming.ox.*
import sttp.client4.DefaultSyncBackend

object OxStreamingExample:
  def main(args: Array[String]): Unit =
    val client = GeminiClient.fromEnv
    val request = InteractionRequest.simple("gemini-3.6-flash", "Write a haiku about the sea.")

    val backend = DefaultSyncBackend()
    try
      client.createStreamedInteraction(request).send(backend).body match {
        case Left(error) => println(s"Error: ${error.getMessage}")
        case Right(flow) =>
          flow.runForeach {
            case Right(event) => println(event.eventType)
            case Left(error)  => println(s"Deserialization error: ${error.getMessage}")
          }
      }
    finally backend.close()
```
