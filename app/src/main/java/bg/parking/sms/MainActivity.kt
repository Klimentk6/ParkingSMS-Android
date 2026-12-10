package bg.parking.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val GreenZone = Color(0xFF2E9E5B)
private val BlueZone = Color(0xFF1E6FD9)
private val Danger = Color(0xFFD64545)
private val Background = Color(0xFFF3F5F9)
private val Ink = Color(0xFF1B2230)
private val Muted = Color(0xFF6B7385)

private fun Zone.color() = if (this == Zone.GREEN) GreenZone else BlueZone

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = BlueZone, background = Background)) {
                Surface(Modifier.fillMaxSize(), color = Background) { ParkingScreen() }
            }
        }
    }
}

private fun settings(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

@Composable
private fun ParkingScreen() {
    val ctx = LocalContext.current
    val saved = remember { settings(ctx) }

    var plate by remember { mutableStateOf(saved.getString("plate", "").orEmpty()) }
    var zone by remember { mutableStateOf(Zone.valueOf(saved.getString("zone", Zone.GREEN.name)!!)) }
    var hours by remember { mutableIntStateOf(saved.getInt("hours", 1).coerceIn(1, zone.maxHours)) }
    var state by remember { mutableStateOf(Plan.state(ctx)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var confirmStart by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            state = Plan.state(ctx)
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) confirmStart = true
        else Toast.makeText(ctx, "SMS permission is required", Toast.LENGTH_LONG).show()
    }

    val active = state.active
    val cleanPlate = plate.uppercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    fun onMainButton() {
        when {
            active -> confirmStop = true
            cleanPlate.isEmpty() -> Toast.makeText(ctx, "Enter your license plate", Toast.LENGTH_SHORT).show()
            ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED ->
                permission.launch(Manifest.permission.SEND_SMS)
            else -> confirmStart = true
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Header(active)

            Section("License plate") {
                PlateField(plate, enabled = !active) {
                    plate = it
                    saved.edit().putString("plate", it).apply()
                }
            }

            Section("Zone") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Zone.entries.forEach { z ->
                        ZoneCard(z, selected = z == zone, enabled = !active, modifier = Modifier.weight(1f)) {
                            zone = z
                            hours = hours.coerceAtMost(z.maxHours)
                            saved.edit().putString("zone", z.name).putInt("hours", hours).apply()
                        }
                    }
                }
            }

            val runItems = runSlots(state)
            val paidUntil = if (active && runItems.isNotEmpty()) runItems.last().time + Plan.INTERVAL_MS
            else now + hours * Plan.INTERVAL_MS
            Section("Duration") {
                DurationPicker(hours, zone, enabled = !active, until = paidUntil) {
                    hours = it
                    saved.edit().putInt("hours", it).apply()
                }
            }

            val showRun = active || state.slots.any { it.status != null }
            Section(if (active) "Running" else if (showRun) "Last run" else "Schedule") {
                if (showRun) Timeline(runItems, now)
                else Timeline(Plan.sequence(zone, hours).mapIndexed { i, z -> TimelineItem(z, now + i * Plan.INTERVAL_MS, null, null) }, now)
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .background(Background)
                .navigationBarsPadding()
                .padding(20.dp)
        ) {
            val color by animateColorAsState(if (active) Danger else zone.color(), label = "button")
            Button(
                onClick = ::onMainButton,
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = color),
            ) {
                Text(
                    if (active) "STOP" else "START · ${hours}h",
                    fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                )
            }
        }
    }

    if (confirmStart) {
        val seq = Plan.sequence(zone, hours)
        AlertDialog(
            onDismissRequest = { confirmStart = false },
            title = { Text("Start parking?") },
            text = {
                Text(
                    "$cleanPlate · ${zone.label} · $hours h\n\n" +
                        "${seq.size} SMS, one every hour. The first one is sent now.\n\n" +
                        seq.groupConsecutive().joinToString(" → ") { (z, n) -> "${n}× ${z.number}" }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmStart = false
                    Plan.start(ctx, cleanPlate, seq)
                    state = Plan.state(ctx)
                }) { Text("Start") }
            },
            dismissButton = { TextButton(onClick = { confirmStart = false }) { Text("Cancel") } },
        )
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop parking?") },
            text = { Text("No more SMS will be sent. Time already paid for is not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    Plan.stop(ctx)
                    state = Plan.state(ctx)
                }) { Text("Stop", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Header(active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
        Box(
            Modifier.size(48.dp).background(BlueZone, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) { Text("P", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Parking SMS", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("Sofia · pay by SMS", fontSize = 14.sp, color = Muted)
        }
        if (active) {
            Text(
                "ACTIVE",
                color = GreenZone, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(GreenZone.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Muted, letterSpacing = 1.sp)
        content()
    }
}

@Composable
private fun PlateField(value: String, enabled: Boolean, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(14.dp))
            .border(2.dp, Ink, RoundedCornerShape(14.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(36.dp)
                .height(64.dp)
                .background(Color(0xFF003399), RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Text("BG", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        }
        TextField(
            value = value,
            onValueChange = { onChange(it.uppercase(Locale.ROOT).take(10)) },
            enabled = enabled,
            singleLine = true,
            placeholder = {
                Text("CB 1234 AB", fontSize = 26.sp, fontFamily = FontFamily.Monospace, color = Muted.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            },
            textStyle = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 26.sp,
                textAlign = TextAlign.Center, color = Ink, letterSpacing = 2.sp,
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent, disabledTextColor = Ink,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ZoneCard(zone: Zone, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) zone.color() else Color.White, label = "zoneBg")
    val fg = if (selected) Color.White else Ink
    Card(
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = bg),
        border = if (selected) null else BorderStroke(1.dp, Color(0xFFE1E5EC)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Box(Modifier.size(14.dp).background(if (selected) Color.White else zone.color(), CircleShape))
            Spacer(Modifier.height(12.dp))
            Text(zone.label, color = fg, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("SMS ${zone.number}", color = fg.copy(alpha = 0.75f), fontSize = 13.sp)
            Text("1–${zone.maxHours} hours", color = fg.copy(alpha = 0.75f), fontSize = 13.sp)
        }
    }
}

@Composable
private fun DurationPicker(hours: Int, zone: Zone, enabled: Boolean, until: Long, onChange: (Int) -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE1E5EC)),
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            StepButton("−", zone.color(), enabled && hours > 1) { onChange(hours - 1) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "$hours ${if (hours == 1) "hour" else "hours"}",
                    fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink,
                )
                Text("until ~${formatTime(until)}", fontSize = 13.sp, color = Muted)
            }
            StepButton("+", zone.color(), enabled && hours < zone.maxHours) { onChange(hours + 1) }
        }
    }
}

@Composable
private fun StepButton(label: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = color.copy(alpha = 0.14f), contentColor = color),
        shape = CircleShape,
        modifier = Modifier.size(56.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
    ) { Text(label, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
}

private data class TimelineItem(val zone: Zone, val time: Long, val status: SmsStatus?, val error: String?)

private fun runSlots(state: PlanState): List<TimelineItem> {
    val expected = state.nextAt
    return state.slots.mapIndexed { i, s ->
        val time = s.time ?: if (state.active && i >= state.nextIndex) {
            (expected + (i - state.nextIndex) * Plan.INTERVAL_MS)
        } else 0L
        TimelineItem(s.zone, time, s.status, s.error)
    }
}

@Composable
private fun Timeline(items: List<TimelineItem>, now: Long) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE1E5EC)),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            items.forEachIndexed { i, item ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(28.dp).background(item.zone.color().copy(alpha = 0.14f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Text("${i + 1}", color = item.zone.color(), fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.zone.label, fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 15.sp)
                        Text(
                            "SMS ${item.zone.number}" + if (item.time > 0) " · ${formatTime(item.time)}" else "",
                            color = Muted, fontSize = 13.sp,
                        )
                    }
                    StatusChip(item, now)
                }
            }
        }
    }
}

@Composable
private fun StatusChip(item: TimelineItem, now: Long) {
    val (text, color) = when (item.status) {
        SmsStatus.SENT -> "Sent" to GreenZone
        SmsStatus.FAILED -> "Failed" + (item.error?.let { " ($it)" } ?: "") to Danger
        SmsStatus.SENDING -> "Sending…" to BlueZone
        null -> when {
            item.time > now + 30_000 -> "in ${formatDuration(item.time - now)}" to Muted
            item.time > 0 -> "Now" to Muted
            else -> "Skipped" to Muted
        }
    }
    Text(
        text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.background(color.copy(alpha = 0.10f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private fun formatTime(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

private fun formatDuration(ms: Long): String {
    val totalMin = (ms / 60_000).toInt()
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

private fun List<Zone>.groupConsecutive(): List<Pair<Zone, Int>> =
    fold(mutableListOf<Pair<Zone, Int>>()) { acc, z ->
        if (acc.isNotEmpty() && acc.last().first == z) acc[acc.lastIndex] = z to acc.last().second + 1 else acc.add(z to 1)
        acc
    }
