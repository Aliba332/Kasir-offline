package com.example.kasiroffline.ui

import com.example.kasiroffline.data.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

data class ProductStockHistorySummary(
    val purchasedPcs: Int,
    val soldCashPcs: Int,
    val soldUnpaidPcs: Int,
    val returnedToSupplierPcs: Int,
    val personalConsumedPcs: Int
) {
    val totalSoldPcs: Int get() = soldCashPcs + soldUnpaidPcs
}

data class PurchasePayPlan(
    val updatedUnpaidPurchase: PurchaseEntity? = null,
    val updatedUnpaidItems: List<PurchaseItemEntity> = emptyList(),
    val updatedUnpaidInstallments: List<PurchaseInstallmentEntity> = emptyList(),
    val paidNota: PurchaseEntity? = null,
    val paidNotaItems: List<PurchaseItemEntity> = emptyList(),
    val paidNotaInstallments: List<PurchaseInstallmentEntity> = emptyList(),
    val message: String = "",
    val error: String? = null
)

object PosLogicHelper {
    fun buildMergedItems(cartItems: List<CartItem>, oldUnpaid: List<TransactionWithItems>, includeOld: Boolean): List<TransactionItemEntity> {
        val raw = mutableListOf<TransactionItemEntity>()
        if (includeOld) oldUnpaid.forEach { raw.addAll(it.items) }
        cartItems.forEach {
            raw.add(TransactionItemEntity(productId = it.product.id, productName = it.product.name, qty = it.qty, priceAtSale = it.unitPrice, subtotal = it.subtotal, isPcs = it.isPcs))
        }
        val grouped = linkedMapOf<Triple<String, Long, Boolean>, TransactionItemEntity>()
        for (item in raw) {
            val key = Triple(item.productName.trim().lowercase(), item.priceAtSale, item.isPcs)
            val ex = grouped[key]
            grouped[key] = if (ex != null) { val q = ex.qty + item.qty; ex.copy(qty = q, subtotal = q * ex.priceAtSale) } else item.copy(id = 0L, transactionId = 0L)
        }
        return grouped.values.toList()
    }

    fun buildMergedPurchaseItems(cartItems: List<PurchaseCartItem>, oldUnpaid: List<PurchaseWithItems>, includeOld: Boolean): List<PurchaseItemEntity> {
        val raw = mutableListOf<PurchaseItemEntity>()
        if (includeOld) oldUnpaid.forEach { raw.addAll(it.items) }
        cartItems.forEach {
            raw.add(PurchaseItemEntity(productId = it.product.id, productName = it.product.name, qty = it.qty, priceAtPurchase = it.unitPrice, subtotal = it.subtotal))
        }
        val grouped = linkedMapOf<Pair<String, Long>, PurchaseItemEntity>()
        for (item in raw) {
            val key = item.productName.trim().lowercase() to item.priceAtPurchase
            val ex = grouped[key]
            grouped[key] = if (ex != null) { val q = ex.qty + item.qty; ex.copy(qty = q, subtotal = q * ex.priceAtPurchase) } else item.copy(id = 0L, purchaseId = 0L)
        }
        return grouped.values.toList()
    }

    fun computeProductHistory(
        product: ProductEntity, purchases: List<PurchaseWithItems>,
        transactions: List<TransactionWithItems>, adjustments: List<StockAdjustmentEntity>
    ): ProductStockHistorySummary {
        val per = product.pcsPerUnit.coerceAtLeast(1)
        val purchasedPcs = purchases.flatMap { it.items }.filter { it.productId == product.id }.sumOf { it.qty * per }
        var soldCash = 0; var soldUnpaid = 0
        transactions.forEach { txW ->
            txW.items.filter { it.productId == product.id }.forEach { it ->
                val pcs = if (it.isPcs) it.qty else it.qty * per
                if (txW.transaction.status == "LUNAS") soldCash += pcs else soldUnpaid += pcs
            }
        }
        val retSup = adjustments.filter { it.productId == product.id && it.type == "RETUR_PEMASOK" }.sumOf { it.qtyPcs }
        val personal = adjustments.filter { it.productId == product.id && it.type == "KONSUMSI_PRIBADI" }.sumOf { it.qtyPcs }
        return ProductStockHistorySummary(purchasedPcs, soldCash, soldUnpaid, retSup, personal)
    }

    fun computeConsignmentReturnItems(
        items: List<TransactionItemEntity>, itemIndex: Int, returnQty: Int, returnAsPcs: Boolean, pcsPerUnitInput: Int
    ): Triple<List<TransactionItemEntity>, Int?, Boolean>? {
        val item = items.getOrNull(itemIndex) ?: return null
        val updatedItems = mutableListOf<TransactionItemEntity>()
        var pcsHint: Int? = null; var finalReturnIsPcs = item.isPcs
        if (item.isPcs || !returnAsPcs) {
            if (returnQty > item.qty) return null
            items.forEachIndexed { idx, it ->
                if (idx != itemIndex) updatedItems.add(it)
                else if (it.qty - returnQty > 0) updatedItems.add(it.copy(qty = it.qty - returnQty, subtotal = (it.qty - returnQty) * it.priceAtSale))
            }
        } else {
            val per = pcsPerUnitInput.coerceAtLeast(2); val totalPcs = item.qty * per
            if (returnQty > totalPcs) return null
            val remPcs = totalPcs - returnQty; val pricePerPc = (item.priceAtSale.toDouble() / per).roundToLong()
            items.forEachIndexed { idx, it ->
                if (idx != itemIndex) updatedItems.add(it)
                else if (remPcs > 0) {
                    if (remPcs % per == 0) updatedItems.add(it.copy(qty = remPcs / per, subtotal = (remPcs / per) * it.priceAtSale, isPcs = false))
                    else updatedItems.add(it.copy(qty = remPcs, priceAtSale = pricePerPc, subtotal = remPcs * pricePerPc, isPcs = true))
                }
            }
            pcsHint = per; finalReturnIsPcs = true
        }
        return Triple(updatedItems, pcsHint, finalReturnIsPcs)
    }

    fun computePurchaseProductPayment(
        pw: PurchaseWithItems, itemIndex: Int, isCashMode: Boolean, payQty: Int, cicilAmount: Long
    ): PurchasePayPlan {
        val oldP = pw.purchase
        val item = pw.items.getOrNull(itemIndex) ?: return PurchasePayPlan(error = "Produk tidak ditemukan")
        val unitPrice = item.priceAtPurchase
        val itemInsts = pw.installments.filter { it.productId == item.productId && it.productName.equals(item.productName, ignoreCase = true) }
        val otherInsts = pw.installments.filterNot { it.productId == item.productId && it.productName.equals(item.productName, ignoreCase = true) }
        val prevProductPaid = itemInsts.sumOf { it.amount }
        val otherPaid = (oldP.paidAmount - prevProductPaid).coerceAtLeast(0L)

        val now = System.currentTimeMillis()
        val todayStr = SimpleDateFormat("dd/MM", Locale.forLanguageTag("id-ID")).format(Date(now))
        val newInv = "BL-" + SimpleDateFormat("yyMMddHHmmss", Locale.getDefault()).format(Date(now))

        if (isCashMode) {
            if (payQty <= 0 || payQty > item.qty) return PurchasePayPlan(error = "Jumlah harus 1..${item.qty}")
            val targetTotal = payQty * unitPrice
            val neededToday = (targetTotal - prevProductPaid).coerceAtLeast(0L)
            val paidInsts = itemInsts.map { it.copy(id = 0L, purchaseId = 0L) } +
                (if (neededToday > 0L) listOf(PurchaseInstallmentEntity(productId = item.productId, productName = item.productName, amount = neededToday, dateLabel = todayStr, createdAt = now)) else emptyList())
            val paidNota = PurchaseEntity(invoiceNumber = "$newInv-L", supplierId = oldP.supplierId, supplierName = oldP.supplierName, totalAmount = targetTotal, paidAmount = targetTotal, changeAmount = 0L, paymentMethod = "TUNAI", status = "LUNAS", createdAt = now)
            val paidItems = listOf(item.copy(id = 0L, purchaseId = 0L, qty = payQty, subtotal = targetTotal))
            val remQty = item.qty - payQty
            val updatedItems = pw.items.mapIndexedNotNull { idx, it ->
                if (idx != itemIndex) it.copy(id = 0L, purchaseId = 0L)
                else if (remQty > 0) it.copy(id = 0L, purchaseId = 0L, qty = remQty, subtotal = remQty * it.priceAtPurchase) else null
            }
            val updatedUnpaidInsts = otherInsts.map { it.copy(id = 0L, purchaseId = 0L) }
            val updatedUnpaidP = if (updatedItems.isEmpty()) null else {
                val nt = updatedItems.sumOf { it.subtotal }; val np = otherPaid.coerceAtMost(nt)
                oldP.copy(invoiceNumber = newInv, totalAmount = nt, paidAmount = np, paymentMethod = if (np > 0L) "BAYAR_SEBAGIAN" else "BAYAR_NANTI", status = if (np >= nt) "LUNAS" else "BELUM_LUNAS")
            }
            return PurchasePayPlan(updatedUnpaidP, updatedItems, updatedUnpaidInsts, paidNota, paidItems, paidInsts, "Pelunasan $payQty ${item.productName} berhasil!")
        } else {
            if (cicilAmount <= 0L) return PurchasePayPlan(error = "Masukkan nominal cicilan yang valid!")
            val maxForItem = (item.qty * unitPrice - prevProductPaid).coerceAtLeast(0L)
            val overallRem = (oldP.totalAmount - oldP.paidAmount).coerceAtLeast(0L)
            if (cicilAmount > maxForItem) return PurchasePayPlan(error = "Maksimal sisa untuk ${item.productName}: ${rupiah(maxForItem)}")
            if (cicilAmount > overallRem) return PurchasePayPlan(error = "Nominal melebihi sisa utang nota (${rupiah(overallRem)})")

            val todayInst = PurchaseInstallmentEntity(productId = item.productId, productName = item.productName, amount = cicilAmount, dateLabel = todayStr, createdAt = now)
            val totalProdPaid = prevProductPaid + cicilAmount
            val lunasUnits = if (unitPrice > 0L) (totalProdPaid / unitPrice).toInt().coerceAtMost(item.qty) else 0

            if (lunasUnits == 0) {
                val updatedItems = pw.items.map { it.copy(id = 0L, purchaseId = 0L) }
                val updatedInsts = (pw.installments + todayInst).map { it.copy(id = 0L, purchaseId = 0L) }
                val newPaid = oldP.paidAmount + cicilAmount
                val updatedP = oldP.copy(invoiceNumber = newInv, paidAmount = newPaid, paymentMethod = "BAYAR_SEBAGIAN", status = if (newPaid >= oldP.totalAmount) "LUNAS" else "BELUM_LUNAS")
                return PurchasePayPlan(updatedP, updatedItems, updatedInsts, null, emptyList(), emptyList(), "Cicilan $todayStr untuk ${item.productName} (${rupiah(cicilAmount)}) dicatat!")
            } else {
                val lunasTotal = lunasUnits * unitPrice
                val carryover = (totalProdPaid - lunasTotal).coerceAtLeast(0L)
                val paidNowForLunas = (cicilAmount - carryover).coerceAtLeast(0L)
                val paidInsts = itemInsts.map { it.copy(id = 0L, purchaseId = 0L) } +
                    (if (paidNowForLunas > 0L) listOf(todayInst.copy(amount = paidNowForLunas)) else emptyList())
                val paidNota = PurchaseEntity(invoiceNumber = "$newInv-L", supplierId = oldP.supplierId, supplierName = oldP.supplierName, totalAmount = lunasTotal, paidAmount = lunasTotal, changeAmount = 0L, paymentMethod = "TUNAI", status = "LUNAS", createdAt = now)
                val paidItems = listOf(item.copy(id = 0L, purchaseId = 0L, qty = lunasUnits, subtotal = lunasTotal))
                val remQty = item.qty - lunasUnits
                val updatedItems = pw.items.mapIndexedNotNull { idx, it ->
                    if (idx != itemIndex) it.copy(id = 0L, purchaseId = 0L)
                    else if (remQty > 0) it.copy(id = 0L, purchaseId = 0L, qty = remQty, subtotal = remQty * it.priceAtPurchase) else null
                }
                val carryInst = if (carryover > 0L && remQty > 0) listOf(todayInst.copy(id = 0L, purchaseId = 0L, amount = carryover)) else emptyList()
                val updatedUnpaidInsts = otherInsts.map { it.copy(id = 0L, purchaseId = 0L) } + carryInst
                val updatedUnpaidP = if (updatedItems.isEmpty()) null else {
                    val nt = updatedItems.sumOf { it.subtotal }; val np = (otherPaid + carryover).coerceAtMost(nt)
                    oldP.copy(invoiceNumber = newInv, totalAmount = nt, paidAmount = np, paymentMethod = if (np > 0L) "BAYAR_SEBAGIAN" else "BAYAR_NANTI", status = if (np >= nt) "LUNAS" else "BELUM_LUNAS")
                }
                return PurchasePayPlan(updatedUnpaidP, updatedItems, updatedUnpaidInsts, paidNota, paidItems, paidInsts, "$lunasUnits ${item.productName} sudah LUNAS & dipisahkan ke nota pelunasan!")
            }
        }
    }
}
