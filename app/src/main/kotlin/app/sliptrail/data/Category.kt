package app.sliptrail.data

import android.content.res.Resources
import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import app.sliptrail.R
import app.sliptrail.text.uiText

/** What an expense was for, from one list for the whole app that the user edits. Names are unique, ignoring case. */
@Entity(indices = [Index("name", unique = true)])
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

private val STARTER_CATEGORIES = listOf(
    R.string.starter_category_meals, R.string.starter_category_lodging, R.string.starter_category_transport, R.string.starter_category_other,
)

/**
 * The names of the categories a new database starts with, in the language of [resources], so that a first-time user sees
 * what categories are for. They are ordinary rows from then on: the user's own, in whatever language they were made.
 */
fun starterCategoryNames(resources: Resources): List<String> = STARTER_CATEGORIES.map { uiText(it).resolve(resources) }
