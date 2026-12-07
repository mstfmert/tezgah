package io.github.mstfmert.tezgah.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

/** Only a cache: everything in it can be fetched again, so schema changes simply start it over. */
@Database(entities = [FeedItemEntity::class, FeedRemoteKey::class], version = 2, exportSchema = true)
abstract class TezgahDatabase : RoomDatabase() {
    abstract fun feedDao(): FeedDao
}
