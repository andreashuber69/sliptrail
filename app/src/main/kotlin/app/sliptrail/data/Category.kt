package app.sliptrail.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/** What an expense was for, from one list for the whole app that the user edits. Names are unique, ignoring case. */
@Entity(indices = [Index("name", unique = true)])
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

/** The categories a new database starts with, so that a first-time user sees what categories are for. */
internal val STARTER_CATEGORIES = listOf("Meals", "Lodging", "Transport", "Other")
