package com.example.kasiroffline.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kasiroffline.data.TransactionWithItems
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryTab(
    viewModel: PosViewModel,
    onOpenPrintDialog: (TransactionWithItems) -> Unit,
    onMessage: (String) -> Unit
) {
    val transactions by viewModel.transactions.collectAsState()
    val products by viewModel.products.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var filterUnpaidOnly by remember { mutableStateOf(false) }
    var txToDelete by remember { mutableStateOf<TransactionWithItems?>(null) }
    var txToPay by remember { mutableStateOf<TransactionWithItems?>(null) }
    var txToReturn by remember { mutableStateOf<TransactionWithItems?>(null) }

    val displayed = remember(transactions, filterUnpaidOnly, searchQuery) {
        transactions.filter { txW ->
            val matchStatus = !filterUnpaidOnly || txW.transaction.status == "BELUM_LUNAS"
            val q = searchQuery.trim()
            val matchQuery = q.isBlank() ||
                txW.transaction.customerName.contains(q, ignoreCase = true) ||
                txW.transaction.invoiceNumber.contains(q, ignoreCase = true)
            matchStatus && matchQuery
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SalesSummaryCard(transactions = transactions)

        OutlinedTextField(
            value = searchQuery, onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            placeholder = { Text("Cari nama pelanggan / no. nota...") },
            leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true
        )

        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !filterUnpaidOnly, onClick = { filterUnpaidOnly = false }, label = { Text("Semua (${transactions.size})") })
            FilterChip(selected = filterUnpaidOnly, onClick = { filterUnpaidOnly = true }, label = { Text("Belum Lunas (${transactions.count { it.transaction.status == "BELUM_LUNAS" }})") })
        }

        if (displayed.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (transactions.isEmpty()) "Belum ada transaksi" else "Transaksi tidak ditemukan", color = Color.Gray)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(displayed, key = { it.transaction.id }) { txWithItems ->
                    val tx = txWithItems.transaction
                    val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID")).format(Date(tx.createdAt))
                    val isUnpaid = tx.status == "BELUM_LUNAS"
                    val remaining = (tx.totalAmount - tx.paidAmount).coerceAtLeast(0L)
                    val methodLabel = when (tx.paymentMethod) { "TUNAI" -> "Tunai"; "BAYAR_SEBAGIAN" -> "Bayar Sebagian"; else -> "Bayar Nanti" }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(tx.invoiceNumber, fontWeight = FontWeight.Bold)
                                Text(if (isUnpaid) "BELUM LUNAS" else "LUNAS", color = if (isUnpaid) Color.Red else Color(0xFF2E7D32), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Text("Penerima: ${tx.customerName}")
                            Text("Metode: $methodLabel")
                            Text(dateStr, fontSize = 12.sp, color = Color.Gray)
                            Spacer(Modifier.height(4.dp))
                            Text("Total: ${rupiah(tx.totalAmount)}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            if (tx.paymentMethod == "BAYAR_SEBAGIAN" || isUnpaid) {
                                Text("Sudah Dibayar: ${rupiah(tx.paidAmount)}", fontSize = 13.sp)
                                if (remaining > 0L) Text("Sisa Tagihan: ${rupiah(remaining)}", color = Color.Red, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                OutlinedButton(onClick = { onOpenPrintDialog(txWithItems) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                                    Icon(Icons.Default.Print, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Cetak", fontSize = 12.sp)
                                }
                                if (isUnpaid) {
                                    Button(onClick = { txToPay = txWithItems }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                                        Text("Bayar", fontSize = 12.sp)
                                    }
                                    FilledTonalButton(onClick = { txToReturn = txWithItems }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                                        Text("Tarik", fontSize = 12.sp)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { txToDelete = txWithItems },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Hapus", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    txToPay?.let { target ->
        PayHistoryDialog(
            txWithItems = target,
            onDismiss = { txToPay = null },
            onConfirmPay = { amount, selectedQtys ->
                viewModel.payInstallmentWithItems(target, amount, selectedQtys) { newPaidNota, msg ->
                    txToPay = null; onMessage(msg)
                    if (newPaidNota != null) onOpenPrintDialog(newPaidNota)
                }
            },
            onError = onMessage
        )
    }

    txToReturn?.let { target ->
        ReturnConsignmentDialog(
            txWithItems = target, products = products,
            onDismiss = { txToReturn = null },
            onConfirmReturn = { idx, qty, asPcs, perUnit ->
                viewModel.returnConsignmentItem(target, idx, qty, asPcs, perUnit) { msg ->
                    txToReturn = null; onMessage(msg)
                }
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
                    Text("Nota ${target.transaction.invoiceNumber} (${rupiah(target.transaction.totalAmount)}) akan dihapus permanen.")
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { restoreStock = !restoreStock }) {
                        Checkbox(checked = restoreStock, onCheckedChange = { restoreStock = it })
                        Text("Kembalikan stok barang (cocok untuk hapus percobaan)", fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteTransaction(target, restoreStock); txToDelete = null
                    onMessage(if (restoreStock) "Riwayat dihapus & stok dikembalikan" else "Riwayat berhasil dihapus")
                }, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { txToDelete = null }) { Text("Batal") } }
        )
    }
}

@Composable
fun PayHistoryDialog(
    txWithItems: TransactionWithItems,
    onDismiss: () -> Unit,
    onConfirmPay: (Long, Map<Int, Int>) -> Unit,
    onError: (String) -> Unit
) {
    val tx = txWithItems.transaction
    val remaining = (tx.totalAmount - tx.paidAmount).coerceAtLeast(0L)
    var payMode by remember(tx.id) { mutableIntStateOf(0) }
    var payInput by remember(tx.id) { mutableStateOf(remaining.toString()) }
    val selectedQtys = remember(tx.id) { mutableStateMapOf<Int, Int>() }

    fun syncFromItems() {
        payInput = txWithItems.items.mapIndexed { idx, item -> (selectedQtys[idx] ?: 0) * item.priceAtSale }.sum().toString()
    }

    val payLong = payInput.toLongOrNull() ?: 0L
    val newRem = (remaining - payLong).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bayar Tagihan Nota") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Nota: ${tx.invoiceNumber} (${tx.customerName})", fontWeight = FontWeight.Bold)
                Text("Total: ${rupiah(tx.totalAmount)} | Sudah Bayar: ${rupiah(tx.paidAmount)}", fontSize = 13.sp)
                Text("Sisa Tagihan: ${rupiah(remaining)}", color = Color.Red, fontWeight = FontWeight.Bold)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = payMode == 0, onClick = { payMode = 0; payInput = remaining.toString() }, label = { Text("Bayar Tunai") })
                    FilterChip(selected = payMode == 1, onClick = { payMode = 1; syncFromItems() }, label = { Text("Bayar Sebagian") })
                }

                if (payMode == 1) {
                    Text("Pilih Produk & Jumlah yang Dibayar:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    txWithItems.items.forEachIndexed { idx, item ->
                        val curQty = selectedQtys[idx] ?: 0
                        var qtyTxt by remember(idx, curQty) { mutableStateOf(if (curQty > 0) curQty.toString() else "0") }
                        Row(modifier = Modifier.fillMaxWidth().border(1.dp, Color.LightGray, RoundedCornerShape(8.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = curQty > 0, onCheckedChange = { c -> selectedQtys[idx] = if (c) item.qty else 0; syncFromItems() })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.productName + if (item.isPcs) " (pcs)" else "", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                Text("${rupiah(item.priceAtSale)} (Maks ${item.qty})", fontSize = 11.sp, color = Color.Gray)
                            }
                            if (curQty > 0) {
                                IconButton(onClick = { selectedQtys[idx] = (curQty - 1).coerceAtLeast(0); syncFromItems() }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.RemoveCircleOutline, null, modifier = Modifier.size(18.dp)) }
                                Box(modifier = Modifier.width(42.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                    BasicTextField(
                                        value = qtyTxt,
                                        onValueChange = { raw ->
                                            val d = raw.filter { it.isDigit() }; qtyTxt = d
                                            selectedQtys[idx] = d.toIntOrNull()?.coerceIn(0, item.qty) ?: 0
                                            syncFromItems()
                                        },
                                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        textStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                IconButton(onClick = { selectedQtys[idx] = (curQty + 1).coerceAtMost(item.qty); syncFromItems() }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.AddCircleOutline, null, modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = payInput, onValueChange = { payInput = it.filter { c -> c.isDigit() } },
                    label = { Text("Nominal Dibayar Sekarang (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Text(
                    if (payLong >= remaining && payLong > 0L) "Status setelah bayar: LUNAS" else "Sisa tagihan setelah bayar: ${rupiah(newRem)}",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                if (payLong <= 0L) onError("Masukkan atau pilih produk yang dibayar!")
                else if (payMode == 0 && payLong < remaining) onError("Nominal Bayar Tunai kurang dari sisa tagihan!")
                else onConfirmPay(payLong, if (payMode == 1) selectedQtys.toMap() else emptyMap())
            }) { Text("Simpan Bayar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
