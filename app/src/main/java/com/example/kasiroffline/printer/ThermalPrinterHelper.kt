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

object ThermalPrinterHelper {
    // UUID standar Bluetooth Serial Port Profile (SPP) untuk printer thermal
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
        val nf = NumberFormat.getNumberInstance(Locale("id", "ID"))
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
        if (text.length >= width) return text.take(width)
        val leftPad = (width - text.length) / 2
        return " ".repeat(leftPad) + text
    }

    /**
     * Menghasilkan teks struk siap tampil untuk Preview UI maupun dicetak.
     */
    fun buildReceiptPreview(
        txWithItems: TransactionWithItems,
        storeName: String,
        paperSize: ThermalPaperSize
    ): String {
        val w = paperSize.charWidth
        val tx = txWithItems.transaction
        val dateStr = SimpleDateFormat("dd/MM/yy HH:mm", Locale("id", "ID"))
            .format(Date(tx.createdAt))
        val line = "-".repeat(w)
        val doubleLine = "=".repeat(w)

        return buildString {
            appendLine(centerText(storeName.uppercase(), w))
            appendLine(centerText("STRUK PENJUALAN", w))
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
            appendLine(centerText("Terima Kasih", w))
        }
    }

    /**
     * Mengirim perintah ESC/POS langsung ke Printer Thermal Bluetooth.
     */
    @SuppressLint("MissingPermission")
    suspend fun printReceipt(
        context: Context,
        device: BluetoothDevice,
        txWithItems: TransactionWithItems,
        storeName: String,
        paperSize: ThermalPaperSize
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermission(context)) {
            return@withContext Result.failure(SecurityException("Izin Bluetooth belum diberikan."))
        }

        return@withContext try {
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()

            socket.use { connectedSocket ->
                val out = connectedSocket.outputStream
                val bytes = buildEscPosBytes(txWithItems, storeName, paperSize)
                out.write(bytes)
                out.flush()
            }
            Result.success("Struk berhasil dicetak ke ${device.name ?: device.address}")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildEscPosBytes(
        txWithItems: TransactionWithItems,
        storeName: String,
        paperSize: ThermalPaperSize
    ): ByteArray {
        val w = paperSize.charWidth
        val tx = txWithItems.transaction
        val dateStr = SimpleDateFormat("dd/MM/yy HH:mm", Locale("id", "ID"))
            .format(Date(tx.createdAt))
        val line = "-".repeat(w)
        val doubleLine = "=".repeat(w)

        val bos = ByteArrayOutputStream()

        fun writeCmd(vararg b: Int) = b.forEach { bos.write(it) }
        fun writeText(text: String) = bos.write((text + "\n").toByteArray(Charsets.US_ASCII))

        // ESC @ : Reset & Inisialisasi printer
        writeCmd(0x1B, 0x40)

        // Header (Center + Bold)
        writeCmd(0x1B, 0x61, 0x01) // Align Center
        writeCmd(0x1B, 0x45, 0x01) // Bold ON
        writeText(storeName.uppercase().take(w))
        writeCmd(0x1B, 0x45, 0x00) // Bold OFF
        writeText("STRUK PENJUALAN")

        // Body (Left Align)
        writeCmd(0x1B, 0x61, 0x00) // Align Left
        writeText(doubleLine)
        writeText(formatRow("No:", tx.invoiceNumber, w))
        writeText(formatRow("Tgl:", dateStr, w))
        writeText(formatRow("Plg:", tx.customerName, w))
        writeText(line)

        txWithItems.items.forEach { item ->
            writeText(item.productName.take(w))
            val left = " ${item.qty} x ${formatMoney(item.priceAtSale)}"
            val right = formatMoney(item.subtotal)
            writeText(formatRow(left, right, w))
        }

        writeText(line)
        writeCmd(0x1B, 0x45, 0x01) // Bold ON
        writeText(formatRow("TOTAL", "Rp ${formatMoney(tx.totalAmount)}", w))
        writeCmd(0x1B, 0x45, 0x00) // Bold OFF

        writeText(
            formatRow(
                "METODE",
                if (tx.paymentMethod == "TUNAI") "TUNAI" else "BAYAR NANTI",
                w
            )
        )
        if (tx.paymentMethod == "TUNAI") {
            writeText(formatRow("BAYAR", "Rp ${formatMoney(tx.paidAmount)}", w))
            writeText(formatRow("KEMBALI", "Rp ${formatMoney(tx.changeAmount)}", w))
        }
        val statusText = if (tx.status == "LUNAS") "LUNAS" else "BELUM LUNAS"
        writeText(formatRow("STATUS", statusText, w))
        writeText(doubleLine)

        // Footer
        writeCmd(0x1B, 0x61, 0x01) // Align Center
        writeText("Terima Kasih")
        writeText("")
        writeText("")
        writeText("")

        // Partial Cut (jika printer mendukung auto-cutter)
        writeCmd(0x1D, 0x56, 0x42, 0x00)

        return bos.toByteArray()
    }
}
