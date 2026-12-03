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
import com.example.kasiroffline.data.PurchaseWithItems
import com.example.kasiroffline.data.TransactionItemEntity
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
    MM_50("50mm / 58mm", 32, 384),
    MM_80("80mm", 48, 576)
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

data class NotaDraft(
    val storeName: String,
    val ownerName: String,
    val ownerPhone: String,
    val storeAddress: String,
    val receiptTitle: String,
    val invoiceNumber: String,
    val dateStr: String,
    val partyLabel: String,
    val customerName: String,
    val paymentMethod: String,
    val paymentLabel: String,
    val items: List<TransactionItemEntity>,
    val totalAmount: Long,
    val isTunai: Boolean,
    val paidAmount: Long,
    val changeAmount: Long,
    val remainingAmount: Long,
    val paidCaption: String = "Bayar Sebagian",
    val debtCaption: String = "Sisa Tagihan",
    val extraNote: String = "",
    val showParaf: Boolean = true,
    val parafLabel: String = "Paraf Penerima:",
    val footerText: String = "Terima Kasih"
)

private data class NotaTableRow(val qty: String, val name: String, val harga: String, val jumlah: String)

object ThermalPrinterHelper {
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun hasBluetoothPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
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
        return NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).format(amount)
    }

    fun createNotaDraft(txWithItems: TransactionWithItems, settings: StoreSettings): NotaDraft {
        val tx = txWithItems.transaction
        val dateStr = SimpleDateFormat("dd/MM/yy HH:mm", Locale.forLanguageTag("id-ID")).format(Date(tx.createdAt))
        val metode = when (tx.paymentMethod) {
            "TUNAI" -> "TUNAI"
            "BAYAR_SEBAGIAN" -> "BAYAR SEBAGIAN"
            else -> "BAYAR NANTI"
        }
        val status = if (tx.status == "LUNAS") "LUNAS" else "BELUM LUNAS"
        val remaining = (tx.totalAmount - tx.paidAmount).coerceAtLeast(0L)
        val paidCap = when {
            tx.paymentMethod == "BAYAR_SEBAGIAN" -> "Bayar Sebagian"
            tx.paidAmount > 0L -> "Sudah Dibayar"
            else -> "Bayar (DP)"
        }
        return NotaDraft(
            storeName = settings.storeName, ownerName = settings.ownerName, ownerPhone = settings.ownerPhone,
            storeAddress = settings.storeAddress, receiptTitle = settings.receiptTitle, invoiceNumber = tx.invoiceNumber,
            dateStr = dateStr, partyLabel = "Penerima", customerName = tx.customerName,
            paymentMethod = tx.paymentMethod, paymentLabel = "$metode ($status)", items = txWithItems.items,
            totalAmount = tx.totalAmount, isTunai = tx.paymentMethod == "TUNAI", paidAmount = tx.paidAmount,
            changeAmount = tx.changeAmount, remainingAmount = remaining, paidCaption = paidCap,
            debtCaption = "Sisa Tagihan", extraNote = "", showParaf = settings.showParaf,
            parafLabel = settings.parafLabel, footerText = settings.footerText
        )
    }

    fun createPurchaseNotaDraft(purchaseWithItems: PurchaseWithItems, settings: StoreSettings): NotaDraft {
        val p = purchaseWithItems.purchase
        val dateStr = SimpleDateFormat("dd/MM/yy HH:mm", Locale.forLanguageTag("id-ID")).format(Date(p.createdAt))
        val metode = when (p.paymentMethod) {
            "TUNAI" -> "TUNAI"
            "BAYAR_SEBAGIAN" -> "BAYAR SEBAGIAN"
            else -> "BAYAR NANTI"
        }
        val status = if (p.status == "LUNAS") "LUNAS" else "BELUM LUNAS"
        val remaining = (p.totalAmount - p.paidAmount).coerceAtLeast(0L)
        val mappedItems = purchaseWithItems.items.map {
            TransactionItemEntity(
                id = it.id, transactionId = it.purchaseId, productId = it.productId,
                productName = it.productName, qty = it.qty, priceAtSale = it.priceAtPurchase, subtotal = it.subtotal
            )
        }
        val paidCap = if (p.paymentMethod == "BAYAR_SEBAGIAN") "Bayar Sebagian" else "Uang Keluar"
        return NotaDraft(
            storeName = settings.storeName, ownerName = settings.ownerName, ownerPhone = settings.ownerPhone,
            storeAddress = settings.storeAddress, receiptTitle = "NOTA PEMBELIAN", invoiceNumber = p.invoiceNumber,
            dateStr = dateStr, partyLabel = "Pemasok", customerName = p.supplierName,
            paymentMethod = p.paymentMethod, paymentLabel = "$metode ($status)", items = mappedItems,
            totalAmount = p.totalAmount, isTunai = p.paymentMethod == "TUNAI", paidAmount = p.paidAmount,
            changeAmount = p.changeAmount, remainingAmount = remaining, paidCaption = paidCap,
            debtCaption = "Sisa Utang", extraNote = "", showParaf = settings.showParaf,
            parafLabel = settings.parafLabel, footerText = settings.footerText
        )
    }

    private fun wrapTextByPixel(text: String, paint: Paint, maxWidth: Float): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var current = ""
        for (word in clean.split(Regex("\\s+"))) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) { lines.add(current); current = "" }
                if (paint.measureText(word) <= maxWidth) {
                    current = word
                } else {
                    var rem = word
                    while (rem.isNotEmpty()) {
                        val count = paint.breakText(rem, true, maxWidth, null).coerceAtLeast(1)
                        lines.add(rem.substring(0, count))
                        rem = rem.substring(count)
                    }
                }
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }

    private fun drawTextFit(canvas: Canvas, text: String, x: Float, baselineY: Float, maxWidth: Float, basePaint: Paint, align: Paint.Align) {
        if (text.isEmpty()) return
        val p = Paint(basePaint).apply { textAlign = align }
        val w = p.measureText(text)
        if (w > maxWidth && maxWidth > 10f) p.textSize = basePaint.textSize * (maxWidth / w)
        canvas.drawText(text, x, baselineY, p)
    }

    private fun baselineCentered(rowTop: Float, rowHeight: Float, paint: Paint): Float {
        val fm = paint.fontMetrics
        return rowTop + (rowHeight - (fm.descent - fm.ascent)) / 2f - fm.ascent
    }

    fun renderNotaBitmap(draft: NotaDraft, paperSize: ThermalPaperSize): Bitmap {
        val bmpWidth = paperSize.pixelWidth
        val is50 = paperSize == ThermalPaperSize.MM_50
        val leftX = if (is50) 4f else 8f
        val rightX = bmpWidth - leftX
        val usableW = rightX - leftX

        val storePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (is50) 28f else 34f
        }
        val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK; typeface = Typeface.DEFAULT; textSize = if (is50) 20f else 24f
        }
        val infoBoldPaint = Paint(infoPaint).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (is50) 17f else 20f
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK; typeface = Typeface.DEFAULT; textSize = if (is50) 21f else 24f
        }
        val totalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.BLACK; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (is50) 22f else 26f
        }
        val linePaint = Paint().apply { color = AndroidColor.BLACK; strokeWidth = 2f; isAntiAlias = false }

        val col1W = if (is50) 44f else 98f
        val col2W = if (is50) 152f else 222f
        val col3W = if (is50) 86f else 115f
        val col4W = usableW - col1W - col2W - col3W
        val x1 = leftX + col1W; val x2 = x1 + col2W; val x3 = x2 + col3W

        val rows = mutableListOf<NotaTableRow>()
        val cellPad = 5f
        draft.items.forEach { item ->
            val wrapped = wrapTextByPixel(item.productName, cellPaint, col2W - cellPad * 2f).ifEmpty { listOf("-") }
            wrapped.forEachIndexed { idx, nameLine ->
                if (idx == 0) rows.add(NotaTableRow(item.qty.toString(), nameLine, formatMoney(item.priceAtSale), formatMoney(item.subtotal)))
                else rows.add(NotaTableRow("", nameLine, "", ""))
            }
        }
        while (rows.size < 10) rows.add(NotaTableRow("", "", "", ""))

        val addrLines = if (draft.storeAddress.isNotBlank()) wrapTextByPixel("Alamat: ${draft.storeAddress}", infoPaint, usableW) else listOf("Alamat: -")
        val extraLines = if (draft.extraNote.isNotBlank()) wrapTextByPixel("Ket: ${draft.extraNote}", infoPaint, usableW) else emptyList()

        val storeRowH = if (is50) 36f else 42f
        val infoRowH = if (is50) 27f else 32f
        val tblHeaderH = if (is50) 30f else 34f
        val tblRowH = if (is50) 32f else 36f
        val totalRowH = if (is50) 34f else 38f

        var h = 14f + storeRowH + (if (draft.ownerName.isNotBlank()) infoRowH else 0f) + infoRowH +
            (addrLines.size * infoRowH) + (if (draft.receiptTitle.isNotBlank()) infoRowH else 0f) +
            10f + (infoRowH * 4) + 8f + tblHeaderH + (rows.size * tblRowH) + totalRowH + 10f +
            (if (draft.isTunai) infoRowH else infoRowH * 2f) + (extraLines.size * infoRowH) + 10f +
            (if (draft.showParaf) infoRowH + 54f + infoRowH else if (draft.footerText.isNotBlank()) infoRowH else 0f) + 16f

        val bitmap = Bitmap.createBitmap(bmpWidth, h.toInt().coerceAtLeast(120), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(AndroidColor.WHITE)
        var y = 14f

        drawTextFit(canvas, draft.storeName.ifBlank { "TOKO" }.uppercase(), bmpWidth / 2f, baselineCentered(y, storeRowH, storePaint), usableW, storePaint, Paint.Align.CENTER)
        y += storeRowH
        if (draft.ownerName.isNotBlank()) {
            drawTextFit(canvas, "Owner: ${draft.ownerName}", bmpWidth / 2f, baselineCentered(y, infoRowH, infoPaint), usableW, infoPaint, Paint.Align.CENTER)
            y += infoRowH
        }
        drawTextFit(canvas, "HP: ${draft.ownerPhone.ifBlank { "-" }}", bmpWidth / 2f, baselineCentered(y, infoRowH, infoPaint), usableW, infoPaint, Paint.Align.CENTER)
        y += infoRowH
        addrLines.forEach { line ->
            drawTextFit(canvas, line, bmpWidth / 2f, baselineCentered(y, infoRowH, infoPaint), usableW, infoPaint, Paint.Align.CENTER)
            y += infoRowH
        }
        if (draft.receiptTitle.isNotBlank()) {
            drawTextFit(canvas, draft.receiptTitle, bmpWidth / 2f, baselineCentered(y, infoRowH, infoBoldPaint), usableW, infoBoldPaint, Paint.Align.CENTER)
            y += infoRowH
        }

        canvas.drawLine(leftX, y + 4f, rightX, y + 4f, linePaint)
        y += 10f

        val infoPairs = listOf("NOTA NO." to draft.invoiceNumber, "Tanggal" to draft.dateStr, draft.partyLabel to draft.customerName, "Metode" to draft.paymentLabel)
        val labelW = infoBoldPaint.measureText("Penerima : ")
        infoPairs.forEach { (lbl, valStr) ->
            val base = baselineCentered(y, infoRowH, infoPaint)
            canvas.drawText("$lbl :", leftX, base, infoBoldPaint)
            drawTextFit(canvas, valStr, leftX + labelW, base, usableW - labelW, infoPaint, Paint.Align.LEFT)
            y += infoRowH
        }
        y += 8f

        val tableTopY = y
        canvas.drawLine(leftX, y, rightX, y, linePaint)
        val hdrBase = baselineCentered(y, tblHeaderH, tableHeaderPaint)
        drawTextFit(canvas, if (is50) "BYK" else "BANYAKNYA", leftX + col1W / 2f, hdrBase, col1W - 4f, tableHeaderPaint, Paint.Align.CENTER)
        drawTextFit(canvas, if (is50) "NAMA BRG" else "NAMA BARANG", x1 + col2W / 2f, hdrBase, col2W - 4f, tableHeaderPaint, Paint.Align.CENTER)
        drawTextFit(canvas, "HARGA", x2 + col3W / 2f, hdrBase, col3W - 4f, tableHeaderPaint, Paint.Align.CENTER)
        drawTextFit(canvas, "JUMLAH", x3 + col4W / 2f, hdrBase, col4W - 4f, tableHeaderPaint, Paint.Align.CENTER)
        y += tblHeaderH
        canvas.drawLine(leftX, y, rightX, y, linePaint)

        rows.forEach { row ->
            val rBase = baselineCentered(y, tblRowH, cellPaint)
            if (row.qty.isNotEmpty()) drawTextFit(canvas, row.qty, leftX + col1W / 2f, rBase, col1W - 4f, cellPaint, Paint.Align.CENTER)
            if (row.name.isNotEmpty()) drawTextFit(canvas, row.name, x1 + cellPad, rBase, col2W - cellPad * 2f, cellPaint, Paint.Align.LEFT)
            if (row.harga.isNotEmpty()) drawTextFit(canvas, row.harga, x3 - cellPad, rBase, col3W - cellPad * 2f, cellPaint, Paint.Align.RIGHT)
            if (row.jumlah.isNotEmpty()) drawTextFit(canvas, row.jumlah, rightX - cellPad, rBase, col4W - cellPad * 2f, cellPaint, Paint.Align.RIGHT)
            y += tblRowH
            canvas.drawLine(leftX, y, rightX, y, linePaint)
        }

        val tableBottom10Y = y
        canvas.drawLine(x1, tableTopY, x1, tableBottom10Y, linePaint)
        canvas.drawLine(x2, tableTopY, x2, tableBottom10Y, linePaint)

        val totBase = baselineCentered(y, totalRowH, totalPaint)
        drawTextFit(canvas, "Jumlah Rp.", x3 - 8f, totBase, col2W + col3W - 12f, totalPaint, Paint.Align.RIGHT)
        drawTextFit(canvas, formatMoney(draft.totalAmount), rightX - cellPad, totBase, col4W - cellPad * 2f, totalPaint, Paint.Align.RIGHT)
        y += totalRowH
        canvas.drawLine(x3, tableTopY, x3, y, linePaint)
        canvas.drawLine(x3, y, rightX, y, linePaint)
        canvas.drawLine(x3, y + 4f, rightX, y + 4f, linePaint)
        y += 10f

        if (draft.isTunai) {
            val payBase = baselineCentered(y, infoRowH, infoPaint)
            drawTextFit(canvas, "Bayar: Rp ${formatMoney(draft.paidAmount)}", leftX, payBase, usableW * 0.48f, infoPaint, Paint.Align.LEFT)
            drawTextFit(canvas, "Kembali: Rp ${formatMoney(draft.changeAmount)}", rightX, payBase, usableW * 0.48f, infoPaint, Paint.Align.RIGHT)
            y += infoRowH
        } else {
            val pBase1 = baselineCentered(y, infoRowH, infoPaint)
            canvas.drawText(draft.paidCaption, leftX, pBase1, infoPaint)
            drawTextFit(canvas, "Rp ${formatMoney(draft.paidAmount)}", rightX, pBase1, usableW * 0.50f, infoBoldPaint, Paint.Align.RIGHT)
            y += infoRowH
            val pBase2 = baselineCentered(y, infoRowH, infoBoldPaint)
            canvas.drawText(draft.debtCaption, leftX, pBase2, infoBoldPaint)
            val remText = if (draft.remainingAmount == 0L) "Rp 0 (LUNAS)" else "Rp ${formatMoney(draft.remainingAmount)}"
            drawTextFit(canvas, remText, rightX, pBase2, usableW * 0.52f, infoBoldPaint, Paint.Align.RIGHT)
            y += infoRowH
        }

        extraLines.forEach { line ->
            drawTextFit(canvas, line, leftX, baselineCentered(y, infoRowH, infoPaint), usableW, infoPaint, Paint.Align.LEFT)
            y += infoRowH
        }
        y += 10f

        if (draft.showParaf) {
            val footBase = baselineCentered(y, infoRowH, infoPaint)
            drawTextFit(canvas, draft.parafLabel.ifBlank { "Paraf Penerima:" }, leftX, footBase, usableW * 0.55f, infoPaint, Paint.Align.LEFT)
            if (draft.footerText.isNotBlank()) {
                drawTextFit(canvas, draft.footerText, rightX, footBase, usableW * 0.42f, infoPaint, Paint.Align.RIGHT)
            }
            y += infoRowH + 54f
            canvas.drawText("(____________)", leftX, baselineCentered(y, infoRowH, infoPaint), infoPaint)
        } else if (draft.footerText.isNotBlank()) {
            drawTextFit(canvas, draft.footerText, bmpWidth / 2f, baselineCentered(y, infoRowH, infoPaint), usableW, infoPaint, Paint.Align.CENTER)
        }
        return bitmap
    }

    @SuppressLint("MissingPermission")
    suspend fun printNotaBitmap(context: Context, device: BluetoothDevice, draft: NotaDraft, paperSize: ThermalPaperSize): Result<String> = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermission(context)) return@withContext Result.failure(SecurityException("Izin Bluetooth belum diberikan."))
        return@withContext try {
            val bitmap = renderNotaBitmap(draft, paperSize)
            val width = bitmap.width
            val height = bitmap.height
            val widthBytes = width / 8
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()
            socket.use { connectedSocket ->
                val out = connectedSocket.outputStream
                out.write(byteArrayOf(0x1B, 0x40))
                out.flush()
                var startY = 0
                while (startY < height) {
                    val sliceH = minOf(128, height - startY)
                    val bos = ByteArrayOutputStream()
                    bos.write(0x1D); bos.write(0x76); bos.write(0x30); bos.write(0x00)
                    bos.write(widthBytes and 0xFF); bos.write((widthBytes shr 8) and 0xFF)
                    bos.write(sliceH and 0xFF); bos.write((sliceH shr 8) and 0xFF)
                    for (y in startY until (startY + sliceH)) {
                        for (byteX in 0 until widthBytes) {
                            var b = 0
                            for (bit in 0 until 8) {
                                val pixel = pixels[y * width + byteX * 8 + bit]
                                val luma = (((pixel shr 16) and 0xFF) * 30 + ((pixel shr 8) and 0xFF) * 59 + (pixel and 0xFF) * 11) / 100
                                if (luma < 155) b = b or (1 shl (7 - bit))
                            }
                            bos.write(b)
                        }
                    }
                    val sliceData = bos.toByteArray()
                    var offset = 0
                    while (offset < sliceData.size) {
                        val len = minOf(1024, sliceData.size - offset)
                        out.write(sliceData, offset, len); out.flush(); offset += len; Thread.sleep(10)
                    }
                    Thread.sleep(35)
                    startY += sliceH
                }
                out.write(byteArrayOf(0x0A, 0x0A, 0x0A, 0x1D, 0x56, 0x42, 0x00))
                out.flush()
            }
            Result.success("Nota berhasil dicetak ke ${device.name ?: device.address}")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun printNotaPlainText(context: Context, device: BluetoothDevice, draft: NotaDraft, paperSize: ThermalPaperSize): Result<String> = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermission(context)) return@withContext Result.failure(SecurityException("Izin Bluetooth belum diberikan."))
        return@withContext try {
            val w = paperSize.charWidth
            val line = "-".repeat(w)
            val text = buildString {
                appendLine(draft.storeName.uppercase())
                if (draft.ownerName.isNotBlank()) appendLine("Owner: ${draft.ownerName}")
                appendLine("HP: ${draft.ownerPhone.ifBlank { "-" }}")
                appendLine("Alamat: ${draft.storeAddress.ifBlank { "-" }}")
                appendLine(line)
                appendLine("NOTA NO.: ${draft.invoiceNumber}")
                appendLine("Tanggal : ${draft.dateStr}")
                appendLine("${draft.partyLabel}: ${draft.customerName}")
                appendLine("Metode  : ${draft.paymentLabel}")
                appendLine(line)
                draft.items.forEach { item ->
                    appendLine(item.productName.take(w))
                    appendLine(" ${item.qty} x ${formatMoney(item.priceAtSale)} = ${formatMoney(item.subtotal)}")
                }
                appendLine(line)
                appendLine("Jumlah Rp. ${formatMoney(draft.totalAmount)}")
                if (draft.isTunai) {
                    appendLine("Bayar: Rp ${formatMoney(draft.paidAmount)} | Kembali: Rp ${formatMoney(draft.changeAmount)}")
                } else {
                    appendLine("${draft.paidCaption}: Rp ${formatMoney(draft.paidAmount)}")
                    appendLine("${draft.debtCaption}  : Rp ${formatMoney(draft.remainingAmount)}")
                }
                if (draft.extraNote.isNotBlank()) appendLine("Ket: ${draft.extraNote}")
                appendLine(line)
                if (draft.showParaf) {
                    appendLine(draft.parafLabel); appendLine(""); appendLine("(____________)")
                }
                if (draft.footerText.isNotBlank()) appendLine(draft.footerText)
            }
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()
            socket.use { connectedSocket ->
                val out = connectedSocket.outputStream
                val bos = ByteArrayOutputStream()
                bos.write(byteArrayOf(0x1B, 0x40, 0x1B, 0x61, 0x00))
                bos.write(text.toByteArray(Charsets.US_ASCII))
                bos.write(byteArrayOf(0x0A, 0x0A, 0x0A, 0x1D, 0x56, 0x42, 0x00))
                out.write(bos.toByteArray())
                out.flush()
            }
            Result.success("Nota teks berhasil dicetak ke ${device.name ?: device.address}")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
