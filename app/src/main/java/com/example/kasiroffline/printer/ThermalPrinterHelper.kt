package com.example.kasiroffline.printer

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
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

enum class ThermalPaperSize(val label: String, val charWidth: Int) {
    MM_50("50mm / 58mm (32 kar)", 32),
    MM_80("80mm (48 kar)", 48)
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
     * Menghasilkan Nota 10 baris tabel seperti nota fisik:
     * BANYAKNYA | NAMA BARANG | HARGA | JUMLAH
     * Total (Jumlah Rp.) di kanan bawah tabel, Paraf & Terima Kasih di kaki nota.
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

        // Lebar kolom (dengan 3 garis pemisah '|') agar pas 32 kar (50mm) atau 48 kar (80mm)
        val colQty = if (paperSize == ThermalPaperSize.MM_50) 4 else 9
        val colProd = if (paperSize == ThermalPaperSize.MM_50) 10 else 16
        val colHarga = if (paperSize == ThermalPaperSize.MM_50) 7 else 9
        val colJumlah = if (paperSize == ThermalPaperSize.MM_50) 8 else 11

        val hdrQty = if (paperSize == ThermalPaperSize.MM_50) "BYK" else "BANYAKNYA"
        val hdrProd = if (paperSize == ThermalPaperSize.MM_50) "NAMA BRG" else "NAMA BARANG"

        val rowDivider = "-".repeat(colQty) + "+" +
            "-".repeat(colProd) + "+" +
            "-".repeat(colHarga) + "+" +
            "-".repeat(colJumlah)

        val metodeLabel = if (tx.paymentMethod == "TUNAI") "TUNAI" else "BAYAR NANTI"
        val statusLabel = if (tx.status == "LUNAS") "LUNAS" else "BELUM LUNAS"

        return buildString {
            // --- KEPALA NOTA ---
            appendLine("=".repeat(w))
            appendLine(centerText(settings.storeName.ifBlank { "TOKO" }.uppercase(), w).trimEnd())
            if (settings.ownerName.isNotBlank()) {
                appendLine(centerText("Owner: ${settings.ownerName}", w).trimEnd())
            }
            appendLine(centerText("HP: ${settings.ownerPhone.ifBlank { "-" }}", w).trimEnd())
            appendLine(centerText("Alamat: ${settings.storeAddress.ifBlank { "-" }}", w).trimEnd())
            if (settings.receiptTitle.isNotBlank()) {
                appendLine(centerText(settings.receiptTitle, w).trimEnd())
            }
            appendLine("-".repeat(w))

            if (paperSize == ThermalPaperSize.MM_80) {
                appendLine(formatRow("NOTA NO. ${tx.invoiceNumber}", "Tgl: $dateStr", w))
            } else {
                appendLine("NOTA NO. ${tx.invoiceNumber}".take(w))
                appendLine("Tanggal : $dateStr".take(w))
            }
            appendLine("Penerima: ${tx.customerName}".take(w))
            appendLine("Metode  : $metodeLabel ($statusLabel)".take(w))
            appendLine("=".repeat(w))

            // --- HEADER TABEL ---
            appendLine(
                centerText(hdrQty, colQty) + "|" +
                    centerText(hdrProd, colProd) + "|" +
                    centerText("HARGA", colHarga) + "|" +
                    centerText("JUMLAH", colJumlah)
            )
            appendLine("=".repeat(w))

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
                        tableRows.add("$qtyCell|$prodCell|$hargaCell|$jumlahCell")
                    } else {
                        tableRows.add(
                            "${" ".repeat(colQty)}|$prodCell|${" ".repeat(colHarga)}|${" ".repeat(colJumlah)}"
                        )
                    }
                }
            }

            val emptyRow = "${" ".repeat(colQty)}|${" ".repeat(colProd)}|${" ".repeat(colHarga)}|${" ".repeat(colJumlah)}"
            while (tableRows.size < 10) {
                tableRows.add(emptyRow)
            }

            tableRows.forEach { row ->
                appendLine(row)
                appendLine(rowDivider)
            }

            // --- TOTAL PALING BAWAH SEBELAH KANAN TABEL ---
            val leftTotalWidth = colQty + 1 + colProd + 1 + colHarga
            appendLine(
                "Jumlah Rp.".padStart(leftTotalWidth, ' ') + "|" + fitNumber(tx.totalAmount, colJumlah)
            )
            appendLine(" ".repeat(leftTotalWidth + 1) + "=".repeat(colJumlah))

            if (tx.paymentMethod == "TUNAI") {
                appendLine(
                    formatRow(
                        "Bayar: ${formatMoney(tx.paidAmount)}",
                        "Kembali: ${formatMoney(tx.changeAmount)}",
                        w
                    )
                )
            }
            appendLine("-".repeat(w))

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
     * Mencetak teks nota langsung ke Printer Thermal Bluetooth.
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
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()

            socket.use { connectedSocket ->
                val out = connectedSocket.outputStream
                val bytes = buildEscPosFromText(receiptText)
                out.write(bytes)
                out.flush()
            }
            Result.success("Nota berhasil dicetak ke ${device.name ?: device.address}")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildEscPosFromText(receiptText: String): ByteArray {
        val bos = ByteArrayOutputStream()
        fun writeCmd(vararg b: Int) = b.forEach { bos.write(it) }
        fun writeLine(text: String) = bos.write((text + "\n").toByteArray(Charsets.US_ASCII))

        writeCmd(0x1B, 0x40) // Reset printer
        writeCmd(0x1B, 0x61, 0x00) // Rata kiri (layout tabel sudah rapi per spasi)

        val lines = receiptText.lines()
        lines.forEachIndexed { index, line ->
            if (index == 1) {
                writeCmd(0x1B, 0x45, 0x01) // Bold baris Nama Toko
                writeLine(line)
                writeCmd(0x1B, 0x45, 0x00)
            } else {
                writeLine(line)
            }
        }

        writeLine("")
        writeLine("")
        writeLine("")
        writeCmd(0x1D, 0x56, 0x42, 0x00) // Auto-cut jika printer mendukung

        return bos.toByteArray()
    }
}
