package com.example.kasiroffline.ui

import com.example.kasiroffline.data.*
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
        product: ProductEntity,
        purchases: List<PurchaseWithItems>,
        transactions: List<TransactionWithItems>,
        adjustments: List<StockAdjustmentEntity>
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
        items: List<TransactionItemEntity>,
        itemIndex: Int,
        returnQty: Int,
        returnAsPcs: Boolean,
        pcsPerUnitInput: Int
    ): Triple<List<TransactionItemEntity>, Int?, Boolean>? {
        val item = items.getOrNull(itemIndex) ?: return null
        val updatedItems = mutableListOf<TransactionItemEntity>()
        var pcsHint: Int? = null
        var finalReturnIsPcs = item.isPcs
        if (item.isPcs || !returnAsPcs) {
            if (returnQty > item.qty) return null
            items.forEachIndexed { idx, it ->
                if (idx != itemIndex) updatedItems.add(it)
                else if (it.qty - returnQty > 0) updatedItems.add(it.copy(qty = it.qty - returnQty, subtotal = (it.qty - returnQty) * it.priceAtSale))
            }
        } else {
            val per = pcsPerUnitInput.coerceAtLeast(2)
            val totalPcs = item.qty * per
            if (returnQty > totalPcs) return null
            val remPcs = totalPcs - returnQty
            val pricePerPc = (item.priceAtSale.toDouble() / per).roundToLong()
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
}
