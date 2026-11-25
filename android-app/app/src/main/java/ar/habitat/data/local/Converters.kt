package ar.habitat.data.local

import androidx.room.TypeConverter
import ar.habitat.model.Property
import ar.habitat.model.RoomResult
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/** Room guarda tipos simples: listas, mapas y la copia de la propiedad se guardan como JSON en una columna TEXT. */
class Converters {
    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val strings = moshi.adapter<List<String>>(Types.newParameterizedType(List::class.java, String::class.java))
    private val rooms = moshi.adapter<Map<String, RoomResult>>(
        Types.newParameterizedType(Map::class.java, String::class.java, RoomResult::class.java),
    )
    private val property = moshi.adapter(Property::class.java)

    @TypeConverter fun fromStrings(value: List<String>): String = strings.toJson(value)
    @TypeConverter fun toStrings(value: String): List<String> = strings.fromJson(value).orEmpty()

    @TypeConverter fun fromRooms(value: Map<String, RoomResult>): String = rooms.toJson(value)
    @TypeConverter fun toRooms(value: String): Map<String, RoomResult> = rooms.fromJson(value).orEmpty()

    @TypeConverter fun fromProperty(value: Property): String = property.toJson(value)
    @TypeConverter fun toProperty(value: String): Property = property.fromJson(value)!!
}
