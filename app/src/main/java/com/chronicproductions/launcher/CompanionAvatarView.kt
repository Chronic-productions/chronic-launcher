package com.chronicproductions.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.LruCache
import android.view.View
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Detailed companion avatar, drawn in code (no image assets).
 *
 * Each evolution stage is a proper little character, not a symbol:
 * glowing gradient body with rim light, eyes with highlights,
 * blush, mouth, aura, seeded particles, and stage features —
 * Spark: tiny wings + star antenna; Glow: halo ring; Flare: flame
 * hair + flame wings; Nova: star crown + orbit ring; Quasar: twin
 * jets + twin orbits; Zenith: big feather wings, crown, halo,
 * gold eyes. The avatar style JP picked (Orb/Spark/Shade Moon/
 * Flame/Star/Crown/Bolt/Eye) still shows as crest/emblem, and the
 * current look's secondary accent colors the aura and particles.
 * AvatarCustomization layers palette/eyes/mouth/wings/accessory/
 * aura/blush/crest/background on top; stage grandeur (flame hair,
 * star crown, jets, halo, orbits) always stays.
 *
 * Rendered once into a cached bitmap per (stage, style, colors,
 * size); onDraw just blits it, so the home screen stays fast.
 */
class CompanionAvatarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var stageName: String = "Spark"
    private var custom: AvatarCustomization.Customization =
        AvatarCustomization.stageDefault("Spark")
    private var accent2Hex: String = "#D4AF37"

    fun setAvatar(stageName: String, styleId: String, colorHex: String, accent2Hex: String) {
        setAvatar(
            stageName,
            AvatarCustomization.defaultFor(
                stageName, CompanionAvatars.Avatar(styleId, colorHex)
            ),
            accent2Hex
        )
    }

    fun setAvatar(
        stageName: String,
        custom: AvatarCustomization.Customization,
        accent2Hex: String
    ) {
        if (this.stageName == stageName && this.custom == custom &&
            this.accent2Hex == accent2Hex
        ) {
            return
        }
        this.stageName = stageName
        this.custom = custom
        this.accent2Hex = accent2Hex
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height)
        if (size <= 0) return
        val bitmap = cachedBitmap(stageName, custom, accent2Hex, size)
        canvas.drawBitmap(
            bitmap,
            (width - size) / 2f,
            (height - size) / 2f,
            null
        )
    }

    companion object {
        // Byte-capped, not count-capped: 24 customize previews
        // at 180dp held ~21-28MB in this static cache in the
        // resident home process, and clear-all eviction also
        // dropped the panel bitmap. LRU keeps the panel warm.
        private val bitmapCache =
            object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
                override fun sizeOf(key: String, value: Bitmap): Int =
                    value.byteCount
            }

        private fun cachedBitmap(
            stageName: String,
            custom: AvatarCustomization.Customization,
            accent2Hex: String,
            size: Int
        ): Bitmap {
            val key = "$stageName|${custom.encode()}|$accent2Hex|$size"
            bitmapCache.get(key)?.let { return it }
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            drawAvatar(Canvas(bitmap), size.toFloat(), stageName, custom, accent2Hex)
            bitmapCache.put(key, bitmap)
            return bitmap
        }

        // --- color helpers ---
        private fun parse(hex: String, fallback: Int): Int =
            runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

        private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt().coerceIn(0, 255),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt().coerceIn(0, 255),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt().coerceIn(0, 255)
        )

        private fun alpha(color: Int, a: Int): Int =
            Color.argb(a.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

        private fun drawAvatar(
            canvas: Canvas,
            size: Float,
            stageName: String,
            custom: AvatarCustomization.Customization,
            accent2Hex: String
        ) {
            val styleId = custom.crestId
            // Palette: classic = migrated avatar color + look accent;
            // named palettes carry their own primary/secondary.
            val palette = AvatarCustomization.paletteFor(custom.paletteId)
            val primary = parse(
                if (custom.paletteId == "classic") custom.colorHex
                else palette.primaryHex,
                Color.parseColor("#D4AF37")
            )
            val accent2 = parse(
                if (custom.paletteId == "classic") accent2Hex
                else palette.secondaryHex,
                Color.parseColor("#D4AF37")
            )
            val light = blend(primary, Color.WHITE, 0.55f)
            val pale = blend(primary, Color.WHITE, 0.82f)
            val dark = blend(primary, Color.BLACK, 0.45f)
            val deep = blend(primary, Color.BLACK, 0.72f)
            val cx = size / 2f
            val cy = size * 0.54f
            val bodyR = size * when (stageName) {
                "Spark" -> 0.255f
                "Glow" -> 0.275f
                "Flare" -> 0.285f
                "Nova" -> 0.295f
                "Quasar" -> 0.295f
                else -> 0.305f // Zenith
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            // Background circle style (behind everything).
            drawBackgroundCircle(canvas, paint, cx, cy, size, bodyR, primary, accent2, custom)

            // Aura style: glow / particles / rings / flames / premium.
            if (custom.auraId != "none") {
                paint.shader = RadialGradient(
                    cx, cy, size * 0.5f,
                    intArrayOf(alpha(accent2, 90), alpha(primary, 45), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, size * 0.5f, paint)
                paint.shader = null
            }
            when (custom.auraId) {
                "particles", "supernova" -> {
                    // Particles: seeded per stage+crest so they are stable.
                    val rng = Random((stageName + styleId).hashCode().toLong())
                    val particleCount = when (stageName) {
                        "Spark" -> 10
                        "Glow" -> 14
                        "Flare" -> 18
                        "Nova" -> 22
                        "Quasar" -> 26
                        else -> 34
                    }
                    repeat(particleCount) {
                        val angle = rng.nextFloat() * (Math.PI * 2).toFloat()
                        val dist = size * (0.34f + 0.15f * rng.nextFloat())
                        val x = cx + cos(angle) * dist
                        val y = cy + sin(angle) * dist * 0.92f
                        val r = size * (0.006f + 0.011f * rng.nextFloat())
                        val color = if (rng.nextBoolean()) accent2 else light
                        paint.color = alpha(color, 90 + rng.nextInt(140))
                        if (rng.nextInt(4) == 0) {
                            drawSparkle(canvas, paint, x, y, r * 2.6f)
                        } else {
                            canvas.drawCircle(x, y, r, paint)
                        }
                    }
                    if (custom.auraId == "supernova") {
                        drawSupernovaRays(canvas, paint, cx, cy, size, accent2)
                    }
                }
                "rings", "rainbow-rings" -> drawAuraRings(
                    canvas, paint, cx, cy, bodyR, primary, accent2,
                    rainbow = custom.auraId == "rainbow-rings"
                )
                "flames" -> drawAuraFlames(canvas, paint, cx, cy, bodyR, primary, accent2)
                else -> { /* none / glow only */ }
            }

            // Behind-body: chosen wings + stage grandeur (orbits/jets).
            val wingScale = when (stageName) {
                "Spark" -> 0.75f
                "Glow" -> 0.9f
                "Zenith" -> 1.35f
                else -> 1.0f
            }
            when (custom.wingId) {
                "feather" -> drawWings(
                    canvas, paint, cx, cy, bodyR,
                    if (stageName == "Zenith") pale else light, primary,
                    scale = wingScale, feathered = stageName == "Zenith"
                )
                "flame" -> drawFlameWings(canvas, paint, cx, cy, bodyR, primary, accent2)
                "crystal" -> drawCrystalWings(canvas, paint, cx, cy, bodyR, primary, accent2)
                "dragon" -> drawDragonWings(canvas, paint, cx, cy, bodyR, primary, accent2)
                "aurora" -> drawAuroraWings(canvas, paint, cx, cy, bodyR, primary, accent2)
                else -> { /* no wings */ }
            }
            when (stageName) {
                "Nova" -> drawOrbitBack(canvas, paint, cx, cy, bodyR, accent2, tilt = -18f)
                "Quasar" -> {
                    drawJets(canvas, paint, cx, cy, bodyR, primary, accent2)
                    drawOrbitBack(canvas, paint, cx, cy, bodyR, accent2, tilt = -18f)
                    drawOrbitBack(canvas, paint, cx, cy, bodyR * 1.12f, light, tilt = 14f)
                }
                "Zenith" -> drawOrbitBack(canvas, paint, cx, cy, bodyR, accent2, tilt = -16f)
                else -> { /* Spark/Glow/Flare: wings carry the silhouette */ }
            }
            if (styleId == "moon") drawCrescentBehind(canvas, paint, cx, cy, bodyR, accent2)
            if (styleId == "orb") {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = size * 0.012f
                paint.color = alpha(accent2, 170)
                canvas.drawCircle(cx, cy, bodyR * 1.22f, paint)
                paint.style = Paint.Style.FILL
            }

            // Body: radial gradient, lit from top-left.
            paint.shader = RadialGradient(
                cx - bodyR * 0.45f, cy - bodyR * 0.55f, bodyR * 1.9f,
                intArrayOf(pale, light, primary, dark, deep),
                floatArrayOf(0f, 0.28f, 0.58f, 0.85f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, bodyR, paint)
            paint.shader = null

            // Belly glow.
            paint.shader = RadialGradient(
                cx, cy + bodyR * 0.38f, bodyR * 0.62f,
                intArrayOf(alpha(Color.WHITE, 95), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy + bodyR * 0.38f, bodyR * 0.62f, paint)
            paint.shader = null

            // Rim light: bright arc on the upper-left edge.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = size * 0.014f
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = alpha(Color.WHITE, 200)
            canvas.drawArc(
                RectF(cx - bodyR, cy - bodyR, cx + bodyR, cy + bodyR),
                150f, 95f, false, paint
            )
            paint.color = alpha(accent2, 150)
            canvas.drawArc(
                RectF(cx - bodyR, cy - bodyR, cx + bodyR, cy + bodyR),
                -35f, 70f, false, paint
            )
            paint.style = Paint.Style.FILL

            // Face.
            drawFace(canvas, paint, cx, cy, bodyR, stageName, deep, accent2, custom)

            // Front orbit arcs (over the body, under the crest).
            when (stageName) {
                "Nova" -> drawOrbitFront(canvas, paint, cx, cy, bodyR, accent2, tilt = -18f)
                "Quasar" -> {
                    drawOrbitFront(canvas, paint, cx, cy, bodyR, accent2, tilt = -18f)
                    drawOrbitFront(canvas, paint, cx, cy, bodyR * 1.12f, light, tilt = 14f)
                }
                "Zenith" -> drawOrbitFront(canvas, paint, cx, cy, bodyR, accent2, tilt = -16f)
            }

            // Stage grandeur on top, then chosen accessory, then crest.
            when (stageName) {
                "Flare" -> drawFlameHair(canvas, paint, cx, cy, bodyR, primary, accent2)
                "Nova" -> drawStarCrown(canvas, paint, cx, cy - bodyR * 0.92f, bodyR, accent2, light)
                "Quasar" -> drawCoreGem(canvas, paint, cx, cy, bodyR, accent2)
                "Zenith" -> drawHalo(canvas, paint, cx, cy - bodyR * 1.42f, bodyR * 0.8f, accent2)
                else -> { /* Spark/Glow: accessory carries the top */ }
            }
            drawAccessory(canvas, paint, cx, cy, bodyR, primary, accent2, custom.accessoryId)
            when (styleId) {
                "spark" -> {
                    paint.color = accent2
                    drawSparkle(
                        canvas, paint, cx + bodyR * 0.72f, cy - bodyR * 0.78f, bodyR * 0.3f
                    )
                }
                "flame" -> if (stageName != "Flare") {
                    drawFlameHair(canvas, paint, cx, cy, bodyR * 0.92f, accent2, primary)
                }
                "star" -> if (stageName != "Nova") {
                    drawStar(canvas, paint, cx, cy + bodyR * 0.52f, bodyR * 0.26f, accent2)
                }
                "crown" -> if (custom.accessoryId != "crown" &&
                    custom.accessoryId != "cosmic-crown"
                ) {
                    drawCrown(canvas, paint, cx, cy - bodyR * 0.9f, bodyR * 0.9f, accent2, primary)
                }
                "bolt" -> drawBolt(canvas, paint, cx, cy + bodyR * 0.5f, bodyR * 0.34f, accent2)
                "eye" -> drawThirdEye(canvas, paint, cx, cy - bodyR * 0.42f, bodyR * 0.3f, accent2, deep)
                "infinity" -> drawInfinity(canvas, paint, cx, cy + bodyR * 0.52f, bodyR * 0.3f, accent2)
                "dragon-crest" -> drawDragonCrest(canvas, paint, cx, cy + bodyR * 0.5f, bodyR * 0.34f, accent2, primary)
                else -> { /* orb / moon already drawn behind */ }
            }
        }

        private fun drawFace(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, stageName: String, deep: Int, accent2: Int,
            custom: AvatarCustomization.Customization
        ) {
            val eyeY = cy - bodyR * 0.08f
            val eyeDx = bodyR * 0.38f
            val eyeW = bodyR * if (stageName == "Spark") 0.21f else 0.18f
            val eyeH = eyeW * 1.25f
            if (custom.blush) {
                paint.color = Color.argb(70, 255, 120, 150)
                canvas.drawOval(
                    RectF(cx - eyeDx - eyeW * 1.5f, eyeY + eyeH * 0.55f,
                        cx - eyeDx + eyeW * 0.4f, eyeY + eyeH * 1.25f), paint
                )
                canvas.drawOval(
                    RectF(cx + eyeDx - eyeW * 0.4f, eyeY + eyeH * 0.55f,
                        cx + eyeDx + eyeW * 1.5f, eyeY + eyeH * 1.25f), paint
                )
            }
            for (side in intArrayOf(-1, 1)) {
                val ex = cx + side * eyeDx
                // Wink: right eye closed in a happy arc.
                val closedArc = custom.eyeId == "happy" ||
                    (custom.eyeId == "wink" && side == 1)
                if (closedArc) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = bodyR * 0.06f
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.color = alpha(deep, 235)
                    canvas.drawArc(
                        RectF(ex - eyeW, eyeY - eyeH * 0.7f, ex + eyeW, eyeY + eyeH * 0.9f),
                        200f, 140f, false, paint
                    )
                    paint.style = Paint.Style.FILL
                    continue
                }
                if (custom.eyeId == "sleepy") {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = bodyR * 0.055f
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.color = alpha(deep, 235)
                    canvas.drawArc(
                        RectF(ex - eyeW, eyeY - eyeH * 0.9f, ex + eyeW, eyeY + eyeH * 0.7f),
                        20f, 140f, false, paint
                    )
                    // Tiny lash ticks.
                    for (tick in intArrayOf(-1, 0, 1)) {
                        canvas.drawLine(
                            ex + tick * eyeW * 0.55f, eyeY + eyeH * 0.62f,
                            ex + tick * eyeW * 0.7f, eyeY + eyeH * 0.95f, paint
                        )
                    }
                    paint.style = Paint.Style.FILL
                    continue
                }
                // Eye white.
                paint.color = Color.WHITE
                canvas.drawOval(RectF(ex - eyeW, eyeY - eyeH, ex + eyeW, eyeY + eyeH), paint)
                when (custom.eyeId) {
                    "star" -> drawStar(canvas, paint, ex, eyeY, eyeW * 0.85f, accent2)
                    "heart" -> drawHeart(canvas, paint, ex, eyeY, eyeW * 0.8f, Color.parseColor("#E06A7A"))
                    "galaxy" -> {
                        paint.shader = RadialGradient(
                            ex, eyeY, eyeW,
                            intArrayOf(Color.WHITE, accent2, deep),
                            floatArrayOf(0f, 0.45f, 1f),
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawOval(
                            RectF(ex - eyeW * 0.85f, eyeY - eyeH * 0.85f,
                                ex + eyeW * 0.85f, eyeY + eyeH * 0.85f), paint
                        )
                        paint.shader = null
                        paint.color = Color.WHITE
                        drawSparkle(canvas, paint, ex, eyeY, eyeW * 0.45f)
                    }
                    "spiral" -> {
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = bodyR * 0.04f
                        paint.color = deep
                        var r = eyeW * 0.85f
                        var startAngle = 0f
                        while (r > eyeW * 0.15f) {
                            canvas.drawArc(
                                RectF(ex - r, eyeY - r, ex + r, eyeY + r),
                                startAngle, 270f, false, paint
                            )
                            r *= 0.68f
                            startAngle += 90f
                        }
                        paint.style = Paint.Style.FILL
                    }
                    else -> {
                        // Round / wink-open / fierce: iris + pupil.
                        paint.color = if (stageName == "Zenith") {
                            Color.parseColor("#B8860B")
                        } else {
                            deep
                        }
                        canvas.drawOval(
                            RectF(ex - eyeW * 0.62f, eyeY - eyeH * 0.72f,
                                ex + eyeW * 0.62f, eyeY + eyeH * 0.78f), paint
                        )
                        paint.color = Color.BLACK
                        canvas.drawCircle(ex, eyeY + eyeH * 0.05f, eyeW * 0.34f, paint)
                        paint.color = Color.WHITE
                        canvas.drawCircle(ex - eyeW * 0.28f, eyeY - eyeH * 0.34f, eyeW * 0.26f, paint)
                        canvas.drawCircle(ex + eyeW * 0.3f, eyeY + eyeH * 0.34f, eyeW * 0.13f, paint)
                    }
                }
                // Upper lash line (angled down-in for fierce).
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = bodyR * 0.045f
                paint.strokeCap = Paint.Cap.ROUND
                paint.color = alpha(deep, 220)
                if (custom.eyeId == "fierce") {
                    canvas.drawLine(
                        ex - side * eyeW * 1.05f, eyeY - eyeH * 0.55f,
                        ex + side * eyeW * 1.05f, eyeY - eyeH * 1.25f, paint
                    )
                } else {
                    canvas.drawArc(
                        RectF(ex - eyeW, eyeY - eyeH, ex + eyeW, eyeY + eyeH),
                        195f, 150f, false, paint
                    )
                }
                paint.style = Paint.Style.FILL
            }
            drawMouth(canvas, paint, cx, cy, bodyR, deep, custom.mouthId)
        }

        private fun drawMouth(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, deep: Int, mouthId: String
        ) {
            val mouthY = cy + bodyR * 0.27f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = bodyR * 0.055f
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = alpha(deep, 230)
            when (mouthId) {
                "grin", "fang" -> {
                    paint.style = Paint.Style.FILL
                    paint.color = alpha(deep, 235)
                    val rect = RectF(
                        cx - bodyR * 0.2f, mouthY - bodyR * 0.08f,
                        cx + bodyR * 0.2f, mouthY + bodyR * 0.2f
                    )
                    canvas.drawArc(rect, 15f, 150f, true, paint)
                    paint.color = Color.WHITE
                    canvas.drawRect(
                        cx - bodyR * 0.17f, mouthY - bodyR * 0.02f,
                        cx + bodyR * 0.17f, mouthY + bodyR * 0.045f, paint
                    )
                    if (mouthId == "fang") {
                        for (side in intArrayOf(-1, 1)) {
                            val fx = cx + side * bodyR * 0.12f
                            val fang = Path()
                            fang.moveTo(fx - bodyR * 0.045f, mouthY + bodyR * 0.04f)
                            fang.lineTo(fx + bodyR * 0.045f, mouthY + bodyR * 0.04f)
                            fang.lineTo(fx, mouthY + bodyR * 0.16f)
                            fang.close()
                            canvas.drawPath(fang, paint)
                        }
                    }
                }
                "cat" -> {
                    canvas.drawArc(
                        RectF(cx - bodyR * 0.18f, mouthY - bodyR * 0.1f,
                            cx, mouthY + bodyR * 0.12f),
                        20f, 140f, false, paint
                    )
                    canvas.drawArc(
                        RectF(cx, mouthY - bodyR * 0.1f,
                            cx + bodyR * 0.18f, mouthY + bodyR * 0.12f),
                        20f, 140f, false, paint
                    )
                }
                "o" -> {
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(cx, mouthY, bodyR * 0.075f, paint)
                }
                "smirk" -> {
                    canvas.drawArc(
                        RectF(cx - bodyR * 0.05f, mouthY - bodyR * 0.12f,
                            cx + bodyR * 0.24f, mouthY + bodyR * 0.14f),
                        25f, 120f, false, paint
                    )
                }
                else -> { // smile
                    canvas.drawArc(
                        RectF(cx - bodyR * 0.17f, cy + bodyR * 0.12f,
                            cx + bodyR * 0.17f, cy + bodyR * 0.42f),
                        25f, 130f, false, paint
                    )
                }
            }
            paint.style = Paint.Style.FILL
        }

        private fun drawHeart(
            canvas: Canvas, paint: Paint, x: Float, y: Float, r: Float, color: Int
        ) {
            val path = Path()
            path.moveTo(x, y + r * 0.95f)
            path.cubicTo(x - r * 1.5f, y + r * 0.1f, x - r * 0.95f, y - r, x, y - r * 0.3f)
            path.cubicTo(x + r * 0.95f, y - r, x + r * 1.5f, y + r * 0.1f, x, y + r * 0.95f)
            path.close()
            paint.color = color
            canvas.drawPath(path, paint)
            paint.color = alpha(Color.WHITE, 170)
            canvas.drawCircle(x - r * 0.38f, y - r * 0.38f, r * 0.18f, paint)
        }

        private fun drawBackgroundCircle(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            size: Float, bodyR: Float, primary: Int, accent2: Int,
            custom: AvatarCustomization.Customization
        ) {
            when (custom.backgroundId) {
                "ring" -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = size * 0.018f
                    paint.color = alpha(accent2, 220)
                    canvas.drawCircle(cx, cy, bodyR * 1.42f, paint)
                    paint.strokeWidth = size * 0.007f
                    paint.color = alpha(primary, 170)
                    canvas.drawCircle(cx, cy, bodyR * 1.55f, paint)
                    paint.style = Paint.Style.FILL
                }
                "disc", "starfield", "nebula" -> {
                    val discR = bodyR * 1.5f
                    paint.shader = RadialGradient(
                        cx - discR * 0.3f, cy - discR * 0.35f, discR * 1.6f,
                        when (custom.backgroundId) {
                            "nebula" -> intArrayOf(
                                Color.parseColor("#3B1055"),
                                Color.parseColor("#12082B"),
                                Color.parseColor("#050208")
                            )
                            "starfield" -> intArrayOf(
                                Color.parseColor("#1B2340"),
                                Color.parseColor("#0A0A18"),
                                Color.parseColor("#050208")
                            )
                            else -> intArrayOf(
                                alpha(blend(primary, Color.BLACK, 0.35f), 235),
                                alpha(blend(primary, Color.BLACK, 0.72f), 235),
                                alpha(Color.BLACK, 235)
                            )
                        },
                        floatArrayOf(0f, 0.6f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(cx, cy, discR, paint)
                    paint.shader = null
                    if (custom.backgroundId != "disc") {
                        val rng = Random(4242L)
                        repeat(46) {
                            val angle = rng.nextFloat() * (Math.PI * 2).toFloat()
                            val dist = discR * (0.55f + 0.43f * rng.nextFloat())
                            val x = cx + cos(angle) * dist
                            val y = cy + sin(angle) * dist
                            paint.color = alpha(
                                if (custom.backgroundId == "nebula" && rng.nextBoolean()) {
                                    accent2
                                } else {
                                    Color.WHITE
                                },
                                90 + rng.nextInt(150)
                            )
                            if (rng.nextInt(5) == 0) {
                                drawSparkle(canvas, paint, x, y, size * 0.014f)
                            } else {
                                canvas.drawCircle(x, y, size * 0.005f, paint)
                            }
                        }
                    }
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = size * 0.01f
                    paint.color = alpha(accent2, 190)
                    canvas.drawCircle(cx, cy, discR, paint)
                    paint.style = Paint.Style.FILL
                }
                else -> { /* none */ }
            }
        }

        private fun drawAuraRings(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int, rainbow: Boolean
        ) {
            val rainbowColors = intArrayOf(
                Color.parseColor("#FF5252"), Color.parseColor("#FFB300"),
                Color.parseColor("#FFEE58"), Color.parseColor("#69F0AE"),
                Color.parseColor("#40C4FF"), Color.parseColor("#B388FF")
            )
            paint.style = Paint.Style.STROKE
            for (i in 0 until 3) {
                paint.strokeWidth = bodyR * (0.05f - i * 0.01f)
                paint.color = alpha(
                    if (rainbow) rainbowColors[(i * 2) % rainbowColors.size]
                    else if (i % 2 == 0) accent2 else primary,
                    200 - i * 45
                )
                canvas.drawCircle(cx, cy, bodyR * (1.28f + i * 0.17f), paint)
            }
            paint.style = Paint.Style.FILL
        }

        private fun drawAuraFlames(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int
        ) {
            for (i in -3..3) {
                val x = cx + i * bodyR * 0.42f
                val y = cy + bodyR * 1.05f
                val h = bodyR * (0.85f - kotlin.math.abs(i) * 0.11f)
                paint.shader = LinearGradient(
                    x, y, x, y - h,
                    alpha(primary, 200), alpha(accent2, 120),
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(flamePath(x, y, bodyR * 0.42f, h, i * bodyR * 0.06f), paint)
                paint.shader = null
            }
        }

        private fun drawSupernovaRays(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            size: Float, accent2: Int
        ) {
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            for (i in 0 until 12) {
                val angle = i * (Math.PI / 6)
                val inner = size * 0.36f
                val outer = size * if (i % 2 == 0) 0.49f else 0.43f
                paint.strokeWidth = size * 0.008f
                paint.color = alpha(accent2, 150)
                canvas.drawLine(
                    cx + (cos(angle) * inner).toFloat(),
                    cy + (sin(angle) * inner).toFloat(),
                    cx + (cos(angle) * outer).toFloat(),
                    cy + (sin(angle) * outer).toFloat(),
                    paint
                )
            }
            paint.style = Paint.Style.FILL
        }

        private fun drawCrystalWings(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int
        ) {
            for (side in intArrayOf(-1, 1)) {
                for (i in 0 until 3) {
                    val baseX = cx + side * bodyR * 0.7f
                    val baseY = cy + bodyR * (0.25f - i * 0.28f)
                    val tipX = cx + side * bodyR * (1.95f - i * 0.32f)
                    val tipY = cy - bodyR * (1.0f - i * 0.34f)
                    val path = Path()
                    path.moveTo(baseX, baseY)
                    path.lineTo(tipX, tipY)
                    path.lineTo(cx + side * bodyR * (1.25f - i * 0.18f), baseY + bodyR * 0.3f)
                    path.close()
                    paint.shader = LinearGradient(
                        baseX, baseY, tipX, tipY,
                        alpha(primary, 225), alpha(accent2, 110),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawPath(path, paint)
                    paint.shader = null
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = bodyR * 0.025f
                    paint.color = alpha(Color.WHITE, 150)
                    canvas.drawPath(path, paint)
                    paint.style = Paint.Style.FILL
                }
            }
        }

        private fun drawDragonWings(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int
        ) {
            for (side in intArrayOf(-1, 1)) {
                val baseX = cx + side * bodyR * 0.65f
                val path = Path()
                path.moveTo(baseX, cy - bodyR * 0.35f)
                path.lineTo(cx + side * bodyR * 2.05f, cy - bodyR * 1.25f)
                path.lineTo(cx + side * bodyR * 1.55f, cy - bodyR * 0.45f)
                path.lineTo(cx + side * bodyR * 1.9f, cy + bodyR * 0.05f)
                path.lineTo(cx + side * bodyR * 1.25f, cy + bodyR * 0.15f)
                path.lineTo(cx + side * bodyR * 1.45f, cy + bodyR * 0.62f)
                path.lineTo(baseX, cy + bodyR * 0.45f)
                path.close()
                paint.shader = LinearGradient(
                    baseX, cy, cx + side * bodyR * 2.05f, cy - bodyR,
                    alpha(blend(primary, Color.BLACK, 0.35f), 240),
                    alpha(accent2, 170),
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(path, paint)
                paint.shader = null
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = bodyR * 0.035f
                paint.color = alpha(accent2, 210)
                canvas.drawLine(
                    baseX, cy - bodyR * 0.35f,
                    cx + side * bodyR * 2.05f, cy - bodyR * 1.25f, paint
                )
                paint.style = Paint.Style.FILL
            }
        }

        private fun drawAuroraWings(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int
        ) {
            val colors = intArrayOf(primary, accent2, Color.parseColor("#69F0AE"))
            for (side in intArrayOf(-1, 1)) {
                for (i in 0 until 3) {
                    val path = Path()
                    val startX = cx + side * bodyR * 0.6f
                    val startY = cy - bodyR * (0.3f - i * 0.3f)
                    path.moveTo(startX, startY)
                    path.cubicTo(
                        cx + side * bodyR * 1.3f, startY - bodyR * 0.9f,
                        cx + side * bodyR * 1.9f, startY - bodyR * 0.25f,
                        cx + side * bodyR * 2.0f, startY + bodyR * 0.45f
                    )
                    path.cubicTo(
                        cx + side * bodyR * 1.35f, startY + bodyR * 0.15f,
                        cx + side * bodyR * 1.0f, startY + bodyR * 0.35f,
                        startX, startY + bodyR * 0.32f
                    )
                    path.close()
                    paint.color = alpha(colors[i % colors.size], 105)
                    canvas.drawPath(path, paint)
                }
            }
        }

        private fun drawAccessory(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int, accessoryId: String
        ) {
            when (accessoryId) {
                "halo" -> drawHalo(canvas, paint, cx, cy - bodyR * 1.28f, bodyR, accent2)
                "crown" -> drawCrown(canvas, paint, cx, cy - bodyR * 0.88f, bodyR, primary, accent2)
                "cosmic-crown" -> {
                    drawCrown(canvas, paint, cx, cy - bodyR * 0.88f, bodyR, accent2, primary)
                    paint.color = Color.WHITE
                    drawSparkle(canvas, paint, cx, cy - bodyR * 1.62f, bodyR * 0.24f)
                    drawStar(canvas, paint, cx - bodyR * 0.72f, cy - bodyR * 1.3f, bodyR * 0.16f, accent2)
                    drawStar(canvas, paint, cx + bodyR * 0.72f, cy - bodyR * 1.3f, bodyR * 0.16f, accent2)
                }
                "antenna" -> drawAntenna(canvas, paint, cx, cy - bodyR, bodyR, primary, accent2)
                "horns", "dragon-horns" -> drawHorns(
                    canvas, paint, cx, cy, bodyR, primary, accent2,
                    dragon = accessoryId == "dragon-horns"
                )
                "bow" -> drawBow(canvas, paint, cx + bodyR * 0.58f, cy - bodyR * 0.82f, bodyR, accent2, primary)
                "headphones", "galaxy-headphones" -> drawHeadphones(
                    canvas, paint, cx, cy, bodyR, primary, accent2,
                    galaxy = accessoryId == "galaxy-headphones"
                )
                else -> { /* none */ }
            }
        }

        private fun drawHorns(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int, dragon: Boolean
        ) {
            for (side in intArrayOf(-1, 1)) {
                val baseX = cx + side * bodyR * 0.58f
                val baseY = cy - bodyR * 0.72f
                val tipX = cx + side * bodyR * if (dragon) 1.05f else 0.88f
                val tipY = cy - bodyR * if (dragon) 1.5f else 1.32f
                val path = Path()
                path.moveTo(baseX - side * bodyR * 0.16f, baseY)
                path.quadTo(
                    cx + side * bodyR * 0.82f, cy - bodyR * 1.05f, tipX, tipY
                )
                path.quadTo(
                    cx + side * bodyR * 0.72f, cy - bodyR * 0.95f,
                    baseX + side * bodyR * 0.2f, baseY + bodyR * 0.12f
                )
                path.close()
                paint.shader = LinearGradient(
                    baseX, baseY, tipX, tipY,
                    blend(primary, Color.BLACK, 0.3f), accent2,
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(path, paint)
                paint.shader = null
                if (dragon) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = bodyR * 0.035f
                    paint.color = alpha(Color.WHITE, 160)
                    canvas.drawLine(baseX, baseY, tipX, tipY, paint)
                    paint.style = Paint.Style.FILL
                }
            }
        }

        private fun drawBow(
            canvas: Canvas, paint: Paint, x: Float, y: Float,
            bodyR: Float, accent2: Int, primary: Int
        ) {
            for (side in intArrayOf(-1, 1)) {
                val path = Path()
                path.moveTo(x, y)
                path.cubicTo(
                    x + side * bodyR * 0.42f, y - bodyR * 0.34f,
                    x + side * bodyR * 0.55f, y + bodyR * 0.1f,
                    x, y + bodyR * 0.16f
                )
                path.close()
                paint.shader = LinearGradient(
                    x, y, x + side * bodyR * 0.5f, y,
                    accent2, primary, Shader.TileMode.CLAMP
                )
                canvas.drawPath(path, paint)
                paint.shader = null
            }
            paint.color = accent2
            canvas.drawCircle(x, y + bodyR * 0.05f, bodyR * 0.13f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(x - bodyR * 0.04f, y, bodyR * 0.045f, paint)
        }

        private fun drawHeadphones(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int, galaxy: Boolean
        ) {
            // Band over the top.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = bodyR * 0.13f
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = blend(primary, Color.BLACK, 0.35f)
            canvas.drawArc(
                RectF(cx - bodyR * 1.02f, cy - bodyR * 1.12f,
                    cx + bodyR * 1.02f, cy + bodyR * 0.55f),
                180f, 180f, false, paint
            )
            paint.strokeWidth = bodyR * 0.045f
            paint.color = alpha(accent2, 220)
            canvas.drawArc(
                RectF(cx - bodyR * 1.02f, cy - bodyR * 1.12f,
                    cx + bodyR * 1.02f, cy + bodyR * 0.55f),
                190f, 160f, false, paint
            )
            paint.style = Paint.Style.FILL
            // Ear cups.
            for (side in intArrayOf(-1, 1)) {
                val cupX = cx + side * bodyR * 1.0f
                val cupY = cy - bodyR * 0.08f
                paint.shader = RadialGradient(
                    cupX - bodyR * 0.1f, cupY - bodyR * 0.18f, bodyR * 0.55f,
                    intArrayOf(blend(primary, Color.WHITE, 0.4f), primary,
                        blend(primary, Color.BLACK, 0.45f)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawOval(
                    RectF(cupX - bodyR * 0.24f, cupY - bodyR * 0.42f,
                        cupX + bodyR * 0.24f, cupY + bodyR * 0.42f), paint
                )
                paint.shader = null
                paint.color = accent2
                canvas.drawCircle(cupX, cupY, bodyR * 0.13f, paint)
                if (galaxy) {
                    paint.color = Color.WHITE
                    drawSparkle(canvas, paint, cupX, cupY, bodyR * 0.2f)
                    drawStar(
                        canvas, paint, cupX, cupY - bodyR * 0.62f,
                        bodyR * 0.13f, accent2
                    )
                }
            }
        }

        private fun drawInfinity(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float, r: Float, color: Int
        ) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.28f
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = color
            canvas.drawCircle(cx - r * 0.55f, cy, r * 0.55f, paint)
            canvas.drawCircle(cx + r * 0.55f, cy, r * 0.55f, paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            drawSparkle(canvas, paint, cx, cy, r * 0.3f)
        }

        private fun drawDragonCrest(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            r: Float, accent2: Int, primary: Int
        ) {
            // Stylized dragon head: horns, snout, eye.
            for (side in intArrayOf(-1, 1)) {
                val horn = Path()
                horn.moveTo(cx + side * r * 0.35f, cy - r * 0.45f)
                horn.lineTo(cx + side * r * 0.95f, cy - r * 1.05f)
                horn.lineTo(cx + side * r * 0.72f, cy - r * 0.25f)
                horn.close()
                paint.color = primary
                canvas.drawPath(horn, paint)
            }
            paint.shader = RadialGradient(
                cx, cy - r * 0.3f, r * 1.3f,
                intArrayOf(blend(accent2, Color.WHITE, 0.4f), accent2),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawOval(
                RectF(cx - r * 0.62f, cy - r * 0.62f, cx + r * 0.62f, cy + r * 0.72f),
                paint
            )
            paint.shader = null
            paint.color = Color.BLACK
            canvas.drawCircle(cx - r * 0.28f, cy - r * 0.12f, r * 0.11f, paint)
            canvas.drawCircle(cx + r * 0.28f, cy - r * 0.12f, r * 0.11f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.09f
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawArc(
                RectF(cx - r * 0.3f, cy + r * 0.08f, cx + r * 0.3f, cy + r * 0.5f),
                25f, 130f, false, paint
            )
            paint.style = Paint.Style.FILL
        }

        private fun drawSparkle(canvas: Canvas, paint: Paint, x: Float, y: Float, r: Float) {
            val path = Path()
            path.moveTo(x, y - r)
            path.quadTo(x, y, x + r, y)
            path.quadTo(x, y, x, y + r)
            path.quadTo(x, y, x - r, y)
            path.quadTo(x, y, x, y - r)
            path.close()
            canvas.drawPath(path, paint)
        }

        private fun drawStar(canvas: Canvas, paint: Paint, x: Float, y: Float, r: Float, color: Int) {
            val path = Path()
            for (i in 0 until 10) {
                val radius = if (i % 2 == 0) r else r * 0.45f
                val angle = -Math.PI / 2 + i * Math.PI / 5
                val px = x + (cos(angle) * radius).toFloat()
                val py = y + (sin(angle) * radius).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            paint.color = color
            canvas.drawPath(path, paint)
        }

        private fun drawWings(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float, bodyR: Float,
            light: Int, primary: Int, scale: Float, feathered: Boolean
        ) {
            for (side in intArrayOf(-1, 1)) {
                val layers = if (feathered) 3 else 2
                for (layer in 0 until layers) {
                    val wingR = bodyR * scale * (1.15f - layer * 0.22f)
                    val baseX = cx + side * bodyR * 0.72f
                    val baseY = cy - bodyR * 0.05f + layer * bodyR * 0.22f
                    val tipX = cx + side * (bodyR + wingR)
                    val tipY = cy - bodyR * (0.95f - layer * 0.3f) * scale
                    val path = Path()
                    path.moveTo(baseX, baseY)
                    path.quadTo(
                        cx + side * (bodyR + wingR * 0.75f), tipY - bodyR * 0.25f,
                        tipX, tipY
                    )
                    path.quadTo(
                        cx + side * (bodyR + wingR * 0.45f), baseY + bodyR * 0.18f,
                        baseX, baseY + bodyR * 0.42f
                    )
                    path.close()
                    paint.shader = LinearGradient(
                        baseX, baseY, tipX, tipY,
                        alpha(primary, 215), alpha(light, 90),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawPath(path, paint)
                    paint.shader = null
                }
            }
        }

        private fun flamePath(x: Float, y: Float, w: Float, h: Float, lean: Float): Path {
            val path = Path()
            path.moveTo(x - w / 2, y)
            path.quadTo(x - w * 0.62f, y - h * 0.45f, x + lean, y - h)
            path.quadTo(x + w * 0.55f, y - h * 0.5f, x + w / 2, y)
            path.quadTo(x, y + h * 0.14f, x - w / 2, y)
            path.close()
            return path
        }

        private fun drawFlameHair(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int
        ) {
            // Layered flames across the top of the head.
            val flames = listOf(
                Triple(-0.62f, 0.62f, -0.3f),
                Triple(-0.3f, 0.85f, -0.12f),
                Triple(0f, 1.0f, 0.05f),
                Triple(0.3f, 0.85f, 0.16f),
                Triple(0.62f, 0.62f, 0.32f)
            )
            for ((dx, hScale, lean) in flames) {
                val x = cx + dx * bodyR
                val y = cy - bodyR * 0.78f
                paint.shader = LinearGradient(
                    x, y, x, y - bodyR * hScale,
                    alpha(primary, 235), alpha(accent2, 200),
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(
                    flamePath(x, y, bodyR * 0.52f, bodyR * hScale, lean * bodyR), paint
                )
                paint.shader = null
                // Inner flame.
                paint.color = alpha(Color.WHITE, 130)
                canvas.drawPath(
                    flamePath(x, y, bodyR * 0.26f, bodyR * hScale * 0.55f, lean * bodyR * 0.6f),
                    paint
                )
            }
        }

        private fun drawFlameWings(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int
        ) {
            for (side in intArrayOf(-1, 1)) {
                for (i in 0 until 3) {
                    val x = cx + side * bodyR * (0.95f + i * 0.28f)
                    val y = cy + bodyR * (0.35f - i * 0.12f)
                    paint.shader = LinearGradient(
                        x, y, x, y - bodyR * 1.1f,
                        alpha(primary, 220), alpha(accent2, 160),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawPath(
                        flamePath(x, y, bodyR * 0.5f, bodyR * (1.15f - i * 0.18f), side * bodyR * 0.35f),
                        paint
                    )
                    paint.shader = null
                }
            }
        }

        private fun drawHalo(
            canvas: Canvas, paint: Paint, cx: Float, y: Float, bodyR: Float, accent2: Int
        ) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = bodyR * 0.09f
            paint.color = alpha(accent2, 235)
            canvas.drawOval(
                RectF(cx - bodyR * 0.62f, y - bodyR * 0.17f, cx + bodyR * 0.62f, y + bodyR * 0.17f),
                paint
            )
            paint.strokeWidth = bodyR * 0.035f
            paint.color = alpha(Color.WHITE, 200)
            canvas.drawOval(
                RectF(cx - bodyR * 0.62f, y - bodyR * 0.17f, cx + bodyR * 0.62f, y + bodyR * 0.17f),
                paint
            )
            paint.style = Paint.Style.FILL
        }

        private fun drawAntenna(
            canvas: Canvas, paint: Paint, cx: Float, topY: Float,
            bodyR: Float, primary: Int, accent2: Int
        ) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = bodyR * 0.07f
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = primary
            val path = Path()
            path.moveTo(cx, topY + bodyR * 0.08f)
            path.quadTo(cx + bodyR * 0.1f, topY - bodyR * 0.34f, cx + bodyR * 0.3f, topY - bodyR * 0.44f)
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.FILL
            paint.color = accent2
            drawSparkle(canvas, paint, cx + bodyR * 0.34f, topY - bodyR * 0.5f, bodyR * 0.3f)
            paint.color = Color.WHITE
            canvas.drawCircle(cx + bodyR * 0.34f, topY - bodyR * 0.5f, bodyR * 0.07f, paint)
        }

        private fun drawCrown(
            canvas: Canvas, paint: Paint, cx: Float, baseY: Float,
            bodyR: Float, primary: Int, accent2: Int
        ) {
            val w = bodyR * 1.05f
            val h = bodyR * 0.62f
            val left = cx - w / 2
            val path = Path()
            path.moveTo(left, baseY)
            path.lineTo(left, baseY - h * 0.72f)
            path.lineTo(left + w * 0.25f, baseY - h * 0.34f)
            path.lineTo(cx, baseY - h)
            path.lineTo(left + w * 0.75f, baseY - h * 0.34f)
            path.lineTo(left + w, baseY - h * 0.72f)
            path.lineTo(left + w, baseY)
            path.close()
            paint.shader = LinearGradient(
                left, baseY - h, left, baseY,
                blend(primary, Color.WHITE, 0.35f), primary,
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, paint)
            paint.shader = null
            // Band + gems.
            paint.color = alpha(Color.BLACK, 70)
            canvas.drawRect(left, baseY - h * 0.18f, left + w, baseY, paint)
            paint.color = accent2
            canvas.drawCircle(cx, baseY - h * 0.42f, bodyR * 0.11f, paint)
            canvas.drawCircle(left + w * 0.2f, baseY - h * 0.3f, bodyR * 0.075f, paint)
            canvas.drawCircle(left + w * 0.8f, baseY - h * 0.3f, bodyR * 0.075f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(cx, baseY - h - bodyR * 0.05f, bodyR * 0.07f, paint)
            canvas.drawCircle(left, baseY - h * 0.78f, bodyR * 0.055f, paint)
            canvas.drawCircle(left + w, baseY - h * 0.78f, bodyR * 0.055f, paint)
        }

        private fun drawStarCrown(
            canvas: Canvas, paint: Paint, cx: Float, y: Float,
            bodyR: Float, accent2: Int, light: Int
        ) {
            drawStar(canvas, paint, cx, y, bodyR * 0.42f, accent2)
            drawStar(canvas, paint, cx - bodyR * 0.62f, y + bodyR * 0.18f, bodyR * 0.24f, light)
            drawStar(canvas, paint, cx + bodyR * 0.62f, y + bodyR * 0.18f, bodyR * 0.24f, light)
            paint.color = Color.WHITE
            canvas.drawCircle(cx, y, bodyR * 0.09f, paint)
        }

        private fun orbitRect(cx: Float, cy: Float, bodyR: Float): RectF =
            RectF(cx - bodyR * 1.55f, cy - bodyR * 0.52f, cx + bodyR * 1.55f, cy + bodyR * 0.52f)

        private fun drawOrbitBack(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, color: Int, tilt: Float
        ) {
            canvas.save()
            canvas.rotate(tilt, cx, cy)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = bodyR * 0.055f
            paint.color = alpha(color, 190)
            // Back half of the ellipse (top arc).
            canvas.drawArc(orbitRect(cx, cy, bodyR), 180f, 180f, false, paint)
            paint.style = Paint.Style.FILL
            canvas.restore()
        }

        private fun drawOrbitFront(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, color: Int, tilt: Float
        ) {
            canvas.save()
            canvas.rotate(tilt, cx, cy)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = bodyR * 0.055f
            paint.color = alpha(color, 230)
            canvas.drawArc(orbitRect(cx, cy, bodyR), 0f, 180f, false, paint)
            paint.style = Paint.Style.FILL
            // Orbiting planet dot on the front-right of the ring.
            val px = cx + bodyR * 1.28f
            val py = cy + bodyR * 0.34f
            paint.color = color
            canvas.drawCircle(px, py, bodyR * 0.13f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(px - bodyR * 0.04f, py - bodyR * 0.04f, bodyR * 0.045f, paint)
            canvas.restore()
        }

        private fun drawJets(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            bodyR: Float, primary: Int, accent2: Int
        ) {
            for (dir in intArrayOf(-1, 1)) {
                val tipY = cy + dir * bodyR * 1.85f
                val baseY = cy + dir * bodyR * 0.55f
                val path = Path()
                path.moveTo(cx - bodyR * 0.3f, baseY)
                path.lineTo(cx, tipY)
                path.lineTo(cx + bodyR * 0.3f, baseY)
                path.close()
                paint.shader = LinearGradient(
                    cx, baseY, cx, tipY,
                    alpha(accent2, 190), Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(path, paint)
                paint.shader = null
                val inner = Path()
                inner.moveTo(cx - bodyR * 0.14f, baseY)
                inner.lineTo(cx, cy + dir * bodyR * 1.45f)
                inner.lineTo(cx + bodyR * 0.14f, baseY)
                inner.close()
                paint.color = alpha(Color.WHITE, 150)
                canvas.drawPath(inner, paint)
            }
            paint.color = alpha(primary, 255)
        }

        private fun drawCoreGem(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float, bodyR: Float, accent2: Int
        ) {
            val y = cy + bodyR * 0.52f
            paint.shader = RadialGradient(
                cx, y, bodyR * 0.34f,
                intArrayOf(Color.WHITE, accent2, Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, y, bodyR * 0.34f, paint)
            paint.shader = null
        }

        private fun drawCrescentBehind(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float, bodyR: Float, accent2: Int
        ) {
            val outer = Path().apply {
                addCircle(cx + bodyR * 0.55f, cy - bodyR * 0.55f, bodyR * 0.78f, Path.Direction.CW)
            }
            val bite = Path().apply {
                addCircle(cx + bodyR * 0.92f, cy - bodyR * 0.78f, bodyR * 0.66f, Path.Direction.CW)
            }
            outer.op(bite, Path.Op.DIFFERENCE)
            paint.color = alpha(accent2, 220)
            canvas.drawPath(outer, paint)
        }

        private fun drawBolt(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float, r: Float, color: Int
        ) {
            val path = Path()
            path.moveTo(cx + r * 0.25f, cy - r)
            path.lineTo(cx - r * 0.55f, cy + r * 0.18f)
            path.lineTo(cx - r * 0.02f, cy + r * 0.18f)
            path.lineTo(cx - r * 0.25f, cy + r)
            path.lineTo(cx + r * 0.55f, cy - r * 0.18f)
            path.lineTo(cx + r * 0.02f, cy - r * 0.18f)
            path.close()
            paint.color = color
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.08f
            paint.color = alpha(Color.WHITE, 160)
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.FILL
        }

        private fun drawThirdEye(
            canvas: Canvas, paint: Paint, cx: Float, cy: Float,
            r: Float, accent2: Int, deep: Int
        ) {
            paint.color = Color.WHITE
            canvas.drawOval(RectF(cx - r, cy - r * 0.62f, cx + r, cy + r * 0.62f), paint)
            paint.color = accent2
            canvas.drawCircle(cx, cy, r * 0.42f, paint)
            paint.color = deep
            canvas.drawCircle(cx, cy, r * 0.2f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(cx - r * 0.14f, cy - r * 0.16f, r * 0.09f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.1f
            paint.color = alpha(deep, 200)
            canvas.drawOval(RectF(cx - r, cy - r * 0.62f, cx + r, cy + r * 0.62f), paint)
            paint.style = Paint.Style.FILL
        }
    }
}
