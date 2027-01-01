package com.chronicproductions.launcher

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import java.time.LocalDate
import kotlin.math.floor
import kotlin.random.Random

/**
 * Daily-rotating home backgrounds, generated in code — no image
 * assets, no downloads, fully local. Each variant is a dark cosmic
 * gradient with soft nebula glows and a deterministic star field,
 * kept dark enough that gold/black icons and colored folders stay
 * readable. The variant for a day is picked from the date, so it
 * changes every day and is the same all day.
 */
object DailyBackgrounds {

    data class Variant(
        val id: String,
        val name: String,
        val topHex: String,
        val bottomHex: String,
        /** Nebula glow colors (with alpha baked in when drawn). */
        val glowHexes: List<String>,
        val starHex: String
    )

    val VARIANTS = listOf(
        Variant(
            id = "crimson-cosmos", name = "Crimson Cosmos",
            topHex = "#050208", bottomHex = "#1A0510",
            glowHexes = listOf("#8E1226", "#C1272D", "#5C0A18"),
            starHex = "#FFD9C2"
        ),
        Variant(
            id = "gold-nebula", name = "Gold Nebula",
            topHex = "#000000", bottomHex = "#171003",
            glowHexes = listOf("#8A6D1F", "#D4AF37", "#4A3808"),
            starHex = "#FFF3C4"
        ),
        Variant(
            id = "red-gold-ember", name = "Red & Gold Ember",
            topHex = "#070203", bottomHex = "#200A04",
            glowHexes = listOf("#A31621", "#D4AF37", "#6E0E14"),
            starHex = "#FFE8C2"
        ),
        Variant(
            id = "violet-void", name = "Violet Void",
            topHex = "#05030F", bottomHex = "#140B2E",
            glowHexes = listOf("#4B2E83", "#7C6CFF", "#2A1650"),
            starHex = "#E2DBFF"
        ),
        Variant(
            id = "smoke-shade", name = "Smoke Shade",
            topHex = "#050505", bottomHex = "#161616",
            glowHexes = listOf("#3A3A3A", "#5A5A5A", "#222222"),
            starHex = "#E8E8E8"
        ),
        Variant(
            id = "midnight-gold", name = "Midnight Gold",
            topHex = "#030612", bottomHex = "#0B1226",
            glowHexes = listOf("#1D3557", "#D4AF37", "#0F1D3A"),
            starHex = "#FFEFC2"
        ),
        Variant(
            id = "emerald-abyss", name = "Emerald Abyss",
            topHex = "#020A06", bottomHex = "#07231A",
            glowHexes = listOf("#0E5C3F", "#1FA36B", "#083A28"),
            starHex = "#D6FFE9"
        ),
        Variant(
            id = "blood-moon", name = "Blood Moon",
            topHex = "#0A0205", bottomHex = "#240510",
            glowHexes = listOf("#7A0C1E", "#B3122F", "#3D0510"),
            starHex = "#FFC9C9"
        )
    )

    fun variantFor(id: String?): Variant =
        VARIANTS.firstOrNull { it.id == id } ?: VARIANTS.first()

    /** Deterministic pick for a date: same all day, changes daily. */
    fun variantForDate(date: LocalDate = LocalDate.now()): Variant {
        val index = floorMod(date.toEpochDay(), VARIANTS.size.toLong()).toInt()
        return VARIANTS[index]
    }

    private fun floorMod(a: Long, b: Long): Long = ((a % b) + b) % b

    fun drawable(variant: Variant): Drawable = CosmicDrawable(variant)

    /**
     * Draws: vertical gradient, 3 large soft nebula glows at seeded
     * positions, ~90 seeded stars. All colors dark/low-alpha so the
     * app grid stays readable on top.
     */
    private class CosmicDrawable(private val variant: Variant) : Drawable() {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var alphaValue = 255

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.width() <= 0 || b.height() <= 0) return
            val w = b.width().toFloat()
            val h = b.height().toFloat()

            // Base vertical gradient.
            paint.shader = LinearGradient(
                0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
                Color.parseColor(variant.topHex),
                Color.parseColor(variant.bottomHex),
                Shader.TileMode.CLAMP
            )
            paint.alpha = alphaValue
            canvas.drawRect(b, paint)
            paint.shader = null

            // Nebula glows: seeded by variant id so each variant has
            // its own stable layout.
            val rng = Random(variant.id.hashCode().toLong())
            variant.glowHexes.forEachIndexed { i, hex ->
                val cx = b.left + w * (0.15f + 0.7f * rng.nextFloat())
                val cy = b.top + h * (0.1f + 0.75f * rng.nextFloat())
                val radius = (0.45f + 0.3f * rng.nextFloat()) * maxOf(w, h)
                val color = Color.parseColor(hex)
                val center = Color.argb(90 - i * 18, Color.red(color), Color.green(color), Color.blue(color))
                val edge = Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))
                paint.shader = RadialGradient(
                    cx, cy, radius, center, edge, Shader.TileMode.CLAMP
                )
                paint.alpha = alphaValue
                canvas.drawCircle(cx, cy, radius, paint)
            }
            paint.shader = null

            // Star field.
            val starColor = Color.parseColor(variant.starHex)
            val starRng = Random(variant.id.hashCode().toLong() * 31 + 7)
            repeat(90) {
                val x = b.left + w * starRng.nextFloat()
                val y = b.top + h * starRng.nextFloat()
                val r = 0.8f + 1.8f * starRng.nextFloat()
                val a = (60 + floor(starRng.nextFloat() * 140).toInt())
                    .coerceAtMost(200)
                paint.color = Color.argb(
                    a * alphaValue / 255,
                    Color.red(starColor), Color.green(starColor), Color.blue(starColor)
                )
                canvas.drawCircle(x, y, r, paint)
            }
        }

        override fun setAlpha(alpha: Int) {
            alphaValue = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }
}
