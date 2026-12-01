package com.example.kasiroffline.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kasiroffline.printer.StoreSettings

@Composable
fun StoreSettingsDialog(
    viewModel: PosViewModel,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val current by viewModel.storeSettings.collectAsState()

    var storeName by remember { mutableStateOf(current.storeName) }
    var ownerName by remember { mutableStateOf(current.ownerName) }
    var ownerPhone by remember { mutableStateOf(current.ownerPhone) }
    var storeAddress by remember { mutableStateOf(current.storeAddress) }
    var receiptTitle by remember { mutableStateOf(current.receiptTitle) }
    var showParaf by remember { mutableStateOf(current.showParaf) }
    var parafLabel by remember { mutableStateOf(current.parafLabel) }
    var footerText by remember { mutableStateOf(current.footerText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan Toko & Nota") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = storeName,
                    onValueChange = { storeName = it },
                    label = { Text("Nama Toko") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { ownerName = it },
                    label = { Text("Nama Owner (Opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ownerPhone,
                    onValueChange = { ownerPhone = it },
                    label = { Text("No. HP Owner / Toko") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = storeAddress,
                    onValueChange = { storeAddress = it },
                    label = { Text("Alamat Toko") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = receiptTitle,
                    onValueChange = { receiptTitle = it },
                    label = { Text("Judul Nota") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showParaf = !showParaf },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Tampilkan Paraf (kiri bawah)", fontSize = 14.sp)
                    Switch(checked = showParaf, onCheckedChange = { showParaf = it })
                }
                if (showParaf) {
                    OutlinedTextField(
                        value = parafLabel,
                        onValueChange = { parafLabel = it },
                        label = { Text("Teks Paraf") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = footerText,
                    onValueChange = { footerText = it },
                    label = { Text("Teks Penutup Nota") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    viewModel.saveStoreSettings(
                        StoreSettings(
                            storeName = storeName.ifBlank { "TOKO" },
                            ownerName = ownerName,
                            ownerPhone = ownerPhone,
                            storeAddress = storeAddress,
                            receiptTitle = receiptTitle,
                            showParaf = showParaf,
                            parafLabel = parafLabel.ifBlank { "Paraf Penerima:" },
                            footerText = footerText
                        )
                    )
                    onSaved()
                }
            ) { Text("Simpan") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
