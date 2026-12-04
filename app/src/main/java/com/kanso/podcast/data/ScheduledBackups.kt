package com.kanso.podcast.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract as Docs
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

internal fun backupNamesToRemove(names: List<String>, keep: Int): List<String> = names
    .filter { it.matches(Regex("kanso-auto-[0-9]{13}\\.kansobackup")) }
    .sortedDescending().drop(keep.coerceIn(3, 5))

class ScheduledBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = lock.withLock {
        val prefs = applicationContext.getSharedPreferences("scheduled_backups", 0)
        val root = prefs.getString("tree", null) ?: return@withLock Result.failure()
        try {
            withContext(Dispatchers.IO) {
                val resolver = applicationContext.contentResolver
                val tree = Uri.parse(root)
                val parent = Docs.buildDocumentUriUsingTree(tree, Docs.getTreeDocumentId(tree))
                fun children(folder: Uri): List<Pair<String, Uri>> {
                    val query = Docs.buildChildDocumentsUriUsingTree(tree, Docs.getDocumentId(folder))
                    return resolver.query(query, arrayOf(Docs.Document.COLUMN_DOCUMENT_ID, Docs.Document.COLUMN_DISPLAY_NAME), null, null, null)!!.use { c ->
                        buildList { while (c.moveToNext()) add(c.getString(1) to Docs.buildDocumentUriUsingTree(tree, c.getString(0))) }
                    }
                }
                val folder = children(parent).firstOrNull { it.first == "Kanso Automatic Backups" }?.second
                    ?: Docs.createDocument(resolver, parent, Docs.Document.MIME_TYPE_DIR, "Kanso Automatic Backups") ?: error("No folder")
                val repo = KansoRepository.get(applicationContext)
                repo.awaitReady()
                val version = applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0).versionName.orEmpty()
                val backup = repo.backups.create(version)
                val file = Docs.createDocument(resolver, folder, "application/octet-stream", "kanso-auto-${backup.createdAt}.kansobackup") ?: error("No file")
                try {
                    resolver.openOutputStream(file, "w")!!.use { backup.write(it) }
                    resolver.openInputStream(file)!!.use { KansoBackup.read(it) }
                } catch (failure: Exception) { runCatching { Docs.deleteDocument(resolver, file) }; throw failure }
                prefs.edit().putLong("last_success", backup.createdAt).remove("error").apply()
                val files = children(folder)
                val remove = backupNamesToRemove(files.map { it.first }, prefs.getInt("keep", 3)).toSet()
                val cleanupOk = files.filter { it.first in remove }.all { runCatching { Docs.deleteDocument(resolver, it.second) }.getOrDefault(false) }
                if (!cleanupOk) prefs.edit().putString("error", "Respaldo guardado, pero no se pudieron eliminar todas las copias antiguas.").apply()
            }
            Result.success()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            prefs.edit().putString("error", "No se pudo completar el respaldo. Comprueba el espacio y vuelve a elegir la carpeta si perdió el permiso.").apply()
            Result.failure()
        }
    }

    companion object {
        private val lock = Mutex()
        fun schedule(context: Context, days: Int) {
            val manager = WorkManager.getInstance(context)
            if (days == 0) manager.cancelUniqueWork("kanso-scheduled-backup")
            else manager.enqueueUniquePeriodicWork("kanso-scheduled-backup", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<ScheduledBackupWorker>(days.toLong(), TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build()).build())
        }
        fun now(context: Context) = WorkManager.getInstance(context).enqueueUniqueWork("kanso-backup-now", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<ScheduledBackupWorker>().build())
    }
}
