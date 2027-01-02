package com.example.data.backup

import androidx.room.withTransaction
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.core.UuidV7
import com.example.data.db.AccountEntity
import com.example.data.db.AccountType
import com.example.data.db.CategoryEntity
import com.example.data.db.DefaultSeedData
import com.example.data.db.LedgerDatabase
import com.example.data.db.PaymentChannel
import com.example.data.db.TagEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionTagEntity
import com.example.data.db.TxSource
import com.example.data.db.TxType
import com.example.data.repo.LedgerRepository
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.abs

class BackupService(
    private val db: LedgerDatabase,
    private val repository: LedgerRepository,
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val envelopeAdapter = moshi.adapter(LedgerBackupEnvelope::class.java).indent("  ")

    suspend fun exportJson(): String {
        val deviceId = repository.getOrCreateDeviceId()
        val envelope = LedgerBackupEnvelope(
            schema_version = DefaultSeedData.SCHEMA_VERSION,
            protocol_version = DefaultSeedData.PROTOCOL_VERSION,
            device_id = deviceId,
            exported_at = DateTimeUtil.nowUtcIso(),
            accounts = db.accountDao().getAllIncludingDeleted(),
            categories = db.categoryDao().getAllIncludingDeleted(),
            tags = db.tagDao().getAllIncludingDeleted(),
            transactions = db.transactionDao().getAllIncludingDeleted(),
            transaction_tags = db.transactionTagDao().getAllIncludingDeleted(),
            attachments = db.attachmentDao().getAllIncludingDeleted(),
            budgets = db.budgetDao().getAllIncludingDeleted(),
            recurring_bills = db.recurringBillDao().getAllIncludingDeleted(),
            candidate_bills = db.candidateBillDao().getAllIncludingDeleted(),
            merchant_rules = db.merchantRuleDao().getAllIncludingDeleted(),
            quick_templates = db.quickTemplateDao().getAllIncludingDeleted(),
            savings_goals = db.savingsGoalDao().getAllIncludingDeleted(),
            sync_ops = db.appMetaDao().getAllSyncOps(),
        )
        return envelopeAdapter.toJson(envelope)
    }

    suspend fun exportZipToStream(outputStream: OutputStream): Int {
        val json = exportJson()
        val activeAttachments = db.attachmentDao().getAllIncludingDeleted()
            .filter { it.deletedAt == null }
        var packedImages = 0
        val packedNames = HashSet<String>()
        ZipOutputStream(outputStream).use { zos ->
            zos.putNextEntry(ZipEntry("ledger.json"))
            zos.write(json.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            for (att in activeAttachments) {
                val file = File(att.localPath)
                if (file.isFile && packedNames.add(file.name)) {
                    zos.putNextEntry(ZipEntry("attachments/${file.name}"))
                    file.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                    packedImages++
                }
            }
        }
        return packedImages
    }

    fun parseZipPreview(inputStream: InputStream): Result<JsonImportPreview> = runCatching {
        var jsonText: String? = null
        var imageCount = 0
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                if (!entry.isDirectory) {
                    when {
                        name == "ledger.json" -> {
                            jsonText = zis.readBytes().toString(Charsets.UTF_8)
                        }
                        name.startsWith("attachments/") && !name.contains("..") -> {
                            imageCount++
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val json = jsonText ?: throw IllegalArgumentException("ZIP 备份包中缺少 ledger.json")
        parseJsonPreview(json).getOrThrow().copy(attachmentFileCount = imageCount)
    }

    suspend fun applyZipImport(
        inputStream: InputStream,
        mode: ImportConflictMode,
        attachmentsDir: File,
    ): Int {
        attachmentsDir.mkdirs()
        val canonicalDir = attachmentsDir.canonicalFile
        var jsonText: String? = null
        val restoredPathsByName = mutableMapOf<String, String>()
        var restoredCount = 0

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val entryName = entry.name
                if (!entry.isDirectory && !entryName.contains("..")) {
                    when {
                        entryName == "ledger.json" -> {
                            jsonText = zis.readBytes().toString(Charsets.UTF_8)
                        }
                        entryName.startsWith("attachments/") -> {
                            val fileName = entryName.removePrefix("attachments/").substringAfterLast('/')
                            if (fileName.isNotBlank()) {
                                val target = File(attachmentsDir, fileName)
                                if (target.canonicalFile.parentFile == canonicalDir) {
                                    target.outputStream().use { zis.copyTo(it) }
                                    restoredPathsByName[fileName] = target.absolutePath
                                    restoredCount++
                                }
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val json = jsonText ?: throw IllegalArgumentException("ZIP 备份包中缺少 ledger.json")
        val preview = parseJsonPreview(json).getOrThrow()
        val remappedAttachments = preview.envelope.attachments.map { att ->
            val fileName = File(att.localPath).name
            val mappedPath = restoredPathsByName[fileName]
            if (mappedPath != null) att.copy(localPath = mappedPath) else att
        }
        applyJsonImport(preview.envelope.copy(attachments = remappedAttachments), mode)
        return restoredCount
    }

    fun parseJsonPreview(json: String): Result<JsonImportPreview> = runCatching {
        val envelope = envelopeAdapter.fromJson(json)
            ?: throw IllegalArgumentException("无法解析 JSON 备份文件")
        if (envelope.schema_version > DefaultSeedData.SCHEMA_VERSION || envelope.schema_version < 1) {
            throw IllegalArgumentException("不兼容的备份 schema_version=${envelope.schema_version}")
        }
        JsonImportPreview(
            schemaVersion = envelope.schema_version,
            protocolVersion = envelope.protocol_version,
            deviceId = envelope.device_id,
            exportedAt = envelope.exported_at,
            accountCount = envelope.accounts.count { it.deletedAt == null },
            categoryCount = envelope.categories.count { it.deletedAt == null },
            transactionCount = envelope.transactions.count { it.deletedAt == null },
            budgetCount = envelope.budgets.count { it.deletedAt == null },
            recurringCount = envelope.recurring_bills.count { it.deletedAt == null },
            envelope = envelope,
        )
    }

    suspend fun applyJsonImport(
        envelope: LedgerBackupEnvelope,
        mode: ImportConflictMode,
    ) {
        db.withTransaction {
            if (mode == ImportConflictMode.OVERWRITE) {
                db.transactionTagDao().hardDeleteAll()
                db.attachmentDao().hardDeleteAll()
                db.transactionDao().hardDeleteAll()
                db.budgetDao().hardDeleteAll()
                db.recurringBillDao().hardDeleteAll()
                db.candidateBillDao().hardDeleteAll()
                db.merchantRuleDao().hardDeleteAll()
                db.quickTemplateDao().hardDeleteAll()
                db.savingsGoalDao().hardDeleteAll()
                db.tagDao().hardDeleteAll()
                db.categoryDao().hardDeleteAll()
                db.accountDao().hardDeleteAll()
                db.appMetaDao().hardDeleteAllSyncOps()
            }

            if (mode == ImportConflictMode.OVERWRITE) {
                db.accountDao().upsertAll(envelope.accounts)
                db.categoryDao().upsertAll(envelope.categories)
                db.tagDao().upsertAll(envelope.tags)
                db.transactionDao().upsertAll(envelope.transactions)
                db.transactionTagDao().upsertAll(envelope.transaction_tags)
                db.attachmentDao().upsertAll(envelope.attachments)
                db.budgetDao().upsertAll(envelope.budgets)
                db.recurringBillDao().upsertAll(envelope.recurring_bills)
                db.candidateBillDao().upsertAll(envelope.candidate_bills)
                db.merchantRuleDao().upsertAll(envelope.merchant_rules)
                db.quickTemplateDao().upsertAll(envelope.quick_templates)
                db.savingsGoalDao().upsertAll(envelope.savings_goals)
                db.appMetaDao().upsertSyncOps(envelope.sync_ops)
            } else {
                // Merge by updatedAt (latest wins)
                val existingAccounts = db.accountDao().getAllIncludingDeleted().associateBy { it.id }
                db.accountDao().upsertAll(
                    envelope.accounts.filter { inc ->
                        val cur = existingAccounts[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingCats = db.categoryDao().getAllIncludingDeleted().associateBy { it.id }
                db.categoryDao().upsertAll(
                    envelope.categories.filter { inc ->
                        val cur = existingCats[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingTags = db.tagDao().getAllIncludingDeleted().associateBy { it.id }
                db.tagDao().upsertAll(
                    envelope.tags.filter { inc ->
                        val cur = existingTags[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingTxs = db.transactionDao().getAllIncludingDeleted().associateBy { it.id }
                db.transactionDao().upsertAll(
                    envelope.transactions.filter { inc ->
                        val cur = existingTxs[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingTxTags = db.transactionTagDao().getAllIncludingDeleted()
                    .associateBy { "${it.transactionId}:${it.tagId}" }
                db.transactionTagDao().upsertAll(
                    envelope.transaction_tags.filter { inc ->
                        val cur = existingTxTags["${inc.transactionId}:${inc.tagId}"]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingAtts = db.attachmentDao().getAllIncludingDeleted().associateBy { it.id }
                db.attachmentDao().upsertAll(
                    envelope.attachments.filter { inc ->
                        val cur = existingAtts[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingBudgets = db.budgetDao().getAllIncludingDeleted().associateBy { it.id }
                db.budgetDao().upsertAll(
                    envelope.budgets.filter { inc ->
                        val cur = existingBudgets[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingRecurring = db.recurringBillDao().getAllIncludingDeleted().associateBy { it.id }
                db.recurringBillDao().upsertAll(
                    envelope.recurring_bills.filter { inc ->
                        val cur = existingRecurring[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingCandidates = db.candidateBillDao().getAllIncludingDeleted().associateBy { it.id }
                db.candidateBillDao().upsertAll(
                    envelope.candidate_bills.filter { inc ->
                        val cur = existingCandidates[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingRules = db.merchantRuleDao().getAllIncludingDeleted().associateBy { it.id }
                db.merchantRuleDao().upsertAll(
                    envelope.merchant_rules.filter { inc ->
                        val cur = existingRules[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingTemplates = db.quickTemplateDao().getAllIncludingDeleted().associateBy { it.id }
                db.quickTemplateDao().upsertAll(
                    envelope.quick_templates.filter { inc ->
                        val cur = existingTemplates[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingGoals = db.savingsGoalDao().getAllIncludingDeleted().associateBy { it.id }
                db.savingsGoalDao().upsertAll(
                    envelope.savings_goals.filter { inc ->
                        val cur = existingGoals[inc.id]
                        cur == null || inc.updatedAt >= cur.updatedAt
                    },
                )
                val existingOpIds = db.appMetaDao().getAllSyncOps().map { it.opId }.toHashSet()
                val newOps = envelope.sync_ops.filter { it.opId !in existingOpIds }
                if (newOps.isNotEmpty()) {
                    db.appMetaDao().upsertSyncOps(newOps)
                }
            }
        }
    }

    suspend fun exportCsvWithBom(): String = exportFilteredCsvWithBom(null)

    suspend fun exportFilteredCsvWithBom(txIds: Set<String>?): String {
        val accounts = db.accountDao().getAllIncludingDeleted().associateBy { it.id }
        val categories = db.categoryDao().getAllIncludingDeleted().associateBy { it.id }
        val tags = db.tagDao().getAllIncludingDeleted().associateBy { it.id }
        val txTags = db.transactionTagDao().getAllIncludingDeleted()
            .filter { it.deletedAt == null }
            .groupBy { it.transactionId }
        val txs = db.transactionDao().getAllIncludingDeleted()
            .filter { it.deletedAt == null && (txIds == null || it.id in txIds) }

        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM for Excel compatibility
        sb.appendLine("ID,类型,金额(元),账户,转入账户,分类,时间(本地),时间(UTC),商家,标签,备注,来源,支付方式")

        for (tx in txs) {
            val typeLabel = when (tx.type) {
                TxType.EXPENSE -> "支出"
                TxType.INCOME -> "收入"
                TxType.TRANSFER -> "转账"
                TxType.REFUND -> "退款"
                else -> tx.type
            }
            val amountYuan = MoneyUtil.centsToPlainYuan(tx.amount)
            val accName = accounts[tx.accountId]?.name ?: tx.accountId
            val toAccName = tx.toAccountId?.let { accounts[it]?.name ?: it } ?: ""
            val catName = tx.categoryId?.let { categories[it]?.name ?: "" } ?: ""
            val localTime = DateTimeUtil.formatLocalDateTime(tx.occurredAt)
            val tagNames = txTags[tx.id].orEmpty()
                .mapNotNull { tags[it.tagId]?.name }
                .joinToString("|")
            val row = listOf(
                tx.id to false,
                typeLabel to true,
                amountYuan to false,
                accName to true,
                toAccName to true,
                catName to true,
                localTime to false,
                tx.occurredAt to false,
                (tx.merchant ?: "") to true,
                tagNames to true,
                (tx.note ?: "") to true,
                TxSource.displayName(tx.source) to true,
                (tx.paymentChannel?.let { PaymentChannel.displayName(it) } ?: "") to true,
            ).joinToString(",") { (value, sanitize) -> escapeCsv(value, sanitizeFormula = sanitize) }
            sb.appendLine(row)
        }
        return sb.toString()
    }

    fun parseCsvPreview(rawCsv: String, templateHint: CsvTemplateType? = null): CsvImportPreview {
        val cleanText = rawCsv.removePrefix("\uFEFF")
        val records = parseCsvRecords(cleanText)
            .filter { cols -> cols.any { it.isNotBlank() } }
        if (records.isEmpty()) {
            return CsvImportPreview(CsvTemplateType.STANDARD, 0, emptyList(), emptyList())
        }

        // Detect header record
        var headerIdx = -1
        var detectedTemplate = templateHint ?: CsvTemplateType.STANDARD
        for (i in records.indices.take(35)) {
            val joined = records[i].joinToString(",")
            if ((joined.contains("交易时间") || joined.contains("交易创建时间")) &&
                joined.contains("交易对方") &&
                joined.contains("收/支")
            ) {
                headerIdx = i
                detectedTemplate = templateHint ?: if (joined.contains("支付方式") && !joined.contains("收/付款方式")) {
                    CsvTemplateType.WECHAT
                } else {
                    CsvTemplateType.ALIPAY
                }
                break
            }
            if (joined.contains("时间") && joined.contains("金额") && joined.contains("类型")) {
                headerIdx = i
                detectedTemplate = templateHint ?: CsvTemplateType.STANDARD
                break
            }
        }

        if (headerIdx < 0) headerIdx = 0
        val headers = records[headerIdx].map { it.trim() }

        val validRows = mutableListOf<ParsedCsvRow>()
        val errors = mutableListOf<CsvRowError>()
        var skippedCount = 0
        var totalCandidateRows = 0

        for (idx in (headerIdx + 1) until records.size) {
            val cols = records[idx].map { it.trim() }
            val rawLine = cols.joinToString(",")
            val firstCell = cols.firstOrNull().orEmpty()
            if (rawLine.isBlank() ||
                firstCell.startsWith("---") ||
                firstCell.startsWith("===") ||
                firstCell.startsWith("共计") ||
                firstCell.startsWith("导出时间") ||
                firstCell.startsWith("特别提示") ||
                firstCell.startsWith("注：")
            ) {
                continue
            }
            if (cols.size < 3) {
                errors += CsvRowError(idx + 1, "列数不足", rawLine)
                continue
            }
            totalCandidateRows++

            try {
                val parsed = when (detectedTemplate) {
                    CsvTemplateType.STANDARD -> parseStandardRow(idx + 1, headers, cols)
                    CsvTemplateType.WECHAT -> parseWeChatOrAlipayRow(idx + 1, headers, cols, "微信钱包")
                    CsvTemplateType.ALIPAY -> parseWeChatOrAlipayRow(idx + 1, headers, cols, "支付宝")
                }
                if (parsed != null) {
                    validRows += parsed
                } else {
                    skippedCount++
                }
            } catch (e: Exception) {
                errors += CsvRowError(idx + 1, e.message ?: "解析失败", rawLine)
            }
        }

        return CsvImportPreview(
            template = detectedTemplate,
            totalRows = totalCandidateRows,
            validRows = validRows,
            errors = errors,
            skippedCount = skippedCount,
        )
    }

    private fun parseStandardRow(
        rowNumber: Int,
        headers: List<String>,
        cols: List<String>,
    ): ParsedCsvRow {
        fun col(vararg names: String): String {
            val idx = headers.indexOfFirst { h -> names.any { h.contains(it, ignoreCase = true) } }
            return if (idx in cols.indices) cols[idx] else ""
        }

        val typeStr = col("类型")
        val type = when {
            typeStr.contains("退") || typeStr.equals(TxType.REFUND, true) -> TxType.REFUND
            typeStr.contains("支") || typeStr.equals(TxType.EXPENSE, true) -> TxType.EXPENSE
            typeStr.contains("收") || typeStr.equals(TxType.INCOME, true) -> TxType.INCOME
            typeStr.contains("转") || typeStr.equals(TxType.TRANSFER, true) -> TxType.TRANSFER
            else -> throw IllegalArgumentException("无法识别类型: $typeStr")
        }
        val amountStr = col("金额").replace("¥", "").replace("￥", "").replace(",", "").trim()
        val cents = MoneyUtil.yuanStringToCents(amountStr)
            ?: throw IllegalArgumentException("无效金额: $amountStr")
        if (cents <= 0) throw IllegalArgumentException("金额必须大于0")

        val accountName = col("账户").ifBlank { "现金" }
        val toAccountName = col("转入账户").takeIf { it.isNotBlank() }
        val categoryName = col("分类").takeIf { it.isNotBlank() }
        val utcCol = col("时间(UTC)").ifBlank { col("时间") }
        val occurredAtUtc = if (utcCol.endsWith("Z")) utcCol else DateTimeUtil.formatUtcIso(DateTimeUtil.parseUtcIsoToMillis(utcCol))
        val merchant = col("商家").takeIf { it.isNotBlank() }
        val tags = col("标签").split("|").map { it.trim() }.filter { it.isNotEmpty() }
        val note = col("备注").takeIf { it.isNotBlank() }
        val rawChannel = col("支付方式").takeIf { it.isNotBlank() }
        val paymentChannel = rawChannel?.let { ch ->
            when {
                ch.equals(PaymentChannel.WECHAT_PAY, true) || ch.contains("微信") -> PaymentChannel.WECHAT_PAY
                ch.equals(PaymentChannel.ALIPAY, true) || ch.contains("支付宝") -> PaymentChannel.ALIPAY
                ch.equals(PaymentChannel.UNIONPAY, true) || ch.contains("云闪付") -> PaymentChannel.UNIONPAY
                ch.equals(PaymentChannel.BANK_DIRECT, true) || ch.contains("银行") || ch.contains("刷卡") -> PaymentChannel.BANK_DIRECT
                ch.equals(PaymentChannel.CASH, true) || ch.contains("现金") -> PaymentChannel.CASH
                ch.equals(PaymentChannel.AUTO_DEBIT, true) || ch.contains("自动") || ch.contains("代扣") -> PaymentChannel.AUTO_DEBIT
                else -> PaymentChannel.OTHER
            }
        }

        return ParsedCsvRow(
            rowNumber = rowNumber,
            type = type,
            amountCents = cents,
            accountName = accountName,
            toAccountName = toAccountName,
            categoryName = categoryName,
            occurredAtUtc = occurredAtUtc,
            merchant = merchant,
            tags = tags,
            note = note,
            paymentChannel = paymentChannel,
        )
    }

    private fun parseWeChatOrAlipayRow(
        rowNumber: Int,
        headers: List<String>,
        cols: List<String>,
        defaultAccount: String,
    ): ParsedCsvRow? {
        fun col(vararg names: String): String {
            val idx = headers.indexOfFirst { h -> names.any { h.contains(it, ignoreCase = true) } }
            return if (idx in cols.indices) cols[idx] else ""
        }

        val status = col("当前状态", "交易状态")
        if (status.contains("交易关闭") ||
            status.contains("未支付") ||
            status.contains("已撤销") ||
            status.contains("等待付款")
        ) {
            return null
        }

        val dir = col("收/支")
        val rawCategory = col("交易类型", "交易分类").takeIf { it.isNotBlank() && it != "/" }
        val note = col("商品", "商品说明", "商品名称", "备注").takeIf { it.isNotBlank() && it != "/" }
        val merchant = col("交易对方").takeIf { it.isNotBlank() && it != "/" }

        val isRefund = dir.contains("退") ||
            ((dir.contains("收") || status.contains("退款")) &&
                (rawCategory?.contains("退款") == true || note?.contains("退款") == true || status.contains("退款成功") || status.contains("对方已退还")))

        val type = when {
            dir.contains("不计收支") || dir == "/" -> return null
            isRefund -> TxType.REFUND
            dir.contains("支") -> TxType.EXPENSE
            dir.contains("收") -> TxType.INCOME
            else -> throw IllegalArgumentException("未知收/支状态: $dir")
        }

        val amountRaw = col("金额").replace("¥", "").replace("￥", "").replace(",", "").trim()
        val cents = MoneyUtil.yuanStringToCents(amountRaw)
            ?: throw IllegalArgumentException("无效金额: $amountRaw")
        if (cents <= 0) throw IllegalArgumentException("金额为0")

        val timeRaw = col("付款时间", "交易时间", "交易创建时间")
        val occurredAtUtc = DateTimeUtil.formatUtcIso(DateTimeUtil.parseUtcIsoToMillis(timeRaw))
        val accountRaw = col("支付方式", "收/付款方式")
            .replace(PAREN_SUFFIX_REGEX, "")
            .trim()
        val isWeChat = defaultAccount == "微信钱包"
        val paymentChannel = if (isWeChat) PaymentChannel.WECHAT_PAY else PaymentChannel.ALIPAY
        val accountName = when {
            accountRaw.isBlank() || accountRaw == "/" -> defaultAccount
            isWeChat && (accountRaw == "零钱" || accountRaw == "零钱通" || accountRaw.contains("微信")) -> "微信钱包"
            !isWeChat && (accountRaw == "余额" || accountRaw == "余额宝" || accountRaw == "支付宝" || accountRaw == "账户余额") -> "支付宝"
            else -> accountRaw // Bank card / credit card / Huabei bound through WeChat/Alipay!
        }

        val mappedCategory = mapImportedCategory(
            type = type,
            rawCategory = rawCategory,
            merchant = merchant,
            note = note,
        )

        return ParsedCsvRow(
            rowNumber = rowNumber,
            type = type,
            amountCents = cents,
            accountName = accountName,
            toAccountName = null,
            categoryName = mappedCategory,
            occurredAtUtc = occurredAtUtc,
            merchant = merchant,
            tags = emptyList(),
            note = note,
            paymentChannel = paymentChannel,
        )
    }

    private fun mapImportedCategory(
        type: String,
        rawCategory: String?,
        merchant: String?,
        note: String?,
    ): String? {
        if (type == TxType.TRANSFER) return null
        val combined = listOfNotNull(rawCategory, merchant, note).joinToString(" ")
        if (type == TxType.INCOME) {
            return when {
                combined.contains("工资") || combined.contains("薪资") || combined.contains("代发") -> "工资"
                combined.contains("奖金") || combined.contains("年终") -> "奖金"
                combined.contains("理财") || combined.contains("利息") || combined.contains("收益") || combined.contains("余额宝") -> "理财收益"
                combined.contains("报销") -> "报销入账"
                else -> "其他收入"
            }
        }
        return when {
            combined.containsAny("餐饮", "美团", "饿了么", "星巴克", "瑞幸", "肯德基", "麦当劳", "咖啡", "奶茶", "餐厅", "饭店", "食堂", "小吃", "外卖") -> "餐饮"
            combined.containsAny("交通", "滴滴", "高德", "打车", "地铁", "公交", "铁路", "12306", "出行", "加油", "停车", "高速", "航空", "机票") -> "交通"
            combined.containsAny("购物", "淘宝", "京东", "拼多多", "天猫", "超市", "便利店", "全家", "7-11", "商城", "百货", "服饰", "日用") -> "购物"
            combined.containsAny("居住", "房租", "水电", "燃气", "物业", "宽带", "话费", "充值", "电信", "移动", "联通") -> "居住"
            combined.containsAny("娱乐", "电影", "游戏", "音乐", "视频", "会员", "VIP", "KTV", "旅游", "酒店") -> "娱乐"
            combined.containsAny("医疗", "医院", "药房", "药店", "诊所", "体检", "挂号") -> "医疗"
            combined.containsAny("教育", "学费", "培训", "课程", "书店", "图书") -> "教育"
            combined.containsAny("人情", "红包", "礼金", "转账给") -> "人情"
            rawCategory != null && !rawCategory.containsAny("商户消费", "扫二维码", "生活缴费", "日用百货", "其它", "其他") -> rawCategory
            else -> "其他支出"
        }
    }

    private fun String.containsAny(vararg tokens: String): Boolean =
        tokens.any { this.contains(it, ignoreCase = true) }

    suspend fun applyCsvImport(rows: List<ParsedCsvRow>): Int =
        applyCsvImportWithStats(rows).importedCount

    suspend fun applyCsvImportWithStats(rows: List<ParsedCsvRow>): CsvImportResult {
        if (rows.isEmpty()) return CsvImportResult(0, 0)
        val now = DateTimeUtil.nowUtcIso()
        var importedCount = 0
        var skippedDuplicateCount = 0

        db.withTransaction {
            val accounts = db.accountDao().getAllIncludingDeleted().filter { it.deletedAt == null }.toMutableList()
            val categories = db.categoryDao().getAllIncludingDeleted().filter { it.deletedAt == null }.toMutableList()
            val tags = db.tagDao().getAllIncludingDeleted().filter { it.deletedAt == null }.toMutableList()
            val existingTxs = db.transactionDao().getAllIncludingDeleted()
                .filter { it.deletedAt == null }
                .map {
                    CsvDedupKey(
                        timeMillis = DateTimeUtil.parseUtcIsoToMillis(it.occurredAt),
                        amountCents = it.amount,
                        type = it.type,
                        merchantKey = it.merchant?.trim()?.lowercase()?.takeIf { m -> m.isNotEmpty() },
                    )
                }
                .toMutableList()

            suspend fun getOrCreateAccount(name: String): AccountEntity {
                val found = accounts.find { it.name.equals(name, ignoreCase = true) }
                if (found != null) return found
                val created = AccountEntity(
                    id = UuidV7.generate(),
                    name = name,
                    type = AccountType.OTHER,
                    initialBalance = 0L,
                    sortOrder = accounts.size + 1,
                    createdAt = now,
                    updatedAt = now,
                )
                db.accountDao().upsert(created)
                accounts += created
                return created
            }

            suspend fun getOrCreateCategory(name: String, type: String): CategoryEntity {
                val lookupType = if (type == TxType.REFUND) TxType.EXPENSE else type
                val found = categories.find { it.name.equals(name, ignoreCase = true) && it.type == lookupType }
                if (found != null) return found
                val created = CategoryEntity(
                    id = UuidV7.generate(),
                    name = name,
                    parentId = null,
                    type = lookupType,
                    icon = "category",
                    color = if (lookupType == TxType.INCOME) "#15803D" else "#64748B",
                    sortOrder = categories.size + 1,
                    createdAt = now,
                    updatedAt = now,
                )
                db.categoryDao().upsert(created)
                categories += created
                return created
            }

            suspend fun getOrCreateTag(name: String): TagEntity {
                val found = tags.find { it.name.equals(name, ignoreCase = true) }
                if (found != null) return found
                val created = TagEntity(
                    id = UuidV7.generate(),
                    name = name,
                    color = "#1B5E4A",
                    createdAt = now,
                    updatedAt = now,
                )
                db.tagDao().upsert(created)
                tags += created
                return created
            }

            for (row in rows) {
                val rowMillis = DateTimeUtil.parseUtcIsoToMillis(row.occurredAtUtc)
                val rowMerchantKey = row.merchant?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                val isDuplicate = existingTxs.any { ex ->
                    if (ex.type != row.type || ex.amountCents != row.amountCents || abs(ex.timeMillis - rowMillis) > 60_000L) {
                        return@any false
                    }
                    if (ex.merchantKey != null && rowMerchantKey != null && ex.merchantKey != rowMerchantKey) {
                        return@any false
                    }
                    true
                }
                if (isDuplicate) {
                    skippedDuplicateCount++
                    continue
                }

                val account = getOrCreateAccount(row.accountName)
                val toAccount = row.toAccountName?.let { getOrCreateAccount(it) }
                val category = if (row.type != TxType.TRANSFER) {
                    val catName = row.categoryName ?: if (row.type == TxType.INCOME) "其他收入" else "其他支出"
                    getOrCreateCategory(catName, row.type)
                } else null

                val txId = UuidV7.generate()
                val tx = TransactionEntity(
                    id = txId,
                    type = row.type,
                    amount = row.amountCents,
                    accountId = account.id,
                    toAccountId = toAccount?.id,
                    categoryId = category?.id,
                    occurredAt = row.occurredAtUtc,
                    merchant = row.merchant,
                    note = row.note,
                    source = TxSource.IMPORT_CSV,
                    paymentChannel = row.paymentChannel,
                    createdAt = now,
                    updatedAt = now,
                )
                db.transactionDao().upsert(tx)
                existingTxs += CsvDedupKey(rowMillis, row.amountCents, row.type, rowMerchantKey)

                if (row.tags.isNotEmpty()) {
                    val txTags = row.tags.map { tagName ->
                        val t = getOrCreateTag(tagName)
                        TransactionTagEntity(
                            transactionId = txId,
                            tagId = t.id,
                            createdAt = now,
                            updatedAt = now,
                        )
                    }
                    db.transactionTagDao().upsertAll(txTags)
                }
                importedCount++
            }
        }
        return CsvImportResult(importedCount, skippedDuplicateCount)
    }

    private data class CsvDedupKey(
        val timeMillis: Long,
        val amountCents: Long,
        val type: String,
        val merchantKey: String?,
    )

    private fun escapeCsv(value: String, sanitizeFormula: Boolean = true): String {
        val safeValue = if (sanitizeFormula &&
            value.isNotEmpty() &&
            value[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')
        ) {
            "'$value"
        } else {
            value
        }
        val needsQuotes = safeValue.contains(',') ||
            safeValue.contains('"') ||
            safeValue.contains('\n') ||
            safeValue.contains('\r')
        return if (needsQuotes) "\"${safeValue.replace("\"", "\"\"")}\"" else safeValue
    }

    private fun parseCsvRecords(content: String): List<List<String>> {
        val records = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentField = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < content.length) {
            val ch = content[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < content.length && content[i + 1] == '"') {
                        currentField.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    currentRow += currentField.toString()
                    currentField.clear()
                }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && i + 1 < content.length && content[i + 1] == '\n') {
                        i++
                    }
                    currentRow += currentField.toString()
                    currentField.clear()
                    records += currentRow.toList()
                    currentRow.clear()
                }
                else -> currentField.append(ch)
            }
            i++
        }
        if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += currentField.toString()
            records += currentRow.toList()
        }
        return records
    }

    companion object {
        private val PAREN_SUFFIX_REGEX = Regex("""\([^)]*\)""")

        fun decodeCsvBytes(bytes: ByteArray): String {
            if (bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte()
            ) {
                return String(bytes, Charsets.UTF_8)
            }
            val utf8Decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val utf8Attempt = runCatching {
                utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString()
            }.getOrNull()
            if (utf8Attempt != null) return utf8Attempt
            return runCatching {
                String(bytes, Charset.forName("GB18030"))
            }.getOrElse { String(bytes, Charsets.UTF_8) }
        }
    }
}
