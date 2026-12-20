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
import kotlin.math.roundToLong

data class CartItem(val product: ProductEntity, val qty: Int, val unitPrice: Long = product.price, val isPcs: Boolean = false) {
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

    val products = dao.getAllProducts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val customers = dao.getAllCustomers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val suppliers = dao.getAllSuppliers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val transactions = dao.getAllTransactionsWithItems().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val purchases = dao.getAllPurchasesWithItems().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val stockAdjustments = dao.getAllStockAdjustments().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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
    fun selectPrinter(device: BluetoothDevice) { _selectedPrinter.value = device }
    fun refreshPrinters() {
        val list = ThermalPrinterHelper.getPairedPrinters(getApplication())
        _pairedPrinters.value = list
        if (_selectedPrinter.value == null && list.isNotEmpty()) _selectedPrinter.value = list.first()
    }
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
        activationPrefs.edit().putString("device_code", generated).apply(); return generated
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
    fun saveStoreSettings(s: StoreSettings) {
        _storeSettings.value = s
        prefs.edit().putString("store_name", s.storeName.trim()).putString("owner_name", s.ownerName.trim())
            .putString("owner_phone", s.ownerPhone.trim()).putString("store_address", s.storeAddress.trim())
            .putString("receipt_title", s.receiptTitle.trim()).putBoolean("show_paraf", s.showParaf)
            .putString("paraf_label", s.parafLabel.trim()).putString("footer_text", s.footerText.trim()).apply()
    }

    private fun totalPcsAvailable(p: ProductEntity) = p.stock * p.pcsPerUnit.coerceAtLeast(1) + p.loosePcs
    private fun usedPcsInCart(productId: Long, excludeIsPcs: Boolean? = null) =
        _cart.value.filter { it.product.id == productId && it.isPcs != excludeIsPcs }
            .sumOf { if (it.isPcs) it.qty else it.qty * it.product.pcsPerUnit.coerceAtLeast(1) }
    fun defaultPriceForMode(p: ProductEntity, isPcs: Boolean) =
        if (!isPcs) p.price else (p.price.toDouble() / p.pcsPerUnit.coerceAtLeast(1)).roundToLong()

    fun addToCart(product: ProductEntity, customPrice: Long? = null, isPcs: Boolean = false): String? {
        val per = product.pcsPerUnit.coerceAtLeast(1)
        if (usedPcsInCart(product.id) + (if (isPcs) 1 else per) > totalPcsAvailable(product)) return "Stok ${product.name} tidak mencukupi!"
        val list = _cart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == product.id && it.isPcs == isPcs }
        val defPrice = (customPrice ?: defaultPriceForMode(product, isPcs)).coerceAtLeast(0L)
        if (idx >= 0) list[idx] = list[idx].copy(qty = list[idx].qty + 1, unitPrice = defPrice) else list.add(CartItem(product, 1, defPrice, isPcs))
        _cart.value = list; return null
    }
    fun setCartUnitPrice(productId: Long, price: Long, isPcs: Boolean = false) {
        val list = _cart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == productId && it.isPcs == isPcs }
        if (idx >= 0) { list[idx] = list[idx].copy(unitPrice = price.coerceAtLeast(0L)); _cart.value = list }
    }
    fun setCartQuantity(product: ProductEntity, qty: Int, isPcs: Boolean = false): String? {
        val list = _cart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == product.id && it.isPcs == isPcs }
        if (qty <= 0) { if (idx >= 0) list.removeAt(idx); _cart.value = list; return null }
        val per = product.pcsPerUnit.coerceAtLeast(1)
        val maxQty = if (isPcs) (totalPcsAvailable(product) - usedPcsInCart(product.id, isPcs)).coerceAtLeast(0) else (totalPcsAvailable(product) - usedPcsInCart(product.id, isPcs)).coerceAtLeast(0) / per
        if (maxQty <= 0) return "Stok ${product.name} habis!"
        val clamped = qty.coerceAtMost(maxQty)
        val defPrice = if (idx >= 0) list[idx].unitPrice else defaultPriceForMode(product, isPcs)
        if (idx >= 0) list[idx] = list[idx].copy(product = product, qty = clamped) else list.add(CartItem(product, clamped, defPrice, isPcs))
        _cart.value = list
        return if (qty > maxQty) "Maksimal stok ${product.name} tersisa $maxQty ${if (isPcs) "pcs" else product.unit}" else null
    }
    fun decrementCart(productId: Long, isPcs: Boolean = false) {
        val list = _cart.value.toMutableList(); val idx = list.indexOfFirst { it.product.id == productId && it.isPcs == isPcs }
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

    fun buildMergedItems(cartItems: List<CartItem>, oldUnpaid: List<TransactionWithItems>, includeOld: Boolean) =
        PosLogicHelper.buildMergedItems(cartItems, oldUnpaid, includeOld)

    fun checkout(
        customer: CustomerEntity?, paymentMethod: PaymentMethod, paidToday: Long,
        mergeOldUnpaid: Boolean = false, paidItemQuantities: Map<Int, Int> = emptyMap(),
        onSuccess: (TransactionWithItems, TransactionWithItems?) -> Unit, onError: (String) -> Unit
    ) {
        val cur = _cart.value
        if (cur.isEmpty()) return onError("Keranjang masih kosong")
        if (paymentMethod != PaymentMethod.TUNAI && customer == null) return onError("Wajib memilih nama penerima / pelanggan!")
        val oldUnpaid = if (mergeOldUnpaid && customer != null) transactions.value.filter { it.transaction.customerId == customer.id && it.transaction.status == "BELUM_LUNAS" } else emptyList()
        val oldPaidTotal = oldUnpaid.sumOf { it.transaction.paidAmount.coerceAtMost(it.transaction.totalAmount) }
        val mergedItems = buildMergedItems(cur, oldUnpaid, mergeOldUnpaid && oldUnpaid.isNotEmpty())
        val totalAll = mergedItems.sumOf { it.subtotal }; val remainingDue = (totalAll - oldPaidTotal).coerceAtLeast(0L)
        if (paymentMethod == PaymentMethod.TUNAI && paidToday < remainingDue) return onError("Nominal tunai kurang dari total tagihan!")
        if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN && (paidToday <= 0L || paidToday >= remainingDue)) return onError("Nominal bayar sebagian harus > Rp 0 dan < total tagihan!")

        val now = System.currentTimeMillis(); val inv = "INV-" + SimpleDateFormat("yyMMddHHmmss", Locale.getDefault()).format(Date(now))
        val newCartEntities = cur.map { TransactionItemEntity(productId = it.product.id, productName = it.product.name, qty = it.qty, priceAtSale = it.unitPrice, subtotal = it.subtotal, isPcs = it.isPcs) }
        val paidItems = mutableListOf<TransactionItemEntity>(); val unpaidItems = mutableListOf<TransactionItemEntity>()
        if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN) {
            mergedItems.forEachIndexed { idx, item ->
                val pQty = (paidItemQuantities[idx] ?: 0).coerceIn(0, item.qty)
                if (pQty > 0) paidItems.add(item.copy(id = 0L, transactionId = 0L, qty = pQty, subtotal = pQty * item.priceAtSale))
                if (item.qty - pQty > 0) unpaidItems.add(item.copy(id = 0L, transactionId = 0L, qty = item.qty - pQty, subtotal = (item.qty - pQty) * item.priceAtSale))
            }
        }
        val shouldSplit = paymentMethod == PaymentMethod.BAYAR_SEBAGIAN && paidItems.isNotEmpty() && unpaidItems.isNotEmpty() && paidToday == paidItems.sumOf { it.subtotal }
        val mainTx: TransactionEntity; val mainItems: List<TransactionItemEntity>; val paidSplitTx: TransactionEntity?; val paidSplitItems: List<TransactionItemEntity>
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
                onSuccess(TransactionWithItems(mainTx.copy(id = mainId), mainItems.map { it.copy(transactionId = mainId) }), if (paidSplitTx != null && paidId != null) TransactionWithItems(paidSplitTx.copy(id = paidId), paidSplitItems.map { it.copy(transactionId = paidId) }) else null)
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
            if (item.qty - pQty > 0) remainingItems.add(item.copy(id = 0L, transactionId = 0L, qty = item.qty - pQty, subtotal = (item.qty - pQty) * item.priceAtSale))
        }
        val shouldSplit = paidAmount < remaining && paidItems.isNotEmpty() && remainingItems.isNotEmpty() && paidAmount == paidItems.sumOf { it.subtotal }
        viewModelScope.launch {
            if (shouldSplit) {
                val now = System.currentTimeMillis(); val paidInv = "LNS-" + SimpleDateFormat("yyMMddHHmmss", Locale.getDefault()).format(Date(now))
                val paidTx = TransactionEntity(invoiceNumber = paidInv, customerId = tx.customerId, customerName = tx.customerName, totalAmount = paidAmount, paidAmount = paidAmount, changeAmount = 0L, paymentMethod = "TUNAI", status = "LUNAS", createdAt = now)
                val paidId = dao.splitPartialPayment(tx.id, remainingItems, remainingItems.sumOf { it.subtotal }, paidTx, paidItems)
                onDone(TransactionWithItems(paidTx.copy(id = paidId), paidItems.map { it.copy(transactionId = paidId) }), "Nota pelunasan $paidInv dibuat!")
            } else {
                dao.addPartialPayment(tx.id, paidAmount)
                onDone(null, if (paidAmount >= remaining) "Nota ${tx.invoiceNumber} sudah LUNAS!" else "Pembayaran ${rupiah(paidAmount)} dicatat")
            }
        }
    }

    fun returnConsignmentItem(txWithItems: TransactionWithItems, itemIndex: Int, returnQty: Int, returnAsPcs: Boolean, pcsPerUnitInput: Int, onDone: (String) -> Unit) {
        val item = txWithItems.items.getOrNull(itemIndex) ?: return
        if (returnQty <= 0) return onDone("Jumlah penarikan harus lebih dari 0")
        val plan = PosLogicHelper.computeConsignmentReturnItems(txWithItems.items, itemIndex, returnQty, returnAsPcs, pcsPerUnitInput)
            ?: return onDone("Jumlah penarikan melebihi jumlah di nota!")
        val (updatedItems, pcsHint, finalReturnIsPcs) = plan
        viewModelScope.launch {
            dao.processConsignmentReturn(txWithItems.transaction.id, updatedItems, item.productId, returnQty, finalReturnIsPcs, pcsHint)
            onDone("Berhasil tarik $returnQty ${if (finalReturnIsPcs) "pcs" else "satuan"} kembali ke stok!")
        }
    }

    fun checkoutPurchase(supplier: SupplierEntity?, paymentMethod: PaymentMethod, paidToday: Long, mergeOldUnpaid: Boolean = false, onSuccess: (PurchaseWithItems) -> Unit, onError: (String) -> Unit) {
        val cur = _purchaseCart.value
        if (cur.isEmpty()) return onError("Daftar pembelian masih kosong")
        if (paymentMethod != PaymentMethod.TUNAI && supplier == null) return onError("Wajib memilih pemasok!")
        val oldUnpaid = if (mergeOldUnpaid && supplier != null) purchases.value.filter { it.purchase.supplierId == supplier.id && it.purchase.status == "BELUM_LUNAS" } else emptyList()
        val oldPaidTotal = oldUnpaid.sumOf { it.purchase.paidAmount.coerceAtMost(it.purchase.totalAmount) }
        val mergedItems = PosLogicHelper.buildMergedPurchaseItems(cur, oldUnpaid, mergeOldUnpaid && oldUnpaid.isNotEmpty())
        val carriedInsts = if (mergeOldUnpaid) oldUnpaid.flatMap { it.installments }.map { it.copy(id = 0L, purchaseId = 0L) } else emptyList()
        val totalAll = mergedItems.sumOf { it.subtotal }; val remainingDue = (totalAll - oldPaidTotal).coerceAtLeast(0L)
        if (paymentMethod == PaymentMethod.TUNAI && paidToday < remainingDue) return onError("Nominal tunai kurang dari total pembelian!")
        if (paymentMethod == PaymentMethod.BAYAR_SEBAGIAN && (paidToday <= 0L || paidToday >= remainingDue)) return onError("Nominal bayar sebagian harus > Rp 0 dan < total tagihan!")
        val now = System.currentTimeMillis(); val inv = "BL-" + SimpleDateFormat("yyMMddHHmmss", Locale.getDefault()).format(Date(now))
        val actualPaid = if (paymentMethod == PaymentMethod.BAYAR_NANTI) oldPaidTotal else oldPaidTotal + paidToday
        val change = if (paymentMethod == PaymentMethod.TUNAI) (paidToday - remainingDue).coerceAtLeast(0L) else 0L
        val p = PurchaseEntity(invoiceNumber = inv, supplierId = supplier?.id, supplierName = supplier?.name ?: "Pemasok Umum", totalAmount = totalAll, paidAmount = actualPaid, changeAmount = change, paymentMethod = paymentMethod.name, status = if (paymentMethod == PaymentMethod.TUNAI) "LUNAS" else "BELUM_LUNAS", createdAt = now)
        val newItemsToAdd = cur.map { PurchaseItemEntity(productId = it.product.id, productName = it.product.name, qty = it.qty, priceAtPurchase = it.unitPrice, subtotal = it.subtotal) }
        viewModelScope.launch {
            try {
                val id = dao.checkoutPurchaseWithMerge(p, mergedItems, newItemsToAdd, oldUnpaid.map { it.purchase.id }, carriedInsts); _purchaseCart.value = emptyList()
                onSuccess(PurchaseWithItems(p.copy(id = id), mergedItems.map { it.copy(purchaseId = id) }, carriedInsts.map { it.copy(purchaseId = id) }))
            } catch (e: Exception) { onError(e.message ?: "Gagal menyimpan pembelian") }
        }
    }

    fun payPurchaseProduct(
        pw: PurchaseWithItems, itemIndex: Int, isCashMode: Boolean, payQty: Int, cicilAmount: Long,
        onDone: (updatedUnpaid: PurchaseWithItems?, paidNota: PurchaseWithItems?, message: String) -> Unit,
        onError: (String) -> Unit
    ) {
        val plan = PosLogicHelper.computePurchaseProductPayment(pw, itemIndex, isCashMode, payQty, cicilAmount)
        if (plan.error != null) return onError(plan.error)
        viewModelScope.launch {
            val paidId = dao.applyPurchaseProductPayment(
                pw.purchase.id, plan.updatedUnpaidPurchase, plan.updatedUnpaidItems, plan.updatedUnpaidInstallments,
                plan.paidNota, plan.paidNotaItems, plan.paidNotaInstallments
            )
            val unpaidRes = plan.updatedUnpaidPurchase?.let { up ->
                PurchaseWithItems(up, plan.updatedUnpaidItems.map { it.copy(purchaseId = up.id) }, plan.updatedUnpaidInstallments.map { it.copy(purchaseId = up.id) })
            }
            val paidRes = if (plan.paidNota != null && paidId != null) {
                PurchaseWithItems(plan.paidNota.copy(id = paidId), plan.paidNotaItems.map { it.copy(purchaseId = paidId) }, plan.paidNotaInstallments.map { it.copy(purchaseId = paidId) })
            } else null
            onDone(unpaidRes, paidRes, plan.message)
        }
    }

    fun getProductHistorySummary(product: ProductEntity) =
        PosLogicHelper.computeProductHistory(product, purchases.value, transactions.value, stockAdjustments.value)

    fun reconcileProductStock(product: ProductEntity, physicalMainQty: Int, physicalLoosePcs: Int, notes: String, onDone: (String) -> Unit) {
        val per = product.pcsPerUnit.coerceAtLeast(1); val sysPcs = product.stock * per + product.loosePcs
        val physPcs = physicalMainQty.coerceAtLeast(0) * per + physicalLoosePcs.coerceAtLeast(0); val diffPcs = sysPcs - physPcs
        val hist = getProductHistorySummary(product); val buyUnit = if (product.buyPrice > 0L) product.buyPrice else product.price
        val adj = if (diffPcs != 0) StockAdjustmentEntity(
            productId = product.id, productName = product.name, type = if (diffPcs > 0) "KONSUMSI_PRIBADI" else "PENYESUAIAN_TAMBAH",
            qtyPcs = kotlin.math.abs(diffPcs), pcsPerUnit = per, unitName = product.unit,
            estimatedValue = ((buyUnit.toDouble() / per) * kotlin.math.abs(diffPcs)).roundToLong(),
            physicalStockAfterPcs = physPcs, soldHistoryPcs = hist.totalSoldPcs,
            notes = notes.ifBlank { if (diffPcs > 0) "Selisih rekonsiliasi -> Konsumsi pribadi" else "Kelebihan stok fisik" }
        ) else null
        viewModelScope.launch {
            dao.reconcileProductStock(product.id, physicalMainQty, physicalLoosePcs, adj)
            onDone(when { diffPcs > 0 -> "Rekonsiliasi disimpan: $diffPcs pcs dicatat sebagai Konsumsi Pribadi."; diffPcs < 0 -> "Rekonsiliasi disimpan: kelebihan ${-diffPcs} pcs ditambahkan ke stok."; else -> "Stok ${product.name} sudah cocok dengan catatan!" })
        }
    }

    fun returnPurchaseItem(pw: PurchaseWithItems, itemIndex: Int, returnQty: Int, notes: String, onDone: (String) -> Unit) {
        val item = pw.items.getOrNull(itemIndex) ?: return
        if (returnQty <= 0 || returnQty > item.qty) return onDone("Jumlah retur harus antara 1..${item.qty}")
        val prod = products.value.find { it.id == item.productId }; val per = prod?.pcsPerUnit?.coerceAtLeast(1) ?: 1; val unitName = prod?.unit ?: "satuan"
        val updatedItems = pw.items.mapIndexedNotNull { idx, it ->
            if (idx != itemIndex) it else if (it.qty - returnQty > 0) it.copy(qty = it.qty - returnQty, subtotal = (it.qty - returnQty) * it.priceAtPurchase) else null
        }
        val log = StockAdjustmentEntity(productId = item.productId, productName = item.productName, type = "RETUR_PEMASOK", qtyPcs = returnQty * per, pcsPerUnit = per, unitName = unitName, estimatedValue = returnQty * item.priceAtPurchase, notes = notes.ifBlank { "Retur ${pw.purchase.invoiceNumber} (${pw.purchase.supplierName})" })
        viewModelScope.launch { dao.returnPurchaseItem(pw.purchase.id, updatedItems, item.productId, returnQty, false, log); onDone("Berhasil retur $returnQty $unitName ke pemasok & stok dikurangi!") }
    }

    fun directReturnToSupplier(product: ProductEntity, qty: Int, asPcs: Boolean, supplierName: String, notes: String, onDone: (String) -> Unit) {
        if (qty <= 0) return onDone("Jumlah retur harus lebih dari 0")
        val per = product.pcsPerUnit.coerceAtLeast(1); val availPcs = totalPcsAvailable(product); val subPcs = if (asPcs) qty else qty * per
        if (subPcs > availPcs) return onDone("Stok ${product.name} tidak mencukupi!")
        val buyUnit = if (product.buyPrice > 0L) product.buyPrice else product.price
        val estVal = if (asPcs) (buyUnit.toDouble() / per * qty).roundToLong() else qty * buyUnit
        val noteFinal = listOfNotNull(supplierName.takeIf { it.isNotBlank() }?.let { "Ke: $it" }, notes.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { "Pengembalian ke pemasok" }
        val log = StockAdjustmentEntity(productId = product.id, productName = product.name, type = "RETUR_PEMASOK", qtyPcs = subPcs, pcsPerUnit = per, unitName = product.unit, estimatedValue = estVal, physicalStockAfterPcs = availPcs - subPcs, notes = noteFinal)
        viewModelScope.launch { dao.recordDirectSupplierReturn(product.id, qty, asPcs, log); onDone("Berhasil retur $qty ${if (asPcs) "pcs" else product.unit} ke pemasok!") }
    }

    fun deleteStockAdjustment(adj: StockAdjustmentEntity) { viewModelScope.launch { dao.deleteStockAdjustment(adj) } }
    fun deleteTransaction(txWithItems: TransactionWithItems, restoreStock: Boolean) { viewModelScope.launch { dao.deleteTransactionWithOption(txWithItems, restoreStock) } }
    fun deletePurchase(purchaseWithItems: PurchaseWithItems, revertStock: Boolean) { viewModelScope.launch { dao.deletePurchaseWithOption(purchaseWithItems, revertStock) } }

    fun saveProductAndMaybeBuy(id: Long?, name: String, buyPrice: Long, sellPrice: Long, stock: Int, unit: String, pcsPerUnit: Int, loosePcs: Int, recordAsPurchase: Boolean, syncUnpaidNotas: Boolean = true, syncPaidNotas: Boolean = false, onReadyForPurchaseCheckout: () -> Unit) {
        viewModelScope.launch {
            val cleanName = name.trim(); val cleanUnit = unit.ifBlank { "pcs" }.trim(); val finalSell = if (sellPrice > 0L) sellPrice else buyPrice
            val per = pcsPerUnit.coerceAtLeast(1); val totalPcs = stock.coerceAtLeast(0) * per + loosePcs.coerceAtLeast(0)
            val prod = ProductEntity(id ?: 0L, cleanName, finalSell, totalPcs / per, cleanUnit, buyPrice, per, totalPcs % per)
            if (id != null) dao.updateBuyPriceAndSyncPurchases(prod, syncUnpaidNotas, syncPaidNotas)
            else if (recordAsPurchase && stock > 0) {
                val newProd = prod.copy(stock = 0); val newId = dao.upsertProduct(newProd)
                setPurchaseCartQuantity(newProd.copy(id = newId), stock); onReadyForPurchaseCheckout()
            } else dao.upsertProduct(prod)
        }
    }

    fun deleteProduct(product: ProductEntity) { viewModelScope.launch { dao.deleteProduct(product) } }
    fun saveCustomer(id: Long?, name: String, phone: String, notes: String) { viewModelScope.launch { dao.upsertCustomer(CustomerEntity(id ?: 0L, name.trim(), phone.trim(), notes.trim())) } }
    fun deleteCustomer(customer: CustomerEntity) { viewModelScope.launch { dao.deleteCustomer(customer) } }
    fun saveSupplier(id: Long?, name: String, phone: String, notes: String) { viewModelScope.launch { dao.upsertSupplier(SupplierEntity(id ?: 0L, name.trim(), phone.trim(), notes.trim())) } }
    fun deleteSupplier(supplier: SupplierEntity) { viewModelScope.launch { dao.deleteSupplier(supplier) } }
}
