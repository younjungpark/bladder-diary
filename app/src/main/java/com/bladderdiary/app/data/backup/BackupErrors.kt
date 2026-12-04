package com.bladderdiary.app.data.backup

sealed class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

class BackupValidationException(message: String) : BackupException(message)

class BackupCryptoException(cause: Throwable? = null) :
    BackupException("백업 비밀번호가 올바르지 않거나 백업 파일이 손상되었습니다.", cause)

class BackupMissingLocalKeyException : BackupException("자동 백업에 사용할 로컬 백업 키가 없습니다.")

class BackupNotFoundException : BackupException("저장된 백업 파일을 찾을 수 없습니다.")

class BackupPermissionException(message: String = "Google Drive 백업 권한이 필요합니다.") :
    BackupException(message)

class BackupNetworkException(message: String, cause: Throwable? = null) :
    BackupException(message, cause)

class BackupLegacyBackupException(cause: Throwable? = null) :
    BackupException(
        "백업 비밀번호가 올바르지 않거나, 다른 기기에서 만든 예전(1.0.x) 백업이라 " +
            "이 기기에서 복원할 수 없습니다.",
        cause
    )

class BackupLegacyBackupUnavailableException :
    BackupException(
        "예전(1.0.x) 버전에서 만든 백업은 그 백업을 만든 기기에서만 복원할 수 있습니다. " +
            "예전 기기에서 앱을 업데이트한 뒤 새 백업을 만들어 주세요."
    )
