package com.stashoptimizer.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.stashoptimizer.core.model.Category

/**
 * The palette. It reads like a 70s/80s sci-fi field terminal: warm charcoal panels, cream "paper"
 * ink, and a four-colour signal stripe. The kind colours match the web prototype, so the stash
 * grid looks the same in both.
 */
object Palette {
    // Surfaces, darkest to lightest.
    val Void = Color(0xFF0B0C0E)
    val Ink900 = Color(0xFF111316)
    val Ink850 = Color(0xFF15181C)
    val Ink800 = Color(0xFF1A1E23) // prototype --band
    val Ink700 = Color(0xFF22272D)
    val Ink600 = Color(0xFF2C323A)
    val Ink500 = Color(0xFF3A414A)
    val Ink400 = Color(0xFF5A626D)
    val Ink300 = Color(0xFF8A8F98) // prototype --oth
    val Ink200 = Color(0xFFB9BCC1)

    // Paper (text and light surfaces).
    val Paper = Color(0xFFF1EFE8) // prototype --bandink
    val PaperDim = Color(0xFFD8D4C8)
    val PaperMute = Color(0xFFA7A398)

    // Signal colours: the stripe, in order.
    val Signal = Color(0xFFE5432D) // prototype --acc
    val Ember = Color(0xFFF39A1E) // prototype --acc2
    val Sun = Color(0xFFF2C230) // prototype --trin
    val Teal = Color(0xFF2AA59A) // prototype --mat
    val Cobalt = Color(0xFF3B78DC) // prototype --gear

    // Status.
    val Go = Color(0xFF5BC27A)
    val Warn = Ember
    val Danger = Color(0xFFFF5A44)

    // Rarity (common to legendary).
    val Common = Color(0xFF9BA1A8)
    val Uncommon = Color(0xFF5BBE5F)
    val Rare = Color(0xFF3FA2F2)
    val Epic = Color(0xFFC560E8)
    val Legendary = Color(0xFFF5B83A)

    /** The signature stripe: red, orange, yellow, teal. */
    val Stripe = listOf(Signal, Ember, Sun, Teal)
}

enum class Rarity(val label: String) {
    COMMON("Common"), UNCOMMON("Uncommon"), RARE("Rare"), EPIC("Epic"), LEGENDARY("Legendary");

    companion object {
        fun of(name: String?): Rarity = entries.firstOrNull { it.label.equals(name?.trim(), ignoreCase = true) } ?: COMMON
    }
}

/** Colours outside Material's ColorScheme: kinds, rarities, grid cell states, hairlines. */
@Immutable
data class StashColors(
    val materials: Color = Palette.Teal,
    val use: Color = Palette.Signal,
    val gear: Color = Palette.Cobalt,
    val trinkets: Color = Palette.Sun,
    val other: Color = Palette.Ink300,
    val cellEmpty: Color = Palette.Ink700,
    val cellFreed: Color = Palette.Go,
    val cellOver: Color = Palette.Danger,
    val hairline: Color = Color(0x1FF1EFE8),
    val hairlineStrong: Color = Color(0x3DF1EFE8),
    val glass: Color = Color(0xD9111316),
    val positive: Color = Palette.Go,
    val warning: Color = Palette.Warn,
    val negative: Color = Palette.Danger,
    val textMuted: Color = Palette.PaperMute,
    val stripe: List<Color> = Palette.Stripe,
) {
    fun kind(category: Category?): Color = when (category) {
        Category.MATERIALS -> materials
        Category.USE -> use
        Category.GEAR -> gear
        Category.TRINKETS -> trinkets
        Category.OTHER, null -> other
    }

    fun rarity(r: Rarity): Color = when (r) {
        Rarity.COMMON -> Palette.Common
        Rarity.UNCOMMON -> Palette.Uncommon
        Rarity.RARE -> Palette.Rare
        Rarity.EPIC -> Palette.Epic
        Rarity.LEGENDARY -> Palette.Legendary
    }

    fun rarity(name: String?): Color = rarity(Rarity.of(name))
}

val LightStashColors = StashColors(
    cellEmpty = Color(0xFFE4DFD3),
    hairline = Color(0x1F1A1E23),
    hairlineStrong = Color(0x3D1A1E23),
    glass = Color(0xE0F1EFE8),
    textMuted = Color(0xFF6B675E),
)

val LocalStashColors = staticCompositionLocalOf { StashColors() }
