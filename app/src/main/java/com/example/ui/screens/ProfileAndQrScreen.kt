package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.FlatMember
import com.example.model.MemberRole
import com.example.ui.components.FlatCard
import com.example.ui.components.MemberAvatar
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalFlatSplitColors
import com.example.util.QrCodeUtils
import com.example.util.ReminderNotificationHelper
import com.example.viewmodel.FlatWorkspaceData
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

@Composable
fun ProfileAndQrScreen(
    data: FlatWorkspaceData,
    isSubmitting: Boolean,
    onSwitchFlat: (String) -> Unit,
    onCreateNewFlat: (flatName: String, roommateNames: List<String>, onDone: () -> Unit) -> Unit,
    onRenameFlat: (String) -> Unit,
    onClearDemoData: () -> Unit,
    onRefreshOtp: () -> Unit,
    onJoinFlatByCode: (String, onDone: () -> Unit) -> Unit,
    onAddMember: (name: String, email: String?, role: MemberRole, onDone: () -> Unit) -> Unit,
    onToggleMemberActive: (FlatMember, Boolean) -> Unit,
    onToggleReminders: (Boolean) -> Unit,
    onPostMessage: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val semantic = LocalFlatSplitColors.current

    var otpInput by remember { mutableStateOf("") }
    var showQrScanner by remember { mutableStateOf(false) }
    var showCreateFlatDialog by remember { mutableStateOf(false) }
    var showRenameFlatDialog by remember { mutableStateOf(false) }
    var showAddMemberDialog by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showQrScanner = true
        } else {
            onPostMessage("Camera permission denied. You can still pick a QR photo or enter the 6-digit OTP.")
        }
    }

    val qrPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val decoded = QrCodeUtils.decodeQrFromUri(context, uri)
            val parsed = decoded?.let { QrCodeUtils.parseInviteInput(it) }
            if (parsed != null) {
                otpInput = parsed.code
                onJoinFlatByCode(parsed.code) { otpInput = "" }
            } else {
                onPostMessage("Could not detect a valid FlatSplit QR code in that image.")
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onToggleReminders(true)
            val count = ReminderNotificationHelper.notifyUpcomingOrOverdueBills(context, data.ledger.sectionSummaries)
            if (count > 0) {
                onPostMessage("Bill reminders enabled ($count urgent bill notice posted).")
            } else {
                onPostMessage("Bill reminders enabled.")
            }
        } else {
            onPostMessage("Notification permission declined. In-app deadline alerts remain active.")
        }
    }

    val inviteOtp = data.activeFlat.activeOtpCode
        ?.takeIf { it.isNotBlank() }
        ?: data.activeFlat.activeInviteCode.orEmpty()
    val qrBitmap = remember(inviteOtp, data.activeFlat.id) {
        if (inviteOtp.isNotBlank()) {
            QrCodeUtils.generateQrBitmap(QrCodeUtils.buildInvitePayload(inviteOtp, data.activeFlat.id), 480)
        } else null
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Logged-in User Profile
        item {
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MemberAvatar(
                        name = data.userProfile?.displayName ?: data.currentUserMember.name,
                        colorHex = data.currentUserMember.avatarColorHex,
                        photoUrl = data.userProfile?.photoUrl,
                        size = 56.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = data.userProfile?.displayName?.ifBlank { data.currentUserMember.name }
                                ?: data.currentUserMember.name,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (!data.userProfile?.email.isNullOrBlank()) {
                            Text(
                                text = data.userProfile.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                text = if (data.isCurrentUserAdmin) "Flat Admin" else "Flat Member",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary,
                            )
                            StatusPill(
                                text = data.activeFlat.name,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // 2. Flat Switcher & Group Settings
        item {
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Apartment, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Your Shared Flats", style = MaterialTheme.typography.titleMedium)
                        }
                        if (data.isCurrentUserAdmin) {
                            IconButton(onClick = { showRenameFlatDialog = true }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Rename flat")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        data.allFlats.forEach { flat ->
                            FilterChip(
                                selected = flat.id == data.activeFlat.id,
                                onClick = { if (flat.id != data.activeFlat.id) onSwitchFlat(flat.id) },
                                label = { Text(flat.name) },
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showCreateFlatDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("create_new_flat_button"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Flat")
                        }
                        if (data.activeFlat.demoFlat) {
                            OutlinedButton(
                                onClick = onClearDemoData,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.negative),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Clear Demo")
                            }
                        }
                    }
                }
            }
        }

        // 3. Group Invite QR Code & 6-Digit OTP
        item {
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Invite Roommates via QR or OTP", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Share this QR or 6-digit code so flatmates join ${data.activeFlat.name} instantly.",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText,
                            )
                        }
                    }

                    if (qrBitmap != null) {
                        Box(
                            modifier = Modifier
                                .size(196.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
                                .padding(10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Group invite QR code for ${data.activeFlat.name}",
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    if (inviteOtp.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = "6-DIGIT INVITE OTP",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = inviteOtp,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 4.sp,
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(inviteOtp))
                                        onPostMessage("Invite OTP $inviteOtp copied to clipboard.")
                                    },
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy invite OTP")
                                }
                            }
                        }
                    }

                    if (data.isCurrentUserAdmin) {
                        OutlinedButton(
                            onClick = onRefreshOtp,
                            enabled = !isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("refresh_otp_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generate Fresh 6-Digit OTP & QR")
                        }
                    }
                }
            }
        }

        // 4. Join Another Flat via QR Scan / Image / OTP
        item {
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.GroupAdd, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Join a Flat with QR or Code", style = MaterialTheme.typography.titleMedium)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = otpInput,
                            onValueChange = { otpInput = it },
                            label = { Text("Enter 6-digit OTP or code") },
                            placeholder = { Text("e.g., 482910") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("join_otp_input"),
                        )
                        Button(
                            enabled = !isSubmitting && otpInput.trim().length >= 6,
                            onClick = {
                                val parsed = QrCodeUtils.parseInviteInput(otpInput)
                                if (parsed != null) {
                                    onJoinFlatByCode(parsed.code) { otpInput = "" }
                                } else {
                                    onPostMessage("Enter a valid 6-digit OTP or invite code.")
                                }
                            },
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("join_flat_button"),
                        ) {
                            Text("Join")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val hasCam = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasCam) showQrScanner = true
                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("scan_qr_button"),
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan QR")
                        }
                        OutlinedButton(
                            onClick = {
                                qrPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("QR Photo")
                        }
                    }
                }
            }
        }

        // 5. Flatmates Directory & Admin Controls
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Flatmates (${data.members.count { it.active }} active / ${data.members.size} total)",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (data.isCurrentUserAdmin) {
                    OutlinedButton(
                        onClick = { showAddMemberDialog = true },
                        modifier = Modifier.testTag("add_member_button"),
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add")
                    }
                }
            }
        }

        items(data.members, key = { it.id }) { member ->
            val isSelf = member.id == data.currentUserMember.id
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MemberAvatar(
                        name = member.name,
                        colorHex = member.avatarColorHex,
                        photoUrl = if (member.linkedUid == data.userProfile?.uid) data.userProfile?.photoUrl else null,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isSelf) "${member.name} (You)" else member.name,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            StatusPill(
                                text = member.memberRole.name,
                                containerColor = if (member.memberRole == MemberRole.ADMIN) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (member.memberRole == MemberRole.ADMIN) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!member.active) {
                                StatusPill(
                                    text = "Inactive",
                                    containerColor = semantic.negativeContainer,
                                    contentColor = semantic.onNegativeContainer,
                                )
                            }
                        }
                        if (!member.email.isNullOrBlank()) {
                            Text(
                                text = member.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText,
                            )
                        }
                    }
                    if (data.isCurrentUserAdmin && !isSelf) {
                        TextButton(
                            onClick = { onToggleMemberActive(member, !member.active) },
                        ) {
                            Text(if (member.active) "Deactivate" else "Restore")
                        }
                    }
                }
            }
        }

        // 6. Bill Deadline Notifications
        item {
            val remindersEnabled = data.userProfile?.remindersEnabled ?: true
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Bill Deadline Alerts", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Notify when flat bills are due soon or overdue",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.mutedText,
                                )
                            }
                        }
                        Switch(
                            checked = remindersEnabled,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !ReminderNotificationHelper.hasNotificationPermission(context)
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onToggleReminders(wantEnable)
                                }
                            },
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !ReminderNotificationHelper.hasNotificationPermission(context)
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                val urgentCount = ReminderNotificationHelper.notifyUpcomingOrOverdueBills(
                                    context,
                                    data.ledger.sectionSummaries,
                                )
                                if (urgentCount == 0) {
                                    onPostMessage("All section bills are on track — no urgent deadlines right now.")
                                } else {
                                    onPostMessage("Sent reminder notification for $urgentCount upcoming/overdue bill(s).")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Run Bill Deadline Check Now")
                    }
                }
            }
        }

        // 7. Sign Out
        item {
            OutlinedButton(
                onClick = onSignOut,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.negative),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("sign_out_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sign Out")
            }
            Spacer(Modifier.height(72.dp))
        }
    }

    if (showQrScanner) {
        QrScannerDialog(
            onDismiss = { showQrScanner = false },
            onCodeDetected = { raw ->
                showQrScanner = false
                val parsed = QrCodeUtils.parseInviteInput(raw)
                if (parsed != null) {
                    otpInput = parsed.code
                    onJoinFlatByCode(parsed.code) { otpInput = "" }
                } else {
                    onPostMessage("Scanned QR is not a FlatSplit invite.")
                }
            },
        )
    }

    if (showAddMemberDialog) {
        var memName by remember { mutableStateOf("") }
        var memEmail by remember { mutableStateOf("") }
        var role by remember { mutableStateOf(MemberRole.MEMBER) }
        AlertDialog(
            onDismissRequest = { showAddMemberDialog = false },
            title = { Text("Add Flatmate") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = memName,
                        onValueChange = { memName = it },
                        label = { Text("Flatmate Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_member_name_input"),
                    )
                    OutlinedTextField(
                        value = memEmail,
                        onValueChange = { memEmail = it },
                        label = { Text("Email (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MemberRole.entries.forEach { r ->
                            FilterChip(
                                selected = role == r,
                                onClick = { role = r },
                                label = { Text(r.name) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSubmitting && memName.isNotBlank(),
                    onClick = {
                        onAddMember(memName, memEmail.ifBlank { null }, role) {
                            showAddMemberDialog = false
                        }
                    },
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddMemberDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showCreateFlatDialog) {
        var newFlatName by remember { mutableStateOf("") }
        var roommatesText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFlatDialog = false },
            title = { Text("Create New Flat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Add as many or as few flatmates as you live with. You can always add or invite more later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.mutedText,
                    )
                    OutlinedTextField(
                        value = newFlatName,
                        onValueChange = { newFlatName = it },
                        label = { Text("Flat / Group Name") },
                        placeholder = { Text("e.g., Greenview 3B") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = roommatesText,
                        onValueChange = { roommatesText = it },
                        label = { Text("Roommate Names (comma separated, optional)") },
                        placeholder = { Text("e.g., Kabir, Priya, Rohan") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSubmitting && newFlatName.isNotBlank(),
                    onClick = {
                        val names = roommatesText.split(",", "\n").map { it.trim() }.filter { it.isNotBlank() }
                        onCreateNewFlat(newFlatName, names) {
                            showCreateFlatDialog = false
                        }
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFlatDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showRenameFlatDialog) {
        var updatedName by remember { mutableStateOf(data.activeFlat.name) }
        AlertDialog(
            onDismissRequest = { showRenameFlatDialog = false },
            title = { Text("Rename Flat") },
            text = {
                OutlinedTextField(
                    value = updatedName,
                    onValueChange = { updatedName = it },
                    label = { Text("Flat Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = !isSubmitting && updatedName.isNotBlank(),
                    onClick = {
                        onRenameFlat(updatedName)
                        showRenameFlatDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameFlatDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun QrScannerDialog(
    onDismiss: () -> Unit,
    onCodeDetected: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    var handled by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { scanner.close() }
            executor.shutdown()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Scan FlatSplit Invite QR", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close scanner")
                    }
                }
                Text(
                    text = "Point your camera at a roommate's FlatSplit invite QR code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(MaterialTheme.shapes.medium)
                        .background(Color.Black),
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val previewView = PreviewView(ctx)
                            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                            cameraProviderFuture.addListener({
                                try {
                                    val cameraProvider = cameraProviderFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                    analysis.setAnalyzer(executor) { imageProxy ->
                                        val mediaImage = imageProxy.image
                                        if (mediaImage != null && !handled) {
                                            val input = InputImage.fromMediaImage(
                                                mediaImage,
                                                imageProxy.imageInfo.rotationDegrees,
                                            )
                                            scanner.process(input)
                                                .addOnSuccessListener { barcodes ->
                                                    val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                                    if (!raw.isNullOrBlank() && !handled) {
                                                        handled = true
                                                        onCodeDetected(raw)
                                                    }
                                                }
                                                .addOnCompleteListener { imageProxy.close() }
                                        } else {
                                            imageProxy.close()
                                        }
                                    }
                                    cameraProvider.unbindAll()
                                    cameraProvider.bindToLifecycle(
                                        lifecycleOwner,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        analysis,
                                    )
                                } catch (e: Exception) {
                                    Log.e("QrScanner", "Camera binding failed", e)
                                }
                            }, ContextCompat.getMainExecutor(context))
                            previewView
                        },
                    )
                }
            }
        }
    }
}
