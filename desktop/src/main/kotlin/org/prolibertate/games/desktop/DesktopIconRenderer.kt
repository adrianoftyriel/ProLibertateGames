package org.prolibertate.games.desktop

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import javax.imageio.ImageIO

/**
 * Renders the Pro Libertate Games crest over the Wallace tartan (clan red for
 * production, hunting green for dev) for both the desktop window icon and the
 * packaged `.png` / `.ico` icons.
 */
object DesktopIconRenderer {

    private val wallaceBlack = Color(0x0C, 0x0C, 0x0C)
    private val wallaceGold = Color(0xF2, 0xC5, 0x18)
    private val wallaceRed = Color(0xE0, 0x1B, 0x24)
    private val wallaceHuntingGreen = Color(0x1E, 0x7A, 0x3C)
    private val shieldFill = Color(0x14, 0x14, 0x14)
    private val saltireCream = Color(0xF7, 0xEF, 0xD8)

    fun createWindowIconPainter(isDev: Boolean): Painter =
        BitmapPainter(renderIconImage(isDev = isDev, size = 256).toComposeImageBitmap())

    fun renderIconImage(isDev: Boolean, size: Int = 256): BufferedImage {
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            drawIcon(g, size.toFloat(), fieldColor = if (isDev) wallaceHuntingGreen else wallaceRed)
        } finally {
            g.dispose()
        }
        return image
    }

    private fun drawIcon(g: Graphics2D, size: Float, fieldColor: Color) {
        val sett = listOf(
            wallaceBlack to 4,
            fieldColor to 32,
            wallaceBlack to 32,
            wallaceGold to 4,
            wallaceBlack to 32,
            fieldColor to 32,
        )
        val threadsPerRepeat = sett.sumOf { it.second }
        val threadSize = size / (threadsPerRepeat * 1.35f)
        val repeat = threadsPerRepeat * threadSize

        val oldClip = g.clip
        val roundedClip = java.awt.geom.RoundRectangle2D.Float(
            0f,
            0f,
            size,
            size,
            size * 0.22f,
            size * 0.22f,
        )
        g.clip = roundedClip

        // Warp
        var x = 0f
        while (x < size) {
            var offset = x
            for ((color, threads) in sett) {
                val w = threads * threadSize
                g.color = color
                g.fillRect(offset.toInt(), 0, Math.ceil(w.toDouble()).toInt() + 1, size.toInt() + 1)
                offset += w
            }
            x += repeat
        }

        // Weft at 50% alpha
        var y = 0f
        while (y < size) {
            var offset = y
            for ((color, threads) in sett) {
                val h = threads * threadSize
                g.color = Color(color.red, color.green, color.blue, 128)
                g.fillRect(0, offset.toInt(), size.toInt() + 1, Math.ceil(h.toDouble()).toInt() + 1)
                offset += h
            }
            y += repeat
        }

        g.clip = oldClip

        // Scale the 64x64 crest coordinates to fit comfortably in the icon
        val scale = size / 64f

        fun sx(v: Float) = v * scale
        fun sy(v: Float) = v * scale

        val shield = Path2D.Float().apply {
            moveTo(sx(12f), sy(10f))
            lineTo(sx(52f), sy(10f))
            lineTo(sx(52f), sy(31f))
            curveTo(sx(52f), sy(44f), sx(39f), sy(53f), sx(32f), sy(57f))
            curveTo(sx(25f), sy(53f), sx(12f), sy(44f), sx(12f), sy(31f))
            closePath()
        }
        g.color = shieldFill
        g.fill(shield)
        g.color = wallaceGold
        g.stroke = BasicStroke(2.8f * scale, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(shield)

        val inner = Path2D.Float().apply {
            moveTo(sx(16f), sy(14f))
            lineTo(sx(48f), sy(14f))
            lineTo(sx(48f), sy(30.5f))
            curveTo(sx(48f), sy(41f), sx(37.5f), sy(48.5f), sx(32f), sy(52f))
            curveTo(sx(26.5f), sy(48.5f), sx(16f), sy(41f), sx(16f), sy(30.5f))
            closePath()
        }
        g.color = Color(wallaceGold.red, wallaceGold.green, wallaceGold.blue, 153)
        g.stroke = BasicStroke(1.0f * scale)
        g.draw(inner)

        // Saltire flourish
        g.color = saltireCream
        g.stroke = BasicStroke(2.2f * scale, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(java.awt.geom.Line2D.Float(sx(21f), sy(21f), sx(43f), sy(41f)))
        g.draw(java.awt.geom.Line2D.Float(sx(43f), sy(21f), sx(21f), sy(41f)))

        // Center star
        val star = Path2D.Float().apply {
            moveTo(sx(32f), sy(19f))
            lineTo(sx(35.5f), sy(27.5f))
            lineTo(sx(44f), sy(31f))
            lineTo(sx(35.5f), sy(34.5f))
            lineTo(sx(32f), sy(43f))
            lineTo(sx(28.5f), sy(34.5f))
            lineTo(sx(20f), sy(31f))
            lineTo(sx(28.5f), sy(27.5f))
            closePath()
        }
        g.color = wallaceGold
        g.fill(star)

        val lozenge = Path2D.Float().apply {
            moveTo(sx(32f), sy(26.5f))
            lineTo(sx(36.5f), sy(31f))
            lineTo(sx(32f), sy(35.5f))
            lineTo(sx(27.5f), sy(31f))
            closePath()
        }
        g.color = shieldFill
        g.fill(lozenge)
    }

    fun writePng(file: File, isDev: Boolean, size: Int = 256) {
        file.parentFile?.mkdirs()
        ImageIO.write(renderIconImage(isDev = isDev, size = size), "PNG", file)
    }

    fun writeIco(file: File, isDev: Boolean) {
        file.parentFile?.mkdirs()
        val sizes = listOf(16, 32, 48, 256)
        val pngPayloads = sizes.map { s ->
            ByteArrayOutputStream().use { out ->
                ImageIO.write(renderIconImage(isDev = isDev, size = s), "PNG", out)
                out.toByteArray()
            }
        }

        // Little-endian ICO container with PNG payloads (supported natively on Windows Vista+)
        DataOutputStream(file.outputStream().buffered()).use { out ->
            fun writeShortLE(v: Int) {
                out.writeByte(v and 0xFF)
                out.writeByte((v ushr 8) and 0xFF)
            }
            fun writeIntLE(v: Int) {
                out.writeByte(v and 0xFF)
                out.writeByte((v ushr 8) and 0xFF)
                out.writeByte((v ushr 16) and 0xFF)
                out.writeByte((v ushr 24) and 0xFF)
            }

            writeShortLE(0) // reserved
            writeShortLE(1) // type = ICO
            writeShortLE(sizes.size)

            var offset = 6 + sizes.size * 16
            sizes.forEachIndexed { idx, s ->
                val data = pngPayloads[idx]
                out.writeByte(if (s >= 256) 0 else s) // width (0 = 256)
                out.writeByte(if (s >= 256) 0 else s) // height (0 = 256)
                out.writeByte(0) // color palette
                out.writeByte(0) // reserved
                writeShortLE(1) // color planes
                writeShortLE(32) // bits per pixel
                writeIntLE(data.size)
                writeIntLE(offset)
                offset += data.size
            }
            pngPayloads.forEach { out.write(it) }
        }
    }
}

fun main(args: Array<String>) {
    require(args.size >= 3) { "Usage: DesktopIconRenderer <prod|dev> <out.png> <out.ico>" }
    val isDev = args[0] != "prod"
    DesktopIconRenderer.writePng(File(args[1]), isDev = isDev, size = 256)
    DesktopIconRenderer.writeIco(File(args[2]), isDev = isDev)
}
