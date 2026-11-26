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
    val receiptTitle: String = "STRUK PENJUALAN",
    val showParaf: Boolean = true,
    val parafLabel: String = "Paraf:",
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

    private fun formatRow(left: String, right: String, width: Int): String {
        val spaces = width - left.length - right.length
        return if (spaces >= 1) {
            left + " ".repeat(spaces) + right
        } else {
            val maxLeft = (width - right.length - 1).coerceAtLeast(1)
            left.take(maxLeft) + " " + right
        }
    }

    private fun centerText(text: String, width: Int): String {
        val clean = text.trim()
        if (clean.length >= width) return clean.take(width)
        val leftPad = (width - clean.length) / 2
        return " ".repeat(leftPad) + clean
    }

    /**
     * Menghasilkan teks struk siap tampil untuk Preview, Edit Manual, maupun Cetak.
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
        val line = "-".repeat(w)
        val doubleLine = "=".repeat(w)

        return buildString {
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
            appendLine(doubleLine)
            appendLine(formatRow("No:", tx.invoiceNumber, w))
            appendLine(formatRow("Tgl:", dateStr, w))
            appendLine(formatRow("Plg:", tx.customerName, w))
            appendLine(line)

            txWithItems.items.forEach { item ->
                appendLine(item.productName.take(w))
                val left = " ${item.qty} x ${formatMoney(item.priceAtSale)}"
                val right = formatMoney(item.subtotal)
                appendLine(formatRow(left, right, w))
            }

            appendLine(line)
            appendLine(formatRow("TOTAL", "Rp ${formatMoney(tx.totalAmount)}", w))
            appendLine(
                formatRow(
                    "METODE",
                    if (tx.paymentMethod == "TUNAI") "TUNAI" else "BAYAR NANTI",
                    w
                )
            )
            if (tx.paymentMethod == "TUNAI") {
                appendLine(formatRow("BAYAR", "Rp ${formatMoney(tx.paidAmount)}", w))
                appendLine(formatRow("KEMBALI", "Rp ${formatMoney(tx.changeAmount)}", w))
            }
            val statusText = if (tx.status == "LUNAS") "LUNAS" else "BELUM LUNAS"
            appendLine(formatRow("STATUS", statusText, w))
            appendLine(doubleLine)

            if (settings.showParaf) {
                appendLine(settings.parafLabel.ifBlank { "Paraf:" })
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
     * Mencetak teks struk (termasuk hasil edit manual) langsung ke Printer Thermal Bluetooth.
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
            Result.success("Struk berhasil dicetak ke ${device.name ?: device.address}")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildEscPosFromText(receiptText: String): ByteArray {
        val bos = ByteArrayOutputStream()
        fun writeCmd(vararg b: Int) = b.forEach { bos.write(it) }
        fun writeLine(text: String) = bos.write((text + "\n").toByteArray(Charsets.US_ASCII))

        // ESC @ : Reset & Inisialisasi printer
        writeCmd(0x1B, 0x40)
        // Rata kiri (karena spasi rata tengah & kanan sudah dihitung di teks)
        writeCmd(0x1B, 0x61, 0x00)

        val lines = receiptText.lines()
        lines.forEachIndexed { index, line ->
            if (index == 0) {
                writeCmd(0x1B, 0x45, 0x01) // Bold baris pertama (Nama Toko)
                writeLine(line)
                writeCmd(0x1B, 0x45, 0x00)
            } else {
                writeLine(line)
            }
        }

        // Beri jarak kertas sebelum potong
        writeLine("")
        writeLine("")
        writeLine("")

        // Partial Cut (jika printer mendukung auto-cutter)
        writeCmd(0x1D, 0x56, 0x42, 0x00)

        return bos.toByteArray()
    }
}
