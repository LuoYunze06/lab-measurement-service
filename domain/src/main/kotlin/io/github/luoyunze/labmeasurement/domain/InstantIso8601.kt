package io.github.luoyunze.labmeasurement.domain

import java.time.Instant
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * JSON carries instants as ISO-8601 strings, the domain carries `Instant`.
 *
 * Neither side gives in here: a `String` in the domain would let an unparsed timestamp travel until
 * something compares it, and a number in JSON would break the contract, which shows every timestamp as
 * text. `Instant.toString()` is ISO-8601 in UTC, which is exactly what §1 promises — "always answers in
 * UTC with a Z suffix" — so the serializer is a formatter, not a policy.
 *
 * Parsing is strict: `Instant.parse` accepts the forms the contract names and rejects the rest. Anything
 * else is a request that does not parse, which §1 answers with 400.
 */
object InstantIso8601 : KSerializer<Instant> {

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("InstantISO8601", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Instant) {
        encoder.encodeString(value.toString())
    }

    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}

/**
 * The same thing for `Instant?`.
 *
 * A dedicated serializer rather than `InstantIso8601.nullable` at each use site, because the annotation
 * has to name one concrete class and every nullable timestamp in the contract means "caller omitted it",
 * not "null is a value". Encoding stays a string; only the absence is spelled `null`.
 */
object MaybeInstantIso8601 : KSerializer<Instant?> {

    override val descriptor: SerialDescriptor = InstantIso8601.descriptor

    override fun serialize(encoder: Encoder, value: Instant?) {
        if (value == null) {
            encoder.encodeNull()
        } else {
            InstantIso8601.serialize(encoder, value)
        }
    }

    override fun deserialize(decoder: Decoder): Instant? =
        if (decoder.decodeNotNullMark()) InstantIso8601.deserialize(decoder) else decoder.decodeNull()
}
