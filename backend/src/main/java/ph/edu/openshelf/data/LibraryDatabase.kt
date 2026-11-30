package ph.edu.openshelf.data

import androidx.room.*

@Entity(tableName = "downloads")
data class DownloadRecord(
    @PrimaryKey val key: String,
    val systemId: Long,
    val title: String,
    val format: String,
    val path: String,
    val status: String,
    val receivedBytes: Long = 0,
    val totalBytes: Long? = null,
    val error: String? = null
)

@Entity(tableName = "progress")
data class ReadingProgress(@PrimaryKey val bookKey: String, val locator: String)

@Entity(tableName = "bookmarks", indices = [Index("bookKey"), Index(value = ["bookKey","locator"], unique = true)])
data class Bookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookKey: String,
    val locator: String,
    val label: String
)

@Entity(tableName = "collections")
data class ReadingCollection(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, @ColumnInfo(defaultValue = "''") val description: String = "")

@Entity(
    tableName = "collection_items",
    primaryKeys = ["collectionId", "source", "editionId"],
    foreignKeys = [ForeignKey(entity = ReadingCollection::class,
        parentColumns = ["id"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE)]
)
data class CollectionItem(val collectionId: Long, val source: String, val editionId: String, val format: String? = null)

@Entity(tableName = "search_cache")
data class CachedSearch(@PrimaryKey val key: String, val payload: String, val savedAt: Long)

@Entity(tableName = "offers")
data class StoredOffer(@PrimaryKey val key: String, val payload: String)

@Dao
interface LibraryDao {
    @Upsert suspend fun storeOffers(rows: List<StoredOffer>)
    @Query("SELECT * FROM offers") suspend fun offers(): List<StoredOffer>
    @Query("SELECT * FROM offers WHERE `key`=:key") suspend fun offer(key: String): StoredOffer?
    @Query("DELETE FROM collections") suspend fun clearCollections()
    @Query("SELECT `key` FROM search_cache ORDER BY savedAt DESC LIMIT 10") suspend fun recent(): List<String>

    @Transaction
    suspend fun replaceCollections(rows: List<ReadingCollection>, items: List<CollectionItem>) {
        clearCollections()
        rows.forEach { createCollection(it) }
        items.forEach { addToCollection(it) }
    }

    @Upsert suspend fun saveDownload(record: DownloadRecord)
    @Query("SELECT * FROM downloads WHERE `key` = :key") suspend fun download(key: String): DownloadRecord?
    @Query("SELECT * FROM downloads ORDER BY title") suspend fun downloads(): List<DownloadRecord>
    @Query("DELETE FROM downloads WHERE `key` = :key") suspend fun deleteDownload(key: String)

    @Upsert suspend fun saveProgress(progress: ReadingProgress)
    @Query("SELECT * FROM progress WHERE bookKey = :key") suspend fun progress(key: String): ReadingProgress?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addBookmark(bookmark: Bookmark): Long
    @Query("SELECT * FROM bookmarks WHERE bookKey = :key ORDER BY id") suspend fun bookmarks(key: String): List<Bookmark>
    @Query("DELETE FROM bookmarks WHERE id = :id") suspend fun deleteBookmark(id: Long)
    @Query("UPDATE bookmarks SET label = :label WHERE id = :id") suspend fun renameBookmark(id: Long, label: String)

    @Insert suspend fun createCollection(collection: ReadingCollection): Long
    @Update suspend fun renameCollection(collection: ReadingCollection)
    @Query("SELECT * FROM collections ORDER BY name") suspend fun collections(): List<ReadingCollection>
    @Query("DELETE FROM collections WHERE id = :id") suspend fun deleteCollection(id: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addToCollection(item: CollectionItem)
    @Delete suspend fun removeFromCollection(item: CollectionItem)
    @Query("SELECT * FROM collection_items WHERE collectionId = :id ORDER BY source, editionId")
    suspend fun collectionItems(id: Long): List<CollectionItem>

    @Upsert suspend fun cache(search: CachedSearch)
    @Query("SELECT * FROM search_cache WHERE `key` = :key") suspend fun cachedSearch(key: String): CachedSearch?
    @Query("DELETE FROM search_cache WHERE `key` NOT IN (SELECT `key` FROM search_cache ORDER BY savedAt DESC LIMIT 30)")
    suspend fun pruneSearches()
}

@Database(
    entities = [DownloadRecord::class, ReadingProgress::class, Bookmark::class,
        ReadingCollection::class, CollectionItem::class, CachedSearch::class, StoredOffer::class],
    version = 2,
    exportSchema = false
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
}
