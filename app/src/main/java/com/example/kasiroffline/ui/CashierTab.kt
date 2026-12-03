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

@Composable
fun CashierTab(
    viewModel: PosViewModel,
    onMessage: (String) -> Unit,
    onCheckoutSuccess: (TransactionWithItems) -> Unit
) {
    val products by viewModel.products.collectAsState()
    val customers by viewModel.customers.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val cart by viewModel.cart.collectAsState()
    val cartTotal by viewModel.cartTotal.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var showCheckoutDialog by remember { mutableStateOf(false) }

    val filteredProducts = remember(products, searchQuery) {
        if (searchQuery.isBlank()) products
        else products.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SalesSummaryCard(transactions = transactions)

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            placeholder = { Text("Cari barang...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true
        )

        if (filteredProducts.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Belum ada barang. Tambahkan di tab Pembelian.", color = Color.Gray)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredProducts, key = { it.id }) { product ->
                    val cartItem = cart.find { it.product.id == product.id }
                    val inCartQty = cartItem?.qty ?: 0
                    val activePrice = cartItem?.unitPrice ?: product.price

                    var qtyText by remember(product.id, inCartQty) {
                        mutableStateOf(if (inCartQty > 0) inCartQty.toString() else "")
                    }
                    var priceText by remember(product.id, product.price, cartItem != null) {
                        mutableStateOf(activePrice.toString())
                    }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = product.name,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Stok: ${product.stock} ${product.unit}",
                                    fontSize = 12.sp,
                                    color = if (product.stock <= 3) Color.Red else Color.Gray
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                // Kolom Harga Jual bisa diketik per pelanggan
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Rp ",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(105.dp)
                                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                            .padding(vertical = 6.dp, horizontal = 8.dp)
                                    ) {
                                        BasicTextField(
                                            value = priceText,
                                            onValueChange = { raw ->
                                                val digits = raw.filter { it.isDigit() }
                                                priceText = digits
                                                if (inCartQty > 0) {
                                                    viewModel.setCartUnitPrice(product.id, digits.toLongOrNull() ?: 0L)
                                                }
                                            },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            textStyle = TextStyle(
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }

                                // Kontrol Jumlah (-, ketik angka, +)
                                if (inCartQty > 0) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { viewModel.decrementCart(product.id) },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(Icons.Default.RemoveCircleOutline, "Kurang")
                                        }
                                        Box(
                                            modifier = Modifier
                                                .width(54.dp)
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
                                                        viewModel.setCartQuantity(product, num)?.let(onMessage)
                                                    }
                                                },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                textStyle = TextStyle(
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    textAlign = TextAlign.Center,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                viewModel.addToCart(product, priceText.toLongOrNull())?.let(onMessage)
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(Icons.Default.AddCircleOutline, "Tambah")
                                        }
                                    }
                                } else {
                                    FilledTonalButton(
                                        onClick = {
                                            viewModel.addToCart(product, priceText.toLongOrNull())?.let(onMessage)
                                        },
                                        enabled = product.stock > 0
                                    ) {
                                        Text(if (product.stock > 0) "+ Keranjang" else "Habis")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (cart.isNotEmpty()) {
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("${cart.sumOf { it.qty }} item di keranjang", fontSize = 12.sp)
                        Text(
                            rupiah(cartTotal),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.clearCart() }) {
                            Text("Batal")
                        }
                        Button(onClick = { showCheckoutDialog = true }) {
                            Text("Bayar")
                        }
                    }
                }
            }
        }
    }

    if (showCheckoutDialog) {
        CheckoutDialog(
            total = cartTotal,
            customers = customers,
            onDismiss = { showCheckoutDialog = false },
            onConfirm = { customer, method, paidAmount ->
                viewModel.checkout(
                    customer = customer,
                    paymentMethod = method,
                    paidAmount = paidAmount,
                    onSuccess = { savedTx ->
                        showCheckoutDialog = false
                        onMessage("Transaksi ${savedTx.transaction.invoiceNumber} tersimpan!")
                        onCheckoutSuccess(savedTx)
                    },
                    onError = onMessage
                )
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckoutDialog(
    total: Long,
    customers: List<CustomerEntity>,
    onDismiss: () -> Unit,
    onConfirm: (CustomerEntity?, PaymentMethod, Long) -> Unit
) {
    var selectedMethod by remember { mutableStateOf(PaymentMethod.TUNAI) }
    var selectedCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var paidInput by remember { mutableStateOf(total.toString()) }
    var showCustomerPicker by remember { mutableStateOf(false) }

    val paidLong = paidInput.toLongOrNull() ?: 0L
    val change = (paidLong - total).coerceAtLeast(0L)
    val remaining = (total - paidLong).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pembayaran Penjualan") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Total Belanja: ${rupiah(total)}", fontWeight = FontWeight.Bold, fontSize = 18.sp)

                Text("Metode Pembayaran:", fontWeight = FontWeight.Medium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = selectedMethod == PaymentMethod.TUNAI,
                        onClick = {
                            selectedMethod = PaymentMethod.TUNAI
                            if ((paidInput.toLongOrNull() ?: 0L) < total) {
                                paidInput = total.toString()
                            }
                        },
                        label = { Text("Tunai") }
                    )
                    FilterChip(
                        selected = selectedMethod == PaymentMethod.BAYAR_SEBAGIAN,
                        onClick = {
                            selectedMethod = PaymentMethod.BAYAR_SEBAGIAN
                            if ((paidInput.toLongOrNull() ?: 0L) >= total) {
                                paidInput = ""
                            }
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
                    onClick = { showCustomerPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Person, null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        selectedCustomer?.name
                            ?: if (selectedMethod == PaymentMethod.TUNAI)
                                "Pelanggan Umum (Opsional)"
                            else
                                "Pilih Penerima / Pelanggan (Wajib)"
                    )
                }

                when (selectedMethod) {
                    PaymentMethod.TUNAI -> {
                        OutlinedTextField(
                            value = paidInput,
                            onValueChange = { paidInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Uang Diterima (Rp)") },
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
                        Text(
                            "Sisa Tagihan: ${rupiah(remaining)}",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    PaymentMethod.BAYAR_NANTI -> {
                        Text(
                            "Transaksi ini akan dicatat sebagai Piutang (BELUM LUNAS) atas nama penerima terpilih.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedCustomer, selectedMethod, paidLong) }) {
                Text("Simpan & Lanjut")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )

    if (showCustomerPicker) {
        var custSearch by remember { mutableStateOf("") }
        val filteredCust = remember(customers, custSearch) {
            if (custSearch.isBlank()) customers
            else customers.filter { it.name.contains(custSearch, ignoreCase = true) }
        }

        AlertDialog(
            onDismissRequest = { showCustomerPicker = false },
            title = { Text("Pilih Pelanggan / Penerima") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = custSearch,
                        onValueChange = { custSearch = it },
                        placeholder = { Text("Cari nama pelanggan...") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (customers.isEmpty()) {
                        Text("Belum ada data pelanggan. Tambahkan di tab Pelanggan terlebih dahulu.")
                    } else if (filteredCust.isEmpty()) {
                        Text("Pelanggan tidak ditemukan.", color = Color.Gray)
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                            if (selectedMethod == PaymentMethod.TUNAI && custSearch.isBlank()) {
                                item {
                                    ListItem(
                                        headlineContent = { Text("Pelanggan Umum") },
                                        modifier = Modifier.clickable {
                                            selectedCustomer = null
                                            showCustomerPicker = false
                                        }
                                    )
                                }
                            }
                            items(filteredCust) { cust ->
                                ListItem(
                                    headlineContent = { Text(cust.name) },
                                    supportingContent = { if (cust.phone.isNotBlank()) Text(cust.phone) },
                                    modifier = Modifier.clickable {
                                        selectedCustomer = cust
                                        showCustomerPicker = false
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCustomerPicker = false }) { Text("Tutup") }
            }
        )
    }
}
