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
import com.example.kasiroffline.data.TransactionWithItems
import kotlin.math.roundToLong

@Composable
fun ReturnConsignmentDialog(
    txWithItems: TransactionWithItems,
    products: List<ProductEntity>,
    onDismiss: () -> Unit,
    onConfirmReturn: (itemIndex: Int, returnQty: Int, returnAsPcs: Boolean, pcsPerUnit: Int) -> Unit
) {
    val items = txWithItems.items
    if (items.isEmpty()) { onDismiss(); return }

    var selectedIdx by remember(txWithItems.transaction.id) { mutableIntStateOf(0) }
    val selectedItem = items.getOrNull(selectedIdx) ?: items.first()
    val linkedProduct = products.find { it.id == selectedItem.productId }

    var returnAsPcs by remember(selectedIdx, selectedItem.isPcs) {
        mutableStateOf(!selectedItem.isPcs && (linkedProduct?.pcsPerUnit ?: 1) > 1)
    }
    var pcsPerUnitText by remember(selectedIdx, linkedProduct?.pcsPerUnit) {
        val def = (linkedProduct?.pcsPerUnit ?: 1).let { if (it > 1) it else 10 }
        mutableStateOf(def.toString())
    }
    var qtyInput by remember(selectedIdx, returnAsPcs) { mutableStateOf("1") }

    val perUnit = (pcsPerUnitText.toIntOrNull() ?: 10).coerceAtLeast(2)
    val maxQty = if (!selectedItem.isPcs && returnAsPcs) selectedItem.qty * perUnit else selectedItem.qty
    val retQty = (qtyInput.toIntOrNull() ?: 0).coerceIn(0, maxQty)

    val previewSoldText = remember(selectedItem, returnAsPcs, perUnit, retQty) {
        if (selectedItem.isPcs || !returnAsPcs) {
            val rem = (selectedItem.qty - retQty).coerceAtLeast(0)
            val lbl = if (selectedItem.isPcs) "pcs" else (linkedProduct?.unit ?: "satuan")
            "$rem $lbl (${rupiah(rem * selectedItem.priceAtSale)})"
        } else {
            val totalPcs = selectedItem.qty * perUnit
            val remPcs = (totalPcs - retQty).coerceAtLeast(0)
            val pricePerPc = (selectedItem.priceAtSale.toDouble() / perUnit).roundToLong()
            if (remPcs % perUnit == 0) {
                val remDus = remPcs / perUnit
                "$remDus ${linkedProduct?.unit ?: "dus"} (${rupiah(remDus * selectedItem.priceAtSale)})"
            } else {
                "$remPcs pcs (${rupiah(remPcs * pricePerPc)})"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tarik / Retur Barang Titipan") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Nota: ${txWithItems.transaction.invoiceNumber} (${txWithItems.transaction.customerName})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("Pilih Produk yang Ditarik:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)

                items.forEachIndexed { idx, it ->
                    val unitTxt = if (it.isPcs) "pcs" else (products.find { p -> p.id == it.productId }?.unit ?: "satuan")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .border(1.dp, if (selectedIdx == idx) MaterialTheme.colorScheme.primary else Color.LightGray, RoundedCornerShape(8.dp))
                            .clickable { selectedIdx = idx }.padding(8.dp)
                    ) {
                        RadioButton(selected = selectedIdx == idx, onClick = { selectedIdx = idx })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(it.productName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("${it.qty} $unitTxt @ ${rupiah(it.priceAtSale)}", fontSize = 12.sp, color = Color.Gray)
                        }
                    }
                }

                if (!selectedItem.isPcs) {
                    Text("Cara Penarikan:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !returnAsPcs, onClick = { returnAsPcs = false }, label = { Text("Per ${linkedProduct?.unit ?: "Dus"}") })
                        FilterChip(selected = returnAsPcs, onClick = { returnAsPcs = true }, label = { Text("Eceran (pcs)") })
                    }
                    if (returnAsPcs) {
                        OutlinedTextField(
                            value = pcsPerUnitText,
                            onValueChange = { pcsPerUnitText = it.filter { c -> c.isDigit() } },
                            label = { Text("Isi per 1 ${linkedProduct?.unit ?: "dus"} (pcs)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                OutlinedTextField(
                    value = qtyInput,
                    onValueChange = { qtyInput = it.filter { c -> c.isDigit() } },
                    label = { Text("Jumlah Ditarik (${if (selectedItem.isPcs || returnAsPcs) "pcs" else (linkedProduct?.unit ?: "satuan")}, Maks $maxQty)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )

                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Ditarik ke stok Anda: $retQty ${if (selectedItem.isPcs || returnAsPcs) "pcs" else (linkedProduct?.unit ?: "satuan")}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF2E7D32))
                        Text("Sisa terjual di pelanggan: $previewSoldText", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirmReturn(selectedIdx, retQty, returnAsPcs, perUnit) }) {
                Text("Simpan Penarikan")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
