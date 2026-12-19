package dev.folio.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

internal fun String.platformName() = if (trim().equals("Microsoft Windows", ignoreCase = true)) "PC" else trim()

enum class Kind { GAME, MOVIE, BOOK, CUSTOM }

enum class CategoryIcon(val label: String) {
    GAMEPAD("Gamepad"), FILM("Film"), BOOK("Book"), DISC("Disc"),
    STACK("Disc stack"), TILES("Tiles"), WAVE("Wave"), ORBIT("Orbit"), PRISM("Prism"), STEPS("Steps"), CROSS("Cross")
}

// Built-in IDs also identify the media type.
@Entity
data class Category(
    @PrimaryKey val id: String,
    val label: String,
    val icon: CategoryIcon,
    val createdAt: Long = 0,
    @ColumnInfo(defaultValue = "0") val position: Long = createdAt
) {
    @get:Ignore val kind: Kind get() = if (id.startsWith("user/")) Kind.CUSTOM else Kind.valueOf(id)

    companion object {
        val defaults = listOf(
            Category(Kind.GAME.name, "Games", CategoryIcon.GAMEPAD),
            Category(Kind.MOVIE.name, "Movies", CategoryIcon.FILM),
            Category(Kind.BOOK.name, "Books", CategoryIcon.BOOK)
        )
        const val MAX_LENGTH = 48
        fun custom(name: String, icon: CategoryIcon, time: Long = System.currentTimeMillis()): Category {
            val label = name.trim()
            require(label.length in 1..MAX_LENGTH && label.none { it.isISOControl() })
            defaults.find { it.label.equals(label, ignoreCase = true) }?.let { return it.copy(icon = icon, createdAt = time, position = time) }
            return Category("user/" + label.lowercase(), label, icon, time)
        }
    }
}

enum class Stage(val label: String) {
    PLANNED("Planned"), ACTIVE("In process"), DONE("Completed"), PAUSED("Paused"), DROPPED("Dropped")
}

data class Position(val id: Long, val shelfPosition: Long)

@Entity
data class Entry(
    @PrimaryKey val id: Long,
    val title: String,
    val kind: Kind,
    val year: Int,
    val stage: Stage,
    val rating: Int? = null,
    val favorite: Boolean = false,
    val platform: String? = null,
    val minutes: Int? = null,
    val author: String? = null,
    val coverPath: String? = null,
    @ColumnInfo(defaultValue = "''") val description: String = "",
    val catalogId: String? = null,
    val creator: String? = null,
    val genres: String? = null,
    @ColumnInfo(defaultValue = "''") val categoryId: String = kind.name,
    @ColumnInfo(defaultValue = "0") val shelfPosition: Long = id,
    val drawingPath: String? = null,
    val finishedOn: String? = null,
    val history: String? = null
) {
    internal fun validate() {
        require(id > 0 && title.isNotBlank() && title.length <= 1024)
        require(shelfPosition >= 0)
        require(categoryId.startsWith("user/") || Category.defaults.any { it.id == categoryId })
        history?.let { decodeNotes(it) }
        finishedOn?.let { require(it.length == 10 && java.time.LocalDate.parse(it).year in 1..9999) }
        require(year in 0..9999 && (rating == null || rating in 1..10))
        require(minutes == null || (kind == Kind.MOVIE && minutes in 1..999999))
        require(platform == null || (kind == Kind.GAME && platform.length <= 1024))
        require(author == null || (kind == Kind.BOOK && author.length <= 1024))
        require(description.length <= 20_000)
        require(catalogId == null || catalogId.matches(Regex("Q[0-9]+|tt[0-9]+|steam:[0-9]+|gog:[0-9]+|kp:[0-9]+|apple:[0-9]+|maze:[0-9]+|gb:[A-Za-z0-9_-]+|litres:[0-9]+|/works/OL[0-9]+W")))
        require((creator?.length ?: 0) <= 1024 && (genres?.length ?: 0) <= 1024)
    }
}

// An empty library can also mean the user intentionally removed every title.
@Entity
data class SeedMarker(@PrimaryKey val id: Int = 1)

@Dao
interface LibraryDao {
    @Query("UPDATE Entry SET platform = 'PC' WHERE trim(platform) = 'Microsoft Windows' COLLATE NOCASE")
    suspend fun normalizePlatforms()

    @Query("SELECT * FROM Entry ORDER BY shelfPosition, id")
    fun observe(): Flow<List<Entry>>

    @Query("SELECT * FROM Entry ORDER BY shelfPosition, id")
    suspend fun snapshot(): List<Entry>

    @Query("SELECT * FROM Category ORDER BY position, id")
    fun observeCategories(): Flow<List<Category>>

    @Query("SELECT * FROM Category ORDER BY position, id")
    suspend fun categories(): List<Category>

    @Query("DELETE FROM Entry WHERE categoryId = :id")
    suspend fun clearCategory(id: String)

    @Query("DELETE FROM Category WHERE id = :id")
    suspend fun deleteCategory(id: String)

    @Insert
    suspend fun insertCategory(category: Category)

    @Upsert
    suspend fun mergeCategories(categories: List<Category>)

    @Query("SELECT id, shelfPosition FROM Entry WHERE categoryId = :category ORDER BY shelfPosition, id")
    suspend fun positions(category: String): List<Position>

    @Update(entity = Entry::class)
    suspend fun move(positions: List<Position>)

    @Query("SELECT EXISTS(SELECT 1 FROM SeedMarker)")
    suspend fun seeded(): Boolean

    @Insert
    suspend fun markSeeded(marker: SeedMarker)

    @Query("SELECT * FROM Entry WHERE id = :id")
    suspend fun find(id: Long): Entry?

    @Update
    suspend fun update(entry: Entry): Int

    @Insert
    suspend fun insert(entry: Entry)

    @Upsert
    suspend fun merge(entries: List<Entry>)

    @Query("UPDATE Entry SET favorite = NOT favorite WHERE id = :id")
    suspend fun toggle(id: Long)

    @Query("UPDATE Entry SET rating = :rating WHERE id = :id")
    suspend fun rate(id: Long, rating: Int?): Int

    @Query("UPDATE Entry SET stage = :stage WHERE id = :id")
    suspend fun updateStage(id: Long, stage: Stage): Int

    @Query("UPDATE Entry SET description = :text WHERE id = :id")
    suspend fun updateDescription(id: Long, text: String): Int

    @Query("UPDATE Entry SET coverPath = :path WHERE id = :id")
    suspend fun setCover(id: Long, path: String?): Int

    @Query("SELECT coverPath FROM Entry WHERE id = :id")
    suspend fun cover(id: Long): String?

    @Query("DELETE FROM Entry WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [Entry::class, SeedMarker::class, Category::class], version = 8)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao

    companion object {
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Entry ADD COLUMN history TEXT")
            }
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Entry ADD COLUMN finishedOn TEXT")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Entry ADD COLUMN drawingPath TEXT")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Category ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE Category SET position = createdAt")
                Category.defaults.forEachIndexed { i, tab ->
                    db.execSQL("INSERT INTO Category (id,label,icon,createdAt,position) VALUES (?,?,?,0,?)",
                        arrayOf<Any>(tab.id, tab.label, tab.icon.name, i))
                }
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE Category (id TEXT NOT NULL PRIMARY KEY, label TEXT NOT NULL, icon TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("ALTER TABLE Entry ADD COLUMN categoryId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE Entry ADD COLUMN shelfPosition INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE Entry SET categoryId = kind, shelfPosition = id")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Entry ADD COLUMN description TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE Entry ADD COLUMN catalogId TEXT")
                db.execSQL("ALTER TABLE Entry ADD COLUMN creator TEXT")
                db.execSQL("ALTER TABLE Entry ADD COLUMN genres TEXT")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Entry ADD COLUMN coverPath TEXT")
                db.execSQL("CREATE TABLE SeedMarker (id INTEGER NOT NULL PRIMARY KEY)")
                db.execSQL("INSERT INTO SeedMarker SELECT 1 WHERE EXISTS(SELECT 1 FROM Entry)")
            }
        }
    }
}

internal val samples = listOf(
    Entry(1, "Control", Kind.GAME, 2019, Stage.ACTIVE, 9, true, platform = "PC"),
    Entry(2, "Journey", Kind.GAME, 2012, Stage.DONE, 10, platform = "PS4"),
    Entry(3, "Inside", Kind.GAME, 2016, Stage.DONE, 8, platform = "Switch"),
    Entry(4, "Firewatch", Kind.GAME, 2016, Stage.PLANNED, platform = "PC"),
    Entry(5, "Gris", Kind.GAME, 2018, Stage.ACTIVE, 8, platform = "Switch"),
    Entry(6, "Limbo", Kind.GAME, 2010, Stage.DONE, 9, platform = "PC"),
    Entry(7, "Dune", Kind.MOVIE, 2021, Stage.DONE, 9, true, minutes = 155),
    Entry(8, "Arrival", Kind.MOVIE, 2016, Stage.ACTIVE, minutes = 116),
    Entry(9, "Moon", Kind.MOVIE, 2009, Stage.PLANNED, minutes = 97),
    Entry(10, "Her", Kind.MOVIE, 2013, Stage.DONE, 8, minutes = 126),
    Entry(11, "Solaris", Kind.BOOK, 1961, Stage.ACTIVE, 9, author = "Stanisław Lem"),
    Entry(12, "1984", Kind.BOOK, 1949, Stage.DONE, 10, true, author = "George Orwell"),
    Entry(13, "Foundation", Kind.BOOK, 1951, Stage.PLANNED, author = "Isaac Asimov"),
    Entry(14, "The Waves", Kind.BOOK, 1931, Stage.DONE, 8, author = "Virginia Woolf")
)
