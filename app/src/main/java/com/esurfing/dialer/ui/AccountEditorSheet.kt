package com.esurfing.dialer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.esurfing.dialer.R
import com.esurfing.dialer.data.AccountProfile
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AccountEditorSheet(
    show: Boolean,
    initial: AccountProfile,
    detectedWifiMac: String?,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
    onSave: (AccountProfile) -> Unit,
) {
    var label by remember(initial.id, show) { mutableStateOf(initial.label) }
    var user by remember(initial.id, show) { mutableStateOf(initial.user) }
    var password by remember(initial.id, show) { mutableStateOf(initial.password) }
    var smsCode by remember(initial.id, show) { mutableStateOf(initial.smsCode) }
    var portalAutoLogin by remember(initial.id, show) { mutableStateOf(initial.portalAutoLogin) }
    var portalUrl by remember(initial.id, show) { mutableStateOf(initial.portalUrl) }
    var portalUser by remember(initial.id, show) { mutableStateOf(initial.portalUser) }
    var portalPassword by remember(initial.id, show) { mutableStateOf(initial.portalPassword) }
    var portalMac by remember(initial.id, show, detectedWifiMac) {
        mutableStateOf(
            if (initial.portalMac.isNotBlank()) initial.portalMac
            else if (initial.user.isBlank() && !detectedWifiMac.isNullOrBlank()) detectedWifiMac
            else "",
        )
    }
    var showAdvancedPortal by remember(initial.id, show) {
        mutableStateOf(
            initial.portalAutoLogin ||
                initial.portalUser.isNotBlank() ||
                initial.portalPassword.isNotBlank() ||
                initial.portalMac.isNotBlank(),
        )
    }

    val isWuyiPreset = portalAutoLogin && portalUrl.contains("172.17.18.2")
    val cctpPresetLabel = stringResource(R.string.editor_preset_cctp)
    val wuyiPresetLabel = stringResource(R.string.editor_preset_wuyi)
    val presetHint = when {
        !portalAutoLogin -> stringResource(R.string.editor_preset_hint_cctp)
        isWuyiPreset -> stringResource(R.string.editor_preset_hint_wuyi)
        else -> stringResource(R.string.editor_preset_hint_portal)
    }
    val detectedMac = detectedWifiMac

    GlassBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = if (initial.user.isEmpty()) {
            stringResource(R.string.editor_title_add)
        } else {
            stringResource(R.string.editor_title_edit)
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.editor_preset_label),
                fontSize = AppType.Caption,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = if (!portalAutoLogin) "✓ $cctpPresetLabel" else cctpPresetLabel,
                    onClick = {
                        portalAutoLogin = false
                        portalUrl = ""
                        showAdvancedPortal = false
                        if (label.isBlank() || label == "五邑大学校园网") {
                            label = "天翼校园网"
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = if (!portalAutoLogin) {
                        ButtonDefaults.textButtonColorsPrimary()
                    } else {
                        ButtonDefaults.textButtonColors()
                    },
                )
                TextButton(
                    text = if (isWuyiPreset) "✓ $wuyiPresetLabel" else wuyiPresetLabel,
                    onClick = {
                        portalAutoLogin = true
                        portalUrl = AccountProfile.WUYI_PORTAL_URL
                        showAdvancedPortal = true
                        if (portalMac.isBlank() && !detectedMac.isNullOrBlank()) {
                            portalMac = detectedMac
                        }
                        if (label.isBlank() || label == "天翼校园网") {
                            label = "五邑大学校园网"
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = if (isWuyiPreset) {
                        ButtonDefaults.textButtonColorsPrimary()
                    } else {
                        ButtonDefaults.textButtonColors()
                    },
                )
            }
            Text(
                text = presetHint,
                fontSize = AppType.Caption,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )

            Text(
                text = stringResource(R.string.editor_section_cctp),
                fontSize = AppType.Footnote,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
            TextField(
                value = label,
                onValueChange = { label = it },
                label = stringResource(R.string.editor_label_field),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = user,
                onValueChange = { user = it },
                label = stringResource(R.string.editor_user_field),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = password,
                onValueChange = { password = it },
                label = stringResource(R.string.editor_password_field),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = smsCode,
                onValueChange = { smsCode = it },
                label = stringResource(R.string.editor_sms_field),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            SwitchPreference(
                title = stringResource(R.string.editor_portal_switch_title),
                summary = if (portalAutoLogin) {
                    stringResource(R.string.editor_portal_switch_summary_on)
                } else {
                    stringResource(R.string.editor_portal_switch_summary_off)
                },
                checked = portalAutoLogin,
                onCheckedChange = { enabled ->
                    portalAutoLogin = enabled
                    if (enabled) {
                        if (portalUrl.isBlank()) {
                            portalUrl = AccountProfile.WUYI_PORTAL_URL
                        }
                        if (portalMac.isBlank() && !detectedMac.isNullOrBlank()) {
                            portalMac = detectedMac
                        }
                        showAdvancedPortal = true
                    }
                },
            )

            if (portalAutoLogin) {
                Text(
                    text = stringResource(R.string.editor_section_portal),
                    fontSize = AppType.Footnote,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    text = stringResource(R.string.editor_portal_desc),
                    fontSize = AppType.Caption,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                TextField(
                    value = portalUrl,
                    onValueChange = { portalUrl = it },
                    label = stringResource(R.string.editor_portal_url_field),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (showAdvancedPortal) {
                    TextField(
                        value = portalUser,
                        onValueChange = { portalUser = it },
                        label = stringResource(R.string.editor_portal_user_field),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = portalPassword,
                        onValueChange = { portalPassword = it },
                        label = stringResource(R.string.editor_portal_password_field),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = portalMac,
                        onValueChange = { portalMac = it },
                        label = if (!detectedMac.isNullOrBlank()) {
                            stringResource(R.string.editor_portal_mac_field_detected, detectedMac)
                        } else {
                            stringResource(R.string.editor_portal_mac_field_manual)
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!detectedMac.isNullOrBlank() && !portalMac.equals(detectedMac, ignoreCase = true)) {
                        TextButton(
                            text = stringResource(R.string.editor_portal_mac_fill, detectedMac),
                            onClick = { portalMac = detectedMac },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (detectedMac.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.editor_portal_mac_note),
                            fontSize = AppType.Micro,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                TextButton(
                    text = if (showAdvancedPortal) {
                        stringResource(R.string.editor_portal_advanced_collapse)
                    } else {
                        stringResource(R.string.editor_portal_advanced_expand)
                    },
                    onClick = { showAdvancedPortal = !showAdvancedPortal },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.editor_save),
                    enabled = user.isNotBlank() && password.isNotBlank(),
                    onClick = {
                        onSave(
                            initial.copy(
                                label = label.trim(),
                                user = user.trim(),
                                password = password,
                                smsCode = smsCode.trim(),
                                portalAutoLogin = portalAutoLogin,
                                portalUrl = portalUrl.trim(),
                                portalUser = portalUser.trim(),
                                portalPassword = portalPassword,
                                portalMac = portalMac.trim(),
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
