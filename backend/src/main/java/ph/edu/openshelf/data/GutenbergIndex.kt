package ph.edu.openshelf.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class GutenbergIndex(private val context: Context) {
    // This is immutable catalog metadata, kept separate from the user's Room database.
    private val db by lazy {
        val name = "gutenberg-v1.db"
        val file = File(context.noBackupFilesDir, name)
        if (!file.exists()) {
            val staged = File.createTempFile("gutenberg-", ".db", context.noBackupFilesDir)
            try {
                GZIPInputStream(context.assets.open("$name.pack")).use { input ->
                    staged.outputStream().use { output -> input.copyTo(output) }
                }
                check(staged.renameTo(file)) { "Could not install the Gutenberg catalog" }
            } finally {
                staged.delete()
            }
        }
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY or
            SQLiteDatabase.NO_LOCALIZED_COLLATORS)
    }

    suspend fun search(query: String, mode: SearchMode): List<BookOffer> = withContext(Dispatchers.IO) {
        val words = Regex("[\\p{L}\\p{N}]+").findAll(query).map { it.value.lowercase() }.toList()
        if (words.isEmpty()) return@withContext emptyList()
        val column = if (mode == SearchMode.CATEGORY) "subjects" else "names"
        val expression = words.joinToString(" ") { "\"$it*\"" }
        offers("""SELECT id,title,author,url FROM books JOIN terms ON books.id=terms.docid
            WHERE $column MATCH ? ORDER BY title = ? COLLATE NOCASE DESC, id LIMIT 60""",
            arrayOf(expression, query))
    }

    suspend fun resolve(id: String): List<BookOffer> = withContext(Dispatchers.IO) {
        offers("SELECT id,title,author,url FROM books WHERE id=?", arrayOf(id))
    }

    private fun offers(sql: String, args: Array<String>): List<BookOffer> =
        db.rawQuery(sql, args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(BookOffer("gutendex", cursor.getString(0), cursor.getString(1),
                        cursor.getString(2), "epub", cursor.getString(3),
                        "Project Gutenberg · Public domain in the US"))
                }
            }
        }
}
