package com.example.kasiroffline.ui

import android.annotation.SuppressLint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kasiroffline.data.TransactionWithItems
import com.example.kasiroffline.printer.ThermalPaperSize
import com.example.kasiroffline.printer.ThermalPrinterHelper

@SuppressLint("MissingPermission")
@Composable
fun PrintReceiptDialog(
    txWithItems: TransactionWithItems,
    viewModel: PosViewModel,
    onRequestPermission: () -> Unit,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit
) {
    val paperSize by viewModel.paperSize.collectAsState()
    val printers by viewModel.pairedPrinters.collectAsState()
    val selectedPrinter by viewModel.selectedPrinter.collectAsState()
    val storeSettings by viewModel.storeSettings.collectAsState()

    var isEditMode by remember { mutableStateOf(false) }
    var useSolidGraphic by remember { mutableStateOf(true) }
    var notaDraft by remember(txWithItems, storeSettings) {
        mutableStateOf(ThermalPrinterHelper.createNotaDraft(txWithItems, storeSettings))
    }

    val previewBitmap = remember(notaDraft, paperSize) {
        ThermalPrinterHelper.renderNotaBitmap(notaDraft, paperSize)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cetak Nota Thermal") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Ukuran Kertas Printer:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThermalPaperSize.entries.forEach { size ->
                        FilterChip(
                            selected = paperSize == size,
                            onClick = { viewModel.setPaperSize(size) },
                            label = { Text(if (size == ThermalPaperSize.MM_50) "50mm" else "80mm") }
                        )
                    }
                }

                Text("Mode Cetak:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = useSolidGraphic,
                        onClick = { useSolidGraphic = true },
                        label = { Text("Garis Sambung") }
                    )
                    FilterChip(
                        selected = !useSolidGraphic,
                        onClick = { useSolidGraphic = false },
                        label = { Text("Teks Biasa") }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Printer Bluetooth:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    TextButton(onClick = onRequestPermission) { Text("Refresh") }
                }

                if (printers.isEmpty()) {
                    Text(
                        "Tidak ada printer terhubung. Pastikan Bluetooth aktif & printer sudah di-pair di Pengaturan HP.",
                        fontSize = 12.sp,
                        color = Color.Red
                    )
                } else {
                    printers.forEach { device ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.selectPrinter(device) }
                        ) {
                            RadioButton(
                                selected = selectedPrinter?.address == device.address,
                                onClick = { viewModel.selectPrinter(device) }
                            )
                            Text("${device.name ?: "Printer"} (${device.address})", fontSize = 13.sp)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Preview Nota:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row {
                        if (isEditMode) {
                            TextButton(
                                onClick = {
                                    notaDraft = ThermalPrinterHelper.createNotaDraft(
                                        txWithItems,
                                        storeSettings
                                    )
                                }
                            ) {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset", fontSize = 12.sp)
                            }
                        }
                        TextButton(onClick = { isEditMode = !isEditMode }) {
                            Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isEditMode) "Lihat Preview" else "Edit Isi Nota", fontSize = 12.sp)
                        }
                    }
                }

                if (isEditMode) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = notaDraft.storeName,
                            onValueChange = { notaDraft = notaDraft.copy(storeName = it) },
                            label = { Text("Nama Toko") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = notaDraft.ownerPhone,
                            onValueChange = { notaDraft = notaDraft.copy(ownerPhone = it) },
                            label = { Text("No. HP Toko / Owner") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = notaDraft.storeAddress,
                            onValueChange = { notaDraft = notaDraft.copy(storeAddress = it) },
                            label = { Text("Alamat Toko") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = notaDraft.customerName,
                            onValueChange = { notaDraft = notaDraft.copy(customerName = it) },
                            label = { Text("Penerima") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = notaDraft.extraNote,
                            onValueChange = { notaDraft = notaDraft.copy(extraNote = it) },
                            label = { Text("Catatan Tambahan di Nota") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = notaDraft.parafLabel,
                            onValueChange = { notaDraft = notaDraft.copy(parafLabel = it) },
                            label = { Text("Teks Paraf") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = notaDraft.footerText,
                            onValueChange = { notaDraft = notaDraft.copy(footerText = it) },
                            label = { Text("Teks Penutup") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color.LightGray)
                            .background(Color.White)
                            .padding(4.dp)
                    ) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Preview Nota",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    viewModel.printNota(notaDraft, useSolidGraphic) { success, msg ->
                        onMessage(msg)
                        if (success) onDismiss()
                    }
                }
            ) {
                Icon(Icons.Default.Print, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Cetak")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tutup") }
        }
    )
}
