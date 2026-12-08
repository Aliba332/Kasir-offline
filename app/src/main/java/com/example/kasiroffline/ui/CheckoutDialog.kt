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
import com.example.kasiroffline.data.CustomerEntity
import com.example.kasiroffline.data.TransactionWithItems

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckoutDialog(
    cartItems: List<CartItem>,
    total: Long,
    customers: List<CustomerEntity>,
    allTransactions: List<TransactionWithItems>,
    viewModel: PosViewModel,
    onDismiss: () -> Unit,
    onConfirm: (CustomerEntity?, PaymentMethod, Long, Boolean, Map<Int, Int>) -> Unit
) {
    var selectedMethod by remember { mutableStateOf(PaymentMethod.TUNAI) }
    var selectedCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var mergeOldUnpaid by remember { mutableStateOf(true) }
    var showCustomerPicker by remember { mutableStateOf(false) }

    val oldUnpaid = remember(selectedCustomer, allTransactions) {
        val c = selectedCustomer ?: return@remember emptyList()
        allTransactions.filter { it.transaction.customerId == c.id && it.transaction.status == "BELUM_LUNAS" }
    }
    val hasOldUnpaid = oldUnpaid.isNotEmpty()
    val useMerge = hasOldUnpaid && mergeOldUnpaid

    val mergedItems = remember(cartItems, oldUnpaid, useMerge) {
        viewModel.buildMergedItems(cartItems, oldUnpaid, useMerge)
    }
    val oldPaidTotal = remember(oldUnpaid, useMerge) {
        if (!useMerge) 0L else oldUnpaid.sumOf { it.transaction.paidAmount.coerceAtMost(it.transaction.totalAmount) }
    }
    val combinedTotal = mergedItems.sumOf { it.subtotal }
    val remainingDue = (combinedTotal - oldPaidTotal).coerceAtLeast(0L)

    var paidInput by remember(remainingDue, selectedMethod) {
        mutableStateOf(if (selectedMethod == PaymentMethod.TUNAI) remainingDue.toString() else "0")
    }
    val selectedQtys = remember(mergedItems, selectedCustomer, useMerge) { mutableStateMapOf<Int, Int>() }

    fun syncPartialFromItems() {
        val sum = mergedItems.mapIndexed { idx, item -> (selectedQtys[idx] ?: 0) * item.priceAtSale }.sum()
        paidInput = sum.toString()
    }

    val paidLong = paidInput.toLongOrNull() ?: 0L
    val change = (paidLong - remainingDue).coerceAtLeast(0L)
    val remainingAfter = (remainingDue - paidLong).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pembayaran Penjualan") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { showCustomerPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Person, null); Spacer(Modifier.width(8.dp))
                    Text(selectedCustomer?.name ?: if (selectedMethod == PaymentMethod.TUNAI) "Pelanggan Umum (Opsional)" else "Pilih Penerima / Pelanggan (Wajib)")
                }

                if (hasOldUnpaid) {
                    val oldRem = oldUnpaid.sumOf { (it.transaction.totalAmount - it.transaction.paidAmount).coerceAtLeast(0L) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                            .clickable { mergeOldUnpaid = !mergeOldUnpaid }.padding(6.dp)
                    ) {
                        Checkbox(checked = mergeOldUnpaid, onCheckedChange = { mergeOldUnpaid = it })
                        Text("Satukan ${oldUnpaid.size} nota lama belum lunas (Sisa ${rupiah(oldRem)}) ke nota baru", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Text("Belanja Baru: ${rupiah(total)}", fontSize = 13.sp)
                if (useMerge) {
                    Text("Total Gabungan Nota: ${rupiah(combinedTotal)} (Sudah bayar lama: ${rupiah(oldPaidTotal)})", fontSize = 12.sp, color = Color.Gray)
                }
                Text("Total Tagihan: ${rupiah(remainingDue)}", fontWeight = FontWeight.Bold, fontSize = 17.sp)

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = selectedMethod == PaymentMethod.TUNAI, onClick = { selectedMethod = PaymentMethod.TUNAI; paidInput = remainingDue.toString() }, label = { Text("Tunai") })
                    FilterChip(selected = selectedMethod == PaymentMethod.BAYAR_SEBAGIAN, onClick = { selectedMethod = PaymentMethod.BAYAR_SEBAGIAN; syncPartialFromItems() }, label = { Text("Bayar Sebagian") })
                    FilterChip(selected = selectedMethod == PaymentMethod.BAYAR_NANTI, onClick = { selectedMethod = PaymentMethod.BAYAR_NANTI }, label = { Text("Bayar Nanti") })
                }

                when (selectedMethod) {
                    PaymentMethod.TUNAI -> {
                        OutlinedTextField(value = paidInput, onValueChange = { paidInput = it.filter { ch -> ch.isDigit() } }, label = { Text("Uang Diterima (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("Kembalian: ${rupiah(change)}", fontWeight = FontWeight.SemiBold)
                    }
                    PaymentMethod.BAYAR_SEBAGIAN -> {
                        Text("Pilih Produk & Jumlah yang Dibayar:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        mergedItems.forEachIndexed { idx, item ->
                            val curQty = selectedQtys[idx] ?: 0
                            var qtyTxt by remember(idx, curQty) { mutableStateOf(if (curQty > 0) curQty.toString() else "0") }
                            Row(modifier = Modifier.fillMaxWidth().border(1.dp, Color.LightGray, RoundedCornerShape(8.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = curQty > 0, onCheckedChange = { c -> selectedQtys[idx] = if (c) item.qty else 0; syncPartialFromItems() })
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.productName, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                    Text("${rupiah(item.priceAtSale)} (Maks ${item.qty})", fontSize = 11.sp, color = Color.Gray)
                                }
                                if (curQty > 0) {
                                    IconButton(onClick = { selectedQtys[idx] = (curQty - 1).coerceAtLeast(0); syncPartialFromItems() }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.RemoveCircleOutline, null, modifier = Modifier.size(18.dp)) }
                                    Box(modifier = Modifier.width(42.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                        BasicTextField(
                                            value = qtyTxt,
                                            onValueChange = { raw ->
                                                val d = raw.filter { it.isDigit() }; qtyTxt = d
                                                selectedQtys[idx] = d.toIntOrNull()?.coerceIn(0, item.qty) ?: 0
                                                syncPartialFromItems()
                                            },
                                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            textStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    IconButton(onClick = { selectedQtys[idx] = (curQty + 1).coerceAtMost(item.qty); syncPartialFromItems() }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.AddCircleOutline, null, modifier = Modifier.size(18.dp)) }
                                }
                            }
                        }
                        OutlinedTextField(value = paidInput, onValueChange = { paidInput = it.filter { ch -> ch.isDigit() } }, label = { Text("Nominal Bayar Sebagian (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("Sisa Tagihan: ${rupiah(remainingAfter)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                    }
                    PaymentMethod.BAYAR_NANTI -> Text("Dicatat sebagai Piutang (BELUM LUNAS) atas nama penerima terpilih.", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(selectedCustomer, selectedMethod, paidLong, useMerge, selectedQtys.toMap()) }) { Text("Simpan & Lanjut") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )

    if (showCustomerPicker) {
        var custSearch by remember { mutableStateOf("") }
        val filteredCust = remember(customers, custSearch) { if (custSearch.isBlank()) customers else customers.filter { it.name.contains(custSearch, ignoreCase = true) } }
        AlertDialog(
            onDismissRequest = { showCustomerPicker = false },
            title = { Text("Pilih Pelanggan / Penerima") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = custSearch, onValueChange = { custSearch = it }, placeholder = { Text("Cari nama pelanggan...") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (customers.isEmpty()) Text("Belum ada data pelanggan. Tambahkan di tab Pelanggan terlebih dahulu.")
                    else if (filteredCust.isEmpty()) Text("Pelanggan tidak ditemukan.", color = Color.Gray)
                    else LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        if (selectedMethod == PaymentMethod.TUNAI && custSearch.isBlank()) {
                            item { ListItem(headlineContent = { Text("Pelanggan Umum") }, modifier = Modifier.clickable { selectedCustomer = null; showCustomerPicker = false }) }
                        }
                        items(filteredCust) { cust ->
                            ListItem(headlineContent = { Text(cust.name) }, supportingContent = { if (cust.phone.isNotBlank()) Text(cust.phone) }, modifier = Modifier.clickable { selectedCustomer = cust; showCustomerPicker = false })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCustomerPicker = false }) { Text("Tutup") } }
        )
    }
}
