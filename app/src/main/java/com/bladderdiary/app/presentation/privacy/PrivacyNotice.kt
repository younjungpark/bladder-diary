package com.bladderdiary.app.presentation.privacy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/** 첫 실행과 메뉴에서 보여 주는 개인정보 안내다. 기록이 어디에 저장되고 어떻게 보호되는지 알린다. */
@Composable
fun PrivacyNoticeDialog(
    onConfirm: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    confirmLabel: String = "확인했습니다"
) {
    val scrollState = rememberScrollState()
    val bodyMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.48f

    AlertDialog(
        onDismissRequest = { onDismiss?.invoke() },
        title = { Text("개인정보 안내") },
        text = {
            PrivacyNoticeBody(
                modifier = Modifier
                    .heightIn(max = bodyMaxHeight)
                    .verticalScroll(scrollState)
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(confirmLabel)
            }
        }
    )
}

/** 1.0.x에서 업데이트한 뒤, 예전 백업 대신 새 백업을 만들라고 한 번 안내한다. */
@Composable
fun BackupRefreshNoticeDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("새 백업을 만들어 주세요") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NoticeParagraph("이번 버전부터 기록은 이 기기에만 저장되고, 개발자 서버를 쓰지 않습니다.")
                NoticeParagraph(
                    "예전 버전에서 만든 백업은 이 기기에서만 복원할 수 있습니다. " +
                        "새 기기나 다시 설치한 앱에서도 복원하려면 백업 및 복원 메뉴에서 새 백업을 만들어 주세요."
                )
                NoticeParagraph("자동 백업을 켜 두었다면 Google Drive 백업은 곧 새 형식으로 다시 만들어집니다.")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("확인")
            }
        }
    )
}

@Composable
private fun PrivacyNoticeBody(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        NoticeParagraph(
            "배뇨 기록 시각, 날짜, 배뇨량, 절박감, 요실금 여부, 야간뇨 여부, 메모는 건강 관련 민감정보일 수 있습니다."
        )
        NoticeParagraph("기록은 이 기기에만 저장됩니다. 개발자 서버로 기록을 보내지 않습니다.")
        NoticeParagraph(
            "Google Drive 백업을 쓰면 기록이 이 기기에서 백업 비밀번호로 암호화된 뒤 본인 Google Drive의 앱 전용 공간에 저장됩니다. " +
                "백업 비밀번호를 잊으면 백업을 복원할 수 없습니다."
        )
        NoticeParagraph("PIN을 설정하면 앱을 열 때 PIN을 입력해야 기록을 볼 수 있습니다.")
        NoticeParagraph("앱을 지우거나 앱 데이터를 초기화하면 이 기기의 기록이 사라집니다. 필요하면 먼저 백업해 주세요.")
        NoticeParagraph("자세한 내용은 개인정보 처리방침을 확인해 주세요.")
    }
}

@Composable
private fun NoticeParagraph(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 2.dp)
    )
}
