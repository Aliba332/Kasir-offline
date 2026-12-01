package com.example.kasiroffline.ui

import android.app.Application
import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.kasiroffline.data.*
import com.example.kasiroffline.printer.NotaDraft
import com.example.kasiroffline.printer.StoreSettings
import com.example.kasiroffline.printer.ThermalPaperSize
import com.example.kasiroffline.printer.ThermalPrinterHelper
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CartItem(
    val product: ProductEntity,
    val qty: Int
) {
    val subtotal: Long get() = product.price * qty
}

enum class PaymentMethod { TUNAI, BAYAR_SEBAGIAN, BAYAR_NANTI }

class PosViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = AppDatabase.getInstance(application).appDao()
    private val prefs = application.getSharedPreferences("kasir_store_settings", Context.MODE_PRIVATE)

    private val _storeSettings = MutableStateFlow(loadSettings())
    val storeSettings: StateFlow<StoreSettings> = _storeSettings.asStateFlow()

    val products: StateFlow<List<ProductEntity>> = dao.getAllProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<CustomerEntity>> = dao.getAllCustomers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<TransactionWithItems>> = dao.getAllTransactionsWithItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cart = MutableStateFlow<List<CartItem>>(emptyList())
    val cart: StateFlow<List<CartItem>> = _cart.asStateFlow()

    val cartTotal: StateFlow<Long> = _cart
        .map { list -> list.sumOf { it.subtotal } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    private val _paperSize = MutableStateFlow(loadPaperSize())
    val paperSize: StateFlow<ThermalPaperSize> = _paperSize.asStateFlow()

    private val _pairedPrinters = MutableStateFlow<List<BluetoothDevice>>(emptyList())
    val pairedPrinters: StateFlow<List<BluetoothDevice>> = _pairedPrinters.asStateFlow()

    private val _selectedPrinter = MutableStateFlow<BluetoothDevice?>(null)
    val selectedPrinter: StateFlow<BluetoothDevice?> = _selectedPrinter.asStateFlow()

    private fun loadSettings(): StoreSettings {
        return StoreSettings(
            storeName = prefs.getString("store_name", "TOKO MAJU JAYA") ?: "TOKO MAJU JAYA",
            ownerName = prefs.getString("owner_name", "") ?: "",
            ownerPhone = prefs.getString("owner_phone", "") ?: "",
            storeAddress = prefs.getString("store_address", "") ?: "",
            receiptTitle = prefs.getString("receipt_title", "NOTA PENJUALAN") ?: "NOTA PENJUALAN",
            showParaf = prefs.getBoolean("show_paraf", true),
            parafLabel = prefs.getString("paraf_label", "Paraf Penerima:") ?: "Paraf Penerima:",
            footerText = prefs.getString("footer_text", "Terima Kasih") ?: "Terima Kasih"
        )
    }

    private fun loadPaperSize(): ThermalPaperSize {
        val saved = prefs.getString("paper_size", ThermalPaperSize.MM_50.name)
        return ThermalPaperSize.entries.find { it.name == saved } ?: ThermalPaperSize.MM_50
    }

    fun saveStoreSettings(settings: StoreSettings) {
        _storeSettings.value = settings
        prefs.edit()
            .putString("store_name", settings.storeName.trim())
            .putString("owner_name", settings.ownerName.trim())
            .putString("owner_phone", settings.ownerPhone.trim())
            .putString("store_address", settings.storeAddress.trim())
            .putString("receipt_title", settings.receiptTitle.trim())
            .putBoolean("show_paraf", settings.showParaf)
            .putString("paraf_label", settings.parafLabel.trim())
            .putString("footer_text", settings.footerText.trim())
            .apply()
    }

    // --- KERANJANG ---
    fun addToCart(product: ProductEntity): String? {
        if (product.stock <= 0) return "Stok ${product.name} habis!"
        val currentList = _cart.value.toMutableList()
        val idx = currentList.indexOfFirst { it.product.id == product.id }
        if (idx >= 0) {
            val currentItem = currentList[idx]
            if (currentItem.qty + 1 > product.stock) {
                return "Stok ${product.name} tersisa ${product.stock} ${product.unit}"
            }
            currentList[idx] = currentItem.copy(qty = currentItem.qty + 1)
        } else {
            currentList.add(CartItem(product, 1))
        }
        _cart.value = currentList
        return null
    }

    fun decrementCart(productId: Long) {
        val currentList = _cart.value.toMutableList()
        val idx = currentList.indexOfFirst { it.product.id == productId }
        if (idx >= 0) {
            val item = currentList[idx]
            if (item.qty > 1) {
                currentList[idx] = item.copy(qty = item.qty - 1)
            } else {
                currentList.removeAt(idx)
            }
            _cart.value = currentList
        }
    }

    fun clearCart() {
        _cart.value = emptyList()
    }

    // --- CHECKOUT & RIWAYAT ---
    fun checkout(
        customer: CustomerEntity?,
        paymentMethod: PaymentMethod,
        paidAmount: Long,
        onSuccess: (TransactionWithItems) -> Unit,
        onError: (String) -> Unit
    ) {
        val currentCart = _cart.value
        if (currentCart.isEmpty()) {
            onError("Keranjang masih kosong")
            return
        }
        if (paymentMethod != PaymentMethod.TUNAI && customer == null) {
            onError("Pembayaran 'Bayar Sebagian' / 'Bayar Nanti' wajib memilih pelanggan!")
            return
        }
        val total = currentCart.sumOf { it.subtotal }
        if (paymentMethod == PaymentMethod.TUNAI && paidAmount < total) {
            onError("Nominal pembayaran tunai kurang dari total belanja!")
            return
        }
        if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN) {
            if (paidAmount <= 0L) {
                onError("Masukkan nominal bayar sebagian (lebih dari Rp 0)")
                return
            }
            if (paidAmount >= total) {
                onError("Nominal sudah mencapai total belanja. Gunakan metode Tunai.")
                return
            }
        }

        val now = System.currentTimeMillis()
        val invCode = "INV-" + SimpleDateFormat("yyMMddHHmmss", Locale.getDefault()).format(Date(now))

        val methodStr = when (paymentMethod) {
            PaymentMethod.TUNAI -> "TUNAI"
            PaymentMethod.BAYAR_SEBAGIAN -> "BAYAR_SEBAGIAN"
            PaymentMethod.BAYAR_NANTI -> "BAYAR_NANTI"
        }
        val isTunai = paymentMethod == PaymentMethod.TUNAI
        val savedPaid = when (paymentMethod) {
            PaymentMethod.TUNAI -> paidAmount
            PaymentMethod.BAYAR_SEBAGIAN -> paidAmount
            PaymentMethod.BAYAR_NANTI -> 0L
        }
        val savedChange = if (isTunai) (paidAmount - total).coerceAtLeast(0L) else 0L

        val txEntity = TransactionEntity(
            invoiceNumber = invCode,
            customerId = customer?.id,
            customerName = customer?.name ?: "Pelanggan Umum",
            totalAmount = total,
            paidAmount = savedPaid,
            changeAmount = savedChange,
            paymentMethod = methodStr,
            status = if (isTunai) "LUNAS" else "BELUM_LUNAS",
            createdAt = now
        )

        val itemEntities = currentCart.map {
            TransactionItemEntity(
                productId = it.product.id,
                productName = it.product.name,
                qty = it.qty,
                priceAtSale = it.product.price,
                subtotal = it.subtotal
            )
        }

        viewModelScope.launch {
            try {
                val txId = dao.checkoutTransaction(txEntity, itemEntities)
                _cart.value = emptyList()
                val savedTx = TransactionWithItems(
                    transaction = txEntity.copy(id = txId),
                    items = itemEntities.map { it.copy(transactionId = txId) }
                )
                onSuccess(savedTx)
            } catch (e: Exception) {
                onError(e.message ?: "Gagal menyimpan transaksi")
            }
        }
    }

    fun addPayment(txId: Long, amount: Long) {
        if (amount <= 0L) return
        viewModelScope.launch { dao.addPayment(txId, amount) }
    }

    fun deleteTransaction(txWithItems: TransactionWithItems, restoreStock: Boolean) {
        viewModelScope.launch {
            dao.deleteTransactionWithOption(txWithItems, restoreStock)
        }
    }

    // --- STOK BARANG ---
    fun saveProduct(id: Long?, name: String, price: Long, stock: Int, unit: String) {
        viewModelScope.launch {
            dao.upsertProduct(
                ProductEntity(
                    id = id ?: 0L,
                    name = name.trim(),
                    price = price,
                    stock = stock,
                    unit = unit.ifBlank { "pcs" }.trim()
                )
            )
        }
    }

    fun addStock(productId: Long, delta: Int) {
        viewModelScope.launch { dao.addStock(productId, delta) }
    }

    fun deleteProduct(product: ProductEntity) {
        viewModelScope.launch { dao.deleteProduct(product) }
    }

    // --- PELANGGAN ---
    fun saveCustomer(id: Long?, name: String, phone: String, notes: String) {
        viewModelScope.launch {
            dao.upsertCustomer(
                CustomerEntity(
                    id = id ?: 0L,
                    name = name.trim(),
                    phone = phone.trim(),
                    notes = notes.trim()
                )
            )
        }
    }

    fun deleteCustomer(customer: CustomerEntity) {
        viewModelScope.launch { dao.deleteCustomer(customer) }
    }

    // --- PRINTER ---
    fun setPaperSize(size: ThermalPaperSize) {
        _paperSize.value = size
        prefs.edit().putString("paper_size", size.name).apply()
    }

    fun refreshPrinters() {
        val list = ThermalPrinterHelper.getPairedPrinters(getApplication())
        _pairedPrinters.value = list
        if (_selectedPrinter.value == null && list.isNotEmpty()) {
            _selectedPrinter.value = list.first()
        }
    }

    fun selectPrinter(device: BluetoothDevice) {
        _selectedPrinter.value = device
    }

    fun printNota(
        draft: NotaDraft,
        useSolidLineGraphic: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        val printer = _selectedPrinter.value
        if (printer == null) {
            onResult(false, "Pilih printer Bluetooth terlebih dahulu")
            return
        }
        viewModelScope.launch {
            val res = if (useSolidLineGraphic) {
                ThermalPrinterHelper.printNotaBitmap(
                    context = getApplication(),
                    device = printer,
                    draft = draft,
                    paperSize = _paperSize.value
                )
            } else {
                ThermalPrinterHelper.printNotaPlainText(
                    context = getApplication(),
                    device = printer,
                    draft = draft,
                    paperSize = _paperSize.value
                )
            }
            res.onSuccess { msg -> onResult(true, msg) }
                .onFailure { err -> onResult(false, "Gagal cetak: ${err.message}") }
        }
    }
}
