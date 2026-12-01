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

// ==========================================
// TAB 1: KASIR PENJUALAN
// ==========================================
@Composable
fun CashierTab(
    viewModel: PosViewModel,
    onMessage: (String) -> Unit,
    onCheckoutSuccess: (TransactionWithItems) -> Unit
) {
    val products by viewModel.products.collectAsState()
    val customers by viewModel.customers.collectAsState()
    val cart by viewModel.cart.collectAsState()
    val cartTotal by viewModel.cartTotal.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var showCheckoutDialog by remember { mutableStateOf(false) }

    val filteredProducts = remember(products, searchQuery) {
        if (searchQuery.isBlank()) products
        else products.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            placeholder = { Text("Cari barang...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true
        )

        if (filteredProducts.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Belum ada barang. Tambahkan di tab Stok.", color = Color.Gray)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredProducts, key = { it.id }) { product ->
                    val inCartQty = cart.find { it.product.id == product.id }?.qty ?: 0
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(product.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                Text(rupiah(product.price), color = MaterialTheme.colorScheme.primary)
                                Text(
                                    "Stok: ${product.stock} ${product.unit}",
                                    fontSize = 12.sp,
                                    color = if (product.stock <= 3) Color.Red else Color.Gray
                                )
                            }

                            if (inCartQty > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { viewModel.decrementCart(product.id) }) {
                                        Icon(Icons.Default.RemoveCircleOutline, "Kurang")
                                    }
                                    Text("$inCartQty", fontWeight = FontWeight.Bold)
                                    IconButton(onClick = {
                                        viewModel.addToCart(product)?.let(onMessage)
                                    }) {
                                        Icon(Icons.Default.AddCircleOutline, "Tambah")
                                    }
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = { viewModel.addToCart(product)?.let(onMessage) },
                                    enabled = product.stock > 0
                                ) {
                                    Text(if (product.stock > 0) "+ Keranjang" else "Habis")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (cart.isNotEmpty()) {
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("${cart.sumOf { it.qty }} item di keranjang", fontSize = 12.sp)
                        Text(
                            rupiah(cartTotal),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.clearCart() }) {
                            Text("Batal")
                        }
                        Button(onClick = { showCheckoutDialog = true }) {
                            Text("Bayar")
                        }
                    }
                }
            }
        }
    }

    if (showCheckoutDialog) {
        CheckoutDialog(
            total = cartTotal,
            customers = customers,
            onDismiss = { showCheckoutDialog = false },
            onConfirm = { customer, method, paidAmount ->
                viewModel.checkout(
                    customer = customer,
                    paymentMethod = method,
                    paidAmount = paidAmount,
                    onSuccess = { savedTx ->
                        showCheckoutDialog = false
                        onMessage("Transaksi ${savedTx.transaction.invoiceNumber} tersimpan!")
                        onCheckoutSuccess(savedTx)
                    },
                    onError = onMessage
                )
            }
        )
    }
}

@Composable
fun CheckoutDialog(
    total: Long,
    customers: List<CustomerEntity>,
    onDismiss: () -> Unit,
    onConfirm: (CustomerEntity?, PaymentMethod, Long) -> Unit
) {
    var selectedMethod by remember { mutableStateOf(PaymentMethod.TUNAI) }
    var selectedCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var paidInput by remember { mutableStateOf(total.toString()) }
    var showCustomerPicker by remember { mutableStateOf(false) }

    val paidLong = paidInput.toLongOrNull() ?: 0L
    val change = (paidLong - total).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pembayaran") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Total Belanja: ${rupiah(total)}", fontWeight = FontWeight.Bold, fontSize = 18.sp)

                Text("Metode Pembayaran:", fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedMethod == PaymentMethod.TUNAI,
                        onClick = { selectedMethod = PaymentMethod.TUNAI },
                        label = { Text("Tunai") }
                    )
                    FilterChip(
                        selected = selectedMethod == PaymentMethod.BAYAR_NANTI,
                        onClick = { selectedMethod = PaymentMethod.BAYAR_NANTI },
                        label = { Text("Bayar Nanti") }
                    )
                }

                OutlinedButton(
                    onClick = { showCustomerPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Person, null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        selectedCustomer?.name
                            ?: if (selectedMethod == PaymentMethod.BAYAR_NANTI)
                                "Pilih Penerima / Pelanggan (Wajib)"
                            else
                                "Pelanggan Umum (Opsional)"
                    )
                }

                if (selectedMethod == PaymentMethod.TUNAI) {
                    OutlinedTextField(
                        value = paidInput,
                        onValueChange = { paidInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Uang Diterima (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Kembalian: ${rupiah(change)}", fontWeight = FontWeight.SemiBold)
                } else {
                    Text(
                        "Transaksi ini akan dicatat sebagai Piutang (BELUM LUNAS) atas nama penerima terpilih.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedCustomer, selectedMethod, paidLong) }) {
                Text("Simpan & Lanjut")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )

    if (showCustomerPicker) {
        AlertDialog(
            onDismissRequest = { showCustomerPicker = false },
            title = { Text("Pilih Pelanggan / Penerima") },
            text = {
                if (customers.isEmpty()) {
                    Text("Belum ada data pelanggan. Tambahkan di tab Pelanggan terlebih dahulu.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        if (selectedMethod == PaymentMethod.TUNAI) {
                            item {
                                ListItem(
                                    headlineContent = { Text("Pelanggan Umum") },
                                    modifier = Modifier.clickable {
                                        selectedCustomer = null
                                        showCustomerPicker = false
                                    }
                                )
                            }
                        }
                        items(customers) { cust ->
                            ListItem(
                                headlineContent = { Text(cust.name) },
                                supportingContent = { if (cust.phone.isNotBlank()) Text(cust.phone) },
                                modifier = Modifier.clickable {
                                    selectedCustomer = cust
                                    showCustomerPicker = false
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCustomerPicker = false }) { Text("Tutup") }
            }
        )
    }
}

// ==========================================
// TAB 2: STOK BARANG
// ==========================================
@Composable
fun StockTab(viewModel: PosViewModel) {
    val products by viewModel.products.collectAsState()
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editingProduct = null
                showForm = true
            }) {
                Icon(Icons.Default.Add, "Tambah Barang")
            }
        }
    ) { padding ->
        if (products.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Stok barang masih kosong", color = Color.Gray)
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(products, key = { it.id }) { item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Text("${rupiah(item.price)} / ${item.unit}")
                                    Text("Sisa Stok: ${item.stock} ${item.unit}", fontWeight = FontWeight.Medium)
                                }
                                IconButton(onClick = {
                                    editingProduct = item
                                    showForm = true
                                }) {
                                    Icon(Icons.Default.Edit, "Edit")
                                }
                                IconButton(onClick = { viewModel.deleteProduct(item) }) {
                                    Icon(Icons.Default.Delete, "Hapus", tint = Color.Red)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { viewModel.addStock(item.id, 1) }) {
                                    Text("+1 Stok")
                                }
                                OutlinedButton(onClick = { viewModel.addStock(item.id, 10) }) {
                                    Text("+10 Stok")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        ProductFormDialog(
            initial = editingProduct,
            onDismiss = { showForm = false },
            onSave = { name, price, stock, unit ->
                viewModel.saveProduct(editingProduct?.id, name, price, stock, unit)
                showForm = false
            }
        )
    }
}

@Composable
fun ProductFormDialog(
    initial: ProductEntity?,
    onDismiss: () -> Unit,
    onSave: (String, Long, Int, String) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var price by remember { mutableStateOf(initial?.price?.toString() ?: "") }
    var stock by remember { mutableStateOf(initial?.stock?.toString() ?: "") }
    var unit by remember { mutableStateOf(initial?.unit ?: "pcs") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Barang" else "Edit Barang") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Barang") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = price,
                    onValueChange = { price = it.filter { c -> c.isDigit() } },
                    label = { Text("Harga Jual (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = stock,
                    onValueChange = { stock = it.filter { c -> c.isDigit() } },
                    label = { Text("Jumlah Stok") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text("Satuan (pcs/kg/dus)") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = price.toLongOrNull() ?: 0L
                    val s = stock.toIntOrNull() ?: 0
                    if (name.isNotBlank()) onSave(name, p, s, unit)
                }
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

// ==========================================
// TAB 3: PELANGGAN & PIUTANG
// ==========================================
@Composable
fun CustomerTab(viewModel: PosViewModel) {
    val customers by viewModel.customers.collectAsState()
    val transactions by viewModel.transactions.collectAsState()

    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CustomerEntity?>(null) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editing = null
                showForm = true
            }) {
                Icon(Icons.Default.PersonAdd, "Tambah Pelanggan")
            }
        }
    ) { padding ->
        if (customers.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Belum ada data pelanggan", color = Color.Gray)
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(customers, key = { it.id }) { cust ->
                    val unpaidTotal = transactions
                        .filter { it.transaction.customerId == cust.id && it.transaction.status == "BELUM_LUNAS" }
                        .sumOf { it.transaction.totalAmount }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cust.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                if (cust.phone.isNotBlank()) Text("HP: ${cust.phone}", fontSize = 13.sp)
                                if (cust.notes.isNotBlank()) Text(cust.notes, fontSize = 12.sp, color = Color.Gray)
                                if (unpaidTotal > 0) {
                                    Text(
                                        "Belum Lunas: ${rupiah(unpaidTotal)}",
                                        color = Color.Red,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                            IconButton(onClick = {
                                editing = cust
                                showForm = true
                            }) {
                                Icon(Icons.Default.Edit, "Edit")
                            }
                            IconButton(onClick = { viewModel.deleteCustomer(cust) }) {
                                Icon(Icons.Default.Delete, "Hapus", tint = Color.Red)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        var name by remember { mutableStateOf(editing?.name ?: "") }
        var phone by remember { mutableStateOf(editing?.phone ?: "") }
        var notes by remember { mutableStateOf(editing?.notes ?: "") }

        AlertDialog(
            onDismissRequest = { showForm = false },
            title = { Text(if (editing == null) "Tambah Pelanggan" else "Edit Pelanggan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Pelanggan") })
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("No. HP") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                    )
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Catatan / Alamat") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        viewModel.saveCustomer(editing?.id, name, phone, notes)
                        showForm = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showForm = false }) { Text("Batal") } }
        )
    }
}

// ==========================================
// TAB 4: RIWAYAT TRANSAKSI, HAPUS & CETAK NOTA
// ==========================================
@Composable
fun HistoryTab(
    viewModel: PosViewModel,
    onOpenPrintDialog: (TransactionWithItems) -> Unit,
    onMessage: (String) -> Unit
) {
    val transactions by viewModel.transactions.collectAsState()
    var filterUnpaidOnly by remember { mutableStateOf(false) }
    var txToDelete by remember { mutableStateOf<TransactionWithItems?>(null) }

    val displayed = remember(transactions, filterUnpaidOnly) {
        if (filterUnpaidOnly) transactions.filter { it.transaction.status == "BELUM_LUNAS" }
        else transactions
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !filterUnpaidOnly,
                onClick = { filterUnpaidOnly = false },
                label = { Text("Semua (${transactions.size})") }
            )
            FilterChip(
                selected = filterUnpaidOnly,
                onClick = { filterUnpaidOnly = true },
                label = {
                    val count = transactions.count { it.transaction.status == "BELUM_LUNAS" }
                    Text("Belum Lunas ($count)")
                }
            )
        }

        if (displayed.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Belum ada transaksi", color = Color.Gray)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(displayed, key = { it.transaction.id }) { txWithItems ->
                    val tx = txWithItems.transaction
                    val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
                        .format(Date(tx.createdAt))
                    val isUnpaid = tx.status == "BELUM_LUNAS"

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(tx.invoiceNumber, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (isUnpaid) "BELUM LUNAS" else "LUNAS",
                                    color = if (isUnpaid) Color.Red else Color(0xFF2E7D32),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                            Text("Penerima: ${tx.customerName}")
                            Text("Metode: ${if (tx.paymentMethod == "TUNAI") "Tunai" else "Bayar Nanti"}")
                            Text(dateStr, fontSize = 12.sp, color = Color.Gray)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Total: ${rupiah(tx.totalAmount)}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )

                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(onClick = { onOpenPrintDialog(txWithItems) }) {
                                    Icon(Icons.Default.Print, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cetak")
                                }
                                if (isUnpaid) {
                                    Button(onClick = { viewModel.markAsPaid(tx.id) }) {
                                        Text("Lunasi")
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                OutlinedButton(
                                    onClick = { txToDelete = txWithItems },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red)
                                ) {
                                    Icon(Icons.Default.Delete, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Hapus")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    txToDelete?.let { target ->
        var restoreStock by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { txToDelete = null },
            title = { Text("Hapus Riwayat Nota?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Nota ${target.transaction.invoiceNumber} (${rupiah(target.transaction.totalAmount)}) akan dihapus permanen."
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { restoreStock = !restoreStock }
                    ) {
                        Checkbox(
                            checked = restoreStock,
                            onCheckedChange = { restoreStock = it }
                        )
                        Text(
                            "Kembalikan stok barang (cocok untuk hapus percobaan)",
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTransaction(target, restoreStock)
                        txToDelete = null
                        onMessage(
                            if (restoreStock) "Riwayat dihapus & stok dikembalikan"
                            else "Riwayat berhasil dihapus"
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { txToDelete = null }) { Text("Batal") }
            }
        )
    }
}

// ==========================================
// DIALOG PREVIEW FONT BAWAAN HP, EDIT ISI NOTA & CETAK
// ==========================================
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
