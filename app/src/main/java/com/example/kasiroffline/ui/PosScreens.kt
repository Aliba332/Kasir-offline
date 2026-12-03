package com.example.kasiroffline.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kasiroffline.data.TransactionWithItems
import com.example.kasiroffline.printer.NotaDraft
import com.example.kasiroffline.printer.ThermalPrinterHelper
import kotlinx.coroutines.launch

fun rupiah(amount: Long): String = "Rp ${ThermalPrinterHelper.formatMoney(amount)}"

@Composable
fun SalesSummaryCard(transactions: List<TransactionWithItems>) {
    val totalPenjualan = remember(transactions) {
        transactions.sumOf { it.transaction.totalAmount }
    }
    val totalBayarLunas = remember(transactions) {
        transactions.sumOf { txW ->
            val tx = txW.transaction
            if (tx.status == "LUNAS") tx.totalAmount
            else tx.paidAmount.coerceAtMost(tx.totalAmount)
        }
    }
    val totalPiutang = remember(transactions) {
        (totalPenjualan - totalBayarLunas).coerceAtLeast(0L)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Total Penjualan", fontSize = 11.sp, color = Color.Gray, maxLines = 1)
                Text(
                    rupiah(totalPenjualan),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Total Piutang", fontSize = 11.sp, color = Color.Gray, maxLines = 1)
                Text(
                    rupiah(totalPiutang),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Red,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Total Bayar Lunas", fontSize = 11.sp, color = Color.Gray, maxLines = 1)
                Text(
                    rupiah(totalBayarLunas),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF2E7D32),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosMainApp(
    viewModel: PosViewModel,
    onRequestBluetoothPermission: () -> Unit
) {
    val isActivated by viewModel.isActivated.collectAsState()

    if (!isActivated) {
        ActivationScreen(viewModel = viewModel)
        return
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val storeSettings by viewModel.storeSettings.collectAsState()

    var notaToPrint by remember { mutableStateOf<NotaDraft?>(null) }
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
                            0 -> "Penjualan"
                            1 -> "Pembelian"
                            2 -> "Pemasok"
                            3 -> "Pelanggan"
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
                    label = { Text("Penjualan", fontSize = 10.sp, maxLines = 1, softWrap = false) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.ShoppingCart, null) },
                    label = { Text("Pembelian", fontSize = 10.sp, maxLines = 1, softWrap = false) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Store, null) },
                    label = { Text("Pemasok", fontSize = 10.sp, maxLines = 1, softWrap = false) }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.People, null) },
                    label = { Text("Pelanggan", fontSize = 10.sp, maxLines = 1, softWrap = false) }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.ReceiptLong, null) },
                    label = { Text("Riwayat", fontSize = 10.sp, maxLines = 1, softWrap = false) }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (selectedTab) {
                0 -> CashierTab(
                    viewModel = viewModel,
                    onMessage = showToast,
                    onCheckoutSuccess = { savedTx ->
                        onRequestBluetoothPermission()
                        viewModel.refreshPrinters()
                        notaToPrint = ThermalPrinterHelper.createNotaDraft(savedTx, storeSettings)
                    }
                )
                1 -> StockTab(
                    viewModel = viewModel,
                    onMessage = showToast,
                    onOpenPrintPurchase = { savedPurchase ->
                        onRequestBluetoothPermission()
                        viewModel.refreshPrinters()
                        notaToPrint = ThermalPrinterHelper.createPurchaseNotaDraft(savedPurchase, storeSettings)
                    }
                )
                2 -> SupplierTab(viewModel = viewModel)
                3 -> CustomerTab(viewModel = viewModel)
                4 -> HistoryTab(
                    viewModel = viewModel,
                    onOpenPrintDialog = { tx ->
                        onRequestBluetoothPermission()
                        viewModel.refreshPrinters()
                        notaToPrint = ThermalPrinterHelper.createNotaDraft(tx, storeSettings)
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

    notaToPrint?.let { draft ->
        PrintReceiptDialog(
            initialDraft = draft,
            viewModel = viewModel,
            onRequestPermission = {
                onRequestBluetoothPermission()
                viewModel.refreshPrinters()
            },
            onDismiss = { notaToPrint = null },
            onMessage = showToast
        )
    }
}
