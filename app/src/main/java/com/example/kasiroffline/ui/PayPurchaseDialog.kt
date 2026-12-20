package com.example.kasiroffline.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.RemoveCircleOutline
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
import com.example.kasiroffline.data.PurchaseWithItems

@Composable
fun PayPurchaseDialog(
    purchaseWithItems: PurchaseWithItems,
    onDismiss: () -> Unit,
    onConfirm: (itemIndex: Int, isCashMode: Boolean, payQty: Int, cicilAmount: Long) -> Unit
) {
    val p = purchaseWithItems.purchase
    val items = purchaseWithItems.items
    if (items.isEmpty()) { onDismiss(); return }

    val remainingNota = (p.totalAmount - p.paidAmount).coerceAtLeast(0L)
    var selectedIdx by remember(p.id) { mutableIntStateOf(0) }
    val selectedItem = items.getOrNull(selectedIdx) ?: items.first()

    var isCashMode by remember(p.id) { mutableStateOf(false) }
    var payQty by remember(p.id, selectedIdx) { mutableIntStateOf(1) }

    val prevPaidForItem = remember(purchaseWithItems.installments, selectedItem) {
        purchaseWithItems.installments
            .filter { it.productId == selectedItem.productId && it.productName.equals(selectedItem.productName, ignoreCase = true) }
            .sumOf { it.amount }
    }
    val cashNeeded = (payQty * selectedItem.priceAtPurchase - prevPaidForItem).coerceAtLeast(0L)
    val maxCicil = (selectedItem.qty * selectedItem.priceAtPurchase - prevPaidForItem)
        .coerceAtLeast(0L)
        .coerceAtMost(remainingNota)

    var cicilInput by remember(p.id, selectedIdx, isCashMode) { mutableStateOf("") }
    var qtyText by remember(p.id, selectedIdx, payQty) { mutableStateOf(payQty.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bayar / Cicil Pembelian") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Nota: ${p.invoiceNumber} (${p.supplierName})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("Total Nota: ${rupiah(p.totalAmount)} | Sisa Utang: ${rupiah(remainingNota)}", fontSize = 12.sp, color = Color.Red, fontWeight = FontWeight.SemiBold)

                if (purchaseWithItems.installments.isNotEmpty()) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Riwayat Cicilan Sebelumnya:", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            purchaseWithItems.installments.sortedBy { it.createdAt }.forEach { inst ->
                                Text("• ${inst.dateLabel} bayar ${inst.productName}: ${rupiah(inst.amount)}", fontSize = 11.sp)
                            }
                        }
                    }
                }

                Text("Pilih Produk yang Dibayar:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                items.forEachIndexed { idx, it ->
                    val paidThis = purchaseWithItems.installments
                        .filter { ins -> ins.productId == it.productId && ins.productName.equals(it.productName, ignoreCase = true) }
                        .sumOf { ins -> ins.amount }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .border(1.dp, if (selectedIdx == idx) MaterialTheme.colorScheme.primary else Color.LightGray, RoundedCornerShape(8.dp))
                            .clickable { selectedIdx = idx; payQty = 1 }.padding(6.dp)
                    ) {
                        RadioButton(selected = selectedIdx == idx, onClick = { selectedIdx = idx; payQty = 1 })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(it.productName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("${it.qty} unit @ ${rupiah(it.priceAtPurchase)} = ${rupiah(it.subtotal)}", fontSize = 11.sp, color = Color.Gray)
                            if (paidThis > 0L) Text("Sudah dicicil: ${rupiah(paidThis)}", fontSize = 11.sp, color = Color(0xFF2E7D32))
                        }
                    }
                }

                Text("Metode Pembayaran:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isCashMode, onClick = { isCashMode = false }, label = { Text("Cicil") })
                    FilterChip(selected = isCashMode, onClick = { isCashMode = true }, label = { Text("Bayar Tunai (Lunas)") })
                }

                if (isCashMode) {
                    if (selectedItem.qty > 1) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Jumlah Unit Dilunasi:", fontSize = 13.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { if (payQty > 1) payQty-- }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.RemoveCircleOutline, null) }
                                Box(modifier = Modifier.width(46.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                    BasicTextField(
                                        value = qtyText,
                                        onValueChange = { raw ->
                                            val d = raw.filter { c -> c.isDigit() }; qtyText = d
                                            d.toIntOrNull()?.let { n -> payQty = n.coerceIn(1, selectedItem.qty) }
                                        },
                                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                IconButton(onClick = { if (payQty < selectedItem.qty) payQty++ }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.AddCircleOutline, null) }
                            }
                        }
                    }
                    Text("Dibayar Tunai Sekarang: ${rupiah(cashNeeded)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text("Produk yang lunas akan dipindahkan ke Nota Pelunasan.", fontSize = 11.sp, color = Color.Gray)
                } else {
                    OutlinedTextField(
                        value = cicilInput,
                        onValueChange = { cicilInput = it.filter { c -> c.isDigit() } },
                        label = { Text("Nominal Cicilan Sekarang (Maks ${rupiah(maxCicil)})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Text("Jika total cicilan mencapai harga 1 unit (${rupiah(selectedItem.priceAtPurchase)}), unit tsb otomatis lunas & dikurangi dari nota sisa.", fontSize = 11.sp, color = Color.Gray)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedIdx, isCashMode, payQty, cicilInput.toLongOrNull() ?: 0L) }) {
                Text("Simpan & Cetak")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
