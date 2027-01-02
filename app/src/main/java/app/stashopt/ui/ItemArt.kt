package app.stashopt.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stashopt.core.GameData
import app.stashopt.core.GameItem
import app.stashopt.core.Limits
import app.stashopt.core.StashCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Icons: bundled in assets/icons/<id>.webp; icons for items added by a refresh live in files/icons. */
object Icons2 {
    private val cache = LruCache<String, ImageBitmap>(300)
    private val missing = HashSet<String>()

    /** The picture for an item: a design has its furniture piece's picture, as in the game. */
    fun picture(id: String) = id.replace("-design", "")

    fun load(ctx: Context, item: String): ImageBitmap? {
        if (!Limits.validId(item)) return null
        val id = picture(item)
        cache.get(id)?.let { return it }
        synchronized(missing) { if (id in missing) return null }
        val opts = BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }
        val bmp = try {
            ctx.assets.open("icons/$id.webp").use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            val f = File(ctx.filesDir, "icons/$id.webp")
            if (f.exists() && f.length() < 2_000_000) BitmapFactory.decodeFile(f.path, opts) else null
        }
        if (bmp == null) { synchronized(missing) { missing.add(id) }; return null }
        return bmp.asImageBitmap().also { cache.put(id, it) }
    }

    fun forget(id: String) { synchronized(missing) { missing.remove(id) } }
}

/** Rarity colours, as in the game: Common grey, Uncommon green, Rare blue, Epic purple, Legendary gold. */
fun rarityColor(r: String?): Color = when (app.stashopt.core.Rarity.of(r)?.lowercase()) {
    "uncommon" -> Color(0xFF3E9C5A)
    "rare" -> Color(0xFF2F78C8)
    "epic" -> Color(0xFFB23FB0)
    "legendary" -> Color(0xFFD99A1E)
    else -> Color(0xFF6B7078)
}

@Composable
fun rememberIcon(id: String): ImageBitmap? {
    val ctx = LocalContext.current.applicationContext
    val v by produceState<ImageBitmap?>(null, id) { value = withContext(Dispatchers.IO) { Icons2.load(ctx, id) } }
    return v
}

/** Small square item picture on a rarity-tinted background. Falls back to the item's initials. */
@Composable
fun ItemIcon(item: GameItem?, id: String, size: Dp = 44.dp) {
    val bmp = rememberIcon(id)
    val rc = rarityColor(item?.r)
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 6))
            .background(Brush.linearGradient(listOf(rc.copy(alpha = 0.55f), Color(0xFF15181E))))
            .border(1.dp, rc.copy(alpha = 0.8f), RoundedCornerShape(size / 6)),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) Image(bmp, contentDescription = item?.n, modifier = Modifier.fillMaxSize().padding(size / 12))
        else Text((item?.n ?: id).split(' ', '-').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() },
            color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value / 3).sp)
        // Same picture as what it makes, so mark it.
        if (item?.t == "Design" || item?.t == "Blueprint") Icon(Icons.Filled.Description, item.t, tint = Color(0xFF7AA2FF),
            modifier = Modifier.align(Alignment.BottomStart).padding(size / 20).size(size / 2.8f).background(Color(0xCC000000), CircleShape).padding(size / 24))
    }
}

/**
 * A tile like the community cheat sheets: picture on a rarity background, the amount top left,
 * the name underneath. Kept to two numbers at most so it stays calm to read.
 */
@Composable
fun ItemTile(data: GameData, id: String, qty: Int?, modifier: Modifier = Modifier, note: String? = null, noteColor: Color = Color.Unspecified, width: Dp = 84.dp, showName: Boolean = true) {
    val item = data.byId[id]
    Column(modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            ItemIcon(item, id, width)
            if (qty != null && width >= 52.dp) Text(
                "×" + fmtShort(qty), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(3.dp).background(Color(0xAA000000), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
            )
            if (note != null) Text(
                note, color = if (noteColor == Color.Unspecified) Color.White else noteColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).background(Color(0xAA000000), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
            )
        }
        if (qty != null && width < 52.dp) Text("×" + fmtShort(qty), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        if (showName) Text(item?.n ?: id, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp), lineHeight = 13.sp)
    }
}

fun fmtShort(n: Int): String = when {
    n >= 10_000 -> "${n / 1000}k"
    else -> fmt(n)
}

/** A row of tiles that wraps, for recipes and lists of items. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun TileRow(data: GameData, items: Map<String, Int>, width: Dp = 64.dp, showNames: Boolean = true) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((id, q) in items) ItemTile(data, id, q, width = width, showName = showNames)
    }
}

/** Compact one-line facts for an item: kind · stacks to N · value. */
fun itemFacts(it: GameItem?): String = if (it == null) "" else listOfNotNull(
    StashCategory.of(it).label, "stacks to ${it.s}", if (it.v > 0) "${fmt(it.v)} coins" else null,
).joinToString(" · ")
