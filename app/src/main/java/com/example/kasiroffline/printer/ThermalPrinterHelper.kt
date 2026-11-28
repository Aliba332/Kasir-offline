package com.example.kasiroffline.printer

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.kasiroffline.data.TransactionWithItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ThermalPaperSize(val label: String, val charWidth: Int, val pixelWidth: Int) {
    MM_50("50mm / 58mm (32 kar)", 32, 384),
    MM_80("80mm (48 kar)", 48, 576)
}

data class StoreSettings(
    val storeName: String = "TOKO MAJU JAYA",
    val ownerName: String = "",
    val ownerPhone: String = "",
    val storeAddress: String = "",
    val receiptTitle: String = "NOTA PENJUALAN",
    val showParaf: Boolean = true,
    val parafLabel: String = "Paraf Penerima:",
    val footerText: String = "Terima Kasih"
)

object ThermalPrinterHelper {
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun hasBluetoothPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun getPairedPrinters(context: Context): List<BluetoothDevice> {
        if (!hasBluetoothPermission(context)) return emptyList()
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter = manager?.adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return adapter.bondedDevices?.toList().orEmpty()
    }

    fun formatMoney(amount: Long): String {
        val nf = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID"))
        return nf.format(amount)
    }

    private fun centerText(text: String, width: Int): String {
        val clean = text.trim()
        if (clean.length >= width) return clean.take(width)
        val leftPad = (width - clean.length) / 2
        val rightPad = width - clean.length - leftPad
        return " ".repeat(leftPad) + clean + " ".repeat(rightPad)
    }

    private fun formatRow(left: String, right: String, width: Int): String {
        val spaces = width - left.length - right.length
        return if (spaces >= 1) {
            left + " ".repeat(spaces) + right
        } else {
            val maxLeft = (width - right.length - 1).coerceAtLeast(1)
            left.take(maxLeft) + " " + right
        }
    }

    private fun wrapText(text: String, maxWidth: Int): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return listOf("")
        val result = mutableListOf<String>()
        var remaining = clean
        while (remaining.length > maxWidth) {
            val slice = remaining.take(maxWidth)
            val lastSpace = slice.lastIndexOf(' ')
            if (lastSpace > 0) {
                result.add(remaining.substring(0, lastSpace))
                remaining = remaining.substring(lastSpace + 1).trimStart()
            } else {
                result.add(slice)
                remaining = remaining.substring(maxWidth)
            }
        }
        if (remaining.isNotEmpty()) {
            result.add(remaining)
        }
        return result
    }

    private fun fitNumber(amount: Long, width: Int): String {
        val formatted = formatMoney(amount)
        val str = if (formatted.length <= width) formatted else amount.toString().takeLast(width)
        return str.padStart(width, ' ')
    }

    /**
     * Menghasilkan teks nota 10 baris dengan simbol garis sambung (─ │ ┬ ┴ ┼ ═).
     */
    fun buildReceiptPreview(
        txWithItems: TransactionWithItems,
        settings: StoreSettings,
        paperSize: ThermalPaperSize
    ): String {
        val w = paperSize.charWidth
        val tx = txWithItems.transaction
        val dateStr = SimpleDateFormat("dd/MM/yy HH:mm", Locale.forLanguageTag("id-ID"))
            .format(Date(tx.createdAt))

        val colQty = if (paperSize == ThermalPaperSize.MM_50) 4 else 9
        val colProd = if (paperSize == ThermalPaperSize.MM_50) 10 else 16
        val colHarga = if (paperSize == ThermalPaperSize.MM_50) 7 else 9
        val colJumlah = if (paperSize == ThermalPaperSize.MM_50) 8 else 11

        val hdrQty = if (paperSize == ThermalPaperSize.MM_50) "BYK" else "BANYAKNYA"
        val hdrProd = if (paperSize == ThermalPaperSize.MM_50) "NAMA BRG" else "NAMA BARANG"

        val topTableLine = "─".repeat(colQty) + "┬" +
            "─".repeat(colProd) + "┬" +
            "─".repeat(colHarga) + "┬" +
            "─".repeat(colJumlah)

        val rowDivider = "─".repeat(colQty) + "┼" +
            "─".repeat(colProd) + "┼" +
            "─".repeat(colHarga) + "┼" +
            "─".repeat(colJumlah)

        val bottomTableLine = "─".repeat(colQty) + "┴" +
            "─".repeat(colProd) + "┴" +
            "─".repeat(colHarga) + "┼" +
            "─".repeat(colJumlah)

        val metodeLabel = if (tx.paymentMethod == "TUNAI") "TUNAI" else "BAYAR NANTI"
        val statusLabel = if (tx.status == "LUNAS") "LUNAS" else "BELUM LUNAS"

        return buildString {
            // --- KEPALA NOTA ---
            appendLine("═".repeat(w))
            appendLine(centerText(settings.storeName.ifBlank { "TOKO" }.uppercase(), w).trimEnd())
            if (settings.ownerName.isNotBlank()) {
                appendLine(centerText("Owner: ${settings.ownerName}", w).trimEnd())
            }
            appendLine(centerText("HP: ${settings.ownerPhone.ifBlank { "-" }}", w).trimEnd())
            appendLine(centerText("Alamat: ${settings.storeAddress.ifBlank { "-" }}", w).trimEnd())
            if (settings.receiptTitle.isNotBlank()) {
                appendLine(centerText(settings.receiptTitle, w).trimEnd())
            }
            appendLine("─".repeat(w))

            if (paperSize == ThermalPaperSize.MM_80) {
                appendLine(formatRow("NOTA NO. ${tx.invoiceNumber}", "Tgl: $dateStr", w))
            } else {
                appendLine("NOTA NO. ${tx.invoiceNumber}".take(w))
                appendLine("Tanggal : $dateStr".take(w))
            }
            appendLine("Penerima: ${tx.customerName}".take(w))
            appendLine("Metode  : $metodeLabel ($statusLabel)".take(w))

            // --- HEADER TABEL ---
            appendLine(topTableLine)
            appendLine(
                centerText(hdrQty, colQty) + "│" +
                    centerText(hdrProd, colProd) + "│" +
                    centerText("HARGA", colHarga) + "│" +
                    centerText("JUMLAH", colJumlah)
            )
            appendLine(rowDivider)

            // --- ISI TABEL (MINIMAL 10 BARIS) ---
            val tableRows = mutableListOf<String>()
            txWithItems.items.forEach { item ->
                val nameLines = wrapText(item.productName, colProd)
                nameLines.forEachIndexed { idx, namePart ->
                    val prodCell = namePart.padEnd(colProd, ' ')
                    if (idx == 0) {
                        val qtyCell = centerText(item.qty.toString().take(colQty), colQty)
                        val hargaCell = fitNumber(item.priceAtSale, colHarga)
                        val jumlahCell = fitNumber(item.subtotal, colJumlah)
                        tableRows.add("$qtyCell│$prodCell│$hargaCell│$jumlahCell")
                    } else {
                        tableRows.add(
                            "${" ".repeat(colQty)}│$prodCell│${" ".repeat(colHarga)}│${" ".repeat(colJumlah)}"
                        )
                    }
                }
            }

            val emptyRow = "${" ".repeat(colQty)}│${" ".repeat(colProd)}│${" ".repeat(colHarga)}│${" ".repeat(colJumlah)}"
            while (tableRows.size < 10) {
                tableRows.add(emptyRow)
            }

            tableRows.forEachIndexed { idx, row ->
                appendLine(row)
                if (idx < tableRows.lastIndex) {
                    appendLine(rowDivider)
                } else {
                    appendLine(bottomTableLine)
                }
            }

            // --- TOTAL PALING BAWAH SEBELAH KANAN TABEL ---
            val leftTotalWidth = colQty + 1 + colProd + 1 + colHarga
            appendLine(
                "Jumlah Rp.".padStart(leftTotalWidth, ' ') + "│" + fitNumber(tx.totalAmount, colJumlah)
            )
            appendLine(" ".repeat(leftTotalWidth + 1) + "═".repeat(colJumlah))

            if (tx.paymentMethod == "TUNAI") {
                appendLine(
                    formatRow(
                        "Bayar: ${formatMoney(tx.paidAmount)}",
                        "Kembali: ${formatMoney(tx.changeAmount)}",
                        w
                    )
                )
            }
            appendLine("─".repeat(w))

            // --- KAKI NOTA: PARAF & TERIMA KASIH ---
            if (settings.showParaf) {
                val paraf = settings.parafLabel.ifBlank { "Paraf Penerima:" }
                val footer = settings.footerText
                if (footer.isNotBlank()) {
                    appendLine(formatRow(paraf, footer, w))
                } else {
                    appendLine(paraf)
                }
                appendLine("")
                appendLine("")
                appendLine("(____________)")
            } else if (settings.footerText.isNotBlank()) {
                appendLine(centerText(settings.footerText, w).trimEnd())
            }
        }.trimEnd()
    }

    /**
     * Merender teks nota menjadi Bitmap beresolusi printer thermal dengan garis tabel vektor
     * yang menyambung mulus tanpa putus-putus.
     */
    fun renderTextToNotaBitmap(receiptText: String, paperSize: ThermalPaperSize): Bitmap {
        val bmpWidth = paperSize.pixelWidth
        val marginX = if (paperSize == ThermalPaperSize.MM_50) 8f else 12f
        val usableW = bmpWidth - marginX * 2f
        val targetCharW = usableW / paperSize.charWidth

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK
            typeface = Typeface.MONOSPACE
            textSize = 19f
        }
        val measured = textPaint.measureText("M").coerceAtLeast(1f)
        textPaint.textSize = 19f * (targetCharW / measured)
        val charW = textPaint.measureText("M")

        val boldPaint = Paint(textPaint).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val linePaint = Paint().apply {
            color = AndroidColor.BLACK
            strokeWidth = 2f
            isAntiAlias = false
        }

        val rowHeight = 28f
        val paddingY = 16f
        val lines = receiptText.lines().ifEmpty { listOf("") }
        val bmpHeight = (paddingY * 2f + lines.size * rowHeight).toInt().coerceAtLeast(100)

        val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(AndroidColor.WHITE)

        val fm = textPaint.fontMetrics
        val baselineOffset = (rowHeight - (fm.descent - fm.ascent)) / 2f - fm.ascent

        lines.forEachIndexed { rowIndex, line ->
            val rowTop = paddingY + rowIndex * rowHeight
            val rowBottom = rowTop + rowHeight
            val cy = rowTop + rowHeight / 2f

            line.forEachIndexed { col, ch ->
                val xLeft = marginX + col * charW
                val xRight = xLeft + charW
                val xCenter = xLeft + charW / 2f

                when (ch) {
                    '─' -> canvas.drawLine(xLeft, cy, xRight, cy, linePaint)
                    '═' -> {
                        canvas.drawLine(xLeft, cy - 2.5f, xRight, cy - 2.5f, linePaint)
                        canvas.drawLine(xLeft, cy + 2.5f, xRight, cy + 2.5f, linePaint)
                    }
                    '│' -> canvas.drawLine(xCenter, rowTop, xCenter, rowBottom, linePaint)
                    '┬' -> {
                        canvas.drawLine(xLeft, cy, xRight, cy, linePaint)
                        canvas.drawLine(xCenter, cy, xCenter, rowBottom, linePaint)
                    }
                    '┴' -> {
                        canvas.drawLine(xLeft, cy, xRight, cy, linePaint)
                        canvas.drawLine(xCenter, rowTop, xCenter, cy, linePaint)
                    }
                    '┼' -> {
                        canvas.drawLine(xLeft, cy, xRight, cy, linePaint)
                        canvas.drawLine(xCenter, rowTop, xCenter, rowBottom, linePaint)
                    }
                    ' ' -> Unit
                    else -> {
                        val paintToUse = if (rowIndex == 1) boldPaint else textPaint
                        canvas.drawText(ch.toString(), xLeft, rowTop + baselineOffset, paintToUse)
                    }
                }
            }
        }

        return bitmap
    }

    /**
     * Mencetak Bitmap nota (garis menyambung mulus) via ESC/POS Raster Bit Image (GS v 0).
     */
    @SuppressLint("MissingPermission")
    suspend fun printReceiptBitmap(
        context: Context,
        device: BluetoothDevice,
        receiptText: String,
        paperSize: ThermalPaperSize
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermission(context)) {
            return@withContext Result.failure(SecurityException("Izin Bluetooth belum diberikan."))
        }

        return@withContext try {
            val bitmap = renderTextToNotaBitmap(receiptText, paperSize)
            val width = bitmap.width
            val height = bitmap.height
            val widthBytes = width / 8
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()

            socket.use { connectedSocket ->
                val out = connectedSocket.outputStream
                // ESC @ : Reset printer
                out.write(byteArrayOf(0x1B, 0x40))
                out.flush()

                // Cetak per potongan tinggi 128px agar buffer Bluetooth printer murah tidak meluap
                val sliceHeightMax = 128
                var startY = 0
                while (startY < height) {
                    val sliceH = minOf(sliceHeightMax, height - startY)
                    val bos = ByteArrayOutputStream()
                    // GS v 0 m=0 xL xH yL yH
                    bos.write(0x1D)
                    bos.write(0x76)
                    bos.write(0x30)
                    bos.write(0x00)
                    bos.write(widthBytes and 0xFF)
                    bos.write((widthBytes shr 8) and 0xFF)
                    bos.write(sliceH and 0xFF)
                    bos.write((sliceH shr 8) and 0xFF)

                    for (y in startY until (startY + sliceH)) {
                        for (byteX in 0 until widthBytes) {
                            var b = 0
                            for (bit in 0 until 8) {
                                val x = byteX * 8 + bit
                                val pixel = pixels[y * width + x]
                                val r = (pixel shr 16) and 0xFF
                                val g = (pixel shr 8) and 0xFF
                                val bl = pixel and 0xFF
                                val luma = (r * 30 + g * 59 + bl * 11) / 100
                                if (luma < 155) {
                                    b = b or (1 shl (7 - bit))
                                }
                            }
                            bos.write(b)
                        }
                    }

                    val sliceData = bos.toByteArray()
                    var offset = 0
                    val chunkSize = 1024
                    while (offset < sliceData.size) {
                        val len = minOf(chunkSize, sliceData.size - offset)
                        out.write(sliceData, offset, len)
                        out.flush()
                        offset += len
                        Thread.sleep(10)
                    }
                    Thread.sleep(35)
                    startY += sliceH
                }

                // Feed kertas & auto-cut
                out.write(byteArrayOf(0x0A, 0x0A, 0x0A, 0x1D, 0x56, 0x42, 0x00))
                out.flush()
            }
            Result.success("Nota garis sambung berhasil dicetak ke ${device.name ?: device.address}")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fallback mode teks biasa (mengubah simbol tabel menjadi ASCII standar).
     */
    @SuppressLint("MissingPermission")
    suspend fun printReceiptText(
        context: Context,
        device: BluetoothDevice,
        receiptText: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermission(context)) {
            return@withContext Result.failure(SecurityException("Izin Bluetooth belum diberikan."))
        }

        return@withContext try {
            val asciiText = receiptText
                .replace('─', '-')
                .replace('═', '=')
                .replace('│', '|')
                .replace('┬', '+')
                .replace('┴', '+')
                .replace('┼', '+')

            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()

            socket.use { connectedSocket ->
                val out = connectedSocket.outputStream
                val bos = ByteArrayOutputStream()
                fun writeCmd(vararg b: Int) = b.forEach { bos.write(it) }
                fun writeLine(text: String) = bos.write((text + "\n").toByteArray(Charsets.US_ASCII))

                writeCmd(0x1B, 0x40)
                writeCmd(0x1B, 0x61, 0x00)
                asciiText.lines().forEachIndexed { index, line ->
                    if (index == 1) {
                        writeCmd(0x1B, 0x45, 0x01)
                        writeLine(line)
                        writeCmd(0x1B, 0x45, 0x00)
                    } else {
                        writeLine(line)
                    }
                }
                writeLine("")
                writeLine("")
                writeLine("")
                writeCmd(0x1D, 0x56, 0x42, 0x00)

                out.write(bos.toByteArray())
                out.flush()
            }
            Result.success("Nota teks berhasil dicetak ke ${device.name ?: device.address}")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
