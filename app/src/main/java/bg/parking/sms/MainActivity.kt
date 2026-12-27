package bg.parking.sms

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ParkingTheme {
                Surface(Modifier.fillMaxSize(), color = LocalPalette.current.background) { ParkingScreen() }
            }
        }
    }
}

@Composable
private fun ParkingScreen() {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val saved = remember { Settings.prefs(ctx) }

    var plate by remember { mutableStateOf(saved.getString("plate", "").orEmpty()) }
    var zone by remember { mutableStateOf(Zone.valueOf(saved.getString("zone", Zone.GREEN.name)!!)) }
    var hours by remember { mutableIntStateOf(saved.getInt("hours", 1).coerceIn(1, zone.maxHours)) }
    var cars by remember { mutableStateOf(Settings.cars(ctx)) }
    var simId by remember { mutableIntStateOf(Settings.simId(ctx)) }
    var sims by remember { mutableStateOf(Sims.list(ctx)) }
    var state by remember { mutableStateOf(Plan.state(ctx)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var confirmStart by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    var showMap by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var carToRemove by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            state = Plan.state(ctx)
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val startPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.SEND_SMS] != false &&
            ctx.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        ) confirmStart = true
        else Toast.makeText(ctx, "SMS permission is required", Toast.LENGTH_LONG).show()
    }
    val phonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        sims = Sims.list(ctx)
    }

    val active = state.active
    val ongoing = state.isOngoing(now)
    // When the zone is free right now, the session is scheduled to start when it becomes paid.
    val startAt: Long? = if (zone.availableHours(now) > 0) null else zone.nextPaidStart(now)
    val reference = startAt ?: now
    val available = zone.availableHours(reference)
    val effectiveHours = if (active) state.slots.size else hours.coerceIn(1, available.coerceAtLeast(1))
    val cleanPlate = Plates.normalize(plate)
    val plateCheck = Plates.check(cleanPlate)

    fun onMainButton() {
        val missing = buildList {
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.RECEIVE_SMS)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        when {
            active -> confirmStop = true
            plateCheck is PlateCheck.Empty -> Toast.makeText(ctx, "Enter your license plate", Toast.LENGTH_SHORT).show()
            plateCheck is PlateCheck.Invalid -> Toast.makeText(ctx, plateCheck.message, Toast.LENGTH_LONG).show()
            missing.isNotEmpty() -> startPermissions.launch(missing.toTypedArray())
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
            Header(state, now, onMap = { showMap = true }, onHistory = { showHistory = true })

            if (ongoing || state.scheduled) {
                SessionCard(state, now) {
                    if (Plan.extend(ctx)) state = Plan.state(ctx)
                    else Toast.makeText(ctx, "Cannot add another hour", Toast.LENGTH_SHORT).show()
                }
            }

            Section("License plate") {
                PlateField(plate, invalid = plateCheck is PlateCheck.Invalid, enabled = !active) {
                    plate = it
                    saved.edit().putString("plate", it).apply()
                }
                PlateHint(plateCheck)
                CarChips(
                    cars = cars,
                    current = cleanPlate,
                    enabled = !active,
                    onSelect = { plate = it; saved.edit().putString("plate", it).apply() },
                    onSave = { Settings.saveCar(ctx, cleanPlate); cars = Settings.cars(ctx) },
                    onRemove = { carToRemove = it },
                )
            }

            if (Sims.slotCount(ctx) > 1) {
                Section("SIM card") {
                    SimPicker(
                        sims = sims,
                        selected = simId,
                        enabled = !active,
                        onRequestPermission = { phonePermission.launch(Manifest.permission.READ_PHONE_STATE) },
                        onSelect = { simId = it; Settings.setSimId(ctx, it) },
                    )
                }
            }

            Section("Zone") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Zone.entries.forEach { z ->
                        ZoneCard(z, selected = z == zone, enabled = !active, now = now, modifier = Modifier.weight(1f)) {
                            zone = z
                            hours = hours.coerceAtMost(z.maxHours)
                            saved.edit().putString("zone", z.name).putInt("hours", hours).apply()
                        }
                    }
                }
            }

            Section("Duration") {
                val sequence = if (active) state.slots.map { it.zone } else Plan.sequence(zone, effectiveHours)
                DurationPicker(
                    hours = effectiveHours,
                    max = available,
                    zone = zone,
                    enabled = !active,
                    from = if (active) state.slotTime(0) else reference,
                    until = if (active) state.endsAt else reference + effectiveHours * Plan.INTERVAL_MS,
                    scheduledFrom = if (active) null else startAt,
                    zonePaidUntil = zone.paidUntil(reference),
                    total = sequence.totalPrice(),
                    now = now,
                ) {
                    hours = it
                    saved.edit().putInt("hours", it).apply()
                }
            }

            val showRun = active || state.slots.any { it.status != null }
            Section(
                when {
                    state.scheduled -> "Scheduled"
                    active -> "Running"
                    showRun -> "Last run"
                    else -> "Schedule"
                }
            ) {
                if (showRun) {
                    Timeline(state.slots.indices.map { TimelineItem(state.slots[it].zone, state.slotTime(it), state.slots[it].status, state.slots[it].error) }, now)
                } else {
                    Timeline(Plan.sequence(zone, effectiveHours).mapIndexed { i, z -> TimelineItem(z, reference + i * Plan.INTERVAL_MS, null, null) }, now)
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .background(p.background)
                .navigationBarsPadding()
                .padding(20.dp)
        ) {
            val color by animateColorAsState(if (active) Danger else zone.color(), label = "button")
            Button(
                onClick = ::onMainButton,
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
            ) {
                Text(
                    when {
                        state.scheduled -> "CANCEL SCHEDULE"
                        active -> "STOP"
                        startAt != null -> "SCHEDULE · ${formatDayTime(startAt, now).uppercase()} · ${effectiveHours}h"
                        else -> "START · ${effectiveHours}h"
                    },
                    fontSize = if (startAt != null && !active) 16.sp else 20.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.sp, textAlign = TextAlign.Center,
                )
            }
        }
    }

    if (confirmStart) {
        val seq = Plan.sequence(zone, effectiveHours)
        AlertDialog(
            onDismissRequest = { confirmStart = false },
            title = { Text(if (startAt != null) "Schedule parking?" else "Start parking?") },
            text = {
                Text(
                    "$cleanPlate · ${zone.label} · $effectiveHours h\n\n" +
                        (if (startAt != null) "The zone is free now. The first SMS is sent at ${formatDayTime(startAt, now)}, then one every hour.\n"
                        else "${seq.size} SMS, one every hour. The first one is sent now.\n") +
                        "Total: ${seq.totalPrice()}\n\n" +
                        seq.groupConsecutive().joinToString(" → ") { (z, n) -> "${n}× ${z.number}" }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmStart = false
                    if (cleanPlate !in cars) { Settings.saveCar(ctx, cleanPlate); cars = Settings.cars(ctx) }
                    Plan.start(ctx, cleanPlate, zone, seq, startAt)
                    state = Plan.state(ctx)
                }) { Text(if (startAt != null) "Schedule" else "Start") }
            },
            dismissButton = { TextButton(onClick = { confirmStart = false }) { Text("Cancel") } },
        )
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(if (state.scheduled) "Cancel schedule?" else "Stop parking?") },
            text = {
                Text(
                    if (state.scheduled) "No SMS will be sent."
                    else "No more SMS will be sent. Time already paid for is not affected."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    Plan.stop(ctx)
                    state = Plan.state(ctx)
                }) { Text(if (state.scheduled) "Cancel schedule" else "Stop", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Back") } },
        )
    }

    carToRemove?.let { car ->
        AlertDialog(
            onDismissRequest = { carToRemove = null },
            title = { Text("Remove $car?") },
            text = { Text("It will no longer be listed under saved plates. Parking history is not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    Settings.removeCar(ctx, car)
                    cars = Settings.cars(ctx)
                    carToRemove = null
                }) { Text("Remove", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { carToRemove = null }) { Text("Cancel") } },
        )
    }

    if (showMap) ZonesMap(onClose = { showMap = false })
    if (showHistory) HistoryScreen(onClose = { showHistory = false })
}

@Composable
private fun Header(state: PlanState, now: Long, onMap: () -> Unit, onHistory: () -> Unit) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))) {
            Image(painterResource(R.drawable.ic_launcher_bg), contentDescription = null, modifier = Modifier.fillMaxSize())
            Image(
                painterResource(R.drawable.ic_launcher_fg), contentDescription = "Parking SMS",
                modifier = Modifier.fillMaxSize().scale(1.5f),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Parking SMS", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.ink)
            when {
                state.scheduled -> Text("● Scheduled", fontSize = 13.sp, color = BlueZone, fontWeight = FontWeight.SemiBold)
                state.isOngoing(now) -> Text("● Parking active", fontSize = 13.sp, color = GreenZone, fontWeight = FontWeight.SemiBold)
                else -> Text("Sofia · pay by SMS", fontSize = 13.sp, color = p.muted)
            }
        }
        HeaderButton(onClick = onHistory) {
            Icon(Icons.Filled.DateRange, contentDescription = "History", modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(8.dp))
        HeaderButton(onClick = onMap) {
            Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Map", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun HeaderButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = BlueZone.copy(alpha = 0.14f), contentColor = BlueZone),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) { content() }
}

/** Countdown for a running or scheduled session, with "+1 hour". */
@Composable
private fun SessionCard(state: PlanState, now: Long, onExtend: () -> Unit) {
    val zone = state.baseZone ?: return
    val extension = state.nextExtension(now)
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = zone.color()),
    ) {
        Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (state.scheduled) {
                    Text("Starts ${formatDayTime(state.nextAt, now)}", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("in ${formatDuration(state.nextAt - now)} · ${state.plate}", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                } else {
                    Text("Paid until ${formatTime(state.paidEnd)}", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${formatDuration(state.paidEnd - now)} left" +
                            (if (state.active) " · next SMS in ${formatDuration(state.nextAt - now)}" else "") +
                            " · ${state.plate}",
                        color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp,
                    )
                    if (state.active && state.endsAt > state.paidEnd) {
                        Text("Planned until ${formatTime(state.endsAt)}", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                    }
                }
            }
            if (extension != null && !state.scheduled) {
                Spacer(Modifier.width(12.dp))
                FilledTonalButton(
                    onClick = onExtend,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White, contentColor = zone.color()),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("+1 hour", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(formatEur(extension.priceEur), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.muted, letterSpacing = 1.sp)
        content()
    }
}

@Composable
private fun PlateField(value: String, invalid: Boolean, enabled: Boolean, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(14.dp))
            .border(2.dp, if (invalid) Danger else PlateInk, RoundedCornerShape(14.dp)),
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
            onValueChange = { onChange(Plates.normalize(it)) },
            enabled = enabled,
            singleLine = true,
            placeholder = {
                Text(
                    "CB 1234 AB", fontSize = 26.sp, fontFamily = FontFamily.Monospace, color = PlateInk.copy(alpha = 0.3f),
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                )
            },
            textStyle = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 26.sp,
                textAlign = TextAlign.Center, color = PlateInk, letterSpacing = 2.sp,
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent, disabledTextColor = PlateInk,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent, cursorColor = PlateInk,
            ),
            modifier = Modifier.weight(1f),
        )
    }
}

/** Region of a valid plate, or what is wrong with an invalid one. */
@Composable
private fun PlateHint(check: PlateCheck) {
    val p = LocalPalette.current
    when (check) {
        PlateCheck.Empty -> Text(
            "Bulgarian plate: region code + 4 digits + 2 letters",
            color = p.muted, fontSize = 13.sp,
        )
        is PlateCheck.Valid -> Text("✓ ${check.region}", color = GreenZone, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        is PlateCheck.Invalid -> Text(check.message, color = Danger, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Saved license plates: tap to use, tap the cross (or long-press) to remove. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CarChips(
    cars: List<String>,
    current: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onSave: () -> Unit,
    onRemove: (String) -> Unit,
) {
    val p = LocalPalette.current
    if (cars.isEmpty() && !Plates.isValid(current)) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        cars.forEach { car ->
            val selected = car == current
            val fg = if (selected) p.background else p.ink
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) p.ink else p.chip)
                    .combinedClickable(enabled = enabled, onClick = { onSelect(car) }, onLongClick = { onRemove(car) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    car,
                    color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                )
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = enabled) { onRemove(car) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Close, contentDescription = "Remove $car",
                        tint = fg.copy(alpha = if (enabled) 0.7f else 0.3f), modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        if (Plates.isValid(current) && current !in cars) {
            Text(
                "+ Save $current",
                color = BlueZone, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .border(1.dp, BlueZone.copy(alpha = 0.4f), RoundedCornerShape(50))
                    .clickable(enabled = enabled, onClick = onSave)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SimPicker(
    sims: List<Sim>,
    selected: Int,
    enabled: Boolean,
    onRequestPermission: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val p = LocalPalette.current
    if (sims.isEmpty()) {
        Text(
            "Using the default SIM for SMS. Tap to choose another one.",
            color = BlueZone, fontSize = 14.sp,
            modifier = Modifier.clickable(enabled = enabled, onClick = onRequestPermission).padding(vertical = 4.dp),
        )
        return
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (listOf(Sim(-1, "Default")) + sims).forEach { sim ->
            val isSelected = sim.id == selected
            Text(
                sim.name,
                color = if (isSelected) Color.White else p.ink,
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .background(if (isSelected) BlueZone else p.chip, RoundedCornerShape(50))
                    .clickable(enabled = enabled) { onSelect(sim.id) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun ZoneCard(zone: Zone, selected: Boolean, enabled: Boolean, now: Long, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val bg by animateColorAsState(if (selected) zone.color() else p.card, label = "zoneBg")
    val fg = if (selected) Color.White else p.ink
    Card(
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = bg),
        border = if (selected) null else BorderStroke(1.dp, p.border),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).background(if (selected) Color.White else zone.color(), CircleShape))
                Spacer(Modifier.weight(1f))
                val paid = zone.isPaid(now)
                Text(
                    if (paid) "PAID NOW" else "FREE NOW",
                    color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
                    modifier = Modifier
                        .background(fg.copy(alpha = if (paid) 0.16f else 0.08f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(zone.label, color = fg, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("SMS ${zone.number} · up to ${zone.maxHours} h", color = fg.copy(alpha = 0.75f), fontSize = 13.sp)
            Text(zone.price, color = fg.copy(alpha = 0.75f), fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            zone.paidHours.forEach {
                Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    Text(it.daysLabel, color = fg.copy(alpha = 0.75f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(it.timeLabel, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun DurationPicker(
    hours: Int,
    max: Int,
    zone: Zone,
    enabled: Boolean,
    from: Long,
    until: Long,
    scheduledFrom: Long?,
    zonePaidUntil: Long?,
    total: String,
    now: Long,
    onChange: (Int) -> Unit,
) {
    val p = LocalPalette.current
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = p.card),
        border = BorderStroke(1.dp, p.border),
    ) {
        if (scheduledFrom != null) {
            Text(
                "Free now · paid from ${formatDayTime(scheduledFrom, now)}",
                color = zone.color(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(zone.color().copy(alpha = 0.10f))
                    .padding(vertical = 8.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            StepButton("−", zone.color(), enabled && hours > 1) { onChange(hours - 1) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "$hours ${if (hours == 1) "hour" else "hours"}",
                    fontSize = 28.sp, fontWeight = FontWeight.Bold, color = p.ink,
                )
                Text("${formatDayTime(from, now)} – ${formatTime(until)}", fontSize = 13.sp, color = p.muted)
                Text(
                    "Total: $total",
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink,
                    modifier = Modifier.padding(top = 6.dp),
                )
                if (enabled && max < zone.maxHours && zonePaidUntil != null) {
                    Text("Paid zone ends at ${formatTime(zonePaidUntil)}", fontSize = 12.sp, color = zone.color())
                }
            }
            StepButton("+", zone.color(), enabled && hours < max) { onChange(hours + 1) }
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
        contentPadding = PaddingValues(0.dp),
    ) { Text(label, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
}

private data class TimelineItem(val zone: Zone, val time: Long, val status: SmsStatus?, val error: String?)

@Composable
private fun Timeline(items: List<TimelineItem>, now: Long) {
    val p = LocalPalette.current
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = p.card),
        border = BorderStroke(1.dp, p.border),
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
                        Text(item.zone.label, fontWeight = FontWeight.SemiBold, color = p.ink, fontSize = 15.sp)
                        Text(
                            "SMS ${item.zone.number}" + if (item.time > 0) " · ${formatDayTime(item.time, now)}" else "",
                            color = p.muted, fontSize = 13.sp,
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
    val p = LocalPalette.current
    val (text, color) = when (item.status) {
        SmsStatus.CONFIRMED -> "Confirmed ✓" to GreenZone
        SmsStatus.SENT -> "Sent" to GreenZone
        SmsStatus.FAILED -> "Failed" + (item.error?.let { " ($it)" } ?: "") to Danger
        SmsStatus.SENDING -> "Sending…" to BlueZone
        SmsStatus.SKIPPED -> "Free · skipped" to p.muted
        null -> when {
            item.time > now + 30_000 -> "in ${formatDuration(item.time - now)}" to p.muted
            item.time > 0 -> "Now" to p.muted
            else -> "—" to p.muted
        }
    }
    Text(
        text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private fun List<Zone>.groupConsecutive(): List<Pair<Zone, Int>> =
    fold(mutableListOf<Pair<Zone, Int>>()) { acc, z ->
        if (acc.isNotEmpty() && acc.last().first == z) acc[acc.lastIndex] = z to acc.last().second + 1 else acc.add(z to 1)
        acc
    }
