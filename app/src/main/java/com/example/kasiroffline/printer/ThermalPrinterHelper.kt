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
        return " ".repeat(leftPad) + clean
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
     * Menghasilkan format Nota dengan Tabel (Nama Produk | Qty | Harga | Jumlah),
     * Total di tabel paling bawah sebelah kanan, dan Paraf Penerima di kiri bawah.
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

        // Lebar kolom tabel agar pas tepat 32 char (50mm) atau 48 char (80mm)
        val colProd = if (paperSize == ThermalPaperSize.MM_50) 9 else 17
        val colQty = if (paperSize == ThermalPaperSize.MM_50) 3 else 4
        val colHarga = if (paperSize == ThermalPaperSize.MM_50) 7 else 10
        val colJumlah = if (paperSize == ThermalPaperSize.MM_50) 8 else 12

        val tableBorder = "+" +
            "-".repeat(colProd) + "+" +
            "-".repeat(colQty) + "+" +
            "-".repeat(colHarga) + "+" +
            "-".repeat(colJumlah) + "+"

        val fullBoxBorder = "+" + "-".repeat(w - 2) + "+"
        val headerTitleProd = if (paperSize == ThermalPaperSize.MM_50) "Produk" else "Nama Produk"

        return buildString {
            // Header Toko
            appendLine(centerText(settings.storeName.ifBlank { "TOKO" }.uppercase(), w))
            if (settings.ownerName.isNotBlank()) {
                appendLine(centerText("Owner: ${settings.ownerName}", w))
            }
            if (settings.ownerPhone.isNotBlank()) {
                appendLine(centerText("HP: ${settings.ownerPhone}", w))
            }
            if (settings.storeAddress.isNotBlank()) {
                appendLine(centerText(settings.storeAddress, w))
            }
            if (settings.receiptTitle.isNotBlank()) {
                appendLine(centerText(settings.receiptTitle, w))
            }
            appendLine("=".repeat(w))

            // Info Nota: Nomor, Tanggal, Penerima
            appendLine("No      : ${tx.invoiceNumber}".take(w))
            appendLine("Tanggal : $dateStr".take(w))
            appendLine("Penerima: ${tx.customerName}".take(w))

            // Header Tabel
            appendLine(tableBorder)
            appendLine(
                "|" + headerTitleProd.padEnd(colProd, ' ') +
                    "|" + "Qty".padStart(colQty, ' ') +
                    "|" + "Harga".padStart(colHarga, ' ') +
                    "|" + "Jumlah".padStart(colJumlah, ' ') + "|"
            )
            appendLine(tableBorder)

            // Isi Baris Tabel (Bisa banyak item, nama produk otomatis turun baris jika panjang)
            txWithItems.items.forEach { item ->
                val nameLines = wrapText(item.productName, colProd)
                nameLines.forEachIndexed { idx, namePart ->
                    val prodCell = namePart.padEnd(colProd, ' ')
                    if (idx == 0) {
                        val qtyCell = item.qty.toString().takeLast(colQty).padStart(colQty, ' ')
                        val hargaCell = fitNumber(item.priceAtSale, colHarga)
                        val jumlahCell = fitNumber(item.subtotal, colJumlah)
                        appendLine("|$prodCell|$qtyCell|$hargaCell|$jumlahCell|")
                    } else {
                        appendLine(
                            "|$prodCell|${" ".repeat(colQty)}|${" ".repeat(colHarga)}|${" ".repeat(colJumlah)}|"
                        )
                    }
                }
            }

            // Total di tabel paling bawah sebelah kanan
            appendLine(tableBorder)
            val totalStr = "TOTAL: Rp ${formatMoney(tx.totalAmount)}"
            appendLine("|" + totalStr.take(w - 2).padStart(w - 2, ' ') + "|")
            appendLine(fullBoxBorder)

            // Info Pembayaran
            val metodeLabel = if (tx.paymentMethod == "TUNAI") "TUNAI" else "BAYAR NANTI"
            val statusLabel = if (tx.status == "LUNAS") "LUNAS" else "BELUM LUNAS"
            appendLine("Metode  : $metodeLabel ($statusLabel)".take(w))
            if (tx.paymentMethod == "TUNAI") {
                appendLine("Bayar   : Rp ${formatMoney(tx.paidAmount)}".take(w))
                appendLine("Kembali : Rp ${formatMoney(tx.changeAmount)}".take(w))
            }
            appendLine("-".repeat(w))

            // Paraf Penerima di bawah sebelah kiri
            if (settings.showParaf) {
                appendLine(settings.parafLabel.ifBlank { "Paraf Penerima:" })
                appendLine("")
                appendLine("")
                appendLine("(____________)")
            }

            if (settings.footerText.isNotBlank()) {
                appendLine(centerText(settings.footerText, w))
            }
        }.trimEnd()
    }

    /**
     * Mencetak teks nota/struk langsung ke Printer Thermal Bluetooth.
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
            if (index == 0) {
                writeCmd(0x1B, 0x45, 0x01) // Bold nama toko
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
