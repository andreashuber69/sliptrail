package ledger.receipt.core.backup

import java.time.Instant

/** A problem with a backup that the user can act on: it is no backup, it is damaged, or the app cannot read it. */
class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The layout of the ZIP that [writeBackup] makes. Raise it when the layout changes in a way that older apps can't read. */
const val BACKUP_FORMAT = 2

/**
 * The oldest format that restores. Format 1 backups (before the receipt share) are refused because there is no migration.
 * The floor is fixed, not [BACKUP_FORMAT]: what the database holds is the schema check's business, so a bump of the
 * format must not refuse the backups that a later migration could restore.
 */
private const val OLDEST_FORMAT = 2

/**
 * The first entry of a backup, as `key=value` lines. [schema] is the version of the database inside, which has to match the
 * app's own to restore it; [appVersion] and [created] only tell the user what they have.
 */
data class BackupManifest(val format: Int, val schema: Int, val appVersion: String, val created: Instant) {
    fun toText() = "format=$format\nschema=$schema\napp=$appVersion\ncreated=$created\n"

    /** Throws a [BackupException] unless an app with [currentSchema] can restore this backup. */
    fun check(currentSchema: Int) {
        if (format > BACKUP_FORMAT) throw BackupException(NEWER)
        if (format < OLDEST_FORMAT) throw BackupException(OLDER)
        checkSchema(schema, currentSchema)
    }

    companion object {
        fun parse(text: String): BackupManifest {
            val values = text.lineSequence().mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 } }.associate { (k, v) -> k to v }
            return try {
                BackupManifest(
                    values.getValue("format").toInt(),
                    values.getValue("schema").toInt(),
                    values["app"].orEmpty(),
                    Instant.parse(values.getValue("created")),
                )
            } catch (e: Exception) {
                // A missing key, a number or a time that doesn't parse: some other file.
                throw BackupException(NOT_A_BACKUP, e)
            }
        }
    }
}

/** Throws a [BackupException] unless a database of version [backup] can be restored into one of version [current]. */
fun checkSchema(backup: Int, current: Int) {
    if (backup > current) throw BackupException(NEWER)
    if (backup < current) throw BackupException(OLDER)
}

internal const val NOT_A_BACKUP = "This is not a Receipt Ledger backup, or it is damaged."
private const val OLDER = "This backup was made by an older version of the app, which this version cannot restore."
private const val NEWER = "This backup was made by a newer version of the app. Update the app first."
