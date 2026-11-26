package com.bladderdiary.app.core

import android.content.Context
import android.util.Log
import com.bladderdiary.app.data.backup.AndroidBackupDekStore
import com.bladderdiary.app.data.backup.BackupDekStore
import com.bladderdiary.app.data.backup.BackupEngine
import com.bladderdiary.app.data.backup.BackupPreferenceStore
import com.bladderdiary.app.data.backup.BackupRepositoryImpl
import com.bladderdiary.app.data.backup.RoomBackupLocalDataSource
import com.bladderdiary.app.data.diagnostics.DiagnosticLogStore
import com.bladderdiary.app.data.drive.AndroidDriveAuthorizationClient
import com.bladderdiary.app.data.drive.DriveAuthorizationClient
import com.bladderdiary.app.data.drive.KtorDriveBackupFileClient
import com.bladderdiary.app.data.local.AppDatabase
import com.bladderdiary.app.data.local.CloudDataNoticeStore
import com.bladderdiary.app.data.local.CloudSyncPreferenceStore
import com.bladderdiary.app.data.local.RecordEditorPreferenceStore
import com.bladderdiary.app.data.remote.AndroidNetworkStatusProvider
import com.bladderdiary.app.data.remote.PinStore
import com.bladderdiary.app.data.remote.SessionStore
import com.bladderdiary.app.data.remote.SupabaseApi
import com.bladderdiary.app.data.remote.SupabaseAuthClient
import com.bladderdiary.app.data.repository.AuthRepositoryImpl
import com.bladderdiary.app.data.repository.E2eeRepositoryImpl
import com.bladderdiary.app.data.repository.LockRepositoryImpl
import com.bladderdiary.app.data.repository.VoidingRepositoryImpl
import com.bladderdiary.app.data.security.E2eeLocalKeyStore
import com.bladderdiary.app.domain.model.AuthRepository
import com.bladderdiary.app.domain.model.BackupRepository
import com.bladderdiary.app.domain.model.E2eeRepository
import com.bladderdiary.app.domain.model.LockRepository
import com.bladderdiary.app.domain.model.VoidingRepository
import com.bladderdiary.app.domain.usecase.AddVoidingEventUseCase
import com.bladderdiary.app.domain.usecase.DeleteVoidingEventUseCase
import com.bladderdiary.app.domain.usecase.GetDailyCountUseCase
import com.bladderdiary.app.domain.usecase.GetDailyEventsUseCase
import com.bladderdiary.app.domain.usecase.GetMonthlyCountsUseCase
import com.bladderdiary.app.domain.usecase.SyncEventsUseCase
import com.bladderdiary.app.domain.usecase.UpdateVoidingEventUseCase
import com.bladderdiary.app.export.AndroidVoidingPdfExporter
import com.bladderdiary.app.export.VoidingPdfExporter
import com.bladderdiary.app.worker.BackupScheduler
import com.bladderdiary.app.worker.SyncScheduler

object AppGraph {
    private lateinit var appContext: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: SessionStore
    private lateinit var pinStore: PinStore
    private lateinit var supabaseApi: SupabaseApi
    private lateinit var supabaseAuthClient: SupabaseAuthClient
    private lateinit var syncScheduler: SyncScheduler
    private lateinit var backupScheduler: BackupScheduler
    private lateinit var e2eeLocalKeyStore: E2eeLocalKeyStore
    private lateinit var cloudSyncPreferenceStore: CloudSyncPreferenceStore
    private lateinit var recordEditorPreferenceStore: RecordEditorPreferenceStore
    private lateinit var backupDekStore: BackupDekStore
    private lateinit var backupPreferenceStore: BackupPreferenceStore

    lateinit var diagnosticLogStore: DiagnosticLogStore
        private set
    lateinit var authRepository: AuthRepository
        private set
    lateinit var voidingRepository: VoidingRepository
        private set
    lateinit var lockRepository: LockRepository
        private set
    lateinit var e2eeRepository: E2eeRepository
        private set
    lateinit var voidingPdfExporter: VoidingPdfExporter
        private set
    lateinit var backupEngine: BackupEngine
        private set
    lateinit var backupRepository: BackupRepository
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
    lateinit var cloudDataNoticeStore: CloudDataNoticeStore
        private set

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
    lateinit var syncEventsUseCase: SyncEventsUseCase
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
        db = AppDatabase.create(context)
        sessionStore = SessionStore(context)
        pinStore = PinStore(context)
        val networkStatusProvider = AndroidNetworkStatusProvider(context)
        supabaseApi = SupabaseApi(
            diagnosticLog = { message ->
                appendDiagnosticLog(
                    SUPABASE_TRANSPORT_TAG,
                    "$message network=${networkStatusProvider.describe()}"
                )
            }
        )
        supabaseAuthClient = SupabaseAuthClient()
        syncScheduler = SyncScheduler(context)
        backupScheduler = BackupScheduler(context)
        e2eeLocalKeyStore = E2eeLocalKeyStore(context.applicationContext)
        voidingPdfExporter = AndroidVoidingPdfExporter(context.applicationContext)
        cloudDataNoticeStore = CloudDataNoticeStore(context.applicationContext)
        cloudSyncPreferenceStore = CloudSyncPreferenceStore(context.applicationContext)
        recordEditorPreferenceStore = RecordEditorPreferenceStore(context.applicationContext)
        backupDekStore = AndroidBackupDekStore(context.applicationContext)
        backupPreferenceStore = BackupPreferenceStore(context.applicationContext)
        backupEngine = BackupEngine(
            localDataSource = RoomBackupLocalDataSource(db),
            backupDekStore = backupDekStore,
            driveBackupFileClient = KtorDriveBackupFileClient()
        )

        authRepository = AuthRepositoryImpl(
            appContext = context.applicationContext,
            api = supabaseApi,
            authClient = supabaseAuthClient,
            sessionStore = sessionStore,
            db = db,
            pinStore = pinStore,
            localKeyStore = e2eeLocalKeyStore,
            syncScheduler = syncScheduler,
            cloudSyncPreferenceStore = cloudSyncPreferenceStore,
            recordEditorPreferenceStore = recordEditorPreferenceStore,
            backupScheduler = backupScheduler,
            backupDekStore = backupDekStore,
            backupPreferenceStore = backupPreferenceStore,
            diagnosticLog = { message -> appendDiagnosticLog(AUTH_SESSION_TAG, message) }
        )
        e2eeRepository = E2eeRepositoryImpl(
            authRepository = authRepository,
            api = supabaseApi,
            localKeyStore = e2eeLocalKeyStore,
            diagnosticLog = { message -> appendDiagnosticLog(E2EE_STATE_TAG, message) }
        )
        backupRepository = BackupRepositoryImpl(
            authRepository = authRepository,
            backupEngine = backupEngine,
            preferenceStore = backupPreferenceStore,
            scheduler = backupScheduler,
            driveAuthorizationClientProvider = { driveAuthorizationClient },
            logInfo = ::logBackupRepositoryInfo,
            logWarning = ::logBackupRepositoryWarning
        )
        voidingRepository = VoidingRepositoryImpl(
            db = db,
            authRepository = authRepository,
            api = supabaseApi,
            syncScheduler = syncScheduler,
            backupScheduler = backupScheduler,
            e2eeRepository = e2eeRepository,
            cloudSyncPreferenceStore = cloudSyncPreferenceStore,
            recordEditorPreferenceStore = recordEditorPreferenceStore
        )
        lockRepository = LockRepositoryImpl(
            authRepository = authRepository,
            pinStore = pinStore
        )

        addVoidingEventUseCase = AddVoidingEventUseCase(voidingRepository)
        getDailyEventsUseCase = GetDailyEventsUseCase(voidingRepository)
        getDailyCountUseCase = GetDailyCountUseCase(voidingRepository)
        getMonthlyCountsUseCase = GetMonthlyCountsUseCase(voidingRepository)
        deleteVoidingEventUseCase = DeleteVoidingEventUseCase(voidingRepository)
        syncEventsUseCase = SyncEventsUseCase(voidingRepository)
        updateVoidingEventUseCase = UpdateVoidingEventUseCase(voidingRepository)
        logStartup("AppGraph init complete; Drive authorization client remains lazy")
    }

    fun requestSync() {
        syncScheduler.request()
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
    private const val SUPABASE_TRANSPORT_TAG = "SupabaseTransport"
    private const val AUTH_SESSION_TAG = "AuthSession"
    private const val E2EE_STATE_TAG = "E2eeRemoteState"
    private const val DRIVE_TAG = "DriveAuthorization"
    private const val BACKUP_REPOSITORY_TAG = "BackupRepository"
}
