package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.autocapture.BillParserEngine
import com.example.autocapture.OfflineOcrService
import com.example.autocapture.ParseOutcome
import com.example.core.DateTimeUtil
import com.example.core.ImageStorageHelper
import com.example.core.MoneyUtil
import com.example.core.UuidV7
import com.example.data.db.AccountEntity
import com.example.data.db.AttachmentEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.PaymentChannel
import com.example.data.db.QuickTemplateEntity
import com.example.data.db.TagEntity
import com.example.data.db.TxSource
import com.example.data.db.TxType
import com.example.ui.components.CalculatorKeypad
import com.example.ui.components.CategoryIconMapper
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.viewmodel.LedgerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditTransactionScreen(
    viewModel: LedgerViewModel,
    editingTxId: String?,
    candidateId: String?,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    tags: List<TagEntity>,
    quickTemplates: List<QuickTemplateEntity>,
    recentExpenseCatIds: List<String>,
    recentIncomeCatIds: List<String>,
    recentMerchants: List<String>,
    defaultAccountId: String,
    defaultExpenseCategoryId: String,
    defaultIncomeCategoryId: String,
    currencySymbol: String,
    ocrMode: String = OfflineOcrService.MODE_OFFLINE_MLKIT,
    onSaveAsTemplate: (
        name: String,
        type: String,
        amountCents: Long,
        accountId: String,
        toAccountId: String?,
        categoryId: String?,
        merchant: String?,
        note: String?,
    ) -> Unit,
    onSuppressNextLock: () -> Unit,
    onSavedAndBack: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ledgerColors = LocalLedgerColors.current

    val activeAccounts = remember(accounts) { accounts.filter { !it.archived } }
    var initialized by remember { mutableStateOf(false) }

    var txType by remember { mutableStateOf(TxType.EXPENSE) }
    var amountExpr by remember { mutableStateOf("") }
    var selectedAccountId by remember { mutableStateOf(defaultAccountId) }
    var selectedToAccountId by remember { mutableStateOf<String?>(null) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var selectedParentId by remember { mutableStateOf<String?>(null) }
    var occurredMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var merchant by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var selectedTagIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var attachments by remember { mutableStateOf<List<AttachmentEntity>>(emptyList()) }
    var txSource by remember { mutableStateOf(TxSource.MANUAL) }
    var selectedPaymentChannel by remember { mutableStateOf<String?>(null) }
    var showKeypad by remember { mutableStateOf(true) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showMoreFields by remember { mutableStateOf(false) }
    var showSaveTemplateDialog by remember { mutableStateOf(false) }
    var ocrBusy by remember { mutableStateOf(false) }

    fun applyParsedOutcome(outcome: ParseOutcome?, ocrText: String, showToast: Boolean = true) {
        if (ocrText.isNotBlank() && note.isBlank()) {
            note = ocrText.replace('\n', ' ').take(60)
        }
        if (outcome is ParseOutcome.Parsed) {
            txType = outcome.txType
            amountExpr = MoneyUtil.centsToPlainYuan(outcome.amountCents)
            if (!outcome.merchant.isNullOrBlank() && merchant.isBlank()) {
                merchant = outcome.merchant
            }
            if (!outcome.paymentChannel.isNullOrBlank() && selectedPaymentChannel == null) {
                selectedPaymentChannel = outcome.paymentChannel
            }
            if (!outcome.accountHint.isNullOrBlank()) {
                activeAccounts.firstOrNull { it.name.contains(outcome.accountHint, ignoreCase = true) }
                    ?.let { selectedAccountId = it.id }
            }
            if (showToast) {
                Toast.makeText(
                    context,
                    "已识别 ${MoneyUtil.formatCents(outcome.amountCents, currencySymbol)}，请核对后保存",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        } else if (showToast && ocrText.isNotBlank()) {
            Toast.makeText(context, "已提取文字但未定位金额，请核对补充", Toast.LENGTH_SHORT).show()
        } else if (showToast) {
            Toast.makeText(context, "已保存截图凭证，请手动填写金额", Toast.LENGTH_SHORT).show()
        }
    }

    suspend fun runOcrOnUri(uri: Uri, autoOnlyIfEmpty: Boolean) {
        if (ocrMode != OfflineOcrService.MODE_OFFLINE_MLKIT) return
        if (autoOnlyIfEmpty && amountExpr.isNotBlank()) return
        ocrBusy = true
        try {
            val res = OfflineOcrService.recognizeText(context, uri)
            val text = res.getOrDefault("")
            if (text.isNotBlank()) {
                val parsed = BillParserEngine.parse(text, null, viewModel.getParsingRuleSet())
                applyParsedOutcome(parsed, text, showToast = true)
            } else if (!autoOnlyIfEmpty) {
                Toast.makeText(context, "未在图片中识别到有效文字", Toast.LENGTH_SHORT).show()
            }
        } finally {
            ocrBusy = false
        }
    }

    // Initialize state for editing or candidate confirmation or defaults
    LaunchedEffect(editingTxId, candidateId, activeAccounts.size, categories.size) {
        if (initialized || activeAccounts.isEmpty() || categories.isEmpty()) return@LaunchedEffect
        if (editingTxId != null) {
            val loaded = viewModel.loadTransactionForEdit(editingTxId)
            if (loaded != null) {
                val tx = loaded.transaction
                txType = tx.type
                amountExpr = MoneyUtil.centsToPlainYuan(tx.amount)
                selectedAccountId = tx.accountId
                selectedToAccountId = tx.toAccountId
                selectedCategoryId = tx.categoryId
                selectedParentId = categories.find { it.id == tx.categoryId }?.parentId ?: tx.categoryId
                occurredMillis = DateTimeUtil.parseUtcIsoToMillis(tx.occurredAt)
                merchant = tx.merchant.orEmpty()
                note = tx.note.orEmpty()
                selectedTagIds = loaded.tagIds.toSet()
                attachments = loaded.attachments
                txSource = tx.source
                selectedPaymentChannel = tx.paymentChannel
                showMoreFields = merchant.isNotEmpty() || note.isNotEmpty() || selectedTagIds.isNotEmpty() || attachments.isNotEmpty()
            }
            initialized = true
        } else if (candidateId != null) {
            val cand = viewModel.loadCandidate(candidateId)
            if (cand != null) {
                txType = cand.parsedType
                amountExpr = cand.parsedAmount?.let { MoneyUtil.centsToPlainYuan(it) } ?: ""
                occurredMillis = DateTimeUtil.parseUtcIsoToMillis(cand.parsedTime)
                merchant = cand.parsedMerchant.orEmpty()
                note = cand.rawText.take(60)
                txSource = cand.source
                selectedPaymentChannel = cand.paymentChannel

                val rule = viewModel.suggestMerchantRule(cand.parsedMerchant)
                selectedAccountId = rule?.accountId
                    ?: activeAccounts.find { cand.parsedAccountHint != null && it.name.contains(cand.parsedAccountHint) }?.id
                    ?: defaultAccountId.ifBlank { activeAccounts.first().id }
                selectedCategoryId = rule?.categoryId
                    ?: if (txType == TxType.INCOME) defaultIncomeCategoryId.ifBlank { null }
                    else defaultExpenseCategoryId.ifBlank { null }
                selectedParentId = categories.find { it.id == selectedCategoryId }?.parentId ?: selectedCategoryId
                showMoreFields = true
            }
            initialized = true
        } else {
            selectedAccountId = defaultAccountId.ifBlank { activeAccounts.first().id }
            selectedToAccountId = activeAccounts.firstOrNull { it.id != selectedAccountId }?.id
            val defCat = defaultExpenseCategoryId.ifBlank {
                categories.firstOrNull { it.type == TxType.EXPENSE && it.parentId == null }?.id ?: ""
            }
            selectedCategoryId = defCat.ifBlank { null }
            selectedParentId = selectedCategoryId

            val draft = viewModel.consumePendingImageDraft()
            if (draft != null) {
                val now = DateTimeUtil.nowUtcIso()
                attachments = listOf(
                    AttachmentEntity(
                        id = UuidV7.generate(),
                        transactionId = "",
                        localPath = draft.localPath,
                        mime = draft.mime,
                        size = draft.sizeBytes,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                showMoreFields = true
                applyParsedOutcome(draft.parsedOutcome, draft.ocrText, showToast = true)
            }
            initialized = true
        }
    }

    // Media Pickers
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null && attachments.size < 3) {
            scope.launch {
                val compressed = withContext(Dispatchers.IO) {
                    ImageStorageHelper.compressAndSaveUri(context, uri)
                }
                if (compressed != null) {
                    val now = DateTimeUtil.nowUtcIso()
                    attachments = attachments + AttachmentEntity(
                        id = UuidV7.generate(),
                        transactionId = editingTxId ?: "",
                        localPath = compressed.localPath,
                        mime = compressed.mime,
                        size = compressed.sizeBytes,
                        createdAt = now,
                        updatedAt = now,
                    )
                    runOcrOnUri(uri, autoOnlyIfEmpty = true)
                }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists() && attachments.size < 3) {
            scope.launch {
                val compressed = withContext(Dispatchers.IO) {
                    ImageStorageHelper.compressAndSaveUri(context, Uri.fromFile(file))
                }
                if (compressed != null) {
                    val now = DateTimeUtil.nowUtcIso()
                    attachments = attachments + AttachmentEntity(
                        id = UuidV7.generate(),
                        transactionId = editingTxId ?: "",
                        localPath = compressed.localPath,
                        mime = compressed.mime,
                        size = compressed.sizeBytes,
                        createdAt = now,
                        updatedAt = now,
                    )
                    runOcrOnUri(Uri.fromFile(file), autoOnlyIfEmpty = true)
                }
                runCatching { file.delete() }
                pendingCameraFile = null
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            val (uri, file) = ImageStorageHelper.createCameraOutputUri(context)
            pendingCameraFile = file
            onSuppressNextLock()
            cameraLauncher.launch(uri)
        } else {
            Toast.makeText(context, "未授权相机权限，可使用相册选图", Toast.LENGTH_SHORT).show()
        }
    }

    fun evaluateDisplayCents(): Long? = MoneyUtil.evaluateExpressionToCents(amountExpr)

    fun performSave(andAnother: Boolean) {
        val cents = evaluateDisplayCents()
        if (cents == null || cents <= 0L) {
            Toast.makeText(context, "请输入大于 0 的有效金额", Toast.LENGTH_SHORT).show()
            return
        }
        val accId = selectedAccountId.ifBlank { activeAccounts.firstOrNull()?.id.orEmpty() }
        if (accId.isBlank()) {
            Toast.makeText(context, "请先创建一个可用账户", Toast.LENGTH_SHORT).show()
            return
        }
        if (txType == TxType.TRANSFER) {
            val toId = selectedToAccountId
            if (toId.isNullOrBlank() || toId == accId) {
                Toast.makeText(context, "请选择不同的转入账户", Toast.LENGTH_SHORT).show()
                return
            }
        } else if (selectedCategoryId.isNullOrBlank()) {
            Toast.makeText(context, "请选择分类", Toast.LENGTH_SHORT).show()
            return
        }

        scope.launch {
            val savedId = viewModel.saveTransaction(
                existingId = editingTxId,
                type = txType,
                amountCents = cents,
                accountId = accId,
                toAccountId = if (txType == TxType.TRANSFER) selectedToAccountId else null,
                categoryId = if (txType == TxType.TRANSFER) null else selectedCategoryId,
                occurredAtUtc = DateTimeUtil.formatUtcIso(occurredMillis),
                merchant = merchant,
                note = note,
                source = txSource,
                paymentChannel = if (txType == TxType.TRANSFER) null else selectedPaymentChannel,
                candidateId = candidateId,
                tagIds = selectedTagIds.toList(),
                attachments = attachments,
            )
            if (andAnother) {
                amountExpr = ""
                merchant = ""
                note = ""
                selectedTagIds = emptySet()
                attachments = emptyList()
                selectedPaymentChannel = null
                occurredMillis = System.currentTimeMillis()
                Toast.makeText(context, "已保存，请继续记下一笔", Toast.LENGTH_SHORT).show()
            } else {
                onSavedAndBack(savedId)
            }
        }
    }

    val hasOperator = amountExpr.drop(1).any { it == '+' || it == '-' }
    val evaluatedCents = evaluateDisplayCents()

    val typeCategories = remember(categories, txType) {
        categories.filter { it.type == txType }
    }
    val parentCategories = remember(typeCategories, recentExpenseCatIds, recentIncomeCatIds, txType) {
        val recentIds = if (txType == TxType.INCOME) recentIncomeCatIds else recentExpenseCatIds
        val parents = typeCategories.filter { it.parentId == null }
        val catById = typeCategories.associateBy { it.id }
        val recentRootOrder = recentIds.mapNotNull { id ->
            val c = catById[id]
            c?.parentId ?: c?.id
        }.distinct()
        parents.sortedWith(
            compareBy<CategoryEntity> { p ->
                val idx = recentRootOrder.indexOf(p.id)
                if (idx >= 0) idx else Int.MAX_VALUE
            }.thenBy { it.sortOrder },
        )
    }
    val subCategories = remember(typeCategories, selectedParentId) {
        if (selectedParentId == null) emptyList()
        else typeCategories.filter { it.parentId == selectedParentId }
    }

    val merchantSuggestions = remember(merchant, recentMerchants) {
        val q = merchant.trim()
        if (q.isEmpty()) recentMerchants.take(6)
        else recentMerchants.filter { it.contains(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }.take(5)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            editingTxId != null -> "编辑账单"
                            candidateId != null -> "确认候选账单"
                            else -> "记一笔"
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("add_tx_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            val cents = evaluateDisplayCents()
                            if (cents == null || cents <= 0L) {
                                Toast.makeText(context, "请先输入金额再存为模板", Toast.LENGTH_SHORT).show()
                            } else {
                                showSaveTemplateDialog = true
                            }
                        },
                        modifier = Modifier.testTag("save_as_template_btn"),
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("存模板")
                    }
                    IconButton(onClick = { showKeypad = !showKeypad }) {
                        Icon(Icons.Rounded.Keyboard, contentDescription = "切换数字键盘")
                    }
                },
            )
        },
        bottomBar = {
            if (showKeypad) {
                CalculatorKeypad(
                    expression = amountExpr,
                    hasOperator = hasOperator,
                    isEditing = editingTxId != null,
                    onKeyPress = { key ->
                        when (key) {
                            "=" -> {
                                val res = MoneyUtil.evaluateExpressionToCents(amountExpr)
                                if (res != null && res >= 0) {
                                    amountExpr = MoneyUtil.centsToPlainYuan(res)
                                }
                            }
                            "+", "-" -> {
                                if (amountExpr.isNotEmpty() && !amountExpr.endsWith("+") && !amountExpr.endsWith("-")) {
                                    amountExpr += key
                                }
                            }
                            "." -> {
                                val lastSegment = amountExpr.split('+', '-').lastOrNull().orEmpty()
                                if (!lastSegment.contains('.')) {
                                    amountExpr += if (lastSegment.isEmpty()) "0." else "."
                                }
                            }
                            else -> {
                                val lastSegment = amountExpr.split('+', '-').lastOrNull().orEmpty()
                                val dotIdx = lastSegment.indexOf('.')
                                if (dotIdx < 0 || lastSegment.length - dotIdx <= 2) {
                                    amountExpr += key
                                }
                            }
                        }
                    },
                    onBackspace = {
                        if (amountExpr.isNotEmpty()) amountExpr = amountExpr.dropLast(1)
                    },
                    onClear = { amountExpr = "" },
                    onSaveAndAnother = { performSave(andAnother = true) },
                    onSave = { performSave(andAnother = false) },
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .padding(horizontal = 16.dp)
                .testTag("add_edit_tx_screen"),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (editingTxId == null && candidateId == null && quickTemplates.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        quickTemplates.forEach { tpl ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    txType = tpl.type
                                    amountExpr = MoneyUtil.centsToPlainYuan(tpl.amount)
                                    selectedAccountId = tpl.accountId
                                    selectedToAccountId = tpl.toAccountId
                                    selectedCategoryId = tpl.categoryId
                                    selectedParentId = categories.find { it.id == tpl.categoryId }?.parentId ?: tpl.categoryId
                                    merchant = tpl.merchant.orEmpty()
                                    note = tpl.note.orEmpty()
                                    Toast.makeText(context, "已套用模板「${tpl.name}」", Toast.LENGTH_SHORT).show()
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = {
                                    Text("${tpl.name} ${MoneyUtil.formatCents(tpl.amount, currencySymbol)}")
                                },
                            )
                        }
                    }
                }
            }

            // Segmented Type Selector
            item {
                val options = listOf(
                    TxType.EXPENSE to "支出",
                    TxType.INCOME to "收入",
                    TxType.TRANSFER to "互转",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { idx, (typeVal, label) ->
                        SegmentedButton(
                            selected = txType == typeVal,
                            onClick = {
                                txType = typeVal
                                if (typeVal == TxType.EXPENSE) {
                                    val def = defaultExpenseCategoryId.ifBlank {
                                        categories.firstOrNull { it.type == TxType.EXPENSE && it.parentId == null }?.id
                                    }
                                    selectedCategoryId = def
                                    selectedParentId = def
                                } else if (typeVal == TxType.INCOME) {
                                    val def = defaultIncomeCategoryId.ifBlank {
                                        categories.firstOrNull { it.type == TxType.INCOME && it.parentId == null }?.id
                                    }
                                    selectedCategoryId = def
                                    selectedParentId = def
                                } else {
                                    if (selectedToAccountId == null || selectedToAccountId == selectedAccountId) {
                                        selectedToAccountId = activeAccounts.firstOrNull { it.id != selectedAccountId }?.id
                                    }
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = options.size),
                            modifier = Modifier.testTag("type_tab_$typeVal"),
                        ) {
                            Text(label)
                        }
                    }
                }
            }

            // Amount Display Hero
            item {
                val accentColor = when (txType) {
                    TxType.EXPENSE -> ledgerColors.expense
                    TxType.INCOME -> ledgerColors.income
                    else -> ledgerColors.transfer
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showKeypad = true },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = currencySymbol,
                            style = MaterialTheme.typography.headlineMedium,
                            color = accentColor,
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = amountExpr.ifEmpty { "0.00" },
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = if (amountExpr.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else accentColor,
                                modifier = Modifier.testTag("amount_display"),
                            )
                            if (hasOperator && evaluatedCents != null) {
                                Text(
                                    text = "= ${MoneyUtil.formatCents(evaluatedCents, currencySymbol)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Account Selector (or From -> To for Transfer)
            item {
                if (txType == TxType.TRANSFER) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("转出账户（仅限本人账户互转，不计收支）", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            activeAccounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedAccountId == acc.id,
                                    onClick = { selectedAccountId = acc.id },
                                    label = { Text(acc.name) },
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = ledgerColors.transfer)
                            Spacer(Modifier.width(6.dp))
                            Text("转入账户（还信用卡/提现/卡转卡）", style = MaterialTheme.typography.labelLarge)
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            activeAccounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedToAccountId == acc.id,
                                    onClick = { selectedToAccountId = acc.id },
                                    label = { Text(acc.name) },
                                )
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("资金账户（会计科目）", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            activeAccounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedAccountId == acc.id,
                                    onClick = { selectedAccountId = acc.id },
                                    label = { Text(acc.name) },
                                )
                            }
                        }
                        Text("支付方式（渠道，不影响余额）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PaymentChannel.selectableValues.forEach { ch ->
                                FilterChip(
                                    selected = selectedPaymentChannel == ch,
                                    onClick = { selectedPaymentChannel = if (selectedPaymentChannel == ch) null else ch },
                                    label = { Text(PaymentChannel.displayName(ch)) },
                                )
                            }
                        }
                        Text(
                            text = "绑卡提示：微信/支付宝绑卡支付时，账户选实际扣款的银行卡，支付方式选微信支付/支付宝，银行卡余额才会准确对账。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            // 2-Level Category Grid (for Expense / Income)
            if (txType != TxType.TRANSFER) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("分类（最近使用已置顶）", style = MaterialTheme.typography.labelLarge)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(186.dp),
                        ) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(4),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(parentCategories, key = { it.id }) { cat ->
                                    val isParentSelected = selectedParentId == cat.id || selectedCategoryId == cat.id
                                    val catColor = CategoryIconMapper.parseColor(cat.color, MaterialTheme.colorScheme.primary)
                                    Column(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (isParentSelected) catColor.copy(alpha = 0.16f)
                                                else MaterialTheme.colorScheme.surface,
                                            )
                                            .border(
                                                width = if (isParentSelected) 1.5.dp else 0.5.dp,
                                                color = if (isParentSelected) catColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                                shape = RoundedCornerShape(14.dp),
                                            )
                                            .clickable {
                                                selectedParentId = cat.id
                                                selectedCategoryId = cat.id
                                            }
                                            .padding(vertical = 10.dp, horizontal = 4.dp)
                                            .testTag("category_item_${cat.name}"),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Icon(
                                            imageVector = CategoryIconMapper.iconForKey(cat.icon),
                                            contentDescription = cat.name,
                                            tint = catColor,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = cat.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        if (subCategories.isNotEmpty()) {
                            Text("二级子分类", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                subCategories.forEach { sub ->
                                    FilterChip(
                                        selected = selectedCategoryId == sub.id,
                                        onClick = { selectedCategoryId = sub.id },
                                        label = { Text(sub.name) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Date Chips + Date/Time + Quick Toggle for Note/Merchant/Tags/Attachments
            item {
                val nowMillis = remember { System.currentTimeMillis() }
                val todayKey = remember(nowMillis) { DateTimeUtil.localDayKey(DateTimeUtil.formatUtcIso(nowMillis)) }
                val yesterdayKey = remember(nowMillis) { DateTimeUtil.localDayKey(DateTimeUtil.formatUtcIso(nowMillis - 24L * 3600L * 1000L)) }
                val dayBeforeKey = remember(nowMillis) { DateTimeUtil.localDayKey(DateTimeUtil.formatUtcIso(nowMillis - 48L * 3600L * 1000L)) }
                val currentDayKey = DateTimeUtil.localDayKey(DateTimeUtil.formatUtcIso(occurredMillis))

                fun shiftToDaysAgo(daysAgo: Int) {
                    val targetCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
                    val curCal = Calendar.getInstance().apply { timeInMillis = occurredMillis }
                    targetCal.set(Calendar.HOUR_OF_DAY, curCal.get(Calendar.HOUR_OF_DAY))
                    targetCal.set(Calendar.MINUTE, curCal.get(Calendar.MINUTE))
                    targetCal.set(Calendar.SECOND, curCal.get(Calendar.SECOND))
                    occurredMillis = targetCal.timeInMillis
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = currentDayKey == todayKey,
                            onClick = { shiftToDaysAgo(0) },
                            label = { Text("今天") },
                            modifier = Modifier.testTag("quick_date_today"),
                        )
                        FilterChip(
                            selected = currentDayKey == yesterdayKey,
                            onClick = { shiftToDaysAgo(1) },
                            label = { Text("昨天") },
                            modifier = Modifier.testTag("quick_date_yesterday"),
                        )
                        FilterChip(
                            selected = currentDayKey == dayBeforeKey,
                            onClick = { shiftToDaysAgo(2) },
                            label = { Text("前天") },
                            modifier = Modifier.testTag("quick_date_day_before"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { showDatePicker = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(DateTimeUtil.formatLocalDateTime(DateTimeUtil.formatUtcIso(occurredMillis)))
                        }
                        OutlinedButton(
                            onClick = {
                                showMoreFields = !showMoreFields
                                if (showMoreFields) showKeypad = false
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("toggle_more_fields"),
                        ) {
                            Text(if (showMoreFields) "收起详情" else "商家/标签/图")
                        }
                    }
                }
            }

            if (showMoreFields) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = merchant,
                            onValueChange = { merchant = it },
                            label = { Text("商家 / 对方") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { if (it.isFocused) showKeypad = false }
                                .testTag("merchant_input"),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                        )

                        if (merchantSuggestions.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                merchantSuggestions.forEach { sug ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            merchant = sug
                                            scope.launch {
                                                val rule = viewModel.suggestMerchantRule(sug)
                                                if (rule != null) {
                                                    rule.categoryId?.let { cid ->
                                                        selectedCategoryId = cid
                                                        selectedParentId = categories.find { it.id == cid }?.parentId ?: cid
                                                    }
                                                    rule.accountId?.let { selectedAccountId = it }
                                                }
                                            }
                                        },
                                        label = { Text(sug) },
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text("备注") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { if (it.isFocused) showKeypad = false }
                                .testTag("note_input"),
                            maxLines = 2,
                            shape = RoundedCornerShape(14.dp),
                        )

                        if (tags.isNotEmpty()) {
                            Text("标签（可多选）", style = MaterialTheme.typography.labelLarge)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                tags.forEach { tag ->
                                    val selected = tag.id in selectedTagIds
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            selectedTagIds = if (selected) selectedTagIds - tag.id else selectedTagIds + tag.id
                                        },
                                        label = { Text("#${tag.name}") },
                                    )
                                }
                            }
                        }

                        // Attachments (up to 3)
                        Text("附件图片 (${attachments.size}/3)", style = MaterialTheme.typography.labelLarge)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (attachments.size < 3) {
                                OutlinedButton(
                                    onClick = {
                                        onSuppressNextLock()
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                ) {
                                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("相册")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.CAMERA,
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            val (uri, file) = ImageStorageHelper.createCameraOutputUri(context)
                                            pendingCameraFile = file
                                            onSuppressNextLock()
                                            cameraLauncher.launch(uri)
                                        } else {
                                            onSuppressNextLock()
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    },
                                ) {
                                    Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("拍照")
                                }
                            }
                        }

                        if (attachments.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    attachments.forEach { att ->
                                        Box(modifier = Modifier.size(72.dp)) {
                                            AsyncImage(
                                                model = File(att.localPath),
                                                contentDescription = "附件图片",
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(12.dp)),
                                                contentScale = ContentScale.Crop,
                                            )
                                            IconButton(
                                                onClick = { attachments = attachments.filterNot { it.id == att.id } },
                                                modifier = Modifier.align(Alignment.TopEnd),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Close,
                                                        contentDescription = "删除图片",
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (ocrMode == OfflineOcrService.MODE_OFFLINE_MLKIT) {
                                    OutlinedButton(
                                        enabled = !ocrBusy,
                                        onClick = {
                                            val firstAtt = attachments.firstOrNull() ?: return@OutlinedButton
                                            val f = File(firstAtt.localPath)
                                            if (f.exists()) {
                                                scope.launch { runOcrOnUri(Uri.fromFile(f), autoOnlyIfEmpty = false) }
                                            }
                                        },
                                    ) {
                                        Text(if (ocrBusy) "离线识别中..." else "离线识别图中金额与商户")
                                    }
                                }
                            }
                        }

                        if (!showKeypad) {
                            Spacer(Modifier.height(6.dp))
                            androidx.compose.material3.Button(
                                onClick = { performSave(andAnother = false) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("save_transaction_button"),
                            ) {
                                Text(if (editingTxId != null) "保存修改" else "保存账单")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = occurredMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val picked = dateState.selectedDateMillis
                        if (picked != null) {
                            val oldCal = Calendar.getInstance().apply { timeInMillis = occurredMillis }
                            val newCal = Calendar.getInstance().apply {
                                timeInMillis = picked
                                set(Calendar.HOUR_OF_DAY, oldCal.get(Calendar.HOUR_OF_DAY))
                                set(Calendar.MINUTE, oldCal.get(Calendar.MINUTE))
                            }
                            occurredMillis = newCal.timeInMillis
                        }
                        showDatePicker = false
                        showTimePicker = true
                    },
                ) { Text("下一步选时间") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val cal = Calendar.getInstance().apply { timeInMillis = occurredMillis }
        val timeState = rememberTimePickerState(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = true,
        )
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("选择时间") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val updated = Calendar.getInstance().apply {
                            timeInMillis = occurredMillis
                            set(Calendar.HOUR_OF_DAY, timeState.hour)
                            set(Calendar.MINUTE, timeState.minute)
                        }
                        occurredMillis = updated.timeInMillis
                        showTimePicker = false
                    },
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("取消") }
            },
        )
    }

    if (showSaveTemplateDialog) {
        val catName = categories.find { it.id == selectedCategoryId }?.name.orEmpty()
        var tplName by remember(showSaveTemplateDialog) {
            mutableStateOf(merchant.ifBlank { catName.ifBlank { "快捷模板" } })
        }
        AlertDialog(
            onDismissRequest = { showSaveTemplateDialog = false },
            title = { Text("保存为快捷记账模板") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tplName,
                        onValueChange = { tplName = it },
                        label = { Text("模板名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "金额：${MoneyUtil.formatCents(evaluatedCents ?: 0L, currencySymbol)}，保存后可在首页和悬浮快记中 1 秒入账。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cents = evaluatedCents ?: 0L
                        val accId = selectedAccountId.ifBlank { activeAccounts.firstOrNull()?.id.orEmpty() }
                        if (tplName.isNotBlank() && cents > 0L && accId.isNotBlank()) {
                            onSaveAsTemplate(
                                tplName.trim(),
                                txType,
                                cents,
                                accId,
                                if (txType == TxType.TRANSFER) selectedToAccountId else null,
                                if (txType == TxType.TRANSFER) null else selectedCategoryId,
                                merchant.trim().ifBlank { null },
                                note.trim().ifBlank { null },
                            )
                            showSaveTemplateDialog = false
                            Toast.makeText(context, "已存为快捷模板「${tplName.trim()}」", Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text("保存模板") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveTemplateDialog = false }) { Text("取消") }
            },
        )
    }
}
