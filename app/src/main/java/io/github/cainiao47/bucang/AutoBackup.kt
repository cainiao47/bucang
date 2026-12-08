package io.github.cainiao47.bucang

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class BackupTarget(val jobId: Int) { Local(901), WebDav(902) }
internal enum class BackupFrequency(val label: String, val days: Long) {
    Off("关闭", 0), Daily("每日", 1), Weekly("每周", 7), OnOpen("打开应用时（每日最多一次）", 0)
}
internal data class AutoBackupOptions(
    val frequency: BackupFrequency, val keep: Int, val folder: String,
)
internal data class BackupCopy(val name: String, val uri: Uri? = null)

private const val BACKUP_TIMESTAMP_PATTERN = "[0-9]{8}-[0-9]{6}"
private const val BACKUP_IDENTIFIER_PATTERN = "[0-9a-f]{8}"
private val datedBackup = Regex("bucang-($BACKUP_TIMESTAMP_PATTERN)(?:-auto-$BACKUP_IDENTIFIER_PATTERN)?-$BACKUP_IDENTIFIER_PATTERN\\.zip")
private val legacyAutoBackup = Regex("bucang-auto-$BACKUP_IDENTIFIER_PATTERN-($BACKUP_TIMESTAMP_PATTERN)-$BACKUP_IDENTIFIER_PATTERN\\.zip")

internal fun backupTimestamp(name: String): String? =
    (datedBackup.matchEntire(name) ?: legacyAutoBackup.matchEntire(name))?.groupValues?.get(1)

internal fun isAutomaticBackup(name: String) = backupTimestamp(name) != null &&
    (name.startsWith("bucang-auto-") || "-auto-" in name)

internal fun ownedBackupPattern(owner: String): Regex {
    require(owner.matches(Regex(BACKUP_IDENTIFIER_PATTERN)))
    return Regex("bucang-(?:$BACKUP_TIMESTAMP_PATTERN-auto-$owner|auto-$owner-$BACKUP_TIMESTAMP_PATTERN)-$BACKUP_IDENTIFIER_PATTERN\\.zip")
}

internal val newestBackupFirst = compareByDescending<String> { backupTimestamp(it).orEmpty() }.thenByDescending { it }

internal fun automaticBackupLabel(name: String): String {
    val utc = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val date = backupTimestamp(name)?.let { runCatching { utc.parse(it) }.getOrNull() }
    return date?.let { java.text.DateFormat.getDateTimeInstance().format(it) } ?: name
}

internal fun automaticCopiesToPrune(names: List<String>, owned: Regex, justWritten: String, keep: Int): List<String> {
    check(justWritten in names && owned.matches(justWritten))
    return names.asSequence().filter { it != justWritten && owned.matches(it) }.distinct()
        .sortedWith(newestBackupFirst).drop(keep.coerceAtLeast(1) - 1).toList()
}

internal class AutoBackups(private val context: Context) {
    private val prefs = context.getSharedPreferences("auto-backup", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver
    private val privateFolder get() = File(context.filesDir, "auto-backups")

    fun load(target: BackupTarget): AutoBackupOptions = AutoBackupOptions(
        BackupFrequency.entries.firstOrNull { it.name == prefs.getString("${target.name}-frequency", "") } ?: BackupFrequency.Off,
        prefs.getInt("${target.name}-keep", 3).coerceIn(1, 30),
        prefs.getString("${target.name}-folder", "").orEmpty(),
    )

    fun status(target: BackupTarget) = prefs.getString("${target.name}-status", "").orEmpty()
    private fun status(target: BackupTarget, text: String) {
        prefs.edit().putString("${target.name}-status", text).apply()
    }

    fun save(target: BackupTarget, options: AutoBackupOptions) {
        val previous = load(target)
        val scheduler = requireNotNull(context.getSystemService(JobScheduler::class.java))
        if (options.frequency != previous.frequency ||
            (options.frequency.days > 0 && scheduler.allPendingJobs.none { it.id == target.jobId })) {
            if (options.frequency.days == 0L) scheduler.cancel(target.jobId)
            else {
                val builder = JobInfo.Builder(target.jobId, ComponentName(context, AutoBackupJob::class.java))
                    .setPeriodic(TimeUnit.DAYS.toMillis(options.frequency.days)).setPersisted(true)
                if (target == BackupTarget.WebDav) builder.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                check(scheduler.schedule(builder.build()) == JobScheduler.RESULT_SUCCESS) { "系统未接受备份计划" }
            }
        }
        prefs.edit().putString("${target.name}-frequency", options.frequency.name)
            .putInt("${target.name}-keep", options.keep).putString("${target.name}-folder", options.folder)
            .apply { if (previous.folder != options.folder) remove("${target.name}-last-open-backup") }
            .apply()
    }

    fun folderLabel(folder: String): String {
        if (folder.isBlank()) return "应用专用目录 / auto-backups"
        val uri = Uri.parse(folder)
        return runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrDefault(folder)
    }

    fun destination(config: DavSettings, options: AutoBackupOptions): DavSettings =
        if (options.folder.isBlank()) config else config.copy(folder = options.folder)

    suspend fun run(
        target: BackupTarget, model: InventoryModel, scheduled: Boolean = false, onOpen: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        backupLock.withLock {
            val options = load(target)
            if (scheduled && options.frequency.days == 0L) return@withLock
            val day = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
            val dayKey = "${target.name}-last-open-backup"
            if (onOpen && (options.frequency != BackupFrequency.OnOpen || prefs.getString(dayKey, null) == day.format(Date())))
                return@withLock
            val owner = owner()
            val time = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date())
            val name = "bucang-$time-auto-$owner-${UUID.randomUUID().toString().take(8)}.zip"
            val owned = ownedBackupPattern(owner)
            var temporary: File? = null
            try {
                val config = if (target == BackupTarget.WebDav) destination(model.dav.load(), options) else null
                val file = File.createTempFile("auto-backup-", ".tmp", context.cacheDir).also { temporary = it }
                file.outputStream().use { model.backup.write(it) }
                if (config == null) storeLocal(options.folder, name, file)
                else model.dav.upload(config, name, file)
                if (options.frequency == BackupFrequency.OnOpen && load(target).folder == options.folder)
                    prefs.edit().putString(dayKey, day.format(Date())).apply()
                val cleanup = try {
                    if (config == null) {
                        val copies = localCopies(options.folder).associateBy(BackupCopy::name)
                        for (old in automaticCopiesToPrune(copies.keys.toList(), owned, name, options.keep)) {
                            deleteLocal(copies.getValue(old))
                        }
                    } else {
                        val copies = model.dav.list(config)
                        for (old in automaticCopiesToPrune(copies, owned, name, options.keep)) model.dav.deleteAutomatic(config, old, owned)
                    }
                    true
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { false }
                val date = java.text.DateFormat.getDateTimeInstance().format(Date())
                status(target, if (cleanup) "$date · 备份成功" else "$date · 备份已保存，旧文件清理失败")
            } catch (cancel: CancellationException) { throw cancel }
            catch (failure: Exception) {
                status(target, "备份失败。请检查目录、网络或剩余空间。")
                throw failure
            } finally { temporary?.delete() }
        }
    }

    private fun owner() = prefs.getString("owner", null) ?: UUID.randomUUID().toString().take(8).also {
        check(prefs.edit().putString("owner", it).commit())
    }

    private fun root(folder: String): Uri {
        val tree = Uri.parse(folder)
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    }

    internal fun localCopies(folder: String): List<BackupCopy> {
        if (folder.isBlank()) return privateFolder.listFiles().orEmpty().filter { it.isFile && backupTimestamp(it.name) != null }
            .map { BackupCopy(it.name) }.sortedWith(compareBy(newestBackupFirst, BackupCopy::name))
        val parent = root(folder)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(parent, DocumentsContract.getDocumentId(parent))
        return requireNotNull(resolver.query(children,
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE),
            null, null, null)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1)
                    if (cursor.getString(2) != Document.MIME_TYPE_DIR && backupTimestamp(name) != null) add(BackupCopy(name,
                        DocumentsContract.buildDocumentUriUsingTree(parent, cursor.getString(0))))
                }
            }.sortedWith(compareBy(newestBackupFirst, BackupCopy::name))
        }
    }

    fun openLocal(copy: BackupCopy): InputStream {
        require(backupTimestamp(copy.name) != null)
        return copy.uri?.let { requireNotNull(resolver.openInputStream(it)) } ?: File(privateFolder, copy.name).inputStream()
    }

    private fun storeLocal(folder: String, name: String, content: File) {
        if (folder.isBlank()) {
            check(privateFolder.isDirectory || privateFolder.mkdirs())
            val pending = File(privateFolder, "$name.partial")
            try {
                content.copyTo(pending)
                check(pending.renameTo(File(privateFolder, name)))
            } finally { pending.delete() }
        } else {
            val uri = requireNotNull(DocumentsContract.createDocument(resolver, root(folder), "application/zip", name))
            try {
                requireNotNull(resolver.openOutputStream(uri)).use { out -> content.inputStream().use { it.copyTo(out) } }
            } catch (failure: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                throw failure
            }
        }
    }

    private fun deleteLocal(copy: BackupCopy) {
        if (copy.uri != null) check(DocumentsContract.deleteDocument(resolver, copy.uri))
        else check(File(privateFolder, copy.name).delete())
    }

    companion object {
        private val backupLock = Mutex()
    }
}

class AutoBackupJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val running = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val target = BackupTarget.entries.firstOrNull { it.jobId == params.jobId } ?: return false
        running[params.jobId] = scope.launch {
            try { AutoBackups(application).run(target, InventoryModel(application), scheduled = true) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { /* The next scheduled run retries; the settings show the failure. */ }
            running.remove(params.jobId)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
