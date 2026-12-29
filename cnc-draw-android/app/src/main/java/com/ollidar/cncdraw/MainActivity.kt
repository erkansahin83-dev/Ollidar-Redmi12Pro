package com.ollidar.cncdraw

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.round

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                CncDrawScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CncDrawScreen() {
    val context = LocalContext.current
    val shapes = remember { mutableStateListOf<DrawingShape>() }
    val operations = remember { mutableStateListOf<CutSettings?>() }
    var mode by rememberSaveable { mutableStateOf(DrawMode.LINE) }
    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    var draft by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var dimensionDialog by remember { mutableStateOf(false) }
    var operationDialog by remember { mutableStateOf(false) }
    var dimensionA by rememberSaveable { mutableStateOf("") }
    var dimensionB by rememberSaveable { mutableStateOf("") }
    var toolDiameter by rememberSaveable { mutableStateOf("") }
    var cutDepth by rememberSaveable { mutableStateOf("") }
    var stepDown by rememberSaveable { mutableStateOf("") }
    var feedRate by rememberSaveable { mutableStateOf("") }
    var spindleRpm by rememberSaveable { mutableStateOf("") }
    var safeZ by rememberSaveable { mutableStateOf("") }
    var cutSide by rememberSaveable { mutableStateOf(CutSide.OUTSIDE) }
    var notice by remember { mutableStateOf<String?>(null) }
    val dxfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/dxf"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: throw IOException("Dosya yazmak için açılamadı.")
                output.bufferedWriter(Charsets.UTF_8).use {
                    it.write(DxfExporter.export(shapes.toList()))
                }
            }.onSuccess {
                notice = "DXF çizimi kaydedildi."
            }.onFailure { error ->
                notice = "Dosya kaydedilemedi: ${error.localizedMessage ?: "bilinmeyen hata"}"
            }
        }
    }
    val gcodeExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: throw IOException("Dosya yazmak için açılamadı.")
                output.bufferedWriter(Charsets.UTF_8).use {
                    it.write(GCodeExporter.export(shapes.toList(), operations.toList()))
                }
            }.onSuccess {
                notice = "G-code kaydedildi. Tezgâha göndermeden önce kontrol edin."
            }.onFailure { error ->
                notice = "G-code oluşturulamadı: ${error.message ?: "ayarları kontrol edin"}"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("CNC Çizim", fontWeight = FontWeight.SemiBold)
                        Text(
                            "2B çizim · takım yolu · ölçüler mm",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = { dxfExportLauncher.launch("Cizim.dxf") },
                        enabled = shapes.isNotEmpty(),
                    ) {
                        Text("DXF")
                    }
                    Button(
                        onClick = {
                            runCatching {
                                GCodeExporter.export(shapes.toList(), operations.toList())
                            }.onSuccess {
                                gcodeExportLauncher.launch("Cizim.nc")
                            }.onFailure { error ->
                                notice = error.message ?: "Her şekle takım yolu ayarı girin."
                            }
                        },
                        enabled = shapes.isNotEmpty() && operations.size == shapes.size &&
                            operations.all { it != null },
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Text("G-code")
                    }
                },
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DrawMode.entries.forEach { item ->
                    FilterChip(
                        selected = mode == item,
                        onClick = { mode = item },
                        label = { Text(item.title) },
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    dimensionA = ""
                    dimensionB = ""
                    dimensionDialog = true
                },
                enabled = mode != DrawMode.SELECT,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Ölçü girerek ekle")
            }

            Text(
                if (mode == DrawMode.SELECT) {
                    "Takım yolu ayarlamak için şekle dokunun."
                } else {
                    "Parmağını sürükleyerek ${mode.title.lowercase(Locale("tr"))} çiz. Izgara: 10 mm."
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp),
            )

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(12.dp))
                    .border(1.dp, Color(0xFFD8DEE8), RoundedCornerShape(12.dp))
                    .pointerInput(mode, shapes.size) {
                        if (mode == DrawMode.SELECT) {
                            detectTapGestures { point ->
                                selectedIndex = findShapeAt(
                                    point = toMillimetres(point, size.width.toFloat(), size.height.toFloat()),
                                    shapes = shapes,
                                )
                            }
                        }
                    }
                    .pointerInput(mode) {
                        if (mode != DrawMode.SELECT) detectDragGestures(
                            onDragStart = { point -> draft = point to point },
                            onDrag = { change, _ ->
                                change.consume()
                                draft = draft?.first?.let { start -> start to change.position }
                            },
                            onDragEnd = {
                                draft?.let { (start, end) ->
                                    val first = toMillimetres(start, size.width.toFloat(), size.height.toFloat())
                                    val second = toMillimetres(end, size.width.toFloat(), size.height.toFloat())
                                    val shape = when (mode) {
                                        DrawMode.LINE -> DrawingShape.Line(first, second)
                                        DrawMode.RECTANGLE -> DrawingShape.Rectangle(first, second)
                                        DrawMode.CIRCLE -> DrawingShape.Circle(
                                            center = first,
                                            radiusMm = hypot(second.x - first.x, second.y - first.y),
                                        )
                                        DrawMode.SELECT -> null
                                    }
                                    if (shape != null && shape.isLargeEnough()) {
                                        shapes.add(shape)
                                        operations.add(null)
                                        selectedIndex = shapes.lastIndex
                                    }
                                }
                                draft = null
                            },
                            onDragCancel = { draft = null },
                        )
                    },
            ) {
                val scale = 0.8f
                val origin = Offset(size.width / 2f, size.height / 2f)
                val gridStep = 10f * scale
                var x = origin.x % gridStep
                while (x < size.width) {
                    drawLine(Color(0xFFE9EDF2), Offset(x, 0f), Offset(x, size.height), 1f)
                    x += gridStep
                }
                var y = origin.y % gridStep
                while (y < size.height) {
                    drawLine(Color(0xFFE9EDF2), Offset(0f, y), Offset(size.width, y), 1f)
                    y += gridStep
                }
                drawLine(Color(0xFF9AA6B5), Offset(origin.x, 0f), Offset(origin.x, size.height), 1f)
                drawLine(Color(0xFF9AA6B5), Offset(0f, origin.y), Offset(size.width, origin.y), 1f)

                shapes.forEachIndexed { index, shape ->
                    val color = when {
                        index == selectedIndex -> Color(0xFFE36A25)
                        operations.getOrNull(index) != null -> Color(0xFF32805B)
                        else -> Color(0xFF173B67)
                    }
                    drawShape(shape, origin, scale, color)
                }
                draft?.let { (start, end) ->
                    val preview = when (mode) {
                        DrawMode.LINE -> DrawingShape.Line(
                            toMillimetres(start, size.width, size.height),
                            toMillimetres(end, size.width, size.height),
                        )
                        DrawMode.RECTANGLE -> DrawingShape.Rectangle(
                            toMillimetres(start, size.width, size.height),
                            toMillimetres(end, size.width, size.height),
                        )
                        DrawMode.CIRCLE -> DrawingShape.Circle(
                            center = toMillimetres(start, size.width, size.height),
                            radiusMm = hypot(
                                (end.x - start.x) / scale,
                                (end.y - start.y) / scale,
                            ).toDouble(),
                        )
                        DrawMode.SELECT -> null
                    }
                    preview?.let { drawShape(it, origin, scale, Color(0xFF4080C0)) }
                }
            }

            if (selectedIndex != null) {
                val index = selectedIndex!!
                val existing = operations.getOrNull(index)
                OutlinedButton(
                    onClick = {
                        toolDiameter = existing?.toolDiameterMm?.toString().orEmpty()
                        cutDepth = existing?.depthMm?.toString().orEmpty()
                        stepDown = existing?.stepDownMm?.toString().orEmpty()
                        feedRate = existing?.feedRateMmMin?.toString().orEmpty()
                        spindleRpm = existing?.spindleRpm?.toString().orEmpty()
                        safeZ = existing?.safeZMm?.toString().orEmpty()
                        cutSide = if (shapes[index] is DrawingShape.Line) {
                            CutSide.CENTER
                        } else {
                            existing?.side ?: CutSide.OUTSIDE
                        }
                        operationDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (existing == null) "Seçili şekle takım yolu ayarla" else "Takım yolunu düzenle")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        if (shapes.isNotEmpty()) {
                            shapes.removeAt(shapes.lastIndex)
                            operations.removeAt(operations.lastIndex)
                            if (selectedIndex == shapes.size) selectedIndex = null
                        }
                    },
                    enabled = shapes.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Geri al")
                }
                OutlinedButton(
                    onClick = { confirmClear = true },
                    enabled = shapes.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Tümünü sil")
                }
                Text(
                    "${shapes.size} nesne",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            notice?.let { text ->
                Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text(
                "Genel 3 eksen G-code üretir; kontrolcüde ve simülasyonda doğrulamadan tezgâhta çalıştırmayın.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Çizim silinsin mi?") },
            text = { Text("Bu çizimdeki tüm nesneler kaldırılacak.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        shapes.clear()
                        operations.clear()
                        selectedIndex = null
                        confirmClear = false
                    },
                ) {
                    Text("Sil")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Vazgeç")
                }
            },
        )
    }

    if (dimensionDialog) {
        val valueA = dimensionA.replace(',', '.').toDoubleOrNull()
        val valueB = dimensionB.replace(',', '.').toDoubleOrNull()
        val valid = valueA != null && valueA.isFinite() && valueA > 0.0 &&
            (mode != DrawMode.RECTANGLE || (valueB != null && valueB.isFinite() && valueB > 0.0))
        val title = when (mode) {
            DrawMode.SELECT -> "Ölçüyle ekle"
            DrawMode.LINE -> "Çizgi uzunluğu (mm)"
            DrawMode.RECTANGLE -> "Dikdörtgen ölçüleri (mm)"
            DrawMode.CIRCLE -> "Daire çapı (mm)"
        }
        AlertDialog(
            onDismissRequest = { dimensionDialog = false },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dimensionA,
                        onValueChange = { dimensionA = it },
                        label = {
                            Text(
                                when (mode) {
                                    DrawMode.SELECT -> "Ölçü"
                                    DrawMode.LINE -> "Uzunluk"
                                    DrawMode.RECTANGLE -> "Genişlik"
                                    DrawMode.CIRCLE -> "Çap"
                                } + " (mm)",
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                    if (mode == DrawMode.RECTANGLE) {
                        OutlinedTextField(
                            value = dimensionB,
                            onValueChange = { dimensionB = it },
                            label = { Text("Yükseklik (mm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                        )
                    }
                    Text(
                        "Ölçülü şekil çizimin merkezine eklenir.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = valid,
                    onClick = {
                        val a = requireNotNull(valueA)
                        when (mode) {
                            DrawMode.SELECT -> Unit
                            DrawMode.LINE -> {
                                shapes.add(
                                    DrawingShape.Line(PointMm(-a / 2.0, 0.0), PointMm(a / 2.0, 0.0)),
                                )
                                operations.add(null)
                                selectedIndex = shapes.lastIndex
                            }
                            DrawMode.RECTANGLE -> {
                                val b = requireNotNull(valueB)
                                shapes.add(
                                    DrawingShape.Rectangle(
                                        PointMm(-a / 2.0, -b / 2.0),
                                        PointMm(a / 2.0, b / 2.0),
                                    ),
                                )
                                operations.add(null)
                                selectedIndex = shapes.lastIndex
                            }
                            DrawMode.CIRCLE -> {
                                shapes.add(
                                    DrawingShape.Circle(PointMm(0.0, 0.0), a / 2.0),
                                )
                                operations.add(null)
                                selectedIndex = shapes.lastIndex
                            }
                        }
                        dimensionDialog = false
                    },
                ) {
                    Text("Ekle")
                }
            },
            dismissButton = {
                TextButton(onClick = { dimensionDialog = false }) {
                    Text("Vazgeç")
                }
            },
        )
    }

    if (operationDialog && selectedIndex != null) {
        val selectedShape = shapes[selectedIndex!!]
        val tool = decimalValue(toolDiameter)
        val depth = decimalValue(cutDepth)
        val step = decimalValue(stepDown)
        val feed = decimalValue(feedRate)
        val rpm = spindleRpm.toIntOrNull()
        val clearance = decimalValue(safeZ)
        val valid = tool.isPositive() && depth.isPositive() && step.isPositive() &&
            feed.isPositive() && rpm != null && rpm > 0 && clearance.isPositive() &&
            (selectedShape !is DrawingShape.Line || cutSide == CutSide.CENTER)

        AlertDialog(
            onDismissRequest = { operationDialog = false },
            title = { Text("Takım yolu ayarları") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (selectedShape !is DrawingShape.Line) {
                        Text("Kesim tarafı")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CutSide.entries.forEach { side ->
                                FilterChip(
                                    selected = cutSide == side,
                                    onClick = { cutSide = side },
                                    label = { Text(side.title) },
                                )
                            }
                        }
                    } else {
                        Text("Açık çizgi merkezinden kesilir.")
                    }
                    NumberField("Takım çapı (mm)", toolDiameter, { toolDiameter = it })
                    NumberField("Kesim derinliği (mm)", cutDepth, { cutDepth = it })
                    NumberField("Paso derinliği (mm)", stepDown, { stepDown = it })
                    NumberField("İlerleme (mm/dak)", feedRate, { feedRate = it })
                    NumberField("Devir (RPM)", spindleRpm, { spindleRpm = it }, decimal = false)
                    NumberField("Güvenli Z (mm)", safeZ, { safeZ = it })
                    Text(
                        "G-code genel 3 eksen biçimindedir. Tek dosyada aynı çaplı takım kullanın.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = valid,
                    onClick = {
                        val index = selectedIndex ?: return@TextButton
                        val settings = CutSettings(
                            toolDiameterMm = requireNotNull(tool),
                            depthMm = requireNotNull(depth),
                            stepDownMm = requireNotNull(step),
                            feedRateMmMin = requireNotNull(feed),
                            spindleRpm = requireNotNull(rpm),
                            safeZMm = requireNotNull(clearance),
                            side = cutSide,
                        )
                        runCatching { GCodeExporter.export(listOf(shapes[index]), listOf(settings)) }
                            .onSuccess {
                                operations[index] = settings
                                operationDialog = false
                                notice = "Takım yolu ayarlandı."
                            }
                            .onFailure { error ->
                                notice = error.message ?: "Takım yolu ayarlarını kontrol edin."
                            }
                    },
                ) {
                    Text("Uygula")
                }
            },
            dismissButton = {
                TextButton(onClick = { operationDialog = false }) {
                    Text("Vazgeç")
                }
            },
        )
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    decimal: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
        ),
        singleLine = true,
    )
}

private fun decimalValue(value: String): Double? = value.replace(',', '.').toDoubleOrNull()

private fun Double?.isPositive(): Boolean {
    val number = this ?: return false
    return number.isFinite() && number > 0.0
}

private fun findShapeAt(point: PointMm, shapes: List<DrawingShape>): Int? {
    val tolerance = 8.0
    return shapes.indices.reversed().firstOrNull { index ->
        when (val shape = shapes[index]) {
            is DrawingShape.Line -> distanceToSegment(point, shape.start, shape.end) <= tolerance
            is DrawingShape.Rectangle -> {
                point.x >= minOf(shape.first.x, shape.second.x) - tolerance &&
                    point.x <= maxOf(shape.first.x, shape.second.x) + tolerance &&
                    point.y >= minOf(shape.first.y, shape.second.y) - tolerance &&
                    point.y <= maxOf(shape.first.y, shape.second.y) + tolerance
            }
            is DrawingShape.Circle ->
                kotlin.math.abs(
                    hypot(point.x - shape.center.x, point.y - shape.center.y) - shape.radiusMm,
                ) <= tolerance
        }
    }
}

private fun distanceToSegment(point: PointMm, start: PointMm, end: PointMm): Double {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val lengthSquared = dx * dx + dy * dy
    if (lengthSquared == 0.0) return hypot(point.x - start.x, point.y - start.y)
    val projection = (((point.x - start.x) * dx + (point.y - start.y) * dy) / lengthSquared)
        .coerceIn(0.0, 1.0)
    val closest = PointMm(start.x + projection * dx, start.y + projection * dy)
    return hypot(point.x - closest.x, point.y - closest.y)
}

private fun toMillimetres(point: Offset, width: Float, height: Float): PointMm {
    val scale = 0.8
    return PointMm(
        x = round((point.x - width / 2.0) / scale),
        y = round((height / 2.0 - point.y) / scale),
    )
}

private fun DrawingShape.isLargeEnough(): Boolean = when (this) {
    is DrawingShape.Line -> hypot(end.x - start.x, end.y - start.y) >= 1.0
    is DrawingShape.Rectangle -> {
        kotlin.math.abs(first.x - second.x) >= 1.0 && kotlin.math.abs(first.y - second.y) >= 1.0
    }
    is DrawingShape.Circle -> radiusMm >= 1.0
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawShape(
    shape: DrawingShape,
    origin: Offset,
    scale: Float,
    color: Color,
) {
    fun screen(point: PointMm) = Offset(
        x = origin.x + point.x.toFloat() * scale,
        y = origin.y - point.y.toFloat() * scale,
    )

    when (shape) {
        is DrawingShape.Line -> drawLine(color, screen(shape.start), screen(shape.end), strokeWidth = 2f)
        is DrawingShape.Rectangle -> {
            val first = screen(shape.first)
            val second = screen(shape.second)
            drawRect(
                color = color,
                topLeft = Offset(minOf(first.x, second.x), minOf(first.y, second.y)),
                size = androidx.compose.ui.geometry.Size(
                    kotlin.math.abs(second.x - first.x),
                    kotlin.math.abs(second.y - first.y),
                ),
                style = Stroke(width = 2f),
            )
        }
        is DrawingShape.Circle -> {
            drawCircle(
                color = color,
                radius = shape.radiusMm.toFloat() * scale,
                center = screen(shape.center),
                style = Stroke(width = 2f),
            )
        }
    }
}
