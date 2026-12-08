package com.example.kasiroffline.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM products ORDER BY name ASC")
    fun getAllProducts(): Flow<List<ProductEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(product: ProductEntity): Long

    @Delete
    suspend fun deleteProduct(product: ProductEntity)

    @Query("UPDATE products SET stock = stock + :delta WHERE id = :productId")
    suspend fun addStock(productId: Long, delta: Int)

    @Query("UPDATE products SET stock = MAX(0, stock - :qty) WHERE id = :productId")
    suspend fun reduceStockSafe(productId: Long, qty: Int)

    @Query("UPDATE products SET stock = stock - :qty WHERE id = :productId AND stock >= :qty")
    suspend fun deductStock(productId: Long, qty: Int): Int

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
            tx.copy(
                paidAmount = tx.totalAmount,
                changeAmount = (newTotalPaid - tx.totalAmount).coerceAtLeast(0L),
                status = "LUNAS"
            )
        } else {
            tx.copy(paidAmount = newTotalPaid, changeAmount = 0L, status = "BELUM_LUNAS")
        }
        updateTransaction(updated)
    }

    @Transaction
    suspend fun splitPartialPayment(
        oldTransactionId: Long,
        remainingItems: List<TransactionItemEntity>,
        newOldTotal: Long,
        paidTransaction: TransactionEntity,
        paidItems: List<TransactionItemEntity>
    ): Long {
        val oldTx = getTransactionById(oldTransactionId) ?: throw IllegalStateException("Nota lama tidak ditemukan")
        deleteItemsByTransactionId(oldTransactionId)
        insertTransactionItems(remainingItems.map { it.copy(id = 0L, transactionId = oldTransactionId) })
        updateTransaction(
            oldTx.copy(
                totalAmount = newOldTotal,
                paidAmount = oldTx.paidAmount.coerceAtMost(newOldTotal),
                status = if (oldTx.paidAmount >= newOldTotal) "LUNAS" else "BELUM_LUNAS"
            )
        )
        val paidId = insertTransaction(paidTransaction)
        insertTransactionItems(paidItems.map { it.copy(id = 0L, transactionId = paidId) })
        return paidId
    }

    @Delete
    suspend fun deleteTransaction(transaction: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id IN (:ids)")
    suspend fun deleteTransactionsByIds(ids: List<Long>)

    @Transaction
    suspend fun deleteTransactionWithOption(txWithItems: TransactionWithItems, restoreStock: Boolean) {
        if (restoreStock) {
            for (item in txWithItems.items) addStock(item.productId, item.qty)
        }
        deleteTransaction(txWithItems.transaction)
    }

    @Transaction
    suspend fun checkoutTransactionWithMerge(
        newTransaction: TransactionEntity,
        mergedItems: List<TransactionItemEntity>,
        newCartItemsToDeduct: List<TransactionItemEntity>,
        oldTransactionIdsToDelete: List<Long>,
        paidSplitTransaction: TransactionEntity? = null,
        paidSplitItems: List<TransactionItemEntity> = emptyList()
    ): Pair<Long, Long?> {
        for (item in newCartItemsToDeduct) {
            val updated = deductStock(item.productId, item.qty)
            if (updated == 0) throw IllegalStateException("Stok '${item.productName}' tidak mencukupi!")
        }
        if (oldTransactionIdsToDelete.isNotEmpty()) {
            deleteTransactionsByIds(oldTransactionIdsToDelete)
        }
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

    @Query("SELECT * FROM purchases WHERE id = :purchaseId LIMIT 1")
    suspend fun getPurchaseById(purchaseId: Long): PurchaseEntity?

    @Update
    suspend fun updatePurchase(purchase: PurchaseEntity)

    @Transaction
    suspend fun addPurchasePayment(purchaseId: Long, additionalPaid: Long) {
        val p = getPurchaseById(purchaseId) ?: return
        val newTotalPaid = p.paidAmount + additionalPaid
        val updated = if (newTotalPaid >= p.totalAmount) {
            p.copy(paidAmount = p.totalAmount, changeAmount = (newTotalPaid - p.totalAmount).coerceAtLeast(0L), status = "LUNAS")
        } else {
            p.copy(paidAmount = newTotalPaid, changeAmount = 0L, status = "BELUM_LUNAS")
        }
        updatePurchase(updated)
    }

    @Delete
    suspend fun deletePurchase(purchase: PurchaseEntity)

    @Transaction
    suspend fun deletePurchaseWithOption(purchaseWithItems: PurchaseWithItems, revertStock: Boolean) {
        if (revertStock) {
            for (item in purchaseWithItems.items) reduceStockSafe(item.productId, item.qty)
        }
        deletePurchase(purchaseWithItems.purchase)
    }

    @Transaction
    suspend fun checkoutPurchase(purchase: PurchaseEntity, items: List<PurchaseItemEntity>): Long {
        for (item in items) addStock(item.productId, item.qty)
        val pId = insertPurchase(purchase)
        insertPurchaseItems(items.map { it.copy(purchaseId = pId) })
        return pId
    }
}
