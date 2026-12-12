package app.narrio.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import app.narrio.R
import app.narrio.domain.Audiobook

/** Covers already decoded this session render immediately, so shared transitions never flash a fallback. */
private val loadedCovers = java.util.Collections.synchronizedSet(HashSet<String>())

@Composable
private fun CoverPlaceholderMark(size: androidx.compose.ui.unit.Dp = 44.dp) =
    Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(size), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .35f))

@Composable
fun BookCover(book: Audiobook, modifier: Modifier = Modifier, large: Boolean = false, blank: Boolean = false, cacheOnly: Boolean = false) {
    // A cover still being decided is a plain book shape, never drawn art that could pass for the real cover.
    if (blank) {
        // The page below already says what it's finding, so the shape holds only a quiet book mark.
        Box(modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center) { CoverPlaceholderMark() }
        return
    }
    val key = book.title.lowercase()
    val binding = remember(key, book.author) { ("$key|${book.author}".hashCode() and Int.MAX_VALUE) }
    val palette = when {
        "pride" in key -> Pair(Color(0xFF694851), Color(0xFFEAD7B4))
        "sherlock" in key -> Pair(Color(0xFFD0BB8F), Color(0xFF223632))
        "gatsby" in key -> Pair(Color(0xFF164246), Color(0xFFEEC984))
        "dracula" in key -> Pair(Color(0xFF58282C), Color(0xFFF2D9B6))
        "alice" in key -> Pair(Color(0xFF5B7891), Color(0xFFF4E4BE))
        else -> bindings[binding % bindings.size]
    }
    val curated = listOf("secret garden", "pride", "sherlock", "gatsby", "dracula", "alice").any { it in key }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(8.dp))) {
        val tiny = maxWidth < 100.dp
        var coverLoaded by remember(book.coverUrl) { mutableStateOf(book.coverUrl in loadedCovers) }
        // Drawn art stands in only for a book with no cover, or one that failed to load; a loading cover is a plain shape.
        // A recording's large cover stays plain too, so a drawn tile never passes for yet another edition of it.
        var failed by remember(book.coverUrl) { mutableStateOf(false) }
        // A recording's large cover (one found for the book, described yet or not) never falls back to drawn art, so a
        // cover that's slow or fails to load shows the same quiet shape on the book page, in the player, and docked.
        val drawn = (book.coverUrl.isBlank() || failed) && !(large && (book.sources.isNotEmpty() || book.provider != "catalog"))
        Box(Modifier.matchParentSize().background(if (drawn) palette.first else MaterialTheme.colorScheme.surfaceContainerHighest))
        val reveal by animateFloatAsState(if (coverLoaded) 1f else 0f, tween(Motion.MEDIUM, easing = Motion.EmphasizedDecelerate), label = "cover")
        // A cover that changes in place (a recording's own art replacing the catalog's) keeps the last art showing
        // until the new one arrives, rather than flashing the drawn fallback in between.
        var lastLoaded by remember(book.id) { mutableStateOf<String?>(null) }
        // A replacement that fails stops the bridge, so the old art never stands in for the new book indefinitely.
        val previous = lastLoaded?.takeIf { !cacheOnly && !failed && it != book.coverUrl && it in loadedCovers }
        val fallback = reveal < 1f && previous == null && drawn
        // A large cover still on its way holds a quiet book mark, so the shape never reads as a broken image.
        // Any art bridging the change draws over it, so the mark shows only while nothing else does.
        // A thumbnail still loading carries a smaller mark, so no size ever looks like a broken image.
        if (!drawn && !coverLoaded) Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) { CoverPlaceholderMark(if (large) 44.dp else if (tiny) 16.dp else 24.dp) }
        if (fallback && "secret garden" in key) {
            Image(painterResource(R.drawable.secret_garden), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0xBD091A13), Color.Transparent, Color(0xD90B1C15)))))
        } else if (fallback && !curated) {
            BookBinding(book.title, binding, palette.second, tiny, Modifier.matchParentSize())
        } else if (fallback) {
            Canvas(Modifier.matchParentSize()) {
                val w = size.width; val h = size.height
                when {
                    "gatsby" in key -> {
                        for (i in 0..5) {
                            val inset = w * (0.12f + i * 0.045f)
                            drawLine(palette.second.copy(alpha = .55f), Offset(inset, h*.52f), Offset(w*.5f, h*.77f+i*h*.028f), 2f)
                            drawLine(palette.second.copy(alpha = .55f), Offset(w-inset, h*.52f), Offset(w*.5f, h*.77f+i*h*.028f), 2f)
                        }
                        drawCircle(palette.second.copy(alpha = .9f), w*.035f, Offset(w*.5f, h*.53f))
                    }
                    "dracula" in key -> {
                        drawCircle(palette.second, w*.28f, Offset(w*.5f, h*.62f))
                        drawCircle(palette.first, w*.24f, Offset(w*.61f, h*.54f))
                        drawRect(Color(0xFF331C25), Offset(0f, h*.8f), Size(w,h*.2f))
                    }
                    "sherlock" in key -> {
                        drawCircle(palette.second.copy(alpha=.85f),w*.22f,Offset(w*.5f,h*.63f),style=androidx.compose.ui.graphics.drawscope.Stroke(w*.05f))
                        drawLine(palette.second,Offset(w*.65f,h*.73f),Offset(w*.83f,h*.86f),w*.07f)
                        drawLine(palette.second.copy(alpha=.3f),Offset(w*.12f,h*.49f),Offset(w*.88f,h*.49f),2f)
                    }
                    "pride" in key -> {
                        drawOval(palette.second.copy(alpha=.65f),Offset(w*.17f,h*.5f),Size(w*.66f,h*.35f),style=androidx.compose.ui.graphics.drawscope.Stroke(2f))
                        drawOval(palette.second.copy(alpha=.45f),Offset(w*.22f,h*.53f),Size(w*.56f,h*.29f),style=androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
                        drawLine(palette.second.copy(alpha=.45f),Offset(w*.15f,h*.92f),Offset(w*.85f,h*.92f),1.5f)
                    }
                    // Kept above the author line at the foot of the cover, so nothing strikes through it.
                    else -> {
                        drawCircle(palette.second.copy(alpha=.7f),w*.23f,Offset(w*.65f,h*.58f))
                        drawCircle(palette.first,w*.23f,Offset(w*.37f,h*.52f))
                        drawLine(palette.second.copy(alpha=.5f),Offset(w*.18f,h*.8f),Offset(w*.82f,h*.8f),2f)
                    }
                }
            }
        }
        if (fallback && !tiny) Column(Modifier.fillMaxSize().padding(if (large) 22.dp else 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(book.title.replace(Regex(" \\(.*?\\)$"), ""),
                color = if ("secret garden" in key || !curated) Color(0xFFF4E4C9) else palette.second,
                style = if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
                maxLines = if (large) 5 else 4, overflow = TextOverflow.Ellipsis)
            Text(book.author.removePrefix("Sir "), color = if ("secret garden" in key || !curated) Color(0xFFF4E4C9) else palette.second,
                style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (previous != null && reveal < 1f) {
            val context = LocalContext.current
            val old = remember(previous, large) { ImageRequest.Builder(context).data(previous).size(if (large) 720 else 240).memoryCacheKey(coverKey(previous, large)).build() }
            Image(rememberAsyncImagePainter(old), null, Modifier.matchParentSize().graphicsLayer { alpha = 1f - reveal }, contentScale = ContentScale.Fit)
        }
        if (book.coverUrl.isNotBlank()) {
            // Thumbnails decode small; large covers show the cached thumbnail while their sharper decode
            // arrives, so a cover the listener just saw in a row never draws a blank frame.
            val context = LocalContext.current
            val request = remember(book.coverUrl, large, cacheOnly) {
                ImageRequest.Builder(context).data(book.coverUrl).size(if (large) 720 else 240).memoryCacheKey(coverKey(book.coverUrl, large))
                    .apply { if (cacheOnly) networkCachePolicy(coil.request.CachePolicy.DISABLED) }
                    // Each size stands in for the other, so the mini-player never shows an empty tile for art already on screen.
                    .placeholderMemoryCacheKey(coverKey(book.coverUrl, !large)).build()
            }
            val painter = rememberAsyncImagePainter(request,
                onSuccess = { loadedCovers += book.coverUrl; coverLoaded = true; lastLoaded = book.coverUrl }, onError = { coverLoaded = false; failed = true })
            // Covers are square, like audiobook art; other shapes (a portrait ebook cover) sit on the plain surface behind them.
            // Rows and the mini-player already read the title beside the art; only standalone covers describe it.
            Image(painter, if (large) "Cover of ${book.title}" else null, Modifier.matchParentSize().graphicsLayer { alpha = reveal }, contentScale = ContentScale.Fit)
        }
    }
}

// Cloth and foil belong to the artwork. The same book keeps its binding in every theme and at every size.
private val bindings = listOf(
    Color(0xFF254B43) to Color(0xFFF1D7A1), Color(0xFF553751) to Color(0xFFFFD3C1),
    Color(0xFF283F64) to Color(0xFFCADDF4), Color(0xFF803F30) to Color(0xFFFFDCAB),
    Color(0xFF4B4A2A) to Color(0xFFF7E3A5), Color(0xFF68364A) to Color(0xFFFFD5D5),
    Color(0xFF235060) to Color(0xFFBEE8DA),
)

@Composable
private fun BookBinding(title: String, seed: Int, foil: Color, tiny: Boolean, modifier: Modifier) {
    BoxWithConstraints(modifier.clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val stroke = (size.minDimension * .012f).coerceAtLeast(1f)
            drawRect(Color.Black.copy(alpha = .15f), size = Size(w * .1f, h))
            drawLine(foil.copy(alpha = .5f), Offset(w*.1f, 0f), Offset(w*.1f, h), stroke)
            if (tiny) {
                val center = Offset(w * .55f, h * .5f)
                val radius = size.minDimension * .31f
                drawCircle(foil.copy(alpha = .85f), radius, center, style = Stroke(stroke))
                val petals = 6 + seed % 5
                for (i in 0 until petals) {
                    val angle = i * Math.PI * 2 / petals
                    val axis = Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat())
                    drawLine(foil, center + axis * (radius * 1.12f), center + axis * (radius * 1.25f), stroke)
                }
            }
        }
        // A decorative initial scales with the art. The accessible, scalable title lives beside the cover.
        if (tiny) {
            val initial = remember(title) { titleKey(title).firstOrNull { it.isLetterOrDigit() }?.uppercase().orEmpty() }
            val size = with(LocalDensity.current) { (minOf(maxWidth, maxHeight) * .44f).toSp() }
            Text(initial, Modifier.offset(x = maxWidth * .05f), color = foil,
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = size, lineHeight = size * 1.1f, letterSpacing = 0.sp))
        }
    }
}

private fun coverKey(url: String, large: Boolean) = "$url#${if (large) 720 else 240}"

@Composable
fun NarrioMark(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(30.dp)) {
        val stroke = size.width*.09f
        drawLine(color, Offset(size.width*.18f,size.height*.2f),Offset(size.width*.18f,size.height*.77f),stroke, StrokeCap.Round)
        drawLine(color, Offset(size.width*.18f,size.height*.2f),Offset(size.width*.8f,size.height*.77f),stroke, StrokeCap.Round)
        drawLine(color, Offset(size.width*.8f,size.height*.2f),Offset(size.width*.8f,size.height*.77f),stroke, StrokeCap.Round)
    }
}

/** A small, software-decoded sample of a cover's pixels for deriving its colours; null when it can't be loaded. */
internal suspend fun coverPixels(context: android.content.Context, url: String): IntArray? {
    val request = ImageRequest.Builder(context).data(url).size(64).allowHardware(false).build()
    val result = coil.Coil.imageLoader(context).execute(request) as? coil.request.SuccessResult ?: return null
    val bitmap = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return null
    return IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
}
