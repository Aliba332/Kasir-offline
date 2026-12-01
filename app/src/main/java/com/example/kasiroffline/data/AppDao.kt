package com.example.kasiroffline.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    // --- PRODUK / STOK ---
    @Query("SELECT * FROM products ORDER BY name ASC")
    fun getAllProducts(): Flow<List<ProductEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(product: ProductEntity): Long

    @Delete
    suspend fun deleteProduct(product: ProductEntity)

    @Query("UPDATE products SET stock = stock + :delta WHERE id = :productId")
    suspend fun addStock(productId: Long, delta: Int)

    @Query("UPDATE products SET stock = stock - :qty WHERE id = :productId AND stock >= :qty")
    suspend fun deductStock(productId: Long, qty: Int): Int

    // --- PELANGGAN ---
    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun getAllCustomers(): Flow<List<CustomerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomer(customer: CustomerEntity): Long

    @Delete
    suspend fun deleteCustomer(customer: CustomerEntity)

    // --- TRANSAKSI ---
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
            tx.copy(
                paidAmount = newTotalPaid,
                changeAmount = 0L,
                status = "BELUM_LUNAS"
            )
        }
        updateTransaction(updated)
    }

    @Delete
    suspend fun deleteTransaction(transaction: TransactionEntity)

    @Transaction
    suspend fun deleteTransactionWithOption(
        txWithItems: TransactionWithItems,
        restoreStock: Boolean
    ) {
        if (restoreStock) {
            for (item in txWithItems.items) {
                addStock(item.productId, item.qty)
            }
        }
        deleteTransaction(txWithItems.transaction)
    }

    @Transaction
    suspend fun checkoutTransaction(
        transaction: TransactionEntity,
        items: List<TransactionItemEntity>
    ): Long {
        for (item in items) {
            val updated = deductStock(item.productId, item.qty)
            if (updated == 0) {
                throw IllegalStateException("Stok '${item.productName}' tidak mencukupi!")
            }
        }
        val txId = insertTransaction(transaction)
        val itemsWithId = items.map { it.copy(transactionId = txId) }
        insertTransactionItems(itemsWithId)
        return txId
    }
}
