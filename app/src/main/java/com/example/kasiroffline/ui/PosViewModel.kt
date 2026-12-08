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

data class CartItem(val product: ProductEntity, val qty: Int, val unitPrice: Long = product.price) {
    val subtotal: Long get() = unitPrice * qty
}

data class PurchaseCartItem(val product: ProductEntity, val qty: Int, val unitPrice: Long) {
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

    private val _storeSettings = MutableStateFlow(loadSettings())
    val storeSettings: StateFlow<StoreSettings> = _storeSettings.asStateFlow()

    val products: StateFlow<List<ProductEntity>> = dao.getAllProducts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val customers: StateFlow<List<CustomerEntity>> = dao.getAllCustomers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val suppliers: StateFlow<List<SupplierEntity>> = dao.getAllSuppliers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val transactions: StateFlow<List<TransactionWithItems>> = dao.getAllTransactionsWithItems().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val purchases: StateFlow<List<PurchaseWithItems>> = dao.getAllPurchasesWithItems().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cart = MutableStateFlow<List<CartItem>>(emptyList())
    val cart: StateFlow<List<CartItem>> = _cart.asStateFlow()
    val cartTotal: StateFlow<Long> = _cart.map { l -> l.sumOf { it.subtotal } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    private val _purchaseCart = MutableStateFlow<List<PurchaseCartItem>>(emptyList())
    val purchaseCart: StateFlow<List<PurchaseCartItem>> = _purchaseCart.asStateFlow()
    val purchaseCartTotal: StateFlow<Long> = _purchaseCart.map { l -> l.sumOf { it.subtotal } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    private val _paperSize = MutableStateFlow(loadPaperSize())
    val paperSize: StateFlow<ThermalPaperSize> = _paperSize.asStateFlow()
    private val _pairedPrinters = MutableStateFlow<List<BluetoothDevice>>(emptyList())
    val pairedPrinters: StateFlow<List<BluetoothDevice>> = _pairedPrinters.asStateFlow()
    private val _selectedPrinter = MutableStateFlow<BluetoothDevice?>(null)
    val selectedPrinter: StateFlow<BluetoothDevice?> = _selectedPrinter.asStateFlow()

    fun setPaperSize(size: ThermalPaperSize) { _paperSize.value = size; prefs.edit().putString("paper_size", size.name).apply() }

    fun refreshPrinters() {
        val list = ThermalPrinterHelper.getPairedPrinters(getApplication())
        _pairedPrinters.value = list
        if (_selectedPrinter.value == null && list.isNotEmpty()) _selectedPrinter.value = list.first()
    }

    fun selectPrinter(device: BluetoothDevice) { _selectedPrinter.value = device }

    fun printNota(draft: NotaDraft, useSolidLineGraphic: Boolean, onResult: (Boolean, String) -> Unit) {
        val printer = _selectedPrinter.value ?: return onResult(false, "Pilih printer Bluetooth terlebih dahulu")
        viewModelScope.launch {
            val res = if (useSolidLineGraphic) ThermalPrinterHelper.printNotaBitmap(getApplication(), printer, draft, _paperSize.value)
            else ThermalPrinterHelper.printNotaPlainText(getApplication(), printer, draft, _paperSize.value)
            res.onSuccess { onResult(true, it) }.onFailure { onResult(false, "Gagal cetak: ${it.message}") }
        }
    }

    private fun getOrCreateDeviceCode(): String {
        val saved = activationPrefs.getString("device_code", null)
        if (!saved.isNullOrBlank() && saved.length == 8) return saved
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"; val rng = SecureRandom()
        val generated = (1..8).map { chars[rng.nextInt(chars.length)] }.joinToString("")
        activationPrefs.edit().putString("device_code", generated).apply()
        return generated
    }

    fun tryActivate(inputCode: String): Boolean {
        val raw = "${_deviceCode.value}-RAHASIA_SUPER_AMAN_2026"
        val hex = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8)).joinToString("") { "%02X".format(it) }
        val expected = "${hex.substring(0, 4)}-${hex.substring(4, 8)}"
        return if (inputCode.trim().uppercase() == expected) {
            activationPrefs.edit().putBoolean("app_activated", true).apply(); _isActivated.value = true; true
        } else false
    }

    private fun loadSettings() = StoreSettings(
        storeName = prefs.getString("store_name", "TOKO MAJU JAYA") ?: "TOKO MAJU JAYA",
        ownerName = prefs.getString("owner_name", "") ?: "", ownerPhone = prefs.getString("owner_phone", "") ?: "",
        storeAddress = prefs.getString("store_address", "") ?: "", receiptTitle = prefs.getString("receipt_title", "NOTA PENJUALAN") ?: "NOTA PENJUALAN",
        showParaf = prefs.getBoolean("show_paraf", true), parafLabel = prefs.getString("paraf_label", "Paraf Penerima:") ?: "Paraf Penerima:",
        footerText = prefs.getString("footer_text", "Terima Kasih") ?: "Terima Kasih"
    )

    private fun loadPaperSize() = ThermalPaperSize.entries.find { it.name == prefs.getString("paper_size", ThermalPaperSize.MM_50.name) } ?: ThermalPaperSize.MM_50

    fun saveStoreSettings(settings: StoreSettings) {
        _storeSettings.value = settings
        prefs.edit().putString("store_name", settings.storeName.trim()).putString("owner_name", settings.ownerName.trim())
            .putString("owner_phone", settings.ownerPhone.trim()).putString("store_address", settings.storeAddress.trim())
            .putString("receipt_title", settings.receiptTitle.trim()).putBoolean("show_paraf", settings.showParaf)
            .putString("paraf_label", settings.parafLabel.trim()).putString("footer_text", settings.footerText.trim()).apply()
    }

    fun addToCart(product: ProductEntity, customPrice: Long? = null): String? {
        if (product.stock <= 0) return "Stok ${product.name} habis!"
        val list = _cart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == product.id }
        if (idx >= 0) {
            val cur = list[idx]
            if (cur.qty + 1 > product.stock) return "Stok ${product.name} tersisa ${product.stock} ${product.unit}"
            list[idx] = cur.copy(qty = cur.qty + 1, unitPrice = (customPrice ?: cur.unitPrice).coerceAtLeast(0L))
        } else list.add(CartItem(product, 1, (customPrice ?: product.price).coerceAtLeast(0L)))
        _cart.value = list; return null
    }

    fun setCartUnitPrice(productId: Long, price: Long) {
        val list = _cart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == productId }
        if (idx >= 0) { list[idx] = list[idx].copy(unitPrice = price.coerceAtLeast(0L)); _cart.value = list }
    }

    fun setCartQuantity(product: ProductEntity, qty: Int): String? {
        val list = _cart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == product.id }
        if (qty <= 0) { if (idx >= 0) list.removeAt(idx); _cart.value = list; return null }
        if (product.stock <= 0) return "Stok ${product.name} habis!"
        val clamped = qty.coerceAtMost(product.stock)
        if (idx >= 0) list[idx] = list[idx].copy(product = product, qty = clamped) else list.add(CartItem(product, clamped, product.price))
        _cart.value = list
        return if (qty > product.stock) "Maksimal stok ${product.name} tersisa ${product.stock} ${product.unit}" else null
    }

    fun decrementCart(productId: Long) {
        val list = _cart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == productId }
        if (idx >= 0) { if (list[idx].qty > 1) list[idx] = list[idx].copy(qty = list[idx].qty - 1) else list.removeAt(idx); _cart.value = list }
    }

    fun clearCart() { _cart.value = emptyList() }

    fun addToPurchaseCart(product: ProductEntity) {
        val list = _purchaseCart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == product.id }
        if (idx >= 0) list[idx] = list[idx].copy(qty = list[idx].qty + 1)
        else list.add(PurchaseCartItem(product, 1, if (product.buyPrice > 0L) product.buyPrice else product.price))
        _purchaseCart.value = list
    }

    fun setPurchaseCartQuantity(product: ProductEntity, qty: Int) {
        val list = _purchaseCart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == product.id }
        if (qty <= 0) { if (idx >= 0) list.removeAt(idx) }
        else if (idx >= 0) list[idx] = list[idx].copy(product = product, qty = qty)
        else list.add(PurchaseCartItem(product, qty, if (product.buyPrice > 0L) product.buyPrice else product.price))
        _purchaseCart.value = list
    }

    fun setPurchaseCartUnitPrice(productId: Long, price: Long) {
        val list = _purchaseCart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == productId }
        if (idx >= 0) { list[idx] = list[idx].copy(unitPrice = price.coerceAtLeast(0L)); _purchaseCart.value = list }
    }

    fun decrementPurchaseCart(productId: Long) {
        val list = _purchaseCart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == productId }
        if (idx >= 0) { if (list[idx].qty > 1) list[idx] = list[idx].copy(qty = list[idx].qty - 1) else list.removeAt(idx); _purchaseCart.value = list }
    }

    fun clearPurchaseCart() { _purchaseCart.value = emptyList() }

    fun buildMergedItems(cartItems: List<CartItem>, oldUnpaid: List<TransactionWithItems>, includeOld: Boolean): List<TransactionItemEntity> {
        val raw = mutableListOf<TransactionItemEntity>()
        if (includeOld) oldUnpaid.forEach { raw.addAll(it.items) }
        cartItems.forEach { raw.add(TransactionItemEntity(productId = it.product.id, productName = it.product.name, qty = it.qty, priceAtSale = it.unitPrice, subtotal = it.subtotal)) }
        val grouped = linkedMapOf<Pair<String, Long>, TransactionItemEntity>()
        for (item in raw) {
            val key = item.productName.trim().lowercase() to item.priceAtSale
            val ex = grouped[key]
            grouped[key] = if (ex != null) { val q = ex.qty + item.qty; ex.copy(qty = q, subtotal = q * ex.priceAtSale) } else item.copy(id = 0L, transactionId = 0L)
        }
        return grouped.values.toList()
    }

    fun checkout(
        customer: CustomerEntity?, paymentMethod: PaymentMethod, paidToday: Long,
        mergeOldUnpaid: Boolean = false, paidItemQuantities: Map<Int, Int> = emptyMap(),
        onSuccess: (mainNota: TransactionWithItems, paidSplitNota: TransactionWithItems?) -> Unit,
        onError: (String) -> Unit
    ) {
        val cur = _cart.value
        if (cur.isEmpty()) return onError("Keranjang masih kosong")
        if (paymentMethod != PaymentMethod.TUNAI && customer == null) return onError("Wajib memilih nama penerima / pelanggan!")

        val oldUnpaid = if (mergeOldUnpaid && customer != null) transactions.value.filter { it.transaction.customerId == customer.id && it.transaction.status == "BELUM_LUNAS" } else emptyList()
        val oldPaidTotal = oldUnpaid.sumOf { it.transaction.paidAmount.coerceAtMost(it.transaction.totalAmount) }
        val mergedItems = buildMergedItems(cur, oldUnpaid, mergeOldUnpaid && oldUnpaid.isNotEmpty())
        val totalAll = mergedItems.sumOf { it.subtotal }
        val remainingDue = (totalAll - oldPaidTotal).coerceAtLeast(0L)

        if (paymentMethod == PaymentMethod.TUNAI && paidToday < remainingDue) return onError("Nominal tunai kurang dari total tagihan!")
        if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN) {
            if (paidToday <= 0L) return onError("Pilih produk atau masukkan nominal bayar sebagian!")
            if (paidToday >= remainingDue) return onError("Nominal bayar sudah mencapai total tagihan, silakan pilih Tunai.")
        }

        val now = System.currentTimeMillis()
        val inv = "INV-" + SimpleDateFormat("yyMMddHHmmss", Locale.getDefault()).format(Date(now))
        val newCartEntities = cur.map { TransactionItemEntity(productId = it.product.id, productName = it.product.name, qty = it.qty, priceAtSale = it.unitPrice, subtotal = it.subtotal) }
        val paidItems = mutableListOf<TransactionItemEntity>(); val unpaidItems = mutableListOf<TransactionItemEntity>()
        if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN) {
            mergedItems.forEachIndexed { idx, item ->
                val pQty = (paidItemQuantities[idx] ?: 0).coerceIn(0, item.qty)
                if (pQty > 0) paidItems.add(item.copy(id = 0L, transactionId = 0L, qty = pQty, subtotal = pQty * item.priceAtSale))
                val remQty = item.qty - pQty
                if (remQty > 0) unpaidItems.add(item.copy(id = 0L, transactionId = 0L, qty = remQty, subtotal = remQty * item.priceAtSale))
            }
        }
        val shouldSplit = paymentMethod == PaymentMethod.BAYAR_SEBAGIAN && paidItems.isNotEmpty() && unpaidItems.isNotEmpty() && paidToday == paidItems.sumOf { it.subtotal }

        val mainTx: TransactionEntity; val mainItems: List<TransactionItemEntity>
        val paidSplitTx: TransactionEntity?; val paidSplitItems: List<TransactionItemEntity>
        if (shouldSplit) {
            mainTx = TransactionEntity(invoiceNumber = inv, customerId = customer?.id, customerName = customer?.name ?: "Pelanggan Umum", totalAmount = unpaidItems.sumOf { it.subtotal }, paidAmount = oldPaidTotal, changeAmount = 0L, paymentMethod = if (oldPaidTotal > 0L) "BAYAR_SEBAGIAN" else "BAYAR_NANTI", status = "BELUM_LUNAS", createdAt = now)
            mainItems = unpaidItems
            paidSplitTx = TransactionEntity(invoiceNumber = "$inv-L", customerId = customer?.id, customerName = customer?.name ?: "Pelanggan Umum", totalAmount = paidToday, paidAmount = paidToday, changeAmount = 0L, paymentMethod = "TUNAI", status = "LUNAS", createdAt = now + 1)
            paidSplitItems = paidItems
        } else {
            val actualPaid = if (paymentMethod == PaymentMethod.BAYAR_NANTI) oldPaidTotal else oldPaidTotal + paidToday
            val change = if (paymentMethod == PaymentMethod.TUNAI) (paidToday - remainingDue).coerceAtLeast(0L) else 0L
            mainTx = TransactionEntity(invoiceNumber = inv, customerId = customer?.id, customerName = customer?.name ?: "Pelanggan Umum", totalAmount = totalAll, paidAmount = actualPaid, changeAmount = change, paymentMethod = paymentMethod.name, status = if (paymentMethod == PaymentMethod.TUNAI) "LUNAS" else "BELUM_LUNAS", createdAt = now)
            mainItems = mergedItems; paidSplitTx = null; paidSplitItems = emptyList()
        }

        viewModelScope.launch {
            try {
                val (mainId, paidId) = dao.checkoutTransactionWithMerge(mainTx, mainItems, newCartEntities, oldUnpaid.map { it.transaction.id }, paidSplitTx, paidSplitItems)
                _cart.value = emptyList()
                val mainWithItems = TransactionWithItems(mainTx.copy(id = mainId), mainItems.map { it.copy(transactionId = mainId) })
                val paidWithItems = if (paidSplitTx != null && paidId != null) TransactionWithItems(paidSplitTx.copy(id = paidId), paidSplitItems.map { it.copy(transactionId = paidId) }) else null
                onSuccess(mainWithItems, paidWithItems)
            } catch (e: Exception) { onError(e.message ?: "Gagal menyimpan transaksi") }
        }
    }

    fun payInstallmentWithItems(txWithItems: TransactionWithItems, paidAmount: Long, selectedQtys: Map<Int, Int>, onDone: (TransactionWithItems?, String) -> Unit) {
        if (paidAmount <= 0L) return
        val tx = txWithItems.transaction; val remaining = (tx.totalAmount - tx.paidAmount).coerceAtLeast(0L)
        val paidItems = mutableListOf<TransactionItemEntity>(); val remainingItems = mutableListOf<TransactionItemEntity>()
        txWithItems.items.forEachIndexed { idx, item ->
            val pQty = (selectedQtys[idx] ?: 0).coerceIn(0, item.qty)
            if (pQty > 0) paidItems.add(item.copy(id = 0L, transactionId = 0L, qty = pQty, subtotal = pQty * item.priceAtSale))
            val remQty = item.qty - pQty
            if (remQty > 0) remainingItems.add(item.copy(id = 0L, transactionId = 0L, qty = remQty, subtotal = remQty * item.priceAtSale))
        }
        val shouldSplit = paidAmount < remaining && paidItems.isNotEmpty() && remainingItems.isNotEmpty() && paidAmount == paidItems.sumOf { it.subtotal }
        viewModelScope.launch {
            if (shouldSplit) {
                val now = System.currentTimeMillis()
                val paidInv = "LNS-" + SimpleDateFormat("yyMMddHHmmss", Locale.getDefault()).format(Date(now))
                val paidTx = TransactionEntity(invoiceNumber = paidInv, customerId = tx.customerId, customerName = tx.customerName, totalAmount = paidAmount, paidAmount = paidAmount, changeAmount = 0L, paymentMethod = "TUNAI", status = "LUNAS", createdAt = now)
                val paidId = dao.splitPartialPayment(tx.id, remainingItems, remainingItems.sumOf { it.subtotal }, paidTx, paidItems)
                onDone(TransactionWithItems(paidTx.copy(id = paidId), paidItems.map { it.copy(transactionId = paidId) }), "Nota pelunasan $paidInv dibuat & sisa piutang diperbarui!")
            } else {
                dao.addPartialPayment(tx.id, paidAmount)
                onDone(null, if (paidAmount >= remaining) "Nota ${tx.invoiceNumber} sudah LUNAS!" else "Pembayaran ${rupiah(paidAmount)} dicatat")
            }
        }
    }

    fun checkoutPurchase(supplier: SupplierEntity?, paymentMethod: PaymentMethod, paidAmount: Long, onSuccess: (PurchaseWithItems) -> Unit, onError: (String) -> Unit) {
        val cur = _purchaseCart.value
        if (cur.isEmpty()) return onError("Daftar pembelian masih kosong")
        if (paymentMethod != PaymentMethod.TUNAI && supplier == null) return onError("Wajib memilih pemasok!")
        val total = cur.sumOf { it.subtotal }
        if (paymentMethod == PaymentMethod.TUNAI && paidAmount < total) return onError("Nominal tunai kurang dari total pembelian!")
        if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN && (paidAmount <= 0L || paidAmount >= total)) return onError("Nominal bayar sebagian harus > Rp 0 dan < total pembelian!")
        val now = System.currentTimeMillis(); val inv = "BL-" + SimpleDateFormat("yyMMddHHmmss", Locale.getDefault()).format(Date(now))
        val p = PurchaseEntity(invoiceNumber = inv, supplierId = supplier?.id, supplierName = supplier?.name ?: "Pemasok Umum", totalAmount = total, paidAmount = if (paymentMethod == PaymentMethod.BAYAR_NANTI) 0L else paidAmount, changeAmount = if (paymentMethod == PaymentMethod.TUNAI) (paidAmount - total).coerceAtLeast(0L) else 0L, paymentMethod = paymentMethod.name, status = if (paymentMethod == PaymentMethod.TUNAI) "LUNAS" else "BELUM_LUNAS", createdAt = now)
        val items = cur.map { PurchaseItemEntity(productId = it.product.id, productName = it.product.name, qty = it.qty, priceAtPurchase = it.unitPrice, subtotal = it.subtotal) }
        viewModelScope.launch {
            try {
                val id = dao.checkoutPurchase(p, items); _purchaseCart.value = emptyList()
                onSuccess(PurchaseWithItems(p.copy(id = id), items.map { it.copy(purchaseId = id) }))
            } catch (e: Exception) { onError(e.message ?: "Gagal menyimpan pembelian") }
        }
    }

    fun deleteTransaction(txWithItems: TransactionWithItems, restoreStock: Boolean) { viewModelScope.launch { dao.deleteTransactionWithOption(txWithItems, restoreStock) } }
    fun payPurchaseInstallment(purchaseId: Long, additionalPaid: Long) { if (additionalPaid > 0L) viewModelScope.launch { dao.addPurchasePayment(purchaseId, additionalPaid) } }
    fun deletePurchase(purchaseWithItems: PurchaseWithItems, revertStock: Boolean) { viewModelScope.launch { dao.deletePurchaseWithOption(purchaseWithItems, revertStock) } }

    fun saveProductAndMaybeBuy(id: Long?, name: String, buyPrice: Long, sellPrice: Long, stock: Int, unit: String, recordAsPurchase: Boolean, onReadyForPurchaseCheckout: () -> Unit) {
        viewModelScope.launch {
            val cleanName = name.trim(); val cleanUnit = unit.ifBlank { "pcs" }.trim(); val finalSell = if (sellPrice > 0L) sellPrice else buyPrice
            if (id == null && recordAsPurchase && stock > 0) {
                val newProd = ProductEntity(0L, cleanName, finalSell, 0, cleanUnit, buyPrice)
                val newId = dao.upsertProduct(newProd); setPurchaseCartQuantity(newProd.copy(id = newId), stock); onReadyForPurchaseCheckout()
            } else dao.upsertProduct(ProductEntity(id ?: 0L, cleanName, finalSell, stock, cleanUnit, buyPrice))
        }
    }

    fun deleteProduct(product: ProductEntity) { viewModelScope.launch { dao.deleteProduct(product) } }
    fun saveCustomer(id: Long?, name: String, phone: String, notes: String) { viewModelScope.launch { dao.upsertCustomer(CustomerEntity(id ?: 0L, name.trim(), phone.trim(), notes.trim())) } }
    fun deleteCustomer(customer: CustomerEntity) { viewModelScope.launch { dao.deleteCustomer(customer) } }
    fun saveSupplier(id: Long?, name: String, phone: String, notes: String) { viewModelScope.launch { dao.upsertSupplier(SupplierEntity(id ?: 0L, name.trim(), phone.trim(), notes.trim())) } }
    fun deleteSupplier(supplier: SupplierEntity) { viewModelScope.launch { dao.deleteSupplier(supplier) } }
}
