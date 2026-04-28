package com.example.blockify

import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.blockify.ui.theme.BlockifyTheme

class MainActivity : ComponentActivity() {

    private val vpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) startVpn()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BlockifyTheme { AppBlockerScreen() } }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun AppBlockerScreen() {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        
        var searchQuery by remember { mutableStateOf("") }
        val allApps = remember { getInstalledApps(context) }
        val filteredApps = allApps.filter { it.name.contains(searchQuery, ignoreCase = true) }
        val blockedApps = remember { mutableStateListOf<String>() }
        
        var showTimePicker by remember { mutableStateOf<String?>(null) }
        var hasUsagePermission by remember { mutableStateOf(checkUsageStatsPermission()) }
        var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
        var isServiceRunning by remember { mutableStateOf(MyVpnService.isRunning) }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    hasUsagePermission = checkUsageStatsPermission()
                    hasOverlayPermission = Settings.canDrawOverlays(context)
                    isServiceRunning = MyVpnService.isRunning
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val primaryColor = Color(0xFF6366F1)
        val bgGradient = Brush.verticalGradient(listOf(Color(0xFFF8FAFC), Color(0xFFE2E8F0)))

        LaunchedEffect(Unit) {
            refreshBlockedList(blockedApps)
        }

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            "BLOCKIFY PRO",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp,
                            color = primaryColor
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color.Transparent)
                )
            },
            containerColor = Color.Transparent
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().background(bgGradient).padding(padding)) {
                Column {
                    StatusCard(blockedApps.size, isServiceRunning)

                    if (!hasUsagePermission || !hasOverlayPermission) {
                        PermissionSection(hasUsagePermission, hasOverlayPermission)
                    }

                    // Luxury Search Bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                            .shadow(8.dp, RoundedCornerShape(24.dp)),
                        placeholder = { Text("Search apps to secure...", color = Color.Gray) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = primaryColor) },
                        shape = RoundedCornerShape(24.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White,
                            focusedBorderColor = primaryColor,
                            unfocusedBorderColor = Color.Transparent,
                            cursorColor = primaryColor
                        )
                    )

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 130.dp, top = 10.dp)
                    ) {
                        items(filteredApps) { app ->
                            AppCard(app, blockedApps.contains(app.packageName)) { isChecked ->
                                if (isChecked) {
                                    showTimePicker = app.packageName
                                } else {
                                    if (canUnblock(app.packageName)) {
                                        removeBlock(app.packageName)
                                        refreshBlockedList(blockedApps)
                                        if (isServiceRunning) startVpn()
                                    } else {
                                        Toast.makeText(context, "Timer active! Protection is locked.", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    }
                }

                // HIGH-END FLOATING HUB
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(24.dp)
                        .shadow(20.dp, RoundedCornerShape(32.dp)),
                    shape = RoundedCornerShape(32.dp),
                    color = Color.White
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(primaryColor.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = primaryColor, modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("System Guard", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Color.Black)
                            Text(
                                if (isServiceRunning) "ACTIVE PROTECTION" else "READY TO SECURE",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp,
                                color = if (isServiceRunning) Color(0xFF10B981) else Color.Gray
                            )
                        }
                        
                        Button(
                            onClick = { 
                                if (hasUsagePermission && hasOverlayPermission) {
                                    if (isServiceRunning) {
                                        stopService(Intent(context, MyVpnService::class.java))
                                        isServiceRunning = false
                                        Toast.makeText(context, "Protection Disabled", Toast.LENGTH_SHORT).show()
                                    } else {
                                        if (blockedApps.isEmpty()) {
                                            Toast.makeText(context, "Select apps to block first", Toast.LENGTH_SHORT).show()
                                        } else {
                                            startVpnFlow()
                                            isServiceRunning = true
                                        }
                                    }
                                } else {
                                    Toast.makeText(context, "Permissions required!", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = if (isServiceRunning) Color.Gray else primaryColor)
                        ) {
                            Text(if (isServiceRunning) "STOP" else "START", fontWeight = FontWeight.Black)
                        }
                    }
                }

                // LUXURY TIME PICKER
                if (showTimePicker != null) {
                    LuxuryTimeDialog(
                        onDismiss = { showTimePicker = null },
                        onTimeSelected = { mins ->
                            saveBlock(showTimePicker!!, mins)
                            refreshBlockedList(blockedApps)
                            if (isServiceRunning) startVpn()
                            showTimePicker = null
                            Toast.makeText(context, "Locked for $mins minutes", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }

    @Composable
    fun StatusCard(count: Int, isActive: Boolean) {
        val color = if (isActive) Color(0xFF6366F1) else Color.Gray
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .shadow(12.dp, RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Row(modifier = Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(color.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isActive) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(Modifier.width(20.dp))
                Column {
                    Text(
                        "$count Apps Restricted",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = Color.Black
                    )
                    Text(
                        if (isActive) "Focus mode is currently active" else "Setup your focus plan to begin",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = Color.DarkGray
                    )
                }
            }
        }
    }

    @Composable
    fun PermissionSection(usage: Boolean, overlay: Boolean) {
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(
                "ACTION REQUIRED",
                fontWeight = FontWeight.Black,
                color = Color(0xFFEF4444),
                fontSize = 12.sp,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!usage) PermissionButton("USAGE ACCESS", Icons.Default.BarChart) { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                if (!overlay) PermissionButton("OVERLAY POPUP", Icons.Default.Layers) { 
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) 
                }
            }
        }
    }

    @Composable
    fun PermissionButton(label: String, icon: ImageVector, onClick: () -> Unit) {
        Button(
            onClick = onClick,
            modifier = Modifier.height(40.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444).copy(alpha = 0.1f), contentColor = Color(0xFFEF4444)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Black)
        }
    }

    @Composable
    fun AppCard(app: AppInfo, isBlocked: Boolean, onToggle: (Boolean) -> Unit) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .shadow(2.dp, RoundedCornerShape(24.dp)),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    bitmap = app.icon.toBitmap().asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.name, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = Color.Black)
                    Text(
                        if (isBlocked) "PROTECTED BY TIMER" else "NOT RESTRICTED",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isBlocked) Color(0xFF6366F1) else Color.LightGray
                    )
                }
                Switch(
                    checked = isBlocked, 
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF6366F1),
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0xFFE2E8F0)
                    )
                )
            }
        }
    }

    @Composable
    fun LuxuryTimeDialog(onDismiss: () -> Unit, onTimeSelected: (Int) -> Unit) {
        AlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(32.dp),
            containerColor = Color.White,
            title = {
                Text(
                    "Set Duration",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            text = {
                Text(
                    "Choose how long to block this app. You cannot disable the block or uninstall Blockify until the timer expires.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = Color.DarkGray
                )
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val times = listOf(1 to "1 Minute (Test)", 15 to "15 Minutes", 30 to "30 Minutes", 60 to "1 Hour")
                    times.forEach { (mins, label) ->
                        Button(
                            onClick = { onTimeSelected(mins) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp, horizontal = 12.dp)
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1))
                        ) {
                            Text(label, fontWeight = FontWeight.Black, fontSize = 15.sp)
                        }
                    }
                }
            }
        )
    }

    private fun refreshBlockedList(list: MutableList<String>) {
        val prefs = getSharedPreferences("BlockifyPrefs", Context.MODE_PRIVATE)
        val saved = prefs.getStringSet("blocked_packages", emptySet()) ?: emptySet()
        list.clear()
        list.addAll(saved)
    }

    private fun saveBlock(pkg: String, mins: Int) {
        val prefs = getSharedPreferences("BlockifyPrefs", Context.MODE_PRIVATE)
        val blocked = prefs.getStringSet("blocked_packages", emptySet())?.toMutableSet() ?: mutableSetOf()
        blocked.add(pkg)
        val expiry = System.currentTimeMillis() + (mins * 60 * 1000)
        prefs.edit().putStringSet("blocked_packages", blocked).putLong("expiry_$pkg", expiry).apply()
    }

    private fun removeBlock(pkg: String) {
        val prefs = getSharedPreferences("BlockifyPrefs", Context.MODE_PRIVATE)
        val blocked = prefs.getStringSet("blocked_packages", emptySet())?.toMutableSet() ?: mutableSetOf()
        blocked.remove(pkg)
        prefs.edit().putStringSet("blocked_packages", blocked).remove("expiry_$pkg").apply()
    }

    private fun canUnblock(pkg: String): Boolean {
        val prefs = getSharedPreferences("BlockifyPrefs", Context.MODE_PRIVATE)
        val expiry = prefs.getLong("expiry_$pkg", 0)
        return System.currentTimeMillis() >= expiry
    }

    data class AppInfo(val name: String, val packageName: String, val icon: Drawable)

    private fun getInstalledApps(context: Context): List<AppInfo> {
        val pm = context.packageManager
        return pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != packageName }
            .map { AppInfo(it.loadLabel(pm).toString(), it.packageName, it.loadIcon(pm)) }
            .sortedBy { it.name }
    }

    private fun checkUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun startVpnFlow() {
        val intent = VpnService.prepare(this)
        if (intent != null) vpnLauncher.launch(intent) else startVpn()
    }

    private fun startVpn() {
        val intent = Intent(this, MyVpnService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
