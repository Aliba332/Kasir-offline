package com.example.kasiroffline.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.example.kasiroffline.data.TransactionWithItems
import com.example.kasiroffline.printer.ThermalPrinterHelper
import kotlinx.coroutines.launch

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
