package com.example.kasiroffline.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import kotlin.math.roundToLong

fun formatPcsBreakdown(totalPcs: Int, pcsPerUnit: Int, unit: String): String {
    if (pcsPerUnit <= 1) return "$totalPcs $unit"
    val dus = totalPcs / pcsPerUnit
    val rem = totalPcs % pcsPerUnit
    return if (rem > 0) "$dus $unit + $rem pcs ($totalPcs pcs)" else "$dus $unit ($totalPcs pcs)"
}

@Composable
fun ReconcileStockDialog(
    product: ProductEntity,
    history: ProductStockHistorySummary,
    onDismiss: () -> Unit,
    onConfirm: (physicalMain: Int, physicalLoose: Int, notes: String) -> Unit
) {
    val per = product.pcsPerUnit.coerceAtLeast(1)
    var physMainText by remember(product.id) { mutableStateOf(product.stock.toString()) }
    var physLooseText by remember(product.id) { mutableStateOf(product.loosePcs.toString()) }
    var notes by remember(product.id) { mutableStateOf("") }

    val physMain = physMainText.toIntOrNull() ?: 0
    val physLoose = if (per > 1) (physLooseText.toIntOrNull() ?: 0) else 0
    val sysTotalPcs = product.stock * per + product.loosePcs
    val physTotalPcs = physMain * per + physLoose
    val diffPcs = sysTotalPcs - physTotalPcs
    val buyUnit = if (product.buyPrice > 0L) product.buyPrice else product.price
    val estVal = ((buyUnit.toDouble() / per) * kotlin.math.abs(diffPcs)).roundToLong()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rekonsiliasi Stok Fisik") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(product.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)

                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Data Otomatis dari Riwayat:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text("• Terjual (Semua Metode): ${formatPcsBreakdown(history.totalSoldPcs, per, product.unit)}", fontSize = 12.sp)
                        Text("  (Tunai/Lunas: ${history.soldCashPcs} pcs | Bayar Nanti/Sebagian: ${history.soldUnpaidPcs} pcs)", fontSize = 11.sp, color = Color.Gray)
                        Text("• Total Pembelian: ${formatPcsBreakdown(history.purchasedPcs, per, product.unit)}", fontSize = 12.sp)
                        Text("• Retur ke Pemasok: ${formatPcsBreakdown(history.returnedToSupplierPcs, per, product.unit)}", fontSize = 12.sp)
                        Text("• Konsumsi Pribadi Sebelumnya: ${formatPcsBreakdown(history.personalConsumedPcs, per, product.unit)}", fontSize = 12.sp)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("Stok Catatan Aplikasi: ${formatPcsBreakdown(sysTotalPcs, per, product.unit)}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }

                Text("Masukkan Total Stok Fisik Sekarang:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = physMainText, onValueChange = { physMainText = it.filter { c -> c.isDigit() } },
                        label = { Text("Fisik (${product.unit})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.weight(1f)
                    )
                    if (per > 1 || product.loosePcs > 0) {
                        OutlinedTextField(
                            value = physLooseText, onValueChange = { physLooseText = it.filter { c -> c.isDigit() } },
                            label = { Text("Ecer (pcs)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true, modifier = Modifier.weight(1f)
                        )
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            diffPcs > 0 -> Color(0xFFFFEBEE)
                            diffPcs < 0 -> Color(0xFFE8F5E9)
                            else -> Color(0xFFE8F0F6)
                        }
                    )
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when {
                                diffPcs > 0 -> "Selisih Kurang: ${formatPcsBreakdown(diffPcs, per, product.unit)}"
                                diffPcs < 0 -> "Selisih Lebih: +${formatPcsBreakdown(-diffPcs, per, product.unit)}"
                                else -> "Stok Fisik & Catatan Cocok!"
                            },
                            fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            color = if (diffPcs > 0) Color.Red else Color(0xFF2E7D32)
                        )
                        if (diffPcs > 0) Text("Dicatat sebagai Konsumsi Pribadi (Modal ~${rupiah(estVal)})", fontSize = 12.sp)
                        else if (diffPcs < 0) Text("Kelebihan stok fisik akan ditambahkan ke catatan stok.", fontSize = 12.sp)
                    }
                }

                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Catatan (Opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = { onConfirm(physMain, physLoose, notes) }) { Text("Simpan Rekonsiliasi") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
fun DirectSupplierReturnDialog(
    product: ProductEntity,
    suppliers: List<SupplierEntity>,
    onDismiss: () -> Unit,
    onConfirm: (qty: Int, asPcs: Boolean, supplierName: String, notes: String) -> Unit
) {
    val per = product.pcsPerUnit.coerceAtLeast(1)
    var asPcs by remember(product.id) { mutableStateOf(false) }
    var qtyInput by remember(product.id) { mutableStateOf("1") }
    var selectedSupName by remember { mutableStateOf(suppliers.firstOrNull()?.name ?: "") }
    var notes by remember { mutableStateOf("") }

    val availPcs = product.stock * per + product.loosePcs
    val maxQty = if (asPcs) availPcs else product.stock

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Retur Barang ke Pemasok") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${product.name} • Stok: ${formatPcsBreakdown(availPcs, per, product.unit)}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                if (per > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !asPcs, onClick = { asPcs = false }, label = { Text("Per ${product.unit}") })
                        FilterChip(selected = asPcs, onClick = { asPcs = true }, label = { Text("Eceran (pcs)") })
                    }
                }
                OutlinedTextField(
                    value = qtyInput, onValueChange = { qtyInput = it.filter { c -> c.isDigit() } },
                    label = { Text("Jumlah Dikembalikan (Maks $maxQty)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = selectedSupName, onValueChange = { selectedSupName = it }, label = { Text("Nama Pemasok (Opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Alasan Retur (misal: Rusak / Tidak Laku)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(qtyInput.toIntOrNull() ?: 0, asPcs, selectedSupName, notes) }) { Text("Kurangi Stok") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
fun ReturnPurchaseDialog(
    purchaseWithItems: PurchaseWithItems,
    onDismiss: () -> Unit,
    onConfirm: (itemIndex: Int, returnQty: Int, notes: String) -> Unit
) {
    val items = purchaseWithItems.items
    if (items.isEmpty()) { onDismiss(); return }
    var selectedIdx by remember(purchaseWithItems.purchase.id) { mutableIntStateOf(0) }
    val selectedItem = items.getOrNull(selectedIdx) ?: items.first()
    var qtyInput by remember(selectedIdx) { mutableStateOf("1") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Retur Nota ke Pemasok") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Nota: ${purchaseWithItems.purchase.invoiceNumber} (${purchaseWithItems.purchase.supplierName})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                items.forEachIndexed { idx, it ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .border(1.dp, if (selectedIdx == idx) MaterialTheme.colorScheme.primary else Color.LightGray, RoundedCornerShape(8.dp))
                            .clickable { selectedIdx = idx }.padding(8.dp)
                    ) {
                        RadioButton(selected = selectedIdx == idx, onClick = { selectedIdx = idx })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(it.productName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("${it.qty} unit @ ${rupiah(it.priceAtPurchase)}", fontSize = 12.sp, color = Color.Gray)
                        }
                    }
                }
                OutlinedTextField(
                    value = qtyInput, onValueChange = { qtyInput = it.filter { c -> c.isDigit() } },
                    label = { Text("Jumlah Dikembalikan (Maks ${selectedItem.qty})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Alasan Retur (Opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Stok barang akan dikurangi & tagihan nota pembelian otomatis berkurang.", fontSize = 12.sp, color = Color.Gray)
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedIdx, qtyInput.toIntOrNull() ?: 0, notes) }) { Text("Simpan Retur") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
