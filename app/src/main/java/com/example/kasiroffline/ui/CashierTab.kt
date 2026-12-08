package com.example.kasiroffline.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var splitResultPair by remember { mutableStateOf<Pair<TransactionWithItems, TransactionWithItems>?>(null) }

    val filteredProducts = remember(products, searchQuery) {
        if (searchQuery.isBlank()) products else products.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SalesSummaryCard(transactions = transactions)

        OutlinedTextField(
            value = searchQuery, onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            placeholder = { Text("Cari barang...") },
            leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true
        )

        if (filteredProducts.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Belum ada barang. Tambahkan di tab Pembelian.", color = Color.Gray)
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filteredProducts, key = { it.id }) { product ->
                    var sellAsPcs by remember(product.id) { mutableStateOf(false) }
                    val cartItem = cart.find { it.product.id == product.id && it.isPcs == sellAsPcs }
                    val inCartQty = cartItem?.qty ?: 0
                    val activePrice = cartItem?.unitPrice ?: viewModel.defaultPriceForMode(product, sellAsPcs)
                    val totalPcs = product.stock * product.pcsPerUnit.coerceAtLeast(1) + product.loosePcs
                    val canSellThisMode = if (sellAsPcs) totalPcs > 0 else product.stock > 0

                    var qtyText by remember(product.id, sellAsPcs, inCartQty) { mutableStateOf(if (inCartQty > 0) inCartQty.toString() else "") }
                    var priceText by remember(product.id, product.price, sellAsPcs, cartItem != null) { mutableStateOf(activePrice.toString()) }

                    val stockLabel = buildString {
                        append("Stok: ${product.stock} ${product.unit}")
                        if (product.loosePcs > 0) append(" + ${product.loosePcs} pcs")
                    }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(product.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                                Text(stockLabel, fontSize = 12.sp, color = if (totalPcs <= 3) Color.Red else Color.Gray)
                            }
                            if (product.pcsPerUnit > 1) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Jual per:", fontSize = 11.sp, color = Color.Gray)
                                    FilterChip(selected = !sellAsPcs, onClick = { sellAsPcs = false }, label = { Text("${product.unit} (@${product.pcsPerUnit})", fontSize = 11.sp) })
                                    FilterChip(selected = sellAsPcs, onClick = { sellAsPcs = true }, label = { Text("pcs", fontSize = 11.sp) })
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Rp ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                    Box(modifier = Modifier.width(105.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)).padding(vertical = 6.dp, horizontal = 8.dp)) {
                                        BasicTextField(
                                            value = priceText,
                                            onValueChange = { raw ->
                                                val digits = raw.filter { it.isDigit() }
                                                priceText = digits
                                                if (inCartQty > 0) viewModel.setCartUnitPrice(product.id, digits.toLongOrNull() ?: 0L, sellAsPcs)
                                            },
                                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                                if (inCartQty > 0) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { viewModel.decrementCart(product.id, sellAsPcs) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.RemoveCircleOutline, "Kurang") }
                                        Box(modifier = Modifier.width(54.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)).padding(vertical = 6.dp, horizontal = 4.dp), contentAlignment = Alignment.Center) {
                                            BasicTextField(
                                                value = qtyText,
                                                onValueChange = { raw ->
                                                    val digits = raw.filter { it.isDigit() }
                                                    qtyText = digits
                                                    val num = digits.toIntOrNull()
                                                    if (num != null && num > 0) viewModel.setCartQuantity(product, num, sellAsPcs)?.let(onMessage)
                                                },
                                                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        IconButton(onClick = { viewModel.addToCart(product, priceText.toLongOrNull(), sellAsPcs)?.let(onMessage) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.AddCircleOutline, "Tambah") }
                                    }
                                } else {
                                    FilledTonalButton(onClick = { viewModel.addToCart(product, priceText.toLongOrNull(), sellAsPcs)?.let(onMessage) }, enabled = canSellThisMode) {
                                        Text(if (canSellThisMode) "+ Keranjang" else "Habis")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (cart.isNotEmpty()) {
            Surface(tonalElevation = 6.dp, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("${cart.sumOf { it.qty }} item di keranjang", fontSize = 12.sp)
                        Text(rupiah(cartTotal), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.clearCart() }) { Text("Batal") }
                        Button(onClick = { showCheckoutDialog = true }) { Text("Bayar") }
                    }
                }
            }
        }
    }

    if (showCheckoutDialog) {
        CheckoutDialog(
            cartItems = cart, total = cartTotal, customers = customers,
            allTransactions = transactions, viewModel = viewModel,
            onDismiss = { showCheckoutDialog = false },
            onConfirm = { customer, method, paidToday, mergeOld, selectedQtys ->
                viewModel.checkout(
                    customer = customer, paymentMethod = method, paidToday = paidToday,
                    mergeOldUnpaid = mergeOld, paidItemQuantities = selectedQtys,
                    onSuccess = { mainNota, paidSplitNota ->
                        showCheckoutDialog = false
                        if (paidSplitNota != null) {
                            onMessage("2 Nota tersimpan: Pelunasan & Sisa Piutang!")
                            splitResultPair = mainNota to paidSplitNota
                        } else {
                            onMessage("Transaksi ${mainNota.transaction.invoiceNumber} tersimpan!")
                            onCheckoutSuccess(mainNota)
                        }
                    },
                    onError = onMessage
                )
            }
        )
    }

    splitResultPair?.let { (unpaidNota, paidNota) ->
        AlertDialog(
            onDismissRequest = { splitResultPair = null },
            title = { Text("2 Nota Berhasil Dibuat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Produk yang dibayar sebagian dipisahkan ke Nota Pelunasan (Lunas) agar tidak tampil di nota piutang berikutnya.")
                    Button(onClick = { splitResultPair = null; onCheckoutSuccess(paidNota) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cetak Nota Lunas (${paidNota.transaction.invoiceNumber})")
                    }
                    OutlinedButton(onClick = { splitResultPair = null; onCheckoutSuccess(unpaidNota) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cetak Nota Piutang (${unpaidNota.transaction.invoiceNumber})")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { splitResultPair = null }) { Text("Tutup") } }
        )
    }
}
