package com.example.kasiroffline.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kasiroffline.data.ProductEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReconcileSubTab(
    viewModel: PosViewModel,
    onMessage: (String) -> Unit
) {
    val products by viewModel.products.collectAsState()
    val suppliers by viewModel.suppliers.collectAsState()
    val adjustments by viewModel.stockAdjustments.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val purchases by viewModel.purchases.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var viewMode by remember { mutableIntStateOf(0) }
    var productToReconcile by remember { mutableStateOf<ProductEntity?>(null) }
    var productToReturn by remember { mutableStateOf<ProductEntity?>(null) }

    val filteredProducts = remember(products, searchQuery) {
        if (searchQuery.isBlank()) products else products.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    val totalPersonalVal = remember(adjustments) {
        adjustments.filter { it.type == "KONSUMSI_PRIBADI" }.sumOf { it.estimatedValue }
    }
    val totalReturnVal = remember(adjustments) {
        adjustments.filter { it.type == "RETUR_PEMASOK" }.sumOf { it.estimatedValue }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Konsumsi Pribadi", fontSize = 11.sp, color = Color.Gray)
                    Text(rupiah(totalPersonalVal), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Red)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Retur ke Pemasok", fontSize = 11.sp, color = Color.Gray)
                    Text(rupiah(totalReturnVal), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = viewMode == 0, onClick = { viewMode = 0 }, label = { Text("Opname Fisik") })
            FilterChip(selected = viewMode == 1, onClick = { viewMode = 1 }, label = { Text("Riwayat Konsumsi & Retur (${adjustments.size})") })
        }

        if (viewMode == 0) {
            OutlinedTextField(
                value = searchQuery, onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                placeholder = { Text("Cari barang untuk rekonsiliasi / retur...") },
                leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true
            )

            if (filteredProducts.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Belum ada barang.", color = Color.Gray)
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filteredProducts, key = { it.id }) { prod ->
                        val hist = remember(prod, purchases, transactions, adjustments) {
                            viewModel.getProductHistorySummary(prod)
                        }
                        val per = prod.pcsPerUnit.coerceAtLeast(1)
                        val sysPcs = prod.stock * per + prod.loosePcs

                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(prod.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text("Stok Catatan: ${formatPcsBreakdown(sysPcs, per, prod.unit)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                                Text("Terjual di Riwayat (Tunai + Bayar Nanti): ${formatPcsBreakdown(hist.totalSoldPcs, per, prod.unit)}", fontSize = 12.sp, color = Color.Gray)
                                if (hist.personalConsumedPcs > 0 || hist.returnedToSupplierPcs > 0) {
                                    Text("Konsumsi Pribadi: ${hist.personalConsumedPcs} pcs • Retur Pemasok: ${hist.returnedToSupplierPcs} pcs", fontSize = 11.sp, color = Color.Gray)
                                }
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { productToReconcile = prod }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                        Text("Hitung Fisik", fontSize = 12.sp)
                                    }
                                    OutlinedButton(onClick = { productToReturn = prod }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                        Text("Retur Pemasok", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (adjustments.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Belum ada catatan rekonsiliasi atau retur pemasok.", color = Color.Gray)
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(adjustments, key = { it.id }) { adj ->
                        val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID")).format(Date(adj.createdAt))
                        val (label, col) = when (adj.type) {
                            "KONSUMSI_PRIBADI" -> "KONSUMSI PRIBADI" to Color.Red
                            "RETUR_PEMASOK" -> "RETUR PEMASOK" to MaterialTheme.colorScheme.primary
                            else -> "STOK FISIK LEBIH" to Color(0xFF2E7D32)
                        }
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = col)
                                    Text(adj.productName, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Text("Jumlah: ${formatPcsBreakdown(adj.qtyPcs, adj.pcsPerUnit, adj.unitName)}", fontSize = 13.sp)
                                    if (adj.estimatedValue > 0L) Text("Nilai Modal: ${rupiah(adj.estimatedValue)}", fontSize = 12.sp)
                                    if (adj.notes.isNotBlank()) Text(adj.notes, fontSize = 12.sp, color = Color.Gray)
                                    Text(dateStr, fontSize = 11.sp, color = Color.Gray)
                                }
                                IconButton(onClick = { viewModel.deleteStockAdjustment(adj) }) {
                                    Icon(Icons.Default.Delete, "Hapus", tint = Color.Red)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    productToReconcile?.let { prod ->
        ReconcileStockDialog(
            product = prod,
            history = viewModel.getProductHistorySummary(prod),
            onDismiss = { productToReconcile = null },
            onConfirm = { mainQty, looseQty, notes ->
                viewModel.reconcileProductStock(prod, mainQty, looseQty, notes) { msg ->
                    productToReconcile = null
                    onMessage(msg)
                }
            }
        )
    }

    productToReturn?.let { prod ->
        DirectSupplierReturnDialog(
            product = prod, suppliers = suppliers,
            onDismiss = { productToReturn = null },
            onConfirm = { qty, asPcs, supName, notes ->
                viewModel.directReturnToSupplier(prod, qty, asPcs, supName, notes) { msg ->
                    productToReturn = null
                    onMessage(msg)
                }
            }
        )
    }
}
