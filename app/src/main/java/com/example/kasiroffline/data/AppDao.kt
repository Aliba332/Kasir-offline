package com.example.kasiroffline.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM products ORDER BY name ASC")
    fun getAllProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :productId LIMIT 1")
    suspend fun getProductById(productId: Long): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(product: ProductEntity): Long

    @Delete
    suspend fun deleteProduct(product: ProductEntity)

    @Query("UPDATE products SET stock = stock + :delta WHERE id = :productId")
    suspend fun addStock(productId: Long, delta: Int)

    @Query("UPDATE products SET stock = MAX(0, stock - :qty) WHERE id = :productId")
    suspend fun reduceStockSafe(productId: Long, qty: Int)

    @Transaction
    suspend fun addStockUnit(productId: Long, qty: Int, isPcs: Boolean) {
        val p = getProductById(productId) ?: return
        if (!isPcs) upsertProduct(p.copy(stock = p.stock + qty))
        else {
            val per = p.pcsPerUnit.coerceAtLeast(1)
            val totalPcs = p.stock * per + p.loosePcs + qty
            upsertProduct(p.copy(stock = totalPcs / per, loosePcs = totalPcs % per))
        }
    }

    @Transaction
    suspend fun deductStockUnit(productId: Long, qty: Int, isPcs: Boolean, productNameFallback: String) {
        val p = getProductById(productId) ?: throw IllegalStateException("Produk '$productNameFallback' tidak ditemukan!")
        if (!isPcs) {
            if (p.stock < qty) throw IllegalStateException("Stok '${p.name}' tidak mencukupi!")
            upsertProduct(p.copy(stock = p.stock - qty))
        } else {
            val per = p.pcsPerUnit.coerceAtLeast(1)
            val totalPcs = p.stock * per + p.loosePcs
            if (totalPcs < qty) throw IllegalStateException("Stok '${p.name}' tersisa $totalPcs pcs!")
            val rem = totalPcs - qty
            upsertProduct(p.copy(stock = rem / per, loosePcs = rem % per))
        }
    }

    @Transaction
    suspend fun deductStockUnitSafe(productId: Long, qty: Int, isPcs: Boolean) {
        val p = getProductById(productId) ?: return
        val per = p.pcsPerUnit.coerceAtLeast(1)
        val totalPcs = p.stock * per + p.loosePcs
        val subPcs = if (isPcs) qty else qty * per
        val rem = (totalPcs - subPcs).coerceAtLeast(0)
        upsertProduct(p.copy(stock = rem / per, loosePcs = rem % per))
    }

    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun getAllCustomers(): Flow<List<CustomerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomer(customer: CustomerEntity): Long

    @Delete
    suspend fun deleteCustomer(customer: CustomerEntity)

    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    fun getAllSuppliers(): Flow<List<SupplierEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSupplier(supplier: SupplierEntity): Long

    @Delete
    suspend fun deleteSupplier(supplier: SupplierEntity)

    @Transaction
    @Query("SELECT * FROM transactions ORDER BY createdAt DESC")
    fun getAllTransactionsWithItems(): Flow<List<TransactionWithItems>>

    @Insert
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @Insert
    suspend fun insertTransactionItems(items: List<TransactionItemEntity>)

    @Query("SELECT * FROM transactions WHERE id = :transactionId LIMIT 1")
    suspend fun getTransactionById(transactionId: Long): TransactionEntity?

    @Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    @Query("DELETE FROM transaction_items WHERE transactionId = :transactionId")
    suspend fun deleteItemsByTransactionId(transactionId: Long)

    @Transaction
    suspend fun addPartialPayment(transactionId: Long, additionalPaid: Long) {
        val tx = getTransactionById(transactionId) ?: return
        val newTotalPaid = tx.paidAmount + additionalPaid
        val updated = if (newTotalPaid >= tx.totalAmount) {
            tx.copy(paidAmount = tx.totalAmount, changeAmount = (newTotalPaid - tx.totalAmount).coerceAtLeast(0L), status = "LUNAS")
        } else tx.copy(paidAmount = newTotalPaid, changeAmount = 0L, status = "BELUM_LUNAS")
        updateTransaction(updated)
    }

    @Transaction
    suspend fun splitPartialPayment(
        oldTransactionId: Long, remainingItems: List<TransactionItemEntity>, newOldTotal: Long,
        paidTransaction: TransactionEntity, paidItems: List<TransactionItemEntity>
    ): Long {
        val oldTx = getTransactionById(oldTransactionId) ?: throw IllegalStateException("Nota lama tidak ditemukan")
        deleteItemsByTransactionId(oldTransactionId)
        insertTransactionItems(remainingItems.map { it.copy(id = 0L, transactionId = oldTransactionId) })
        updateTransaction(oldTx.copy(totalAmount = newOldTotal, paidAmount = oldTx.paidAmount.coerceAtMost(newOldTotal), status = if (oldTx.paidAmount >= newOldTotal) "LUNAS" else "BELUM_LUNAS"))
        val paidId = insertTransaction(paidTransaction)
        insertTransactionItems(paidItems.map { it.copy(id = 0L, transactionId = paidId) })
        return paidId
    }

    @Transaction
    suspend fun processConsignmentReturn(
        transactionId: Long, updatedItems: List<TransactionItemEntity>,
        productIdToReturn: Long, returnQty: Int, returnIsPcs: Boolean, pcsPerUnitHint: Int?
    ) {
        val oldTx = getTransactionById(transactionId) ?: return
        if (pcsPerUnitHint != null && pcsPerUnitHint > 1) {
            getProductById(productIdToReturn)?.let { p ->
                if (p.pcsPerUnit != pcsPerUnitHint) {
                    val totalPcs = p.stock * p.pcsPerUnit.coerceAtLeast(1) + p.loosePcs
                    upsertProduct(p.copy(pcsPerUnit = pcsPerUnitHint, stock = totalPcs / pcsPerUnitHint, loosePcs = totalPcs % pcsPerUnitHint))
                }
            }
        }
        addStockUnit(productIdToReturn, returnQty, returnIsPcs)
        if (updatedItems.isEmpty()) deleteTransaction(oldTx)
        else {
            deleteItemsByTransactionId(transactionId)
            insertTransactionItems(updatedItems.map { it.copy(id = 0L, transactionId = transactionId) })
            val newTotal = updatedItems.sumOf { it.subtotal }
            val newPaid = oldTx.paidAmount.coerceAtMost(newTotal)
            val newChange = (oldTx.paidAmount - newTotal).coerceAtLeast(0L)
            updateTransaction(oldTx.copy(totalAmount = newTotal, paidAmount = newPaid, changeAmount = oldTx.changeAmount + newChange, status = if (newPaid >= newTotal) "LUNAS" else "BELUM_LUNAS"))
        }
    }

    @Delete
    suspend fun deleteTransaction(transaction: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id IN (:ids)")
    suspend fun deleteTransactionsByIds(ids: List<Long>)

    @Transaction
    suspend fun deleteTransactionWithOption(txWithItems: TransactionWithItems, restoreStock: Boolean) {
        if (restoreStock) for (item in txWithItems.items) addStockUnit(item.productId, item.qty, item.isPcs)
        deleteTransaction(txWithItems.transaction)
    }

    @Transaction
    suspend fun checkoutTransactionWithMerge(
        newTransaction: TransactionEntity, mergedItems: List<TransactionItemEntity>,
        newCartItemsToDeduct: List<TransactionItemEntity>, oldTransactionIdsToDelete: List<Long>,
        paidSplitTransaction: TransactionEntity? = null, paidSplitItems: List<TransactionItemEntity> = emptyList()
    ): Pair<Long, Long?> {
        for (item in newCartItemsToDeduct) deductStockUnit(item.productId, item.qty, item.isPcs, item.productName)
        if (oldTransactionIdsToDelete.isNotEmpty()) deleteTransactionsByIds(oldTransactionIdsToDelete)
        val mainId = insertTransaction(newTransaction)
        insertTransactionItems(mergedItems.map { it.copy(id = 0L, transactionId = mainId) })
        var paidId: Long? = null
        if (paidSplitTransaction != null && paidSplitItems.isNotEmpty()) {
            paidId = insertTransaction(paidSplitTransaction)
            insertTransactionItems(paidSplitItems.map { it.copy(id = 0L, transactionId = paidId) })
        }
        return mainId to paidId
    }

    @Transaction
    @Query("SELECT * FROM purchases ORDER BY createdAt DESC")
    fun getAllPurchasesWithItems(): Flow<List<PurchaseWithItems>>

    @Insert
    suspend fun insertPurchase(purchase: PurchaseEntity): Long

    @Insert
    suspend fun insertPurchaseItems(items: List<PurchaseItemEntity>)

    @Insert
    suspend fun insertPurchaseInstallments(installments: List<PurchaseInstallmentEntity>)

    @Query("SELECT * FROM purchases WHERE id = :purchaseId LIMIT 1")
    suspend fun getPurchaseById(purchaseId: Long): PurchaseEntity?

    @Update
    suspend fun updatePurchase(purchase: PurchaseEntity)

    @Query("DELETE FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun deleteItemsByPurchaseId(purchaseId: Long)

    @Query("DELETE FROM purchase_installments WHERE purchaseId = :purchaseId")
    suspend fun deleteInstallmentsByPurchaseId(purchaseId: Long)

    @Query("SELECT DISTINCT p.* FROM purchases p INNER JOIN purchase_items pi ON p.id = pi.purchaseId WHERE pi.productId = :productId")
    suspend fun getPurchasesContainingProduct(productId: Long): List<PurchaseEntity>

    @Query("SELECT * FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun getPurchaseItemsByPurchaseId(purchaseId: Long): List<PurchaseItemEntity>

    @Transaction
    suspend fun updateBuyPriceAndSyncPurchases(product: ProductEntity, updateUnpaidNotas: Boolean, updatePaidNotas: Boolean) {
        upsertProduct(product)
        if (!updateUnpaidNotas && !updatePaidNotas) return
        val affected = getPurchasesContainingProduct(product.id)
        for (p in affected) {
            val isUnpaid = p.status == "BELUM_LUNAS"
            if ((isUnpaid && updateUnpaidNotas) || (!isUnpaid && updatePaidNotas)) {
                val items = getPurchaseItemsByPurchaseId(p.id)
                val updatedItems = items.map { item ->
                    if (item.productId == product.id) item.copy(productName = product.name, priceAtPurchase = product.buyPrice, subtotal = item.qty * product.buyPrice)
                    else item
                }
                deleteItemsByPurchaseId(p.id)
                insertPurchaseItems(updatedItems.map { it.copy(id = 0L, purchaseId = p.id) })
                val newTotal = updatedItems.sumOf { it.subtotal }
                val newPaid = p.paidAmount.coerceAtMost(newTotal)
                val extraChange = (p.paidAmount - newTotal).coerceAtLeast(0L)
                updatePurchase(p.copy(totalAmount = newTotal, paidAmount = newPaid, changeAmount = p.changeAmount + extraChange, status = if (newPaid >= newTotal) "LUNAS" else "BELUM_LUNAS"))
            }
        }
    }

    @Transaction
    suspend fun applyPurchaseProductPayment(
        oldPurchaseId: Long,
        updatedUnpaidPurchase: PurchaseEntity?,
        updatedUnpaidItems: List<PurchaseItemEntity>,
        updatedUnpaidInstallments: List<PurchaseInstallmentEntity>,
        paidNota: PurchaseEntity?,
        paidNotaItems: List<PurchaseItemEntity>,
        paidNotaInstallments: List<PurchaseInstallmentEntity>
    ): Long? {
        val oldP = getPurchaseById(oldPurchaseId) ?: return null
        if (updatedUnpaidPurchase == null || updatedUnpaidItems.isEmpty()) {
            deletePurchase(oldP)
        } else {
            deleteItemsByPurchaseId(oldPurchaseId)
            insertPurchaseItems(updatedUnpaidItems.map { it.copy(id = 0L, purchaseId = oldPurchaseId) })
            deleteInstallmentsByPurchaseId(oldPurchaseId)
            insertPurchaseInstallments(updatedUnpaidInstallments.map { it.copy(id = 0L, purchaseId = oldPurchaseId) })
            updatePurchase(updatedUnpaidPurchase)
        }
        var paidId: Long? = null
        if (paidNota != null && paidNotaItems.isNotEmpty()) {
            paidId = insertPurchase(paidNota)
            insertPurchaseItems(paidNotaItems.map { it.copy(id = 0L, purchaseId = paidId) })
            if (paidNotaInstallments.isNotEmpty()) {
                insertPurchaseInstallments(paidNotaInstallments.map { it.copy(id = 0L, purchaseId = paidId) })
            }
        }
        return paidId
    }

    @Transaction
    suspend fun returnPurchaseItem(
        purchaseId: Long, updatedItems: List<PurchaseItemEntity>,
        productId: Long, returnQty: Int, returnIsPcs: Boolean, supplierReturnLog: StockAdjustmentEntity?
    ) {
        val oldP = getPurchaseById(purchaseId) ?: return
        deductStockUnitSafe(productId, returnQty, returnIsPcs)
        if (updatedItems.isEmpty()) deletePurchase(oldP)
        else {
            deleteItemsByPurchaseId(purchaseId)
            insertPurchaseItems(updatedItems.map { it.copy(id = 0L, purchaseId = purchaseId) })
            val newTotal = updatedItems.sumOf { it.subtotal }
            val newPaid = oldP.paidAmount.coerceAtMost(newTotal)
            val newChange = (oldP.paidAmount - newTotal).coerceAtLeast(0L)
            updatePurchase(oldP.copy(totalAmount = newTotal, paidAmount = newPaid, changeAmount = oldP.changeAmount + newChange, status = if (newPaid >= newTotal) "LUNAS" else "BELUM_LUNAS"))
        }
        if (supplierReturnLog != null) insertStockAdjustment(supplierReturnLog)
    }

    @Delete
    suspend fun deletePurchase(purchase: PurchaseEntity)

    @Query("DELETE FROM purchases WHERE id IN (:ids)")
    suspend fun deletePurchasesByIds(ids: List<Long>)

    @Transaction
    suspend fun deletePurchaseWithOption(purchaseWithItems: PurchaseWithItems, revertStock: Boolean) {
        if (revertStock) for (item in purchaseWithItems.items) reduceStockSafe(item.productId, item.qty)
        deletePurchase(purchaseWithItems.purchase)
    }

    @Transaction
    suspend fun checkoutPurchaseWithMerge(
        newPurchase: PurchaseEntity, mergedItems: List<PurchaseItemEntity>,
        newItemsToAddStock: List<PurchaseItemEntity>, oldPurchaseIdsToDelete: List<Long>,
        carriedInstallments: List<PurchaseInstallmentEntity> = emptyList()
    ): Long {
        for (item in newItemsToAddStock) addStock(item.productId, item.qty)
        if (oldPurchaseIdsToDelete.isNotEmpty()) deletePurchasesByIds(oldPurchaseIdsToDelete)
        val pId = insertPurchase(newPurchase)
        insertPurchaseItems(mergedItems.map { it.copy(id = 0L, purchaseId = pId) })
        if (carriedInstallments.isNotEmpty()) {
            insertPurchaseInstallments(carriedInstallments.map { it.copy(id = 0L, purchaseId = pId) })
        }
        return pId
    }

    @Query("SELECT * FROM stock_adjustments ORDER BY createdAt DESC")
    fun getAllStockAdjustments(): Flow<List<StockAdjustmentEntity>>

    @Insert
    suspend fun insertStockAdjustment(adjustment: StockAdjustmentEntity): Long

    @Delete
    suspend fun deleteStockAdjustment(adjustment: StockAdjustmentEntity)

    @Transaction
    suspend fun reconcileProductStock(productId: Long, physicalMainQty: Int, physicalLoosePcs: Int, adjustment: StockAdjustmentEntity?) {
        val p = getProductById(productId) ?: return
        val per = p.pcsPerUnit.coerceAtLeast(1)
        val totalPcs = physicalMainQty.coerceAtLeast(0) * per + physicalLoosePcs.coerceAtLeast(0)
        upsertProduct(p.copy(stock = totalPcs / per, loosePcs = totalPcs % per))
        if (adjustment != null) insertStockAdjustment(adjustment)
    }

    @Transaction
    suspend fun recordDirectSupplierReturn(productId: Long, qty: Int, isPcs: Boolean, log: StockAdjustmentEntity) {
        deductStockUnitSafe(productId, qty, isPcs)
        insertStockAdjustment(log)
    }
}
