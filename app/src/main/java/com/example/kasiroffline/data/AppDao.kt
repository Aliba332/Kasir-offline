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

    @Query("UPDATE transactions SET status = 'LUNAS', paidAmount = totalAmount, changeAmount = 0 WHERE id = :transactionId")
    suspend fun markTransactionAsPaid(transactionId: Long)

    @Query(
        """
        UPDATE transactions
        SET paidAmount = CASE
                WHEN paidAmount + :additionalPaid >= totalAmount THEN totalAmount
                ELSE paidAmount + :additionalPaid
            END,
            changeAmount = CASE
                WHEN paidAmount + :additionalPaid > totalAmount THEN (paidAmount + :additionalPaid) - totalAmount
                ELSE 0
            END,
            status = CASE
                WHEN paidAmount + :additionalPaid >= totalAmount THEN 'LUNAS'
                ELSE 'BELUM_LUNAS'
            END
        WHERE id = :transactionId
        """
    )
    suspend fun addPartialPayment(transactionId: Long, additionalPaid: Long)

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
