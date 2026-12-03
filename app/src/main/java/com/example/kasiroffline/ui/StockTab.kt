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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kasiroffline.data.ProductEntity
import com.example.kasiroffline.data.PurchaseEntity
import com.example.kasiroffline.data.PurchaseWithItems
import com.example.kasiroffline.data.SupplierEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PurchaseSummaryCard(purchases: List<PurchaseWithItems>) {
    val totalPembelian = remember(purchases) {
        purchases.sumOf { it.purchase.totalAmount }
    }
    val totalUangKeluar = remember(purchases) {
        purchases.sumOf { pw ->
            val p = pw.purchase
            if (p.status == "LUNAS") p.totalAmount
            else p.paidAmount.coerceAtMost(p.totalAmount)
        }
    }
    val totalUtang = remember(purchases) {
        (totalPembelian - totalUangKeluar).coerceAtLeast(0L)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Total Pembelian", fontSize = 11.sp, color = Color.Gray, maxLines = 1)
                Text(
                    rupiah(totalPembelian),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Total Utang", fontSize = 11.sp, color = Color.Gray, maxLines = 1)
                Text(
                    rupiah(totalUtang),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Red,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Uang Keluar", fontSize = 11.sp, color = Color.Gray, maxLines = 1)
                Text(
                    rupiah(totalUangKeluar),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF2E7D32),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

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
    var purchaseToPay by remember { mutableStateOf<PurchaseEntity?>(null) }
    var purchaseToDelete by remember { mutableStateOf<PurchaseWithItems?>(null) }

    val filteredProducts = remember(products, searchQuery) {
        if (searchQuery.isBlank()) products
        else products.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    val displayedPurchases = remember(purchases, filterDebtOnly) {
        if (filterDebtOnly) purchases.filter { it.purchase.status == "BELUM_LUNAS" }
        else purchases
    }

    Scaffold(
        floatingActionButton = {
            if (subMode == 0) {
                FloatingActionButton(
                    onClick = {
                        editingProduct = null
                        showProductForm = true
                    }
                ) {
                    Icon(Icons.Default.AddShoppingCart, contentDescription = "Tambah Barang / Pembelian")
                }
            }
        },
        bottomBar = {
            if (subMode == 0 && purchaseCart.isNotEmpty()) {
                Surface(tonalElevation = 6.dp, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("${purchaseCart.sumOf { it.qty }} item akan dibeli", fontSize = 12.sp)
                            Text(
                                rupiah(purchaseCartTotal),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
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
            PurchaseSummaryCard(purchases = purchases)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = subMode == 0,
                    onClick = { subMode = 0 },
                    label = { Text("Beli & Stok") }
                )
                FilterChip(
                    selected = subMode == 1,
                    onClick = { subMode = 1 },
                    label = { Text("Uang Keluar & Utang (${purchases.size})") }
                )
            }

            if (subMode == 0) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    placeholder = { Text("Cari barang untuk dibeli / hitung ulang stok...") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true
                )

                if (filteredProducts.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Belum ada barang. Ketuk tombol + di kanan bawah.", color = Color.Gray)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredProducts, key = { it.id }) { item ->
                            val inBuyQty = purchaseCart.find { it.product.id == item.id }?.qty ?: 0
                            var qtyText by remember(item.id, inBuyQty) {
                                mutableStateOf(if (inBuyQty > 0) inBuyQty.toString() else "")
                            }
                            val shownBuyPrice = if (item.buyPrice > 0L) item.buyPrice else item.price

                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                            Text("Harga Beli: ${rupiah(shownBuyPrice)} / ${item.unit}", fontSize = 13.sp)
                                            Text("Sisa Stok: ${item.stock} ${item.unit}", fontWeight = FontWeight.Medium)
                                        }
                                        IconButton(onClick = {
                                            editingProduct = item
                                            showProductForm = true
                                        }) {
                                            Icon(Icons.Default.Edit, "Edit")
                                        }
                                        IconButton(onClick = { viewModel.deleteProduct(item) }) {
                                            Icon(Icons.Default.Delete, "Hapus", tint = Color.Red)
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (inBuyQty > 0) {
                                            IconButton(
                                                onClick = { viewModel.decrementPurchaseCart(item.id) },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(Icons.Default.RemoveCircleOutline, "Kurang")
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .width(56.dp)
                                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                BasicTextField(
                                                    value = qtyText,
                                                    onValueChange = { raw ->
                                                        val digits = raw.filter { it.isDigit() }
                                                        qtyText = digits
                                                        val num = digits.toIntOrNull()
                                                        if (num != null && num > 0) {
                                                            viewModel.setPurchaseCartQuantity(item, num)
                                                        }
                                                    },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    textStyle = TextStyle(
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        textAlign = TextAlign.Center,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    ),
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                            IconButton(
                                                onClick = { viewModel.addToPurchaseCart(item) },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(Icons.Default.AddCircleOutline, "Tambah")
                                            }
                                        } else {
                                            FilledTonalButton(onClick = { viewModel.addToPurchaseCart(item) }) {
                                                Text("+ Beli Stok")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !filterDebtOnly,
                        onClick = { filterDebtOnly = false },
                        label = { Text("Semua (${purchases.size})") }
                    )
                    FilterChip(
                        selected = filterDebtOnly,
                        onClick = { filterDebtOnly = true },
                        label = {
                            val cnt = purchases.count { it.purchase.status == "BELUM_LUNAS" }
                            Text("Utang Belum Lunas ($cnt)")
                        }
                    )
                }

                if (displayedPurchases.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Belum ada riwayat pembelian", color = Color.Gray)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(displayedPurchases, key = { it.purchase.id }) { pw ->
                            val p = pw.purchase
                            val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
                                .format(Date(p.createdAt))
                            val isUnpaid = p.status == "BELUM_LUNAS"
                            val rem = (p.totalAmount - p.paidAmount).coerceAtLeast(0L)
                            val methodLabel = when (p.paymentMethod) {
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
                                        Text(p.invoiceNumber, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = if (isUnpaid) "BELUM LUNAS" else "LUNAS",
                                            color = if (isUnpaid) Color.Red else Color(0xFF2E7D32),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Text("Pemasok: ${p.supplierName}")
                                    Text("Metode: $methodLabel")
                                    Text(dateStr, fontSize = 12.sp, color = Color.Gray)
                                    Spacer(Modifier.height(4.dp))
                                    Text("Total Beli: ${rupiah(p.totalAmount)}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Text("Uang Keluar: ${rupiah(p.paidAmount)}", fontSize = 13.sp, color = Color(0xFF2E7D32))
                                    if (rem > 0L) {
                                        Text("Sisa Utang: ${rupiah(rem)}", fontSize = 13.sp, color = Color.Red, fontWeight = FontWeight.SemiBold)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(onClick = { onOpenPrintPurchase(pw) }) {
                                            Icon(Icons.Default.Print, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Cetak")
                                        }
                                        if (isUnpaid) {
                                            Button(onClick = { purchaseToPay = p }) { Text("Bayar") }
                                        }
                                        Spacer(Modifier.weight(1f))
                                        OutlinedButton(
                                            onClick = { purchaseToDelete = pw },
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
        }
    }

    if (showProductForm) {
        ProductFormDialog(
            initial = editingProduct,
            onDismiss = { showProductForm = false },
            onSave = { name, buyPrice, stock, unit, recordAsPurchase ->
                viewModel.saveProductAndMaybeBuy(
                    id = editingProduct?.id,
                    name = name,
                    buyPrice = buyPrice,
                    stock = stock,
                    unit = unit,
                    existingSellPrice = editingProduct?.price,
                    recordAsPurchase = recordAsPurchase,
                    onReadyForPurchaseCheckout = { showPurchaseCheckout = true }
                )
                showProductForm = false
            }
        )
    }

    if (showPurchaseCheckout) {
        PurchaseCheckoutDialog(
            cartItems = purchaseCart,
            total = purchaseCartTotal,
            suppliers = suppliers,
            onUpdateUnitPrice = { pid, price -> viewModel.setPurchaseCartUnitPrice(pid, price) },
            onDismiss = { showPurchaseCheckout = false },
            onConfirm = { supplier, method, paidAmount ->
                viewModel.checkoutPurchase(
                    supplier = supplier,
                    paymentMethod = method,
                    paidAmount = paidAmount,
                    onSuccess = { saved ->
                        showPurchaseCheckout = false
                        onMessage("Pembelian ${saved.purchase.invoiceNumber} disimpan & stok ditambah!")
                        onOpenPrintPurchase(saved)
                    },
                    onError = onMessage
                )
            }
        )
    }

    purchaseToPay?.let { target ->
        val remaining = (target.totalAmount - target.paidAmount).coerceAtLeast(0L)
        var payInput by remember(target.id) { mutableStateOf(remaining.toString()) }
        val payLong = payInput.toLongOrNull() ?: 0L

        AlertDialog(
            onDismissRequest = { purchaseToPay = null },
            title = { Text("Bayar / Cicil Utang Pemasok") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nota: ${target.invoiceNumber}", fontWeight = FontWeight.Bold)
                    Text("Pemasok: ${target.supplierName}")
                    Text("Total Beli: ${rupiah(target.totalAmount)}")
                    Text("Uang Keluar: ${rupiah(target.paidAmount)}")
                    Text("Sisa Utang: ${rupiah(remaining)}", color = Color.Red, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = payInput,
                        onValueChange = { payInput = it.filter { c -> c.isDigit() } },
                        label = { Text("Nominal Pembayaran Sekarang (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (payLong <= 0L) {
                        onMessage("Masukkan nominal pembayaran yang valid!")
                    } else {
                        viewModel.payPurchaseInstallment(target.id, payLong)
                        purchaseToPay = null
                        onMessage(
                            if (payLong >= remaining) "Utang ${target.invoiceNumber} sudah LUNAS!"
                            else "Pembayaran utang ${rupiah(payLong)} dicatat"
                        )
                    }
                }) { Text("Simpan Bayar") }
            },
            dismissButton = { TextButton(onClick = { purchaseToPay = null }) { Text("Batal") } }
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { revertStock = !revertStock }
                    ) {
                        Checkbox(checked = revertStock, onCheckedChange = { revertStock = it })
                        Text("Kurangi kembali stok barang yang dibeli", fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deletePurchase(target, revertStock)
                        purchaseToDelete = null
                        onMessage("Riwayat pembelian dihapus")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { purchaseToDelete = null }) { Text("Batal") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PurchaseCheckoutDialog(
    cartItems: List<PurchaseCartItem>,
    total: Long,
    suppliers: List<SupplierEntity>,
    onUpdateUnitPrice: (Long, Long) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (SupplierEntity?, PaymentMethod, Long) -> Unit
) {
    var selectedMethod by remember { mutableStateOf(PaymentMethod.TUNAI) }
    var selectedSupplier by remember { mutableStateOf<SupplierEntity?>(null) }
    var paidInput by remember(total) {
        mutableStateOf(if (selectedMethod == PaymentMethod.TUNAI) total.toString() else "")
    }
    var showSupplierPicker by remember { mutableStateOf(false) }

    val paidLong = paidInput.toLongOrNull() ?: 0L
    val change = (paidLong - total).coerceAtLeast(0L)
    val remaining = (total - paidLong).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Proses Pembelian Stok") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Rincian Harga Beli (bisa diubah):", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                cartItems.forEach { item ->
                    var priceTxt by remember(item.product.id) { mutableStateOf(item.unitPrice.toString()) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("${item.qty}x ${item.product.name}", modifier = Modifier.weight(1f), fontSize = 13.sp)
                        OutlinedTextField(
                            value = priceTxt,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }
                                priceTxt = digits
                                onUpdateUnitPrice(item.product.id, digits.toLongOrNull() ?: 0L)
                            },
                            label = { Text("Harga Beli") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.width(120.dp)
                        )
                    }
                }

                HorizontalDivider()
                Text("Total Pembelian: ${rupiah(total)}", fontWeight = FontWeight.Bold, fontSize = 17.sp)

                Text("Metode Pembayaran:", fontWeight = FontWeight.Medium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = selectedMethod == PaymentMethod.TUNAI,
                        onClick = {
                            selectedMethod = PaymentMethod.TUNAI
                            paidInput = total.toString()
                        },
                        label = { Text("Tunai") }
                    )
                    FilterChip(
                        selected = selectedMethod == PaymentMethod.BAYAR_SEBAGIAN,
                        onClick = {
                            selectedMethod = PaymentMethod.BAYAR_SEBAGIAN
                            if ((paidInput.toLongOrNull() ?: 0L) >= total) paidInput = ""
                        },
                        label = { Text("Bayar Sebagian") }
                    )
                    FilterChip(
                        selected = selectedMethod == PaymentMethod.BAYAR_NANTI,
                        onClick = { selectedMethod = PaymentMethod.BAYAR_NANTI },
                        label = { Text("Bayar Nanti") }
                    )
                }

                OutlinedButton(
                    onClick = { showSupplierPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Store, null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        selectedSupplier?.name
                            ?: if (selectedMethod == PaymentMethod.TUNAI)
                                "Pemasok Umum (Opsional)"
                            else
                                "Pilih Pemasok (Wajib)"
                    )
                }

                when (selectedMethod) {
                    PaymentMethod.TUNAI -> {
                        OutlinedTextField(
                            value = paidInput,
                            onValueChange = { paidInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Uang Keluar / Dibayar (Rp)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Kembalian: ${rupiah(change)}", fontWeight = FontWeight.SemiBold)
                    }
                    PaymentMethod.BAYAR_SEBAGIAN -> {
                        OutlinedTextField(
                            value = paidInput,
                            onValueChange = { paidInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Nominal Bayar Sebagian / DP (Rp)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Sisa Utang: ${rupiah(remaining)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                    }
                    PaymentMethod.BAYAR_NANTI -> {
                        Text(
                            "Pembelian ini akan dicatat sebagai Utang (BELUM LUNAS) ke pemasok terpilih.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedSupplier, selectedMethod, paidLong) }) {
                Text("Simpan & Cetak")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )

    if (showSupplierPicker) {
        var supSearch by remember { mutableStateOf("") }
        val filteredSup = remember(suppliers, supSearch) {
            if (supSearch.isBlank()) suppliers
            else suppliers.filter { it.name.contains(supSearch, ignoreCase = true) }
        }
        AlertDialog(
            onDismissRequest = { showSupplierPicker = false },
            title = { Text("Pilih Pemasok") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = supSearch,
                        onValueChange = { supSearch = it },
                        placeholder = { Text("Cari nama pemasok...") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (suppliers.isEmpty()) {
                        Text("Belum ada data pemasok. Tambahkan di tab Pemasok terlebih dahulu.")
                    } else if (filteredSup.isEmpty()) {
                        Text("Pemasok tidak ditemukan.", color = Color.Gray)
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                            if (selectedMethod == PaymentMethod.TUNAI && supSearch.isBlank()) {
                                item {
                                    ListItem(
                                        headlineContent = { Text("Pemasok Umum") },
                                        modifier = Modifier.clickable {
                                            selectedSupplier = null
                                            showSupplierPicker = false
                                        }
                                    )
                                }
                            }
                            items(filteredSup) { sup ->
                                ListItem(
                                    headlineContent = { Text(sup.name) },
                                    supportingContent = { if (sup.phone.isNotBlank()) Text(sup.phone) },
                                    modifier = Modifier.clickable {
                                        selectedSupplier = sup
                                        showSupplierPicker = false
                                    }
                                )
                            }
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
    onSave: (String, Long, Int, String, Boolean) -> Unit
) {
    val initialBuy = if (initial != null) {
        if (initial.buyPrice > 0L) initial.buyPrice else initial.price
    } else null

    var name by remember { mutableStateOf(initial?.name ?: "") }
    var buyPrice by remember { mutableStateOf(initialBuy?.toString() ?: "") }
    var stock by remember { mutableStateOf(initial?.stock?.toString() ?: "0") }
    var unit by remember { mutableStateOf(initial?.unit ?: "pcs") }
    var recordAsPurchase by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Barang / Stok" else "Edit Barang & Stok") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Barang") }, singleLine = true)
                OutlinedTextField(
                    value = buyPrice,
                    onValueChange = { buyPrice = it.filter { c -> c.isDigit() } },
                    label = { Text("Harga Beli (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = stock,
                    onValueChange = { stock = it.filter { c -> c.isDigit() } },
                    label = { Text("Jumlah / Stok Saat Ini") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Satuan (pcs/kg/dus)") }, singleLine = true)
                if (initial == null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { recordAsPurchase = !recordAsPurchase }
                    ) {
                        Checkbox(checked = recordAsPurchase, onCheckedChange = { recordAsPurchase = it })
                        Text("Catat ke Pembelian & Cetak Nota", fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val p = buyPrice.toLongOrNull() ?: 0L
                val s = stock.toIntOrNull() ?: 0
                if (name.isNotBlank()) onSave(name, p, s, unit, recordAsPurchase)
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
