package transitglance.live

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.InputStream

@Serializable
internal data class TripUpdate(
    @SerialName("trip_id") val tripId: String? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("agency_id") val agencyId: String? = null,
    @SerialName("stop_times") val stopTimes: List<StopTimeUpdate> = emptyList(),
)

@Serializable
internal data class StopTimeUpdate(
    @SerialName("stop_sequence") val stopSequence: Int? = null,
    val arrival: String? = null,
    val departure: String? = null,
)

/**
 * Читает фид по одному рейсу: в нём вся Польша (десятки МБ), целиком в памяти телефона он не поместится (ADR 0009).
 * Каждый рейс отдаётся в [onTrip] и забывается.
 */
internal class LiveFeedReader(private val onTrip: (TripUpdate) -> Unit) {
    @OptIn(ExperimentalSerializationApi::class)
    fun read(input: InputStream) = json.decodeFromStream(Feed(), input)

    private inner class Feed : DeserializationStrategy<Unit> {
        private val trips = Trips()
        override val descriptor: SerialDescriptor = buildClassSerialDescriptor("LiveFeed") {
            element("trip_updates", trips.descriptor, isOptional = true)
        }

        override fun deserialize(decoder: Decoder) = decoder.forEachElement(descriptor) { composite, index ->
            composite.decodeSerializableElement(descriptor, index, trips)
        }
    }

    private inner class Trips : DeserializationStrategy<Unit> {
        private val trip = TripUpdate.serializer()
        override val descriptor: SerialDescriptor = ListSerializer(trip).descriptor

        override fun deserialize(decoder: Decoder) = decoder.forEachElement(descriptor) { composite, index ->
            onTrip(composite.decodeSerializableElement(descriptor, index, trip))
        }
    }

    private fun Decoder.forEachElement(descriptor: SerialDescriptor, action: (CompositeDecoder, Int) -> Unit) {
        val composite = beginStructure(descriptor)
        while (true) {
            val index = composite.decodeElementIndex(descriptor)
            if (index == CompositeDecoder.DECODE_DONE) break
            action(composite, index)
        }
        composite.endStructure(descriptor)
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
