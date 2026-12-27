package bg.parking.sms

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
private fun FullScreen(title: String, onClose: () -> Unit, background: Color, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(background)) {
            content()
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.ink,
                    modifier = Modifier
                        .weight(1f)
                        .background(p.card.copy(alpha = 0.92f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
                Spacer(Modifier.width(12.dp))
                FilledTonalButton(
                    onClick = onClose,
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = p.chip, contentColor = p.ink),
                    modifier = Modifier.size(44.dp),
                    contentPadding = PaddingValues(0.dp),
                ) { Icon(Icons.Filled.Close, contentDescription = "Close") }
            }
        }
    }
}

/** Full-screen, pinch-to-zoom map of the paid parking zones. */
@Composable
fun ZonesMap(onClose: () -> Unit) {
    val p = LocalPalette.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    FullScreen("Paid parking zones", onClose, background = Color.White) {
        Image(
            painter = painterResource(R.drawable.zones_map),
            contentDescription = "Map of the blue and green parking zones in Sofia",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                    })
                }
                .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
        )
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Row(
                Modifier
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .background(p.card, RoundedCornerShape(16.dp))
                    .border(1.dp, p.border, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                MapLegend(Color(0xFF7FB2F0), Zone.BLUE)
                MapLegend(Color(0xFF8BCB6A), Zone.GREEN)
            }
        }
    }
}

@Composable
private fun MapLegend(swatch: Color, zone: Zone) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(16.dp).background(swatch, RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(zone.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
            Text("SMS ${zone.number}", fontSize = 12.sp, color = p.muted)
        }
    }
}

/** Paid hours per month and a list of every SMS that went out. */
@Composable
fun HistoryScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    var entries by remember { mutableStateOf(History.all(ctx)) }
    var confirmClear by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val thisMonth = entries.inMonthOf(now)

    FullScreen("History", onClose, background = p.background) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 80.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SummaryCard(formatMonth(now), thisMonth.total(), "${thisMonth.size} h", Modifier.weight(1f))
                    SummaryCard("All time", entries.total(), "${entries.size} h", Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
            }
            if (entries.isEmpty()) {
                item {
                    Text(
                        "No paid hours yet.",
                        color = p.muted, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                    )
                }
            }
            entries.groupBy { formatDate(it.time) }.forEach { (day, dayEntries) ->
                item {
                    Text(
                        "${day.uppercase()} · ${dayEntries.total()}",
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.muted, letterSpacing = 1.sp,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                }
                items(dayEntries) { e ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(p.card, RoundedCornerShape(14.dp))
                            .border(1.dp, p.border, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(10.dp).background(e.zone.color(), CircleShape))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${formatTime(e.time)} · ${e.zone.label}", color = p.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(e.plate, color = p.muted, fontSize = 13.sp)
                        }
                        Text(formatEur(e.zone.priceEur), color = p.ink, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (entries.isNotEmpty()) {
                item {
                    TextButton(onClick = { confirmClear = true }, modifier = Modifier.padding(top = 12.dp)) {
                        Text("Clear history", color = Danger)
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("This removes the list of past parking. It does not affect a running session.") },
            confirmButton = {
                TextButton(onClick = {
                    History.clear(ctx)
                    entries = emptyList()
                    confirmClear = false
                }) { Text("Clear", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SummaryCard(title: String, amount: String, hours: String, modifier: Modifier) {
    val p = LocalPalette.current
    Column(
        modifier
            .background(p.card, RoundedCornerShape(18.dp))
            .border(1.dp, p.border, RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Text(title, color = p.muted, fontSize = 13.sp)
        Text(amount, color = p.ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(hours, color = p.muted, fontSize = 13.sp)
    }
}
