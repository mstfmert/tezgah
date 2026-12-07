package io.github.mstfmert.tezgah.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

@Database(entities = [FeedItemEntity::class, FeedRemoteKey::class], version = 1, exportSchema = true)
@TypeConverters(Converters::class)
abstract class TezgahDatabase : RoomDatabase() {
    abstract fun feedDao(): FeedDao
}

class Converters {
    // Photo paths never contain newlines, so a newline-joined string is enough.
    @TypeConverter
    fun fromList(value: List<String>): String = value.joinToString("\n")

    @TypeConverter
    fun toList(value: String): List<String> = if (value.isEmpty()) emptyList() else value.split("\n")
}
