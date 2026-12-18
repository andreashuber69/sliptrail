package app.sliptrail.coverage

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Process
import java.io.File
import kotlin.concurrent.thread

/**
 * Writes the JaCoCo counters of this process to `files/coverage/`, where `scripts/maestro-device.sh` pulls them with
 * `run-as`: every few seconds, since Maestro may stop the process at any time, and at once for
 * `content call --uri content://app.sliptrail.coverage --method dump`. Only the coverage build has this class.
 */
class CoverageProvider : ContentProvider() {
    private val file by lazy { File(context!!.filesDir, "coverage/${System.currentTimeMillis()}-${Process.myPid()}.exec") }

    override fun onCreate(): Boolean {
        thread(isDaemon = true, name = "coverage") {
            while (true) {
                Thread.sleep(PERIOD_MS)
                runCatching(::dump)
            }
        }
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method == "dump") dump()
        return null
    }

    // The agent's class is in a package that AGP renames, so it is reached through its public interface.
    @Synchronized
    private fun dump() {
        val agent = Class.forName("org.jacoco.agent.rt.RT").getMethod("getAgent").invoke(null)
        val getExecutionData = Class.forName("org.jacoco.agent.rt.IAgent").getMethod("getExecutionData", Boolean::class.javaPrimitiveType)
        val counters = getExecutionData.invoke(agent, false) as ByteArray
        file.parentFile!!.mkdirs()
        val part = File("$file.part")
        part.writeBytes(counters)
        part.renameTo(file)
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0

    private companion object {
        const val PERIOD_MS = 5_000L
    }
}
