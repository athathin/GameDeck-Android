package com.athathin.gamedeck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.athathin.gamedeck.MainViewModel
import com.athathin.gamedeck.data.Screenshot
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The Media tab: the connected PC's screenshots, newest first, as on the PC. Tap one to see it full screen. */
@Composable
fun MediaView(vm: MainViewModel) {
    // loaded when the tab opens, and again after switching PCs
    LaunchedEffect(vm.pc?.fingerprint) { vm.loadScreenshots() }

    val all = vm.screenshots
    val games = remember(all) { all.orEmpty().groupingBy { it.game ?: OTHER }.eachCount() }
    val filter = vm.screenshotGame?.takeIf { it in games }
    val shown = remember(all, filter) { all.orEmpty().filter { filter == null || (it.game ?: OTHER) == filter } }
    var viewing by remember(shown) { mutableStateOf<Int?>(null) }
    var menu by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        val message = when {
            vm.pc == null -> if (vm.savedPcs.isEmpty()) "Pair your PC to see its screenshots." else "Connect to a PC to see its screenshots."
            vm.screenshotProblem != null -> vm.screenshotProblem
            all == null -> "Looking for screenshots…"
            all.isEmpty() -> "No screenshots on ${vm.pcName} yet. They are the ones of GameDeck's Media tab on the PC."
            else -> null
        }
        if (message != null) {
            Text(message, color = Deck.Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp))
            if (all.isNullOrEmpty()) return@Column
        }

        Box(Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = { menu = true }) { Text("Showing: ${filter ?: "all games"}  ▾", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("All games  (${all.orEmpty().size})") }, onClick = { menu = false; vm.screenshotGame = null })
                // ("Other" last, like on the PC)
                for ((name, count) in games.entries.sortedBy { it.key == OTHER })
                    DropdownMenuItem(text = { Text("$name  ($count)") }, onClick = { menu = false; vm.screenshotGame = name })
            }
        }

        LazyVerticalGrid(GridCells.Adaptive(160.dp), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shown, key = { it.id }) { shot ->
                Column(Modifier.clickable { viewing = shown.indexOf(shot) }) {
                    val file = picture(vm, shot, thumbnail = true)
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Deck.Panel)) {
                        file?.let { AsyncImage(it, shot.game, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    }
                    Text(shot.game ?: OTHER, fontSize = 13.sp, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                         modifier = Modifier.padding(top = 5.dp))
                    Text(taken(shot), fontSize = 12.sp, color = Deck.Muted)
                }
            }
        }
    }

    viewing?.let { start -> Viewer(vm, shown, start) { viewing = null } }
}

private const val OTHER = "Other"

/** The picture's file once it is on the phone (null while it is on its way, or can't be had). */
@Composable
private fun picture(vm: MainViewModel, shot: Screenshot, thumbnail: Boolean): File? {
    val file by produceState<File?>(null, shot.id, thumbnail) { value = vm.screenshotFiles.fetch(shot.id, thumbnail, vm.api) }
    return file
}

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH).withZone(ZoneId.systemDefault())

private fun taken(shot: Screenshot): String =
    runCatching { dateFormat.format(Instant.parse(shot.takenUtc)) }.getOrDefault("")

/** Full screen: swipe for the next one, pinch to look closer. */
@Composable
private fun Viewer(vm: MainViewModel, shots: List<Screenshot>, start: Int, onClose: () -> Unit) {
    val pager = rememberPagerState(start) { shots.size }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { shots[it].id }) { page ->
                Zoomable(current = page == pager.settledPage) {
                    val full = picture(vm, shots[page], thumbnail = false)
                    // (the small one, already here, until the big one arrives)
                    val shown = full ?: picture(vm, shots[page], thumbnail = true)
                    shown?.let { AsyncImage(it, shots[page].game, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                    if (full == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                }
            }
            val shot = shots[pager.currentPage]
            Column(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(shot.game ?: OTHER, color = Color.White, fontSize = 14.sp)
                Text("${taken(shot)}  ·  ${pager.currentPage + 1} of ${shots.size}", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            IconButton(onClose, Modifier.align(Alignment.TopEnd).safeDrawingPadding()) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
        }
    }
}

/**
 * Pinch to zoom, drag to move around while zoomed. One finger on a picture that isn't zoomed is left alone, so the pager
 * still swipes. Leaving the page ([current] false) goes back to the whole picture.
 */
@Composable
private fun Zoomable(current: Boolean, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var moved by remember { mutableStateOf(Offset.Zero) }
    if (!current) { zoom = 1f; moved = Offset.Zero }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } > 1 || zoom > 1f) {
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                            val limit = Offset(size.width * (zoom - 1) / 2, size.height * (zoom - 1) / 2)
                            val next = moved + event.calculatePan()
                            moved = Offset(next.x.coerceIn(-limit.x, limit.x), next.y.coerceIn(-limit.y, limit.y))
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = moved.x; translationY = moved.y },
        content = content,
    )
}
