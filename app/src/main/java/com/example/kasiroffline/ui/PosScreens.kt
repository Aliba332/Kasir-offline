package com.example.kasiroffline.ui

import android.annotation.SuppressLint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kasiroffline.data.*
import com.example.kasiroffline.printer.StoreSettings
import com.example.kasiroffline.printer.ThermalPaperSize
import com.example.kasiroffline.printer.ThermalPrinterHelper
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun rupiah(amount: Long): String = "Rp ${ThermalPrinterHelper.formatMoney(amount)}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosMainApp(
    viewModel: PosViewModel,
    onRequestBluetoothPermission: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var receiptToPrint by remember { mutableStateOf<TransactionWithItems?>(null) }
    var showStoreSettings by remember { mutableStateOf(false) }

    val showToast: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (selectedTab) {
                            0 -> "Kasir Penjualan"
                            1 -> "Stok Barang"
                            2 -> "Data Pelanggan"
                            else -> "Riwayat & Cetak"
                        },
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(onClick = { showStoreSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Pengaturan Toko & Nota")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.PointOfSale, null) },
                    label = { Text("Kasir") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Inventory2, null) },
                    label = { Text("Stok") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.People, null) },
                    label = { Text("Pelanggan") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.ReceiptLong, null) },
                    label = { Text("Riwayat") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (selectedTab) {
                0 -> CashierTab(
                    viewModel = viewModel,
                    onMessage = showToast,
                    onCheckoutSuccess = { savedTx -> receiptToPrint = savedTx }
                )
                1 -> StockTab(viewModel = viewModel)
                2 -> CustomerTab(viewModel = viewModel)
                3 -> HistoryTab(
                    viewModel = viewModel,
                    onOpenPrintDialog = { tx ->
                        onRequestBluetoothPermission()
                        viewModel.refreshPrinters()
                        receiptToPrint = tx
                    },
                    onMessage = showToast
                )
            }
        }
    }

    if (showStoreSettings) {
        StoreSettingsDialog(
            viewModel = viewModel,
            onDismiss = { showStoreSettings = false },
            onSaved = {
                showStoreSettings = false
                showToast("Pengaturan toko & nota berhasil disimpan")
            }
        )
    }

    receiptToPrint?.let { tx ->
        PrintReceiptDialog(
            txWithItems = tx,
            viewModel = viewModel,
            onRequestPermission = {
                onRequestBluetoothPermission()
                viewModel.refreshPrinters()
            },
            onDismiss = { receiptToPrint = null },
            onMessage = showToast
        )
    }
}

// ==========================================
// DIALOG PENGATURAN TOKO, OWNER & NOTA
// ==========================================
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
                    keyboardOptions
