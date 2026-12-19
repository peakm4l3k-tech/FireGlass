package com.fireglass.launcher
import androidx.compose.ui.graphics.drawscope.drawOutline

import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class Section(val title: String, val apps: List<AppEntry>)

// ---------- Liquid-glass look -------------------------------------------------------------
// Real-time blur (Modifier.blur) needs Android 12+, so on Android 9 we fake the glass cheaply:
// soft light-gradient fill + bright rim that fades, over a static aurora wallpaper.

private fun Modifier.wallpaper(): Modifier =
    this.background(Color(0xFF04050A)).drawBehind {
        fun blob(c: Color, cx: Float, cy: Float, r: Float) = drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c, c.copy(alpha = 0f)),
                center = Offset(cx, cy),
                radius = r
            ),
            radius = r,
            center = Offset(cx, cy)
        )
        blob(Color(0x663B2BFF), size.width * 0.10f, size.height * 0.05f, size.width * 0.60f)
        blob(Color(0x4D00C2FF), size.width * 0.95f, size.height * 0.95f, size.width * 0.55f)
        blob(Color(0x40C04BFF), size.width * 0.70f, size.height * 0.15f, size.width * 0.35f)
    }

/** lift is read in the draw phase only, so focus animations never trigger recomposition. */
fun Modifier.glass(shape: Shape, lift: () -> Float = { 0f }): Modifier =
    this.clip(shape).drawBehind {
        val l = lift()
        drawRect(
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.13f + 0.20f * l),
                    Color.White.copy(alpha = 0.05f + 0.10f * l)
                )
            )
        )
        drawOutline(
            outline = shape.createOutline(size, layoutDirection, this),
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.40f + 0.50f * l),
                    Color.White.copy(alpha = 0.06f + 0.20f * l)
                )
            ),
            style = Stroke(width = 1.dp.toPx() * (1f + l))
        )
    }

// ---------- Screen ------------------------------------------------------------------------

@Composable
fun HomeScreen(
    apps: List<AppEntry>,
    recents: List<String>,
    now: Long,
    onLaunch: (AppEntry) -> Unit,
    onInfo: (AppEntry) -> Unit
) {
    val ctx = LocalContext.current
    val timeFmt = remember { DateFormat.getTimeFormat(ctx) }
    val dateFmt = remember { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()) }
    val time = remember(now) { timeFmt.format(Date(now)) }
    val date = remember(now) { dateFmt.format(Date(now)) }

    val sections = remember(apps, recents) {
        val byPkg = apps.associateBy { it.pkg }
        val recent = recents.mapNotNull { byPkg[it] }
        buildList {
            if (recent.isNotEmpty()) add(Section("Recent", recent))
            val tv = apps.filter { it.tv }
            if (tv.isNotEmpty()) add(Section("TV Apps", tv))
            val other = apps.filter { !it.tv }
            if (other.isNotEmpty()) add(Section("Games & More", other))
        }
    }

    var focusDone by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().wallpaper()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item(key = "header") { Header(time, date, apps.size) }
            sections.forEachIndexed { si, section ->
                item(key = section.title) {
                    SectionRow(
                        section = section,
                        isFirstSection = si == 0,
                        focusDone = focusDone,
                        onFocused = { focusDone = true },
                        onLaunch = onLaunch,
                        onInfo = onInfo
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(time: String, date: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 48.dp, end = 48.dp, top = 26.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                time,
                style = TextStyle(
                    color = Color.White,
                    fontSize = 60.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1).sp
                )
            )
            BasicText(
                date,
                style = TextStyle(color = Color.White.copy(alpha = 0.7f), fontSize = 18.sp)
            )
        }
        Box(
            Modifier
                .glass(RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 9.dp)
        ) {
            BasicText(
                "$count apps  ·  Hold OK for app info",
                style = TextStyle(color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
            )
        }
    }
}

@Composable
private fun SectionRow(
    section: Section,
    isFirstSection: Boolean,
    focusDone: Boolean,
    onFocused: () -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onInfo: (AppEntry) -> Unit
) {
    Column {
        BasicText(
            section.title,
            modifier = Modifier.padding(start = 48.dp, top = 8.dp),
            style = TextStyle(
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            itemsIndexed(section.apps, key = { _, a -> a.pkg }) { index, app ->
                AppTile(
                    entry = app,
                    autoFocus = isFirstSection && index == 0 && !focusDone,
                    onAutoFocused = onFocused,
                    onLaunch = { onLaunch(app) },
                    onInfo = { onInfo(app) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    entry: AppEntry,
    autoFocus: Boolean,
    onAutoFocused: () -> Unit,
    onLaunch: () -> Unit,
    onInfo: () -> Unit
) {
    val ctx = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "scale"
    )
    val glow by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(240),
        label = "glow"
    )
    val icon by produceState<ImageBitmap?>(
        initialValue = IconCache.peek(entry.pkg),
        key1 = entry.pkg
    ) {
        if (value == null) value = withContext(Dispatchers.IO) { IconCache.load(ctx, entry) }
    }

    val requester = remember { FocusRequester() }
    if (autoFocus) {
        LaunchedEffect(Unit) {
            runCatching { requester.requestFocus() }
            onAutoFocused()
        }
    }

    Column(
        modifier = Modifier
            .zIndex(if (focused) 1f else 0f)
            .width(112.dp)
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onLaunch,
                onLongClick = onInfo
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .drawBehind {
                    if (glow > 0f) {
                        val c = Color(0xFF8FB8FF)
                        drawCircle(
                            Brush.radialGradient(
                                listOf(c.copy(alpha = 0.5f * glow), c.copy(alpha = 0f))
                            ),
                            radius = size.minDimension * 0.78f
                        )
                    }
                }
                .glass(RoundedCornerShape(28.dp)) { glow },
            contentAlignment = Alignment.Center
        ) {
            icon?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(18.dp))
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        BasicText(
            entry.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = 0.6f + 0.4f * glow },
            style = TextStyle(color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
        )
    }
}
