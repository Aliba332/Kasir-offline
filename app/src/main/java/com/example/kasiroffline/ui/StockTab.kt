package com.example.kasiroffline.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kasiroffline.data.ProductEntity
import com.example.kasiroffline.data.PurchaseWithItems
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PurchaseSummaryCard(purchases: List<PurchaseWithItems>) {
    val totalPembelian = remember(purchases) { purchases.sumOf { it.purchase.totalAmount } }
    val totalUangKeluar = remember(purchases) {
        purchases.sumOf { pw ->
            val p = pw.purchase
            if (p.status == "LUNAS") p.totalAmount else p.paidAmount.coerceAtMost(p.totalAmount)
        }
    }
    val totalUtang = remember(purchases) { (totalPembelian - totalUangKeluar).coerceAtLeast(0L) }

    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Total Pembelian", fontSize = 11.sp, color = Color.Gray, maxLines = 1)
                Text(rupiah(totalPembelian), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Total Utang", fontSize = 11.sp, color = Color.Gray, maxLines = 1)
                Text(rupiah(totalUtang), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Red, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Uang Keluar", fontSize = 11.sp, color = Color.Gray, maxLines = 1)
                Text(rupiah(totalUangKeluar), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StockTab(
    viewModel: PosViewModel,
    onMessage: (String) -> Unit,
    onOpenPrintPurchase: (PurchaseWithItems) -> Unit
) {
    val products by viewModel.products.collectAsState()
    val suppliers by viewModel.suppliers.collectAsState()
    val purchases by viewModel.purchases.collectAsState()
    val purchaseCart by viewModel.purchaseCart.collectAsState()
    val purchaseCartTotal by viewModel.purchaseCartTotal.collectAsState()

    var subMode by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showProductForm by remember { mutableStateOf(false) }
    var showPurchaseCheckout by remember { mutableStateOf(false) }
    var filterDebtOnly by remember { mutableStateOf(false) }
    var purchaseToPay by remember { mutableStateOf<PurchaseWithItems?>(null) }
    var splitPrintPair by remember { mutableStateOf<Pair<PurchaseWithItems, PurchaseWithItems>?>(null) }
    var purchaseToReturn by remember { mutableStateOf<PurchaseWithItems?>(null) }
    var purchaseToDelete by remember { mutableStateOf<PurchaseWithItems?>(null) }

    val filteredProducts = remember(products, searchQuery) {
        if (searchQuery.isBlank()) products else products.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }
    val displayedPurchases = remember(purchases, filterDebtOnly) {
        if (filterDebtOnly) purchases.filter { it.purchase.status == "BELUM_LUNAS" } else purchases
    }

    Scaffold(
        floatingActionButton = {
            if (subMode == 0) {
                FloatingActionButton(onClick = { editingProduct = null; showProductForm = true }) {
                    Icon(Icons.Default.AddShoppingCart, contentDescription = "Tambah Barang / Pembelian")
                }
            }
        },
        bottomBar = {
            if (subMode == 0 && purchaseCart.isNotEmpty()) {
                Surface(tonalElevation = 6.dp, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("${purchaseCart.sumOf { it.qty }} item akan dibeli", fontSize = 12.sp)
                            Text(rupiah(purchaseCartTotal), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { viewModel.clearPurchaseCart() }) { Text("Batal") }
                            Button(onClick = { showPurchaseCheckout = true }) { Text("Proses Beli") }
                        }
                    }
                }
            }
        }
    ) { scaffoldPadding ->
        Column(modifier = Modifier.padding(scaffoldPadding).fillMaxSize()) {
            if (subMode != 2) PurchaseSummaryCard(purchases = purchases)

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = subMode == 0, onClick = { subMode = 0 }, label = { Text("Beli & Stok") })
                FilterChip(selected = subMode == 1, onClick = { subMode = 1 }, label = { Text("Uang Keluar & Utang (${purchases.size})") })
                FilterChip(selected = subMode == 2, onClick = { subMode = 2 }, label = { Text("Rekonsiliasi") })
            }

            when (subMode) {
                0 -> {
                    OutlinedTextField(
                        value = searchQuery, onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        placeholder = { Text("Cari barang untuk dibeli / atur stok...") },
                        leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true
                    )

                    if (filteredProducts.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("Belum ada barang. Ketuk tombol + di kanan bawah.", color = Color.Gray)
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 84.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(filteredProducts, key = { it.id }) { item ->
                                val inBuyQty = purchaseCart.find { it.product.id == item.id }?.qty ?: 0
                                var qtyText by remember(item.id, inBuyQty) { mutableStateOf(if (inBuyQty > 0) inBuyQty.toString() else "") }
                                val shownBuyPrice = if (item.buyPrice > 0L) item.buyPrice else item.price
                                val stockTxt = buildString {
                                    append("${item.stock} ${item.unit}")
                                    if (item.loosePcs > 0) append(" + ${item.loosePcs} pcs")
                                    if (item.pcsPerUnit > 1) append(" (@${item.pcsPerUnit} pcs)")
                                }

                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(item.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                                Text("Beli: ${rupiah(shownBuyPrice)} | Jual: ${rupiah(item.price)} / ${item.unit}", fontSize = 12.sp)
                                                Text("Sisa Stok: $stockTxt", fontWeight = FontWeight.Medium)
                                            }
                                            IconButton(onClick = { editingProduct = item; showProductForm = true }) { Icon(Icons.Default.Edit, "Edit") }
                                            IconButton(onClick = { viewModel.deleteProduct(item) }) { Icon(Icons.Default.Delete, "Hapus", tint = Color.Red) }
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                            if (inBuyQty > 0) {
                                                IconButton(onClick = { viewModel.decrementPurchaseCart(item.id) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.RemoveCircleOutline, "Kurang") }
                                                Box(modifier = Modifier.width(56.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)).padding(vertical = 6.dp, horizontal = 4.dp), contentAlignment = Alignment.Center) {
                                                    BasicTextField(
                                                        value = qtyText,
                                                        onValueChange = { raw ->
                                                            val digits = raw.filter { it.isDigit() }
                                                            qtyText = digits
                                                            val num = digits.toIntOrNull()
                                                            if (num != null && num > 0) viewModel.setPurchaseCartQuantity(item, num)
                                                        },
                                                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                        textStyle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                                IconButton(onClick = { viewModel.addToPurchaseCart(item) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.AddCircleOutline, "Tambah") }
                                            } else {
                                                FilledTonalButton(onClick = { viewModel.addToPurchaseCart(item) }) { Text("+ Beli Stok") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !filterDebtOnly, onClick = { filterDebtOnly = false }, label = { Text("Semua (${purchases.size})") })
                        FilterChip(selected = filterDebtOnly, onClick = { filterDebtOnly = true }, label = { Text("Utang Belum Lunas (${purchases.count { it.purchase.status == "BELUM_LUNAS" }})") })
                    }

                    if (displayedPurchases.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Belum ada riwayat pembelian", color = Color.Gray) }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(displayedPurchases, key = { it.purchase.id }) { pw ->
                                val p = pw.purchase
                                val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID")).format(Date(p.createdAt))
                                val isUnpaid = p.status == "BELUM_LUNAS"
                                val rem = (p.totalAmount - p.paidAmount).coerceAtLeast(0L)
                                val methodLabel = when (p.paymentMethod) { "TUNAI" -> "Tunai"; "BAYAR_SEBAGIAN" -> "Bayar Sebagian"; else -> "Bayar Nanti" }

                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(p.invoiceNumber, fontWeight = FontWeight.Bold)
                                            Text(if (isUnpaid) "BELUM LUNAS" else "LUNAS", color = if (isUnpaid) Color.Red else Color(0xFF2E7D32), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                        Text("Pemasok: ${p.supplierName}")
                                        Text("Metode: $methodLabel")
                                        Text(dateStr, fontSize = 12.sp, color = Color.Gray)
                                        Spacer(Modifier.height(4.dp))
                                        Text("Total Beli: ${rupiah(p.totalAmount)}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                        Text("Uang Keluar: ${rupiah(p.paidAmount)}", fontSize = 13.sp, color = Color(0xFF2E7D32))
                                        if (rem > 0L) Text("Sisa Utang: ${rupiah(rem)}", fontSize = 13.sp, color = Color.Red, fontWeight = FontWeight.SemiBold)
                                        if (pw.installments.isNotEmpty()) {
                                            Spacer(Modifier.height(4.dp))
                                            pw.installments.sortedBy { it.createdAt }.forEach { inst ->
                                                Text("• ${inst.dateLabel} bayar ${inst.productName}: ${rupiah(inst.amount)}", fontSize = 11.sp, color = Color.Gray)
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            OutlinedButton(onClick = { onOpenPrintPurchase(pw) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                                                Icon(Icons.Default.Print, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Cetak", fontSize = 12.sp)
                                            }
                                            if (isUnpaid) Button(onClick = { purchaseToPay = pw }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { Text("Bayar", fontSize = 12.sp) }
                                            FilledTonalButton(onClick = { purchaseToReturn = pw }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { Text("Retur", fontSize = 12.sp) }
                                            OutlinedButton(onClick = { purchaseToDelete = pw }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                                                Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Hapus", fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> ReconcileSubTab(viewModel = viewModel, onMessage = onMessage)
            }
        }
    }

    if (showProductForm) {
        ProductFormDialog(
            initial = editingProduct,
            onDismiss = { showProductForm = false },
            onSave = { name, buyPrice, sellPrice, stock, unit, pcsPerUnit, loosePcs, recordAsPurchase, syncUnpaid, syncPaid ->
                val wasEdit = editingProduct != null
                viewModel.saveProductAndMaybeBuy(editingProduct?.id, name, buyPrice, sellPrice, stock, unit, pcsPerUnit, loosePcs, recordAsPurchase, syncUnpaid, syncPaid) { showPurchaseCheckout = true }
                showProductForm = false
                if (wasEdit && (syncUnpaid || syncPaid)) onMessage("Barang & harga beli di nota pembelian berhasil diperbarui!")
            }
        )
    }

    if (showPurchaseCheckout) {
        PurchaseCheckoutDialog(
            cartItems = purchaseCart, total = purchaseCartTotal, suppliers = suppliers, allPurchases = purchases,
            onUpdateUnitPrice = { pid, price -> viewModel.setPurchaseCartUnitPrice(pid, price) },
            onDismiss = { showPurchaseCheckout = false },
            onConfirm = { supplier, method, paidAmount, mergeOld ->
                viewModel.checkoutPurchase(supplier, method, paidAmount, mergeOld,
                    onSuccess = { saved -> showPurchaseCheckout = false; onMessage("Pembelian ${saved.purchase.invoiceNumber} disimpan & stok ditambah!"); onOpenPrintPurchase(saved) },
                    onError = onMessage
                )
            }
        )
    }

    purchaseToReturn?.let { pw ->
        ReturnPurchaseDialog(
            purchaseWithItems = pw,
            onDismiss = { purchaseToReturn = null },
            onConfirm = { idx, qty, notes ->
                viewModel.returnPurchaseItem(pw, idx, qty, notes) { msg -> purchaseToReturn = null; onMessage(msg) }
            }
        )
    }

    purchaseToPay?.let { targetPw ->
        PayPurchaseDialog(
            purchaseWithItems = targetPw,
            onDismiss = { purchaseToPay = null },
            onConfirm = { idx, isCash, qty, amount ->
                viewModel.payPurchaseProduct(
                    pw = targetPw, itemIndex = idx, isCashMode = isCash, payQty = qty, cicilAmount = amount,
                    onDone = { unpaidRes, paidRes, msg ->
                        purchaseToPay = null; onMessage(msg)
                        if (paidRes != null && unpaidRes != null) splitPrintPair = unpaidRes to paidRes
                        else if (paidRes != null) onOpenPrintPurchase(paidRes)
                        else if (unpaidRes != null) onOpenPrintPurchase(unpaidRes)
                    },
                    onError = onMessage
                )
            }
        )
    }

    splitPrintPair?.let { (unpaidNota, paidNota) ->
        AlertDialog(
            onDismissRequest = { splitPrintPair = null },
            title = { Text("Pembayaran Tersimpan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Produk yang sudah lunas dipisahkan ke Nota Pelunasan agar tidak muncul di nota sisa utang.")
                    Button(onClick = { splitPrintPair = null; onOpenPrintPurchase(paidNota) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cetak Nota Lunas (${paidNota.purchase.invoiceNumber})")
                    }
                    OutlinedButton(onClick = { splitPrintPair = null; onOpenPrintPurchase(unpaidNota) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cetak Nota Sisa (${unpaidNota.purchase.invoiceNumber})")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { splitPrintPair = null }) { Text("Tutup") } }
        )
    }

    purchaseToDelete?.let { target ->
        var revertStock by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { purchaseToDelete = null },
            title = { Text("Hapus Riwayat Pembelian?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nota ${target.purchase.invoiceNumber} (${rupiah(target.purchase.totalAmount)}) akan dihapus.")
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { revertStock = !revertStock }) {
                        Checkbox(checked = revertStock, onCheckedChange = { revertStock = it })
                        Text("Kurangi kembali stok barang yang dibeli", fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.deletePurchase(target, revertStock); purchaseToDelete = null; onMessage("Riwayat pembelian dihapus") }, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { purchaseToDelete = null }) { Text("Batal") } }
        )
    }
}
