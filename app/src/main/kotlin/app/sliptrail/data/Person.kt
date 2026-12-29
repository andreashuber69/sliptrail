package app.sliptrail.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/** Someone who pays expenses with their own money. Names are unique, ignoring case; the user is the person [USER_ID]. */
@Entity(indices = [Index("name", unique = true)])
data class Person(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

/** The user's own row in [Person], which every database has. Its name is empty: the app shows "Me" in its language. */
const val USER_ID = 1L
