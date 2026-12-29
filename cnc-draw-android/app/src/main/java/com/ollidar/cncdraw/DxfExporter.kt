package com.ollidar.cncdraw

object DxfExporter {
    fun export(shapes: List<DrawingShape>): String = buildString {
        append("0\nSECTION\n2\nHEADER\n9\n\$INSUNITS\n70\n4\n0\nENDSEC\n")
        append("0\nSECTION\n2\nENTITIES\n")
        shapes.forEach { shape ->
            when (shape) {
                is DrawingShape.Line -> appendLine(shape.start, shape.end)
                is DrawingShape.Rectangle -> {
                    val left = minOf(shape.first.x, shape.second.x)
                    val right = maxOf(shape.first.x, shape.second.x)
                    val bottom = minOf(shape.first.y, shape.second.y)
                    val top = maxOf(shape.first.y, shape.second.y)
                    val bottomLeft = PointMm(left, bottom)
                    val bottomRight = PointMm(right, bottom)
                    val topRight = PointMm(right, top)
                    val topLeft = PointMm(left, top)
                    appendLine(bottomLeft, bottomRight)
                    appendLine(bottomRight, topRight)
                    appendLine(topRight, topLeft)
                    appendLine(topLeft, bottomLeft)
                }
                is DrawingShape.Circle -> {
                    append("0\nCIRCLE\n8\n0\n")
                    append("10\n${shape.center.x.dxfNumber()}\n")
                    append("20\n${shape.center.y.dxfNumber()}\n")
                    append("30\n0.0\n")
                    append("40\n${shape.radiusMm.dxfNumber()}\n")
                }
            }
        }
        append("0\nENDSEC\n0\nEOF\n")
    }

    private fun StringBuilder.appendLine(start: PointMm, end: PointMm) {
        append("0\nLINE\n8\n0\n")
        append("10\n${start.x.dxfNumber()}\n")
        append("20\n${start.y.dxfNumber()}\n")
        append("30\n0.0\n")
        append("11\n${end.x.dxfNumber()}\n")
        append("21\n${end.y.dxfNumber()}\n")
        append("31\n0.0\n")
    }

    private fun Double.dxfNumber(): String = if (isFinite()) {
        toBigDecimal().stripTrailingZeros().toPlainString()
    } else {
        error("DXF koordinatı sonlu bir sayı olmalıdır.")
    }
}
