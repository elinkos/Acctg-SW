package com.example

import android.app.Application
import android.content.Context
import com.example.autocapture.RecurringBillWorker
import com.example.core.NotificationHelper
import com.example.data.backup.BackupService
import com.example.data.backup.SnapshotAndWebDavService
import com.example.data.db.LedgerDatabase
import com.example.data.prefs.UserPreferences
import com.example.data.repo.LedgerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class AppContainer(context: Context) {
    val attachmentsDir: File = File(context.applicationContext.filesDir, "attachments")
    val database: LedgerDatabase = LedgerDatabase.create(context)
    val preferences: UserPreferences = UserPreferences(context)
    val repository: LedgerRepository = LedgerRepository(context, database, preferences)
    val backupService: BackupService = BackupService(database, repository)
    val snapshotService: SnapshotAndWebDavService = SnapshotAndWebDavService(context)
}

class LedgerApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationHelper.ensureChannels(this)
        RecurringBillWorker.schedule(this)
        appScope.launch {
            container.repository.ensureInitialized()
            runCatching {
                val today = container.snapshotService.todayDateKey()
                val snap = container.preferences.getSnapshot()
                if (snap.lastAutoSnapshotDate != today) {
                    val txCount = container.database.transactionDao().countAllIncludingDeleted()
                    if (txCount > 0) {
                        val json = container.backupService.exportJson()
                        container.snapshotService.writeLocalSnapshot(json, timestamped = false, maxToKeep = 7)
                    }
                    container.preferences.setLastAutoSnapshotDate(today)
                }
            }
        }
    }
}
