package com.ollidar.cncdraw

import java.util.Locale
import kotlin.math.ceil

object GCodeExporter {
    fun export(shapes: List<DrawingShape>, operations: List<CutSettings?>): String {
        require(shapes.isNotEmpty()) { "Önce çizime şekil ekleyin." }
        require(shapes.size == operations.size && operations.all { it != null }) {
            "G-code için her şekle takım yolu ayarı girin."
        }

        val configured = shapes.zip(operations.map { requireNotNull(it) })
        require(configured.map { it.second.toolDiameterMm }.distinct().size == 1) {
            "Tek bir G-code dosyasında tüm işlemler aynı takım çapını kullanmalıdır."
        }
        configured.forEach { (shape, settings) -> validate(shape, settings) }

        return buildString {
            appendLine("(CNC Cizim - genel 3 eksen G-code)")
            appendLine("G21")
            appendLine("G90")
            appendLine("G17")
            appendLine("G94")
            appendLine("M5")
            val safeZ = configured.maxOf { it.second.safeZMm }
            configured.forEachIndexed { index, (shape, settings) ->
                appendOperation(index + 1, shape, settings, safeZ)
            }
            appendLine("M5")
            appendLine("M30")
        }
    }

    private fun validate(shape: DrawingShape, settings: CutSettings) {
        require(settings.toolDiameterMm.isFinite() && settings.toolDiameterMm > 0.0) {
            "Takım çapı sıfırdan büyük olmalıdır."
        }
        require(settings.depthMm.isFinite() && settings.depthMm > 0.0) {
            "Kesim derinliği sıfırdan büyük olmalıdır."
        }
        require(settings.stepDownMm.isFinite() && settings.stepDownMm > 0.0) {
            "Paso derinliği sıfırdan büyük olmalıdır."
        }
        require(settings.feedRateMmMin.isFinite() && settings.feedRateMmMin > 0.0) {
            "İlerleme hızı sıfırdan büyük olmalıdır."
        }
        require(settings.spindleRpm > 0) { "Devir sayısı sıfırdan büyük olmalıdır." }
        require(settings.safeZMm.isFinite() && settings.safeZMm > 0.0) {
            "Güvenli Z yüksekliği sıfırdan büyük olmalıdır."
        }
        require(settings.depthMm / settings.stepDownMm <= MAX_PASSES) {
            "Paso sayısı çok yüksek; paso derinliğini artırın."
        }
        require(shape !is DrawingShape.Line || settings.side == CutSide.CENTER) {
            "Açık çizgide iç/dış kontur seçilemez."
        }
        if (shape is DrawingShape.Rectangle) {
            val toolRadius = settings.toolDiameterMm / 2.0
            val width = kotlin.math.abs(shape.first.x - shape.second.x)
            val height = kotlin.math.abs(shape.first.y - shape.second.y)
            require(width > 0.0 && height > 0.0 && toolRadius.isFinite()) {
                "Dikdörtgen ölçüleri geçersiz."
            }
            if (settings.side == CutSide.INSIDE) {
                require(width > settings.toolDiameterMm && height > settings.toolDiameterMm) {
                    "Takım çapı dikdörtgen ölçülerinden küçük olmalıdır."
                }
            }
        }
        if (shape is DrawingShape.Circle && settings.side == CutSide.INSIDE) {
            require(shape.radiusMm > settings.toolDiameterMm / 2.0) {
                "İç daire çapı takım çapından büyük olmalıdır."
            }
        }
    }

    private fun StringBuilder.appendOperation(
        index: Int,
        shape: DrawingShape,
        settings: CutSettings,
        safeZ: Double,
    ) {
        val path = toolPath(shape, settings)
        appendLine("(Operation $index - ${settings.side.name})")
        appendLine("(Takim capi ${settings.toolDiameterMm.gcode()} mm; devir ${settings.spindleRpm} RPM)")
        appendLine("M5")
        appendLine("G0 Z${safeZ.gcode()}")
        appendLine("S${settings.spindleRpm} M3")
        appendLine("G0 X${path.start.x.gcode()} Y${path.start.y.gcode()}")

        val passCount = ceil(settings.depthMm / settings.stepDownMm).toInt()
        for (pass in 1..passCount) {
            val depth = minOf(pass * settings.stepDownMm, settings.depthMm)
            appendLine("G1 Z-${depth.gcode()} F${settings.feedRateMmMin.gcode()}")
            when (path) {
                is ToolPath.Open -> {
                    appendLine(
                        "G1 X${path.end.x.gcode()} Y${path.end.y.gcode()} F${settings.feedRateMmMin.gcode()}",
                    )
                    if (pass < passCount) {
                        appendLine("G0 Z${safeZ.gcode()}")
                        appendLine("G0 X${path.start.x.gcode()} Y${path.start.y.gcode()}")
                    }
                }
                is ToolPath.Closed -> {
                    path.points.drop(1).forEach { point ->
                        appendLine("G1 X${point.x.gcode()} Y${point.y.gcode()} F${settings.feedRateMmMin.gcode()}")
                    }
                    appendLine(
                        "G1 X${path.start.x.gcode()} Y${path.start.y.gcode()} F${settings.feedRateMmMin.gcode()}",
                    )
                }
                is ToolPath.Circle -> appendLine(
                    "G2 X${path.start.x.gcode()} Y${path.start.y.gcode()} " +
                        "I-${path.radius.gcode()} J0.000 F${settings.feedRateMmMin.gcode()}",
                )
            }
        }
        appendLine("G0 Z${safeZ.gcode()}")
        appendLine("M5")
    }

    private fun toolPath(shape: DrawingShape, settings: CutSettings): ToolPath {
        val toolRadius = settings.toolDiameterMm / 2.0
        return when (shape) {
            is DrawingShape.Line -> ToolPath.Open(shape.start, shape.end)
            is DrawingShape.Rectangle -> {
                val offset = when (settings.side) {
                    CutSide.CENTER -> 0.0
                    CutSide.INSIDE -> toolRadius
                    CutSide.OUTSIDE -> -toolRadius
                }
                val left = minOf(shape.first.x, shape.second.x) + offset
                val right = maxOf(shape.first.x, shape.second.x) - offset
                val bottom = minOf(shape.first.y, shape.second.y) + offset
                val top = maxOf(shape.first.y, shape.second.y) - offset
                val corners = listOf(
                    PointMm(left, bottom),
                    PointMm(left, top),
                    PointMm(right, top),
                    PointMm(right, bottom),
                )
                ToolPath.Closed(corners.first(), corners)
            }
            is DrawingShape.Circle -> {
                val radius = when (settings.side) {
                    CutSide.CENTER -> shape.radiusMm
                    CutSide.INSIDE -> shape.radiusMm - toolRadius
                    CutSide.OUTSIDE -> shape.radiusMm + toolRadius
                }
                ToolPath.Circle(PointMm(shape.center.x + radius, shape.center.y), radius)
            }
        }
    }

    private fun Double.gcode(): String = String.format(Locale.US, "%.3f", this)

    private const val MAX_PASSES = 10_000

    private sealed interface ToolPath {
        val start: PointMm

        data class Open(override val start: PointMm, val end: PointMm) : ToolPath
        data class Closed(override val start: PointMm, val points: List<PointMm>) : ToolPath
        data class Circle(override val start: PointMm, val radius: Double) : ToolPath
    }
}
