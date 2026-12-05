package com.dendentel.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.IconButton
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * 複数行の入力欄（メモ・本文）。入力中は右に「×」を出し、押すとキーボードを閉じる（2026-12-03 ユーザー要望）。
 * 複数行の欄はキーボードの改行キーが「改行」になり、キーボードを閉じる手段がなかったため。入力した文字は消さない。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun MemoField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
    /** これより長いメモは欄の中でスクロールする（キーボードが出ても欄が画面からはみ出さない）。 */
    maxLines: Int = Int.MAX_VALUE,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    // 入力中は、欄がキーボードに隠れないよう画面をスクロールして見える位置に出す（2026-12-05 ユーザー要望 D-030）
    val requester = remember { BringIntoViewRequester() }
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(focused, imeVisible, value.length) {
        if (focused) {
            delay(120)
            requester.bringIntoView()
        }
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        minLines = minLines,
        maxLines = maxLines.coerceAtLeast(minLines),
        modifier = modifier.bringIntoViewRequester(requester).onFocusChanged { focused = it.isFocused },
        trailingIcon = if (focused) {
            {
                IconButton(
                    onClick = {
                        keyboard?.hide()
                        focus.clearFocus()
                    },
                    modifier = Modifier.testTag("hide_keyboard").semantics { contentDescription = "キーボードを閉じる" },
                ) { Text("×", style = MaterialTheme.typography.titleLarge) }
            }
        } else null,
    )
}
