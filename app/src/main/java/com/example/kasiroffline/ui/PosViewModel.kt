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
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CartItem(
    val product: ProductEntity,
    val qty: Int,
    val unitPrice: Long = product.price
) {
    val subtotal: Long get() = unitPrice * qty
}

data class PurchaseCartItem(
    val product: ProductEntity,
    val qty: Int,
    val unitPrice: Long
) {
    val subtotal: Long get() = unitPrice * qty
}

enum class PaymentMethod { TUNAI, BAYAR_SEBAGIAN, BAYAR_NANTI }

class PosViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = AppDatabase.getInstance(application).appDao()
    private val prefs = application.getSharedPreferences("kasir_store_settings", Context.MODE_PRIVATE)
    private val activationPrefs = application.getSharedPreferences("zales_activation_prefs", Context.MODE_PRIVATE)

    private val _isActivated = MutableStateFlow(activationPrefs.getBoolean("app_activated", false))
    val isActivated: StateFlow<Boolean> = _isActivated.asStateFlow()

    private val _deviceCode = MutableStateFlow(getOrCreateDeviceCode())
    val deviceCode: StateFlow<String> = _deviceCode.asStateFlow()

    private fun getOrCreateDeviceCode(): String {
        val saved = activationPrefs.getString("device_code", null)
        if (!saved.isNullOrBlank() && saved.length == 8) return saved
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val rng = SecureRandom()
        val generated = (1..8).map { chars[rng.nextInt(chars.length)] }.joinToString("")
        activationPrefs.edit().putString("device_code", generated).apply()
        return generated
    }

    fun tryActivate(inputCode: String): Boolean {
        val cleanInput = inputCode.trim().uppercase()
        val expected = computeActivationKey(_deviceCode.value)
        return if (cleanInput == expected) {
            activationPrefs.edit().putBoolean("app_activated", true).apply()
            _isActivated.value = true
            true
        } else {
            false
        }
    }

    private fun computeActivationKey(deviceCode: String): String {
        val raw = "$deviceCode-RAHASIA_SUPER_AMAN_2026"
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
        val hex = bytes.joinToString("") { "%02X".format(it) }
        val first8 = hex.substring(0, 8)
        return "${first8.substring(0, 4)}-${first8.substring(4, 8)}"
    }

    private val _storeSettings = MutableStateFlow(loadSettings())
    val storeSettings: StateFlow<StoreSettings> = _storeSettings.asStateFlow()

    val products: StateFlow<List<ProductEntity>> = dao.getAllProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<CustomerEntity>> = dao.getAllCustomers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val suppliers: StateFlow<List<SupplierEntity>> = dao.getAllSuppliers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<TransactionWithItems>> = dao.getAllTransactionsWithItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchases: StateFlow<List<PurchaseWithItems>> = dao.getAllPurchasesWithItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cart = MutableStateFlow<List<CartItem>>(emptyList())
    val cart: StateFlow<List<CartItem>> = _cart.asStateFlow()

    val cartTotal: StateFlow<Long> = _cart
        .map { list -> list.sumOf { it.subtotal } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    private val _purchaseCart = MutableStateFlow<List<PurchaseCartItem>>(emptyList())
    val purchaseCart: StateFlow<List<PurchaseCartItem>> = _purchaseCart.asStateFlow()

    val purchaseCartTotal: StateFlow<Long> = _purchaseCart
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

    fun addToCart(product: ProductEntity, customPrice: Long? = null): String? {
        if (product.stock <= 0) return "Stok ${product.name} habis!"
        val currentList = _cart.value.toMutableList()
        val idx = currentList.indexOfFirst { it.product.id == product.id }
        if (idx >= 0) {
            val currentItem = currentList[idx]
            if (currentItem.qty + 1 > product.stock) {
                return "Stok ${product.name} tersisa ${product.stock} ${product.unit}"
            }
            currentList[idx] = currentItem.copy(
                qty = currentItem.qty + 1,
                unitPrice = (customPrice ?: currentItem.unitPrice).coerceAtLeast(0L)
            )
        } else {
            currentList.add(CartItem(product, 1, (customPrice ?: product.price).coerceAtLeast(0L)))
        }
        _cart.value = currentList
        return null
    }

    fun setCartUnitPrice(productId: Long, price: Long) {
        val currentList = _cart.value.toMutableList()
        val idx = currentList.indexOfFirst { it.product.id == productId }
        if (idx >= 0) {
            currentList[idx] = currentList[idx].copy(unitPrice = price.coerceAtLeast(0L))
            _cart.value = currentList
        }
    }

    fun setCartQuantity(product: ProductEntity, qty: Int): String? {
        val currentList = _cart.value.toMutableList()
        val idx = currentList.indexOfFirst { it.product.id == product.id }
        if (qty <= 0) {
            if (idx >= 0) currentList.removeAt(idx)
            _cart.value = currentList
            return null
        }
        if (product.stock <= 0) return "Stok ${product.name} habis!"
        val clamped = qty.coerceAtMost(product.stock)
        if (idx >= 0) {
            currentList[idx] = currentList[idx].copy(product = product, qty = clamped)
        } else {
            currentList.add(CartItem(product, clamped, product.price))
        }
        _cart.value = currentList
        return if (qty > product.stock) "Maksimal stok ${product.name} tersisa ${product.stock} ${product.unit}" else null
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

    fun addToPurchaseCart(product: ProductEntity) {
        val currentList = _purchaseCart.value.toMutableList()
        val idx = currentList.indexOfFirst { it.product.id == product.id }
        if (idx >= 0) {
            val item = currentList[idx]
            currentList[idx] = item.copy(qty = item.qty + 1)
        } else {
            val defaultBuy = if (product.buyPrice > 0L) product.buyPrice else product.price
            currentList.add(PurchaseCartItem(product, 1, defaultBuy))
        }
        _purchaseCart.value = currentList
    }

    fun setPurchaseCartQuantity(product: ProductEntity, qty: Int) {
        val currentList = _purchaseCart.value.toMutableList()
        val idx = currentList.indexOfFirst { it.product.id == product.id }
        if (qty <= 0) {
            if (idx >= 0) currentList.removeAt(idx)
        } else if (idx >= 0) {
            currentList[idx] = currentList[idx].copy(product = product, qty = qty)
        } else {
            val defaultBuy = if (product.buyPrice > 0L) product.buyPrice else product.price
            currentList.add(PurchaseCartItem(product, qty, defaultBuy))
        }
        _purchaseCart.value = currentList
    }

    fun setPurchaseCartUnitPrice(productId: Long, price: Long) {
        val currentList = _purchaseCart.value.toMutableList()
        val idx = currentList.indexOfFirst { it.product.id == productId }
        if (idx >= 0) {
            currentList[idx] = currentList[idx].copy(unitPrice = price.coerceAtLeast(0L))
            _purchaseCart.value = currentList
        }
    }

    fun decrementPurchaseCart(productId: Long) {
        val currentList = _purchaseCart.value.toMutableList()
        val idx = currentList.indexOfFirst { it.product.id == productId }
        if (idx >= 0) {
            val item = currentList[idx]
            if (item.qty > 1) {
                currentList[idx] = item.copy(qty = item.qty - 1)
            } else {
                currentList.removeAt(idx)
            }
            _purchaseCart.value = currentList
        }
    }

    fun clearPurchaseCart() {
        _purchaseCart.value = emptyList()
    }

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
        if ((paymentMethod == PaymentMethod.BAYAR_NANTI || paymentMethod == PaymentMethod.BAYAR_SEBAGIAN) && customer == null) {
            onError("Pembayaran '${if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN) "Bayar Sebagian" else "Bayar Nanti"}' wajib memilih nama penerima / pelanggan!")
            return
        }

        val total = currentCart.sumOf { it.subtotal }
        if (paymentMethod == PaymentMethod.TUNAI && paidAmount < total) {
            onError("Nominal pembayaran tunai kurang dari total belanja!")
            return
        }
        if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN) {
            if (paidAmount <= 0L) {
                onError("Masukkan nominal bayar sebagian (harus lebih dari Rp 0)!")
                return
            }
            if (paidAmount >= total) {
                onError("Nominal bayar sudah mencapai total belanja, silakan pilih metode Tunai.")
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
        val actualPaid = if (paymentMethod == PaymentMethod.BAYAR_NANTI) 0L else paidAmount
        val change = if (paymentMethod == PaymentMethod.TUNAI) (paidAmount - total).coerceAtLeast(0L) else 0L
        val statusStr = if (paymentMethod == PaymentMethod.TUNAI) "LUNAS" else "BELUM_LUNAS"

        val txEntity = TransactionEntity(
            invoiceNumber = invCode,
            customerId = customer?.id,
            customerName = customer?.name ?: "Pelanggan Umum",
            totalAmount = total,
            paidAmount = actualPaid,
            changeAmount = change,
            paymentMethod = methodStr,
            status = statusStr,
            createdAt = now
        )
        val itemEntities = currentCart.map {
            TransactionItemEntity(
                productId = it.product.id,
                productName = it.product.name,
                qty = it.qty,
                priceAtSale = it.unitPrice,
                subtotal = it.subtotal
            )
        }

        viewModelScope.launch {
            try {
                val txId = dao.checkoutTransaction(txEntity, itemEntities)
                _cart.value = emptyList()
                onSuccess(TransactionWithItems(txEntity.copy(id = txId), itemEntities.map { it.copy(transactionId = txId) }))
            } catch (e: Exception) {
                onError(e.message ?: "Gagal menyimpan transaksi")
            }
        }
    }

    fun checkoutPurchase(
        supplier: SupplierEntity?,
        paymentMethod: PaymentMethod,
        paidAmount: Long,
        onSuccess: (PurchaseWithItems) -> Unit,
        onError: (String) -> Unit
    ) {
        val currentCart = _purchaseCart.value
        if (currentCart.isEmpty()) {
            onError("Daftar pembelian masih kosong")
            return
        }
        if ((paymentMethod == PaymentMethod.BAYAR_NANTI || paymentMethod == PaymentMethod.BAYAR_SEBAGIAN) && supplier == null) {
            onError("Pembayaran '${if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN) "Bayar Sebagian" else "Bayar Nanti"}' wajib memilih pemasok!")
            return
        }

        val total = currentCart.sumOf { it.subtotal }
        if (paymentMethod == PaymentMethod.TUNAI && paidAmount < total) {
            onError("Nominal pembayaran tunai kurang dari total pembelian!")
            return
        }
        if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN) {
            if (paidAmount <= 0L) {
                onError("Masukkan nominal bayar sebagian (harus lebih dari Rp 0)!")
                return
            }
            if (paidAmount >= total) {
                onError("Nominal bayar sudah mencapai total pembelian, silakan pilih metode Tunai.")
                return
            }
        }

        val now = System.currentTimeMillis()
        val invCode = "BL-" + SimpleDateFormat("yyMMddHHmmss", Locale.getDefault()).format(Date(now))
        val methodStr = when (paymentMethod) {
            PaymentMethod.TUNAI -> "TUNAI"
            PaymentMethod.BAYAR_SEBAGIAN -> "BAYAR_SEBAGIAN"
            PaymentMethod.BAYAR_NANTI -> "BAYAR_NANTI"
        }
        val actualPaid = if (paymentMethod == PaymentMethod.BAYAR_NANTI) 0L else paidAmount
        val change = if (paymentMethod == PaymentMethod.TUNAI) (paidAmount - total).coerceAtLeast(0L) else 0L
        val statusStr = if (paymentMethod == PaymentMethod.TUNAI) "LUNAS" else "BELUM_LUNAS"

        val purchaseEntity = PurchaseEntity(
            invoiceNumber = invCode,
            supplierId = supplier?.id,
            supplierName = supplier?.name ?: "Pemasok Umum",
            totalAmount = total,
            paidAmount = actualPaid,
            changeAmount = change,
            paymentMethod = methodStr,
            status = statusStr,
            createdAt = now
        )
        val itemEntities = currentCart.map {
            PurchaseItemEntity(
                productId = it.product.id,
                productName = it.product.name,
                qty = it.qty,
                priceAtPurchase = it.unitPrice,
                subtotal = it.subtotal
            )
        }

        viewModelScope.launch {
            try {
                val pId = dao.checkoutPurchase(purchaseEntity, itemEntities)
                _purchaseCart.value = emptyList()
                onSuccess(PurchaseWithItems(purchaseEntity.copy(id = pId), itemEntities.map { it.copy(purchaseId = pId) }))
            } catch (e: Exception) {
                onError(e.message ?: "Gagal menyimpan pembelian")
            }
        }
    }

    fun payInstallment(txId: Long, additionalPaid: Long) {
        if (additionalPaid <= 0L) return
        viewModelScope.launch { dao.addPartialPayment(txId, additionalPaid) }
    }

    fun deleteTransaction(txWithItems: TransactionWithItems, restoreStock: Boolean) {
        viewModelScope.launch { dao.deleteTransactionWithOption(txWithItems, restoreStock) }
    }

    fun payPurchaseInstallment(purchaseId: Long, additionalPaid: Long) {
        if (additionalPaid <= 0L) return
        viewModelScope.launch { dao.addPurchasePayment(purchaseId, additionalPaid) }
    }

    fun deletePurchase(purchaseWithItems: PurchaseWithItems, revertStock: Boolean) {
        viewModelScope.launch { dao.deletePurchaseWithOption(purchaseWithItems, revertStock) }
    }

    fun saveProductAndMaybeBuy(
        id: Long?,
        name: String,
        buyPrice: Long,
        stock: Int,
        unit: String,
        existingSellPrice: Long?,
        recordAsPurchase: Boolean,
        onReadyForPurchaseCheckout: () -> Unit
    ) {
        viewModelScope.launch {
            val cleanName = name.trim()
            val cleanUnit = unit.ifBlank { "pcs" }.trim()
            if (id == null && recordAsPurchase && stock > 0) {
                val newProduct = ProductEntity(
                    id = 0L,
                    name = cleanName,
                    price = buyPrice,
                    stock = 0,
                    unit = cleanUnit,
                    buyPrice = buyPrice
                )
                val newId = dao.upsertProduct(newProduct)
                setPurchaseCartQuantity(newProduct.copy(id = newId), stock)
                onReadyForPurchaseCheckout()
            } else {
                dao.upsertProduct(
                    ProductEntity(
                        id = id ?: 0L,
                        name = cleanName,
                        price = existingSellPrice ?: buyPrice,
                        stock = stock,
                        unit = cleanUnit,
                        buyPrice = buyPrice
                    )
                )
            }
        }
    }

    fun deleteProduct(product: ProductEntity) {
        viewModelScope.launch { dao.deleteProduct(product) }
    }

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

    fun saveSupplier(id: Long?, name: String, phone: String, notes: String) {
        viewModelScope.launch {
            dao.upsertSupplier(
                SupplierEntity(
                    id = id ?: 0L,
                    name = name.trim(),
                    phone = phone.trim(),
                    notes = notes.trim()
                )
            )
        }
    }

    fun deleteSupplier(supplier: SupplierEntity) {
        viewModelScope.launch { dao.deleteSupplier(supplier) }
    }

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
                ThermalPrinterHelper.printNotaBitmap(getApplication(), printer, draft, _paperSize.value)
            } else {
                ThermalPrinterHelper.printNotaPlainText(getApplication(), printer, draft, _paperSize.value)
            }
            res.onSuccess { msg -> onResult(true, msg) }
                .onFailure { err -> onResult(false, "Gagal cetak: ${err.message}") }
        }
    }
}
