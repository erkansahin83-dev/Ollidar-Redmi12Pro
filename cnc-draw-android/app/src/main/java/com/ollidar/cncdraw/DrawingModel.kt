package com.ollidar.cncdraw

data class PointMm(val x: Double, val y: Double)

sealed interface DrawingShape {
    data class Line(val start: PointMm, val end: PointMm) : DrawingShape
    data class Rectangle(val first: PointMm, val second: PointMm) : DrawingShape
    data class Circle(val center: PointMm, val radiusMm: Double) : DrawingShape
}

enum class DrawMode(val title: String) {
    SELECT("Seç"),
    LINE("Çizgi"),
    RECTANGLE("Dikdörtgen"),
    CIRCLE("Daire"),
}

enum class CutSide(val title: String) {
    CENTER("Merkez çizgisi"),
    INSIDE("İç kontur"),
    OUTSIDE("Dış kontur"),
}

data class CutSettings(
    val toolDiameterMm: Double,
    val depthMm: Double,
    val stepDownMm: Double,
    val feedRateMmMin: Double,
    val spindleRpm: Int,
    val safeZMm: Double,
    val side: CutSide,
)
