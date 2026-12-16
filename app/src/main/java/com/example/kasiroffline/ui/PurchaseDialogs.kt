package com.example.kasiroffline.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kasiroffline.data.ProductEntity
import com.example.kasiroffline.data.PurchaseWithItems
import com.example.kasiroffline.data.SupplierEntity

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PurchaseCheckoutDialog(
    cartItems: List<PurchaseCartItem>,
    total: Long,
    suppliers: List<SupplierEntity>,
    allPurchases: List<PurchaseWithItems>,
    onUpdateUnitPrice: (Long, Long) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (SupplierEntity?, PaymentMethod, Long, Boolean) -> Unit
) {
    var selectedMethod by remember { mutableStateOf(PaymentMethod.TUNAI) }
    var selectedSupplier by remember { mutableStateOf<SupplierEntity?>(null) }
    var mergeOldUnpaid by remember { mutableStateOf(true) }
    var showSupplierPicker by remember { mutableStateOf(false) }

    val oldUnpaid = remember(selectedSupplier, allPurchases) {
        val s = selectedSupplier ?: return@remember emptyList()
        allPurchases.filter { it.purchase.supplierId == s.id && it.purchase.status == "BELUM_LUNAS" }
    }
    val hasOldUnpaid = oldUnpaid.isNotEmpty()
    val useMerge = hasOldUnpaid && mergeOldUnpaid
    val oldTotalAll = remember(oldUnpaid, useMerge) { if (!useMerge) 0L else oldUnpaid.sumOf { it.purchase.totalAmount } }
    val oldPaidTotal = remember(oldUnpaid, useMerge) { if (!useMerge) 0L else oldUnpaid.sumOf { it.purchase.paidAmount.coerceAtMost(it.purchase.totalAmount) } }
    val combinedTotal = total + oldTotalAll
    val remainingDue = (combinedTotal - oldPaidTotal).coerceAtLeast(0L)

    var paidInput by remember(remainingDue, selectedMethod) {
        mutableStateOf(if (selectedMethod == PaymentMethod.TUNAI) remainingDue.toString() else "")
    }

    val paidLong = paidInput.toLongOrNull() ?: 0L
    val change = (paidLong - remainingDue).coerceAtLeast(0L)
    val remainingAfter = (remainingDue - paidLong).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Proses Pembelian Stok") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Rincian Harga Beli (bisa diubah):", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                cartItems.forEach { item ->
                    var priceTxt by remember(item.product.id) { mutableStateOf(item.unitPrice.toString()) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("${item.qty}x ${item.product.name}", modifier = Modifier.weight(1f), fontSize = 13.sp)
                        OutlinedTextField(
                            value = priceTxt,
                            onValueChange = { raw ->
                                val d = raw.filter { it.isDigit() }; priceTxt = d
                                onUpdateUnitPrice(item.product.id, d.toLongOrNull() ?: 0L)
                            },
                            label = { Text("Harga Beli") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true, modifier = Modifier.width(120.dp)
                        )
                    }
                }
                HorizontalDivider()

                OutlinedButton(onClick = { showSupplierPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Store, null); Spacer(Modifier.width(8.dp))
                    Text(selectedSupplier?.name ?: if (selectedMethod == PaymentMethod.TUNAI) "Pemasok Umum (Opsional)" else "Pilih Pemasok (Wajib)")
                }

                if (hasOldUnpaid) {
                    val oldRem = oldUnpaid.sumOf { (it.purchase.totalAmount - it.purchase.paidAmount).coerceAtLeast(0L) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                            .clickable { mergeOldUnpaid = !mergeOldUnpaid }.padding(6.dp)
                    ) {
                        Checkbox(checked = mergeOldUnpaid, onCheckedChange = { mergeOldUnpaid = it })
                        Text("Satukan ${oldUnpaid.size} nota pembelian lama belum lunas (Sisa ${rupiah(oldRem)}) ke nota baru", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Text("Pembelian Baru: ${rupiah(total)}", fontSize = 13.sp)
                if (useMerge) Text("Total Gabungan: ${rupiah(combinedTotal)} (Sudah bayar lama: ${rupiah(oldPaidTotal)})", fontSize = 12.sp, color = Color.Gray)
                Text("Total Tagihan: ${rupiah(remainingDue)}", fontWeight = FontWeight.Bold, fontSize = 17.sp)

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = selectedMethod == PaymentMethod.TUNAI, onClick = { selectedMethod = PaymentMethod.TUNAI; paidInput = remainingDue.toString() }, label = { Text("Tunai") })
                    FilterChip(selected = selectedMethod == PaymentMethod.BAYAR_SEBAGIAN, onClick = { selectedMethod = PaymentMethod.BAYAR_SEBAGIAN; if ((paidInput.toLongOrNull() ?: 0L) >= remainingDue) paidInput = "" }, label = { Text("Bayar Sebagian") })
                    FilterChip(selected = selectedMethod == PaymentMethod.BAYAR_NANTI, onClick = { selectedMethod = PaymentMethod.BAYAR_NANTI }, label = { Text("Bayar Nanti") })
                }

                when (selectedMethod) {
                    PaymentMethod.TUNAI -> {
                        OutlinedTextField(value = paidInput, onValueChange = { paidInput = it.filter { c -> c.isDigit() } }, label = { Text("Uang Keluar / Dibayar (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("Kembalian: ${rupiah(change)}", fontWeight = FontWeight.SemiBold)
                    }
                    PaymentMethod.BAYAR_SEBAGIAN -> {
                        OutlinedTextField(value = paidInput, onValueChange = { paidInput = it.filter { c -> c.isDigit() } }, label = { Text("Nominal Bayar Sebagian / DP (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("Sisa Utang: ${rupiah(remainingAfter)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                    }
                    PaymentMethod.BAYAR_NANTI -> Text("Dicatat sebagai Utang (BELUM LUNAS) ke pemasok terpilih.", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(selectedSupplier, selectedMethod, paidLong, useMerge) }) { Text("Simpan & Cetak") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )

    if (showSupplierPicker) {
        var supSearch by remember { mutableStateOf("") }
        val filteredSup = remember(suppliers, supSearch) { if (supSearch.isBlank()) suppliers else suppliers.filter { it.name.contains(supSearch, ignoreCase = true) } }
        AlertDialog(
            onDismissRequest = { showSupplierPicker = false },
            title = { Text("Pilih Pemasok") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = supSearch, onValueChange = { supSearch = it }, placeholder = { Text("Cari nama pemasok...") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (suppliers.isEmpty()) Text("Belum ada data pemasok. Tambahkan di tab Pemasok dulu.")
                    else if (filteredSup.isEmpty()) Text("Pemasok tidak ditemukan.", color = Color.Gray)
                    else LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        if (selectedMethod == PaymentMethod.TUNAI && supSearch.isBlank()) {
                            item { ListItem(headlineContent = { Text("Pemasok Umum") }, modifier = Modifier.clickable { selectedSupplier = null; showSupplierPicker = false }) }
                        }
                        items(filteredSup) { sup ->
                            ListItem(headlineContent = { Text(sup.name) }, supportingContent = { if (sup.phone.isNotBlank()) Text(sup.phone) }, modifier = Modifier.clickable { selectedSupplier = sup; showSupplierPicker = false })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSupplierPicker = false }) { Text("Tutup") } }
        )
    }
}

@Composable
fun ProductFormDialog(
    initial: ProductEntity?,
    onDismiss: () -> Unit,
    onSave: (String, Long, Long, Int, String, Int, Int, Boolean, Boolean, Boolean) -> Unit
) {
    val initialBuy = if (initial != null) { if (initial.buyPrice > 0L) initial.buyPrice else initial.price } else null
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var buyPrice by remember { mutableStateOf(initialBuy?.toString() ?: "") }
    var sellPrice by remember { mutableStateOf(initial?.price?.toString() ?: "") }
    var stock by remember { mutableStateOf(initial?.stock?.toString() ?: "0") }
    var unit by remember { mutableStateOf(initial?.unit ?: "pcs") }
    var pcsPerUnit by remember { mutableStateOf((initial?.pcsPerUnit ?: 1).toString()) }
    var loosePcs by remember { mutableStateOf((initial?.loosePcs ?: 0).toString()) }
    var recordAsPurchase by remember { mutableStateOf(false) }
    var syncUnpaidNotas by remember { mutableStateOf(true) }
    var syncPaidNotas by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Barang / Stok" else "Edit Barang & Harga Beli") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Barang") }, singleLine = true)
                OutlinedTextField(value = buyPrice, onValueChange = { buyPrice = it.filter { c -> c.isDigit() } }, label = { Text("Harga Beli (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(value = sellPrice, onValueChange = { sellPrice = it.filter { c -> c.isDigit() } }, label = { Text("Harga Jual (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = stock, onValueChange = { stock = it.filter { c -> c.isDigit() } }, label = { Text("Stok (${unit.ifBlank { "pcs" }})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Satuan (dus/pcs)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pcsPerUnit, onValueChange = { pcsPerUnit = it.filter { c -> c.isDigit() } }, label = { Text("Isi/Satuan (pcs)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = loosePcs, onValueChange = { loosePcs = it.filter { c -> c.isDigit() } }, label = { Text("Stok Ecer (pcs)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                }
                if (initial == null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { recordAsPurchase = !recordAsPurchase }) {
                        Checkbox(checked = recordAsPurchase, onCheckedChange = { recordAsPurchase = it })
                        Text("Catat ke Pembelian & Cetak Nota", fontSize = 13.sp)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { syncUnpaidNotas = !syncUnpaidNotas }) {
                        Checkbox(checked = syncUnpaidNotas, onCheckedChange = { syncUnpaidNotas = it })
                        Text("Update otomatis di nota pembelian belum lunas", fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { syncPaidNotas = !syncPaidNotas }) {
                        Checkbox(checked = syncPaidNotas, onCheckedChange = { syncPaidNotas = it })
                        Text("Update juga nota pembelian yang sudah lunas", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val bPrice = buyPrice.toLongOrNull() ?: 0L
                val sPrice = sellPrice.toLongOrNull() ?: bPrice
                val s = stock.toIntOrNull() ?: 0
                val per = (pcsPerUnit.toIntOrNull() ?: 1).coerceAtLeast(1)
                val loose = (loosePcs.toIntOrNull() ?: 0).coerceAtLeast(0)
                if (name.isNotBlank()) onSave(name, bPrice, sPrice, s, unit, per, loose, recordAsPurchase, syncUnpaidNotas, syncPaidNotas)
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
