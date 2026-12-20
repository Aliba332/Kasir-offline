package com.example.kasiroffline.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val price: Long,
    val stock: Int,
    val unit: String = "pcs",
    @ColumnInfo(defaultValue = "0") val buyPrice: Long = 0L,
    @ColumnInfo(defaultValue = "1") val pcsPerUnit: Int = 1,
    @ColumnInfo(defaultValue = "0") val loosePcs: Int = 0
)

@Entity(tableName = "customers")
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val notes: String = ""
)

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNumber: String,
    val customerId: Long?,
    val customerName: String,
    val totalAmount: Long,
    val paidAmount: Long,
    val changeAmount: Long,
    val paymentMethod: String,
    val status: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "transaction_items",
    foreignKeys = [ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["transactionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("transactionId")]
)
data class TransactionItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long = 0,
    val productId: Long,
    val productName: String,
    val qty: Int,
    val priceAtSale: Long,
    val subtotal: Long,
    @ColumnInfo(defaultValue = "0") val isPcs: Boolean = false
)

data class TransactionWithItems(
    @Embedded val transaction: TransactionEntity,
    @Relation(parentColumn = "id", entityColumn = "transactionId")
    val items: List<TransactionItemEntity>
)

@Entity(tableName = "suppliers")
data class SupplierEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val notes: String = ""
)

@Entity(tableName = "purchases")
data class PurchaseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNumber: String,
    val supplierId: Long?,
    val supplierName: String,
    val totalAmount: Long,
    val paidAmount: Long,
    val changeAmount: Long,
    val paymentMethod: String,
    val status: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "purchase_items",
    foreignKeys = [ForeignKey(entity = PurchaseEntity::class, parentColumns = ["id"], childColumns = ["purchaseId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("purchaseId")]
)
data class PurchaseItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val purchaseId: Long = 0,
    val productId: Long,
    val productName: String,
    val qty: Int,
    val priceAtPurchase: Long,
    val subtotal: Long
)

@Entity(
    tableName = "purchase_installments",
    foreignKeys = [ForeignKey(entity = PurchaseEntity::class, parentColumns = ["id"], childColumns = ["purchaseId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("purchaseId")]
)
data class PurchaseInstallmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val purchaseId: Long = 0,
    val productId: Long,
    val productName: String,
    val amount: Long,
    val dateLabel: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class PurchaseWithItems(
    @Embedded val purchase: PurchaseEntity,
    @Relation(parentColumn = "id", entityColumn = "purchaseId")
    val items: List<PurchaseItemEntity>,
    @Relation(parentColumn = "id", entityColumn = "purchaseId")
    val installments: List<PurchaseInstallmentEntity> = emptyList()
)

@Entity(tableName = "stock_adjustments")
data class StockAdjustmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val productName: String,
    val type: String,
    val qtyPcs: Int,
    val pcsPerUnit: Int = 1,
    val unitName: String = "pcs",
    val estimatedValue: Long = 0L,
    val physicalStockAfterPcs: Int = 0,
    val soldHistoryPcs: Int = 0,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
