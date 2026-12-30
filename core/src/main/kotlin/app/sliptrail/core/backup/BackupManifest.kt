package app.sliptrail.core.backup

import java.time.Instant

/** Why a backup is refused or cannot be made; the app puts it into words, in the language of the user. */
enum class BackupProblem { NOT_A_BACKUP, OLDER, NEWER, DAMAGED, PASSWORD_REQUIRED, WRONG_PASSWORD, PASSWORD_LOST }

/** A problem with a backup that the user can act on: it is no backup, it is damaged, or the app cannot read it. */
open class BackupException(val problem: BackupProblem, cause: Throwable? = null) : Exception(problem.name, cause)

/** The layout of the ZIP that [writeBackup] makes. Raise it when the layout changes in a way that older apps can't read. */
const val BACKUP_FORMAT = 3

/**
 * The oldest format that restores. Formats 1 and 2 are refused because there is no migration: schema 4 dropped the data
 * of v1.0.x, and the owner chose on 2026-12-16 that its backups no longer restore.
 * The floor is pinned at 3 for that one-time exception. It is fixed, not [BACKUP_FORMAT]: what the database holds is the
 * schema check's business, so later bumps must not raise it unless the data cannot be migrated.
 */
private const val OLDEST_FORMAT = 3

/** The oldest database that restores: a migration leads from it to the app's own version, and none from the ones before it. */
private const val OLDEST_SCHEMA = 4

/**
 * The first entry of a backup, as `key=value` lines. [schema] is the version of the database inside; an older one is migrated
 * when it is restored, a newer one is refused. [appVersion] and [created] only tell the user what they have.
 */
data class BackupManifest(val format: Int, val schema: Int, val appVersion: String, val created: Instant) {
    fun toText() = "format=$format\nschema=$schema\napp=$appVersion\ncreated=$created\n"

    /** Throws a [BackupException] unless an app with [currentSchema] can restore this backup. */
    fun check(currentSchema: Int) {
        if (format > BACKUP_FORMAT) throw BackupException(BackupProblem.NEWER)
        if (format < OLDEST_FORMAT) throw BackupException(BackupProblem.OLDER)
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
                throw BackupException(BackupProblem.NOT_A_BACKUP, e)
            }
        }
    }
}

/** Throws a [BackupException] unless a database of version [backup] can be restored into one of version [current]. */
fun checkSchema(backup: Int, current: Int) {
    if (backup > current) throw BackupException(BackupProblem.NEWER)
    if (backup < OLDEST_SCHEMA) throw BackupException(BackupProblem.OLDER)
}
