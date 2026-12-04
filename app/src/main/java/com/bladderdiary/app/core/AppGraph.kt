package com.bladderdiary.app.core

import android.content.Context
import android.util.Log
import com.bladderdiary.app.data.backup.AndroidBackupDekStore
import com.bladderdiary.app.data.backup.BackupEngine
import com.bladderdiary.app.data.backup.BackupPreferenceStore
import com.bladderdiary.app.data.backup.BackupRepositoryImpl
import com.bladderdiary.app.data.backup.RoomBackupLocalDataSource
import com.bladderdiary.app.data.diagnostics.DiagnosticLogStore
import com.bladderdiary.app.data.drive.AndroidDriveAuthorizationClient
import com.bladderdiary.app.data.drive.DriveAuthorizationClient
import com.bladderdiary.app.data.drive.KtorDriveBackupFileClient
import com.bladderdiary.app.data.local.AppDatabase
import com.bladderdiary.app.data.local.AppNoticeStore
import com.bladderdiary.app.data.local.PinStore
import com.bladderdiary.app.data.local.RecordEditorPreferenceStore
import com.bladderdiary.app.data.migration.LegacyDataMigrator
import com.bladderdiary.app.data.migration.LegacySessionReader
import com.bladderdiary.app.data.migration.LegacyStorageCleaner
import com.bladderdiary.app.data.repository.AppDataResetRepositoryImpl
import com.bladderdiary.app.data.repository.LockRepositoryImpl
import com.bladderdiary.app.data.repository.VoidingRepositoryImpl
import com.bladderdiary.app.domain.model.AppDataResetRepository
import com.bladderdiary.app.domain.model.BackupRepository
import com.bladderdiary.app.domain.model.LockRepository
import com.bladderdiary.app.domain.model.VoidingRepository
import com.bladderdiary.app.domain.usecase.AddVoidingEventUseCase
import com.bladderdiary.app.domain.usecase.DeleteVoidingEventUseCase
import com.bladderdiary.app.domain.usecase.GetDailyCountUseCase
import com.bladderdiary.app.domain.usecase.GetDailyEventsUseCase
import com.bladderdiary.app.domain.usecase.GetMonthlyCountsUseCase
import com.bladderdiary.app.domain.usecase.UpdateVoidingEventUseCase
import com.bladderdiary.app.export.AndroidVoidingPdfExporter
import com.bladderdiary.app.export.VoidingPdfExporter
import com.bladderdiary.app.worker.BackupScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

object AppGraph {
    private lateinit var appContext: Context
    private lateinit var db: AppDatabase
    private lateinit var pinStore: PinStore
    private lateinit var backupScheduler: BackupScheduler
    private lateinit var recordEditorPreferenceStore: RecordEditorPreferenceStore
    private lateinit var backupDekStore: AndroidBackupDekStore
    private lateinit var backupPreferenceStore: BackupPreferenceStore
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _startupState = MutableStateFlow<AppStartupState>(AppStartupState.Preparing)

    /** 데이터 준비 상태다. [AppStartupState.Ready]가 되기 전에는 화면과 작업이 데이터를 읽지 않는다. */
    val startupState: StateFlow<AppStartupState> = _startupState.asStateFlow()

    lateinit var diagnosticLogStore: DiagnosticLogStore
        private set
    lateinit var voidingRepository: VoidingRepository
        private set
    lateinit var lockRepository: LockRepository
        private set
    lateinit var voidingPdfExporter: VoidingPdfExporter
        private set
    lateinit var backupEngine: BackupEngine
        private set
    lateinit var backupRepository: BackupRepository
        private set
    lateinit var appDataResetRepository: AppDataResetRepository
        private set
    lateinit var appNoticeStore: AppNoticeStore
        private set
    private var driveAuthorizationClientInstance: DriveAuthorizationClient? = null
    val driveAuthorizationClient: DriveAuthorizationClient
        get() = driveAuthorizationClientInstance ?: AndroidDriveAuthorizationClient(
            context = appContext,
            diagnosticLog = ::appendDriveDiagnosticLog
        )
            .also {
                logDrive("Google Drive authorization client created lazily")
                driveAuthorizationClientInstance = it
            }

    lateinit var addVoidingEventUseCase: AddVoidingEventUseCase
        private set
    lateinit var getDailyEventsUseCase: GetDailyEventsUseCase
        private set
    lateinit var getDailyCountUseCase: GetDailyCountUseCase
        private set
    lateinit var getMonthlyCountsUseCase: GetMonthlyCountsUseCase
        private set
    lateinit var deleteVoidingEventUseCase: DeleteVoidingEventUseCase
        private set
    lateinit var updateVoidingEventUseCase: UpdateVoidingEventUseCase
        private set

    fun init(
        context: Context,
        diagnosticLogStore: DiagnosticLogStore = DiagnosticLogStore(context.applicationContext)
    ) {
        appContext = context.applicationContext
        this.diagnosticLogStore = diagnosticLogStore
        driveAuthorizationClientInstance = null
        logStartup("AppGraph init start")
        val legacySessionReader = LegacySessionReader(appContext)
        db = AppDatabase.create(
            context = appContext,
            legacySessionUserIdProvider = legacySessionReader::readUserIdBlocking
        )
        pinStore = PinStore(appContext)
        backupScheduler = BackupScheduler(appContext)
        voidingPdfExporter = AndroidVoidingPdfExporter(appContext)
        appNoticeStore = AppNoticeStore(appContext)
        recordEditorPreferenceStore = RecordEditorPreferenceStore(appContext)
        backupDekStore = AndroidBackupDekStore(appContext)
        backupPreferenceStore = BackupPreferenceStore(appContext)
        backupEngine = BackupEngine(
            localDataSource = RoomBackupLocalDataSource(db),
            backupDekStore = backupDekStore,
            driveBackupFileClient = KtorDriveBackupFileClient()
        )
        backupRepository = BackupRepositoryImpl(
            backupEngine = backupEngine,
            preferenceStore = backupPreferenceStore,
            scheduler = backupScheduler,
            driveAuthorizationClientProvider = { driveAuthorizationClient },
            logInfo = ::logBackupRepositoryInfo,
            logWarning = ::logBackupRepositoryWarning
        )
        voidingRepository = VoidingRepositoryImpl(
            db = db,
            backupScheduler = backupScheduler,
            recordEditorPreferenceStore = recordEditorPreferenceStore
        )
        lockRepository = LockRepositoryImpl(pinStore = pinStore)
        appDataResetRepository = AppDataResetRepositoryImpl(
            db = db,
            pinStore = pinStore,
            lockRepository = lockRepository,
            backupDekStore = backupDekStore,
            backupPreferenceStore = backupPreferenceStore,
            recordEditorPreferenceStore = recordEditorPreferenceStore,
            appNoticeStore = appNoticeStore,
            backupScheduler = backupScheduler,
            driveAuthorizationClientProvider = { driveAuthorizationClient }
        )

        addVoidingEventUseCase = AddVoidingEventUseCase(voidingRepository)
        getDailyEventsUseCase = GetDailyEventsUseCase(voidingRepository)
        getDailyCountUseCase = GetDailyCountUseCase(voidingRepository)
        getMonthlyCountsUseCase = GetMonthlyCountsUseCase(voidingRepository)
        deleteVoidingEventUseCase = DeleteVoidingEventUseCase(voidingRepository)
        updateVoidingEventUseCase = UpdateVoidingEventUseCase(voidingRepository)
        prepareData()
        logStartup("AppGraph init complete; data preparation runs in background")
    }

    /** 데이터 준비가 끝날 때까지 기다린다. 준비에 실패하면 예외를 던진다. */
    suspend fun awaitReady() {
        when (val state = startupState.first { it !is AppStartupState.Preparing }) {
            AppStartupState.Ready -> Unit
            is AppStartupState.Failed -> throw IllegalStateException(state.message)
            AppStartupState.Preparing -> Unit
        }
    }

    private fun prepareData() {
        val migrator = LegacyDataMigrator(
            readLegacyUserId = { db.legacyMigrationDao().getLegacyUserId() },
            clearLegacyUserId = { db.legacyMigrationDao().clear() },
            settings = listOf(
                pinStore,
                backupPreferenceStore,
                backupDekStore,
                recordEditorPreferenceStore
            ),
            cleanLegacyStorage = { LegacyStorageCleaner(appContext).clean() },
            onLegacyUserMigrated = {
                if (backupPreferenceStore.read().isAutoBackupEnabled) {
                    backupScheduler.request()
                }
                appNoticeStore.markBackupRefreshNoticePending()
            }
        )
        appScope.launch {
            runCatching {
                // DB를 먼저 열어야 8 -> 9 마이그레이션이 예전 계정 식별자를 남긴다.
                db.openHelper.writableDatabase
                migrator.run()
            }.onSuccess { isMigrated ->
                logStartup("Data ready; legacyMigrated=$isMigrated")
                _startupState.value = AppStartupState.Ready
            }.onFailure { error ->
                Log.e(STARTUP_TAG, "Data preparation failed", error)
                appendDiagnosticLog(STARTUP_TAG, "Data preparation failed", error)
                _startupState.value = AppStartupState.Failed(
                    "기록을 준비하지 못했습니다. 앱을 다시 실행해 주세요."
                )
            }
        }
    }

    fun appendDiagnosticLog(tag: String, message: String, error: Throwable? = null) {
        if (::diagnosticLogStore.isInitialized) {
            diagnosticLogStore.append(tag, message, error)
        } else {
            Log.w(STARTUP_TAG, "Diagnostic log store is not initialized for tag=$tag")
        }
    }

    private fun logStartup(message: String) {
        Log.i(STARTUP_TAG, message)
        appendDiagnosticLog(STARTUP_TAG, message)
    }

    private fun logDrive(message: String) {
        Log.i(DRIVE_TAG, message)
        appendDiagnosticLog(DRIVE_TAG, message)
    }

    private fun appendDriveDiagnosticLog(message: String, error: Throwable?) {
        appendDiagnosticLog(DRIVE_TAG, message, error)
    }

    private fun logBackupRepositoryInfo(message: String) {
        Log.i(BACKUP_REPOSITORY_TAG, message)
        appendDiagnosticLog(BACKUP_REPOSITORY_TAG, message)
    }

    private fun logBackupRepositoryWarning(message: String, error: Throwable?) {
        if (error == null) {
            Log.w(BACKUP_REPOSITORY_TAG, message)
        } else {
            Log.w(BACKUP_REPOSITORY_TAG, message, error)
        }
        appendDiagnosticLog(BACKUP_REPOSITORY_TAG, message, error)
    }

    private const val STARTUP_TAG = "BladderDiaryStartup"
    private const val DRIVE_TAG = "DriveAuthorization"
    private const val BACKUP_REPOSITORY_TAG = "BackupRepository"
}
