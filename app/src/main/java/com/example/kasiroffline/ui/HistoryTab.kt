package com.example.kasiroffline.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kasiroffline.data.TransactionEntity
import com.example.kasiroffline.data.TransactionWithItems
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryTab(
    viewModel: PosViewModel,
    onOpenPrintDialog: (TransactionWithItems) -> Unit,
    onMessage: (String) -> Unit
) {
    val transactions by viewModel.transactions.collectAsState()
    var filterUnpaidOnly by remember { mutableStateOf(false) }
    var txToDelete by remember { mutableStateOf<TransactionWithItems?>(null) }
    var txToPay by remember { mutableStateOf<TransactionEntity?>(null) }

    val displayed = remember(transactions, filterUnpaidOnly) {
        if (filterUnpaidOnly) transactions.filter { it.transaction.status == "BELUM_LUNAS" }
        else transactions
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SalesSummaryCard(transactions = transactions)

        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !filterUnpaidOnly,
                onClick = { filterUnpaidOnly = false },
                label = { Text("Semua (${transactions.size})") }
            )
            FilterChip(
                selected = filterUnpaidOnly,
                onClick = { filterUnpaidOnly = true },
                label = {
                    val count = transactions.count { it.transaction.status == "BELUM_LUNAS" }
                    Text("Belum Lunas ($count)")
                }
            )
        }

        if (displayed.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Belum ada transaksi", color = Color.Gray)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(displayed, key = { it.transaction.id }) { txWithItems ->
                    val tx = txWithItems.transaction
                    val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
                        .format(Date(tx.createdAt))
                    val isUnpaid = tx.status == "BELUM_LUNAS"
                    val remaining = (tx.totalAmount - tx.paidAmount).coerceAtLeast(0L)
                    val methodLabel = when (tx.paymentMethod) {
                        "TUNAI" -> "Tunai"
                        "BAYAR_SEBAGIAN" -> "Bayar Sebagian"
                        else -> "Bayar Nanti"
                    }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(tx.invoiceNumber, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (isUnpaid) "BELUM LUNAS" else "LUNAS",
                                    color = if (isUnpaid) Color.Red else Color(0xFF2E7D32),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                            Text("Penerima: ${tx.customerName}")
                            Text("Metode: $methodLabel")
                            Text(dateStr, fontSize = 12.sp, color = Color.Gray)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Total: ${rupiah(tx.totalAmount)}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            if (tx.paymentMethod == "BAYAR_SEBAGIAN" || isUnpaid) {
                                Text("Sudah Dibayar: ${rupiah(tx.paidAmount)}", fontSize = 13.sp)
                                if (remaining > 0L) {
                                    Text(
                                        "Sisa Tagihan: ${rupiah(remaining)}",
                                        color = Color.Red,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(onClick = { onOpenPrintDialog(txWithItems) }) {
                                    Icon(Icons.Default.Print, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cetak")
                                }
                                if (isUnpaid) {
                                    Button(onClick = { txToPay = tx }) {
                                        Text("Bayar")
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                OutlinedButton(
                                    onClick = { txToDelete = txWithItems },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red)
                                ) {
                                    Icon(Icons.Default.Delete, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Hapus")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    txToPay?.let { targetTx ->
        val remaining = (targetTx.totalAmount - targetTx.paidAmount).coerceAtLeast(0L)
        var payInput by remember(targetTx.id) { mutableStateOf(remaining.toString()) }
        val payLong = payInput.toLongOrNull() ?: 0L

        AlertDialog(
            onDismissRequest = { txToPay = null },
            title = { Text("Bayar / Cicil Tagihan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nota: ${targetTx.invoiceNumber}", fontWeight = FontWeight.Bold)
                    Text("Penerima: ${targetTx.customerName}")
                    Text("Total Nota: ${rupiah(targetTx.totalAmount)}")
                    Text("Sudah Dibayar: ${rupiah(targetTx.paidAmount)}")
                    Text(
                        "Sisa Tagihan: ${rupiah(remaining)}",
                        color = Color.Red,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = payInput,
                        onValueChange = { payInput = it.filter { c -> c.isDigit() } },
                        label = { Text("Nominal Pembayaran Sekarang (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val newRem = (remaining - payLong).coerceAtLeast(0L)
                    Text(
                        if (payLong >= remaining && payLong > 0L) "Status setelah bayar: LUNAS"
                        else "Sisa setelah bayar: ${rupiah(newRem)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (payLong <= 0L) {
                            onMessage("Masukkan nominal pembayaran yang valid!")
                        } else {
                            viewModel.payInstallment(targetTx.id, payLong)
                            txToPay = null
                            onMessage(
                                if (payLong >= remaining) "Nota ${targetTx.invoiceNumber} sudah LUNAS!"
                                else "Pembayaran ${rupiah(payLong)} dicatat"
                            )
                        }
                    }
                ) { Text("Simpan Bayar") }
            },
            dismissButton = {
                TextButton(onClick = { txToPay = null }) { Text("Batal") }
            }
        )
    }

    txToDelete?.let { target ->
        var restoreStock by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { txToDelete = null },
            title = { Text("Hapus Riwayat Nota?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Nota ${target.transaction.invoiceNumber} (${rupiah(target.transaction.totalAmount)}) akan dihapus permanen."
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { restoreStock = !restoreStock }
                    ) {
                        Checkbox(
                            checked = restoreStock,
                            onCheckedChange = { restoreStock = it }
                        )
                        Text(
                            "Kembalikan stok barang (cocok untuk hapus percobaan)",
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTransaction(target, restoreStock)
                        txToDelete = null
                        onMessage(
                            if (restoreStock) "Riwayat dihapus & stok dikembalikan"
                            else "Riwayat berhasil dihapus"
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { txToDelete = null }) { Text("Batal") }
            }
        )
    }
}
