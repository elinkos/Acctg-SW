package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.autocapture.BillParserEngine
import com.example.autocapture.OfflineOcrService
import com.example.autocapture.ParseOutcome
import com.example.core.ImageStorageHelper
import com.example.core.NotificationHelper
import com.example.data.db.TxSource
import com.example.ui.viewmodel.SharedImageDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.ui.components.AppLockOverlay
import com.example.ui.screens.AccountsScreen
import com.example.ui.screens.AddEditTransactionScreen
import com.example.ui.screens.AutoCaptureSettingsScreen
import com.example.ui.screens.BudgetsScreen
import com.example.ui.screens.CandidateBoxScreen
import com.example.ui.screens.CategoriesTagsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImportExportScreen
import com.example.ui.screens.MineScreen
import com.example.ui.screens.QuickTemplatesScreen
import com.example.ui.screens.RecurringBillsScreen
import com.example.ui.screens.RulesManagementScreen
import com.example.ui.screens.SavingsGoalsScreen
import com.example.ui.screens.SecuritySettingsScreen
import com.example.ui.screens.StatisticsScreen
import com.example.ui.screens.TransactionsScreen
import com.example.ui.theme.QingheLedgerTheme
import com.example.ui.viewmodel.LedgerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val TRANSACTIONS = "transactions"
    const val STATS = "stats"
    const val MINE = "mine"
    const val ADD_EDIT_TX = "add_edit_tx"
    const val ACCOUNTS = "accounts"
    const val CATEGORIES_TAGS = "categories_tags"
    const val TEMPLATES = "templates"
    const val BUDGETS = "budgets"
    const val RECURRING = "recurring"
    const val CANDIDATES = "candidates"
    const val AUTO_CAPTURE = "auto_capture"
    const val IMPORT_EXPORT = "import_export"
    const val SECURITY = "security"
    const val SAVINGS_GOALS = "savings_goals"
    const val RULES = "rules"
}

class MainActivity : FragmentActivity() {
    private lateinit var viewModel: LedgerViewModel
    private var prefsLoadedState = mutableStateOf(false)
    private var isLockedState = mutableStateOf(false)
    private var lockErrorState = mutableStateOf<String?>(null)
    private var pendingDeepRoute = mutableStateOf<String?>(null)
    private var suppressNextLock = false
    private var wentBackground = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as LedgerApplication
        viewModel = ViewModelProvider(this, LedgerViewModel.Factory(app.container))[LedgerViewModel::class.java]

        lifecycleScope.launch {
            val prefs = app.container.preferences.prefsFlow.first()
            if (prefs.appLockEnabled) {
                isLockedState.value = true
                if (prefs.biometricEnabled) {
                    launchBiometricPrompt()
                }
            }
            val hasExplicitDest = intent?.action == Intent.ACTION_SEND ||
                intent?.getStringExtra(NotificationHelper.EXTRA_NAV_DESTINATION) != null
            if (prefs.launchToAddMode && !hasExplicitDest && pendingDeepRoute.value == null) {
                pendingDeepRoute.value = Routes.ADD_EDIT_TX
            }
            prefsLoadedState.value = true
        }

        handleIncomingIntent(intent)

        setContent {
            val prefs by viewModel.prefsState.collectAsStateWithLifecycle()
            QingheLedgerTheme(darkThemeMode = prefs.darkThemeMode) {
                if (!prefsLoadedState.value) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    )
                } else if (isLockedState.value) {
                    AppLockOverlay(
                        biometricEnabled = prefs.biometricEnabled,
                        errorMessage = lockErrorState.value,
                        onPinSubmit = { pin ->
                            if (viewModel.verifyPin(pin)) {
                                lockErrorState.value = null
                                isLockedState.value = false
                            } else {
                                lockErrorState.value = "密码错误，请重试"
                            }
                        },
                        onTriggerBiometric = { launchBiometricPrompt() },
                    )
                } else {
                    LedgerAppShell(
                        viewModel = viewModel,
                        pendingDeepRoute = pendingDeepRoute.value,
                        onConsumeDeepRoute = { pendingDeepRoute.value = null },
                        onSuppressNextLock = { suppressNextLock = true },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        if (!suppressNextLock && !isChangingConfigurations) {
            wentBackground = true
        }
    }

    override fun onStart() {
        super.onStart()
        if (suppressNextLock) {
            suppressNextLock = false
            wentBackground = false
            return
        }
        if (wentBackground) {
            wentBackground = false
            if (viewModel.prefsState.value.appLockEnabled) {
                isLockedState.value = true
                if (viewModel.prefsState.value.biometricEnabled) {
                    launchBiometricPrompt()
                }
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                lifecycleScope.launch {
                    viewModel.ingestManualBillText(sharedText, TxSource.SHARE_TEXT)
                    pendingDeepRoute.value = Routes.CANDIDATES
                }
            }
            return
        }
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            val imageUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            if (imageUri != null) {
                lifecycleScope.launch {
                    val app = application as LedgerApplication
                    val prefs = app.container.preferences.getSnapshot()
                    val compressed = withContext(Dispatchers.IO) {
                        ImageStorageHelper.compressAndSaveUri(this@MainActivity, imageUri)
                    }
                    if (compressed != null) {
                        val ocrText = if (prefs.ocrMode == OfflineOcrService.MODE_OFFLINE_MLKIT) {
                            OfflineOcrService.recognizeText(this@MainActivity, imageUri).getOrDefault("")
                        } else ""
                        val outcome = if (ocrText.isNotBlank()) {
                            BillParserEngine.parse(ocrText, null, viewModel.getParsingRuleSet())
                        } else null
                        viewModel.setPendingImageDraft(
                            SharedImageDraft(
                                localPath = compressed.localPath,
                                mime = compressed.mime,
                                sizeBytes = compressed.sizeBytes,
                                ocrText = ocrText,
                                parsedOutcome = outcome,
                            ),
                        )
                        pendingDeepRoute.value = Routes.ADD_EDIT_TX
                    }
                }
            }
            return
        }
        val dest = intent.getStringExtra(NotificationHelper.EXTRA_NAV_DESTINATION)
        when (dest) {
            NotificationHelper.DEST_BUDGETS -> pendingDeepRoute.value = Routes.BUDGETS
            NotificationHelper.DEST_RECURRING -> pendingDeepRoute.value = Routes.RECURRING
            NotificationHelper.DEST_CANDIDATES -> pendingDeepRoute.value = Routes.CANDIDATES
        }
    }

    private fun launchBiometricPrompt() {
        suppressNextLock = true
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    lockErrorState.value = null
                    isLockedState.value = false
                    suppressNextLock = false
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    suppressNextLock = false
                }
            },
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("解锁青禾记账")
            .setSubtitle("验证指纹或面容以查看本地账本")
            .setNegativeButtonText("使用密码")
            .build()
        runCatching { prompt.authenticate(promptInfo) }
    }
}

@Composable
fun LedgerAppShell(
    viewModel: LedgerViewModel,
    pendingDeepRoute: String?,
    onConsumeDeepRoute: () -> Unit,
    onSuppressNextLock: () -> Unit,
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val prefs by viewModel.prefsState.collectAsStateWithLifecycle()
    val accountsWithBalance by viewModel.accountsWithBalance.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val allTransactions by viewModel.allTransactions.collectAsStateWithLifecycle()
    val filteredTransactions by viewModel.filteredTransactions.collectAsStateWithLifecycle()
    val transactionTags by viewModel.transactionTags.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val homeSummary by viewModel.homeSummary.collectAsStateWithLifecycle()
    val selectedMonth by viewModel.selectedMonth.collectAsStateWithLifecycle()
    val selectedMonthBudgets by viewModel.selectedMonthBudgets.collectAsStateWithLifecycle()
    val recurringBills by viewModel.recurringBills.collectAsStateWithLifecycle()
    val candidates by viewModel.candidates.collectAsStateWithLifecycle()
    val pendingCandidateCount by viewModel.pendingCandidateCount.collectAsStateWithLifecycle()
    val recentExpenseCatIds by viewModel.recentExpenseCategoryIds.collectAsStateWithLifecycle()
    val recentIncomeCatIds by viewModel.recentIncomeCategoryIds.collectAsStateWithLifecycle()
    val recentMerchants by viewModel.recentMerchants.collectAsStateWithLifecycle()
    val quickTemplates by viewModel.quickTemplates.collectAsStateWithLifecycle()
    val savingsGoals by viewModel.savingsGoals.collectAsStateWithLifecycle()
    val merchantRules by viewModel.merchantRules.collectAsStateWithLifecycle()
    val parsingRuleSet by viewModel.parsingRuleSet.collectAsStateWithLifecycle()

    val accounts = remember(accountsWithBalance) { accountsWithBalance.map { it.account } }
    val accountsMap = remember(accounts) { accounts.associateBy { it.id } }
    val categoriesMap = remember(categories) { categories.associateBy { it.id } }

    LaunchedEffect(pendingDeepRoute) {
        if (pendingDeepRoute != null) {
            navController.navigate(pendingDeepRoute)
            onConsumeDeepRoute()
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val topLevelRoutes = setOf(Routes.HOME, Routes.TRANSACTIONS, Routes.STATS, Routes.MINE)
    val isTopLevel = currentRoute in topLevelRoutes
    var hideMainFab by remember { mutableStateOf(false) }

    LaunchedEffect(currentRoute) {
        if (currentRoute != Routes.TRANSACTIONS) {
            hideMainFab = false
        }
    }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (isTopLevel && !useRail) {
                    BottomNavBar(
                        currentRoute = currentRoute,
                        pendingCandidateCount = pendingCandidateCount,
                        onSelect = ::navigateTopLevel,
                    )
                }
            },
            floatingActionButton = {
                if (isTopLevel && !hideMainFab) {
                    ExtendedFloatingActionButton(
                        onClick = { navController.navigate(Routes.ADD_EDIT_TX) },
                        icon = { Icon(Icons.Rounded.Add, contentDescription = "记一笔") },
                        text = { Text("记一笔") },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_add_transaction"),
                    )
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            ) {
                if (isTopLevel && useRail) {
                    SideNavRail(
                        currentRoute = currentRoute,
                        pendingCandidateCount = pendingCandidateCount,
                        onSelect = ::navigateTopLevel,
                    )
                }

                LedgerNavHost(
                    navController = navController,
                    viewModel = viewModel,
                    prefs = prefs,
                    homeSummary = homeSummary,
                    accounts = accounts,
                    accountsWithBalance = accountsWithBalance,
                    accountsMap = accountsMap,
                    categories = categories,
                    categoriesMap = categoriesMap,
                    tags = tags,
                    allTransactions = allTransactions,
                    filteredTransactions = filteredTransactions,
                    transactionTags = transactionTags,
                    filterState = filterState,
                    selectedMonth = selectedMonth,
                    selectedMonthBudgets = selectedMonthBudgets,
                    recurringBills = recurringBills,
                    candidates = candidates,
                    pendingCandidateCount = pendingCandidateCount,
                    recentExpenseCatIds = recentExpenseCatIds,
                    recentIncomeCatIds = recentIncomeCatIds,
                    recentMerchants = recentMerchants,
                    quickTemplates = quickTemplates,
                    savingsGoals = savingsGoals,
                    merchantRules = merchantRules,
                    parsingRuleSet = parsingRuleSet,
                    onSuppressNextLock = onSuppressNextLock,
                    onSelectionModeChange = { hideMainFab = it },
                    onShowUndoSaved = { savedId ->
                        scope.launch {
                            val res = snackbarHostState.showSnackbar(
                                message = "已保存账单",
                                actionLabel = "撤销",
                                duration = SnackbarDuration.Short,
                            )
                            if (res == SnackbarResult.ActionPerformed) {
                                viewModel.deleteTransaction(savedId)
                            }
                        }
                    },
                    onShowUndoDeleted = {
                        scope.launch {
                            val res = snackbarHostState.showSnackbar(
                                message = "已删除账单",
                                actionLabel = "撤销",
                                duration = SnackbarDuration.Short,
                            )
                            if (res == SnackbarResult.ActionPerformed) {
                                viewModel.restoreLastDeletedTransaction()
                            }
                        }
                    },
                    onShowMessage = { msg ->
                        scope.launch {
                            snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun BottomNavBar(
    currentRoute: String?,
    pendingCandidateCount: Int,
    onSelect: (String) -> Unit,
) {
    NavigationBar {
        NavigationBarItem(
            selected = currentRoute == Routes.HOME,
            onClick = { onSelect(Routes.HOME) },
            icon = {
                Icon(
                    if (currentRoute == Routes.HOME) Icons.Rounded.Home else Icons.Outlined.Home,
                    contentDescription = "首页",
                )
            },
            label = { Text("首页") },
            modifier = Modifier.testTag("nav_home"),
        )
        NavigationBarItem(
            selected = currentRoute == Routes.TRANSACTIONS,
            onClick = { onSelect(Routes.TRANSACTIONS) },
            icon = {
                Icon(
                    if (currentRoute == Routes.TRANSACTIONS) Icons.AutoMirrored.Rounded.ReceiptLong else Icons.AutoMirrored.Outlined.ReceiptLong,
                    contentDescription = "明细",
                )
            },
            label = { Text("明细") },
            modifier = Modifier.testTag("nav_transactions"),
        )
        NavigationBarItem(
            selected = currentRoute == Routes.STATS,
            onClick = { onSelect(Routes.STATS) },
            icon = {
                Icon(
                    if (currentRoute == Routes.STATS) Icons.Rounded.PieChart else Icons.Outlined.PieChart,
                    contentDescription = "统计",
                )
            },
            label = { Text("统计") },
            modifier = Modifier.testTag("nav_stats"),
        )
        NavigationBarItem(
            selected = currentRoute == Routes.MINE,
            onClick = { onSelect(Routes.MINE) },
            icon = {
                BadgedBox(
                    badge = {
                        if (pendingCandidateCount > 0) {
                            Badge { Text(pendingCandidateCount.toString()) }
                        }
                    },
                ) {
                    Icon(
                        if (currentRoute == Routes.MINE) Icons.Rounded.Person else Icons.Outlined.Person,
                        contentDescription = "我的",
                    )
                }
            },
            label = { Text("我的") },
            modifier = Modifier.testTag("nav_mine"),
        )
    }
}

@Composable
private fun SideNavRail(
    currentRoute: String?,
    pendingCandidateCount: Int,
    onSelect: (String) -> Unit,
) {
    NavigationRail {
        NavigationRailItem(
            selected = currentRoute == Routes.HOME,
            onClick = { onSelect(Routes.HOME) },
            icon = { Icon(Icons.Rounded.Home, contentDescription = "首页") },
            label = { Text("首页") },
        )
        NavigationRailItem(
            selected = currentRoute == Routes.TRANSACTIONS,
            onClick = { onSelect(Routes.TRANSACTIONS) },
            icon = { Icon(Icons.AutoMirrored.Rounded.ReceiptLong, contentDescription = "明细") },
            label = { Text("明细") },
        )
        NavigationRailItem(
            selected = currentRoute == Routes.STATS,
            onClick = { onSelect(Routes.STATS) },
            icon = { Icon(Icons.Rounded.PieChart, contentDescription = "统计") },
            label = { Text("统计") },
        )
        NavigationRailItem(
            selected = currentRoute == Routes.MINE,
            onClick = { onSelect(Routes.MINE) },
            icon = {
                BadgedBox(
                    badge = {
                        if (pendingCandidateCount > 0) {
                            Badge { Text(pendingCandidateCount.toString()) }
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = "我的")
                }
            },
            label = { Text("我的") },
        )
    }
}

@Composable
private fun LedgerNavHost(
    navController: NavHostController,
    viewModel: LedgerViewModel,
    prefs: com.example.data.prefs.UserPrefsSnapshot,
    homeSummary: com.example.ui.viewmodel.HomeSummaryUi,
    accounts: List<com.example.data.db.AccountEntity>,
    accountsWithBalance: List<com.example.data.repo.AccountWithBalance>,
    accountsMap: Map<String, com.example.data.db.AccountEntity>,
    categories: List<com.example.data.db.CategoryEntity>,
    categoriesMap: Map<String, com.example.data.db.CategoryEntity>,
    tags: List<com.example.data.db.TagEntity>,
    allTransactions: List<com.example.data.db.TransactionEntity>,
    filteredTransactions: List<com.example.data.db.TransactionEntity>,
    transactionTags: List<com.example.data.db.TransactionTagEntity>,
    filterState: com.example.ui.viewmodel.TransactionFilterState,
    selectedMonth: String,
    selectedMonthBudgets: List<com.example.data.repo.BudgetStatus>,
    recurringBills: List<com.example.data.db.RecurringBillEntity>,
    candidates: List<com.example.data.db.CandidateBillEntity>,
    pendingCandidateCount: Int,
    recentExpenseCatIds: List<String>,
    recentIncomeCatIds: List<String>,
    recentMerchants: List<String>,
    quickTemplates: List<com.example.data.db.QuickTemplateEntity>,
    savingsGoals: List<com.example.data.db.SavingsGoalEntity>,
    merchantRules: List<com.example.data.db.MerchantRuleEntity>,
    parsingRuleSet: com.example.autocapture.ParsingRuleSet,
    onSuppressNextLock: () -> Unit,
    onSelectionModeChange: (Boolean) -> Unit,
    onShowUndoSaved: (String) -> Unit,
    onShowUndoDeleted: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                summary = homeSummary,
                categoriesMap = categoriesMap,
                accountsMap = accountsMap,
                quickTemplates = quickTemplates,
                savingsGoals = savingsGoals,
                currencySymbol = prefs.currencySymbol,
                billingCycleStartDay = prefs.billingCycleStartDay,
                hideAmounts = prefs.hideAmounts,
                onToggleHideAmounts = { viewModel.setHideAmounts(!prefs.hideAmounts) },
                onAddTransactionClick = { navController.navigate(Routes.ADD_EDIT_TX) },
                onLogTemplate = { tpl ->
                    viewModel.logQuickTemplate(tpl) { savedId ->
                        onShowUndoSaved(savedId)
                    }
                },
                onOpenTemplates = { navController.navigate(Routes.TEMPLATES) },
                onOpenCandidates = { navController.navigate(Routes.CANDIDATES) },
                onOpenRecurring = { navController.navigate(Routes.RECURRING) },
                onConfirmRecurring = { bill -> viewModel.confirmRecurringBill(bill.id) },
                onOpenBudgets = { navController.navigate(Routes.BUDGETS) },
                onOpenSavingsGoals = { navController.navigate(Routes.SAVINGS_GOALS) },
                onOpenAllTransactions = {
                    navController.navigate(Routes.TRANSACTIONS) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                onTransactionClick = { txId -> navController.navigate("${Routes.ADD_EDIT_TX}?txId=$txId") },
            )
        }

        composable(Routes.TRANSACTIONS) {
            TransactionsScreen(
                transactions = filteredTransactions,
                filter = filterState,
                categories = categories,
                accounts = accounts,
                tags = tags,
                transactionTags = transactionTags,
                currencySymbol = prefs.currencySymbol,
                billingCycleStartDay = prefs.billingCycleStartDay,
                hideAmounts = prefs.hideAmounts,
                onUpdateFilter = viewModel::updateFilter,
                onResetFilter = viewModel::resetFilters,
                onEditTransaction = { txId -> navController.navigate("${Routes.ADD_EDIT_TX}?txId=$txId") },
                onDeleteTransaction = { txId ->
                    viewModel.deleteTransaction(txId)
                    onShowUndoDeleted()
                },
                onMarkReimbursed = { tx, receiveAccountId ->
                    viewModel.markReimbursed(tx, receiveAccountId) { incomeId ->
                        onShowUndoSaved(incomeId)
                    }
                },
                onGetAlreadyRefundedCents = viewModel::getAlreadyRefundedCents,
                onRecordRefund = { tx, amt, accId, note ->
                    viewModel.recordRefund(tx, amt, accId, note) { savedId ->
                        onShowUndoSaved(savedId)
                    }
                },
                onBatchUpdateCategory = { ids, catId -> viewModel.batchUpdateCategory(ids, catId) },
                onBatchAddTag = { ids, tagId -> viewModel.batchAddTag(ids, tagId) },
                onBatchDeleteTransactions = { ids -> viewModel.batchDeleteTransactions(ids) },
                onExportFilteredCsv = viewModel::exportFilteredCsvString,
                onSelectionModeChange = onSelectionModeChange,
                onAddTransactionClick = { navController.navigate(Routes.ADD_EDIT_TX) },
            )
        }

        composable(Routes.STATS) {
            StatisticsScreen(
                monthPeriod = selectedMonth,
                allTransactions = allTransactions,
                categories = categories,
                accountsWithBalance = accountsWithBalance,
                budgets = selectedMonthBudgets,
                currencySymbol = prefs.currencySymbol,
                billingCycleStartDay = prefs.billingCycleStartDay,
                onShiftMonth = viewModel::shiftSelectedMonth,
                onCategoryDrillDown = { catId ->
                    viewModel.updateFilter { it.copy(monthPeriod = selectedMonth, categoryId = catId) }
                    navController.navigate(Routes.TRANSACTIONS)
                },
                onOpenBudgets = { navController.navigate(Routes.BUDGETS) },
            )
        }

        composable(Routes.MINE) {
            MineScreen(
                netWorthCents = homeSummary.netWorth,
                currencySymbol = prefs.currencySymbol,
                pendingCandidateCount = pendingCandidateCount,
                appLockEnabled = prefs.appLockEnabled,
                notificationCaptureEnabled = prefs.notificationCaptureEnabled,
                hideAmounts = prefs.hideAmounts,
                onOpenAccounts = { navController.navigate(Routes.ACCOUNTS) },
                onOpenCategoriesTags = { navController.navigate(Routes.CATEGORIES_TAGS) },
                onOpenTemplates = { navController.navigate(Routes.TEMPLATES) },
                onOpenBudgets = { navController.navigate(Routes.BUDGETS) },
                onOpenRecurring = { navController.navigate(Routes.RECURRING) },
                onOpenSavingsGoals = { navController.navigate(Routes.SAVINGS_GOALS) },
                onOpenCandidates = { navController.navigate(Routes.CANDIDATES) },
                onOpenImportExport = { navController.navigate(Routes.IMPORT_EXPORT) },
                onOpenAutoCaptureSettings = { navController.navigate(Routes.AUTO_CAPTURE) },
                onOpenRules = { navController.navigate(Routes.RULES) },
                onOpenSecuritySettings = { navController.navigate(Routes.SECURITY) },
            )
        }

        composable(
            route = "${Routes.ADD_EDIT_TX}?txId={txId}&candidateId={candidateId}",
            arguments = listOf(
                navArgument("txId") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("candidateId") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            val txId = entry.arguments?.getString("txId")
            val candidateId = entry.arguments?.getString("candidateId")
            AddEditTransactionScreen(
                viewModel = viewModel,
                editingTxId = txId,
                candidateId = candidateId,
                accounts = accounts,
                categories = categories,
                tags = tags,
                quickTemplates = quickTemplates,
                recentExpenseCatIds = recentExpenseCatIds,
                recentIncomeCatIds = recentIncomeCatIds,
                recentMerchants = recentMerchants,
                defaultAccountId = prefs.defaultAccountId,
                defaultExpenseCategoryId = prefs.defaultExpenseCategoryId,
                defaultIncomeCategoryId = prefs.defaultIncomeCategoryId,
                currencySymbol = prefs.currencySymbol,
                ocrMode = prefs.ocrMode,
                onSaveAsTemplate = { name, type, amountCents, accountId, toAccountId, categoryId, merchant, note ->
                    viewModel.saveQuickTemplate(
                        existing = null,
                        name = name,
                        type = type,
                        amountCents = amountCents,
                        accountId = accountId,
                        toAccountId = toAccountId,
                        categoryId = categoryId,
                        merchant = merchant,
                        note = note,
                    )
                },
                onSuppressNextLock = onSuppressNextLock,
                onSavedAndBack = { savedId ->
                    navController.popBackStack()
                    if (txId == null) onShowUndoSaved(savedId)
                },
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.ACCOUNTS) {
            AccountsScreen(
                accountsWithBalance = accountsWithBalance,
                allTransactions = allTransactions,
                categories = categories,
                currencySymbol = prefs.currencySymbol,
                onSaveAccount = viewModel::saveAccount,
                onToggleArchive = viewModel::toggleArchiveAccount,
                onTransactionClick = { txId -> navController.navigate("${Routes.ADD_EDIT_TX}?txId=$txId") },
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.CATEGORIES_TAGS) {
            CategoriesTagsScreen(
                categories = categories,
                tags = tags,
                onSaveCategory = viewModel::saveCategory,
                onDeleteCategory = viewModel::deleteCategory,
                onMigrateAndDeleteCategory = viewModel::migrateAndDeleteCategory,
                onSaveTag = viewModel::saveTag,
                onDeleteTag = viewModel::deleteTag,
                onExpandDefaultCategories = viewModel::expandMissingDefaultCategories,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.TEMPLATES) {
            QuickTemplatesScreen(
                templates = quickTemplates,
                accounts = accounts,
                categories = categories,
                currencySymbol = prefs.currencySymbol,
                onLogTemplate = { tpl ->
                    viewModel.logQuickTemplate(tpl) { savedId ->
                        onShowUndoSaved(savedId)
                    }
                },
                onSaveTemplate = viewModel::saveQuickTemplate,
                onDeleteTemplate = viewModel::deleteQuickTemplate,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.BUDGETS) {
            BudgetsScreen(
                monthPeriod = selectedMonth,
                budgets = selectedMonthBudgets,
                categories = categories,
                currencySymbol = prefs.currencySymbol,
                billingCycleStartDay = prefs.billingCycleStartDay,
                alertsEnabled = prefs.budgetAlertsEnabled,
                onToggleAlerts = viewModel::setBudgetAlertsEnabled,
                onShiftMonth = viewModel::shiftSelectedMonth,
                onSaveBudget = viewModel::saveBudget,
                onDeleteBudget = viewModel::deleteBudget,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.RECURRING) {
            RecurringBillsScreen(
                bills = recurringBills,
                accounts = accounts,
                categories = categories,
                currencySymbol = prefs.currencySymbol,
                onSaveBill = viewModel::saveRecurringBill,
                onToggleEnabled = viewModel::toggleRecurringBill,
                onConfirmBill = { id, amt -> viewModel.confirmRecurringBill(id, amt) },
                onSkipBill = viewModel::skipRecurringBill,
                onDeleteBill = viewModel::deleteRecurringBill,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.CANDIDATES) {
            CandidateBoxScreen(
                candidates = candidates,
                currencySymbol = prefs.currencySymbol,
                onPasteAndParse = { raw -> viewModel.ingestManualBillText(raw, TxSource.SHARE_TEXT) },
                onQuickConfirmCandidate = { cand ->
                    viewModel.quickConfirmCandidateAuto(cand) { txId ->
                        if (txId != null) {
                            onShowUndoSaved(txId)
                        } else {
                            navController.navigate("${Routes.ADD_EDIT_TX}?candidateId=${cand.id}")
                        }
                    }
                },
                onQuickConfirmAll = {
                    viewModel.quickConfirmAllPendingCandidates { count ->
                        onShowMessage("已自动入账 $count 笔候选账单")
                    }
                },
                onConfirmCandidateInEditor = { candId ->
                    navController.navigate("${Routes.ADD_EDIT_TX}?candidateId=$candId")
                },
                onIgnoreCandidate = viewModel::ignoreCandidate,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.AUTO_CAPTURE) {
            AutoCaptureSettingsScreen(
                notificationCaptureEnabled = prefs.notificationCaptureEnabled,
                smsCaptureEnabled = prefs.smsCaptureEnabled,
                ocrMode = prefs.ocrMode,
                ruleSet = parsingRuleSet,
                currencySymbol = prefs.currencySymbol,
                onToggleNotificationCapture = viewModel::setNotificationCaptureEnabled,
                onToggleSmsCapture = viewModel::setSmsCaptureEnabled,
                onSelectOcrMode = viewModel::setOcrMode,
                onToggleRule = viewModel::toggleParsingRule,
                onTestParse = viewModel::testParseText,
                onOpenRulesManagement = { navController.navigate(Routes.RULES) },
                onSuppressNextLock = onSuppressNextLock,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.IMPORT_EXPORT) {
            ImportExportScreen(
                viewModel = viewModel,
                onSuppressNextLock = onSuppressNextLock,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.SECURITY) {
            SecuritySettingsScreen(
                prefs = prefs,
                accounts = accounts,
                categories = categories,
                onSetupPinLock = viewModel::setupPinLock,
                onToggleBiometric = viewModel::toggleBiometric,
                onDisableAppLock = viewModel::disableAppLock,
                onSelectDefaultAccount = viewModel::setDefaultAccountId,
                onSelectDefaultExpenseCategory = viewModel::setDefaultExpenseCategoryId,
                onSelectCurrencySymbol = viewModel::setCurrencySymbol,
                onSelectDarkThemeMode = viewModel::setDarkThemeMode,
                onToggleLaunchToAddMode = viewModel::setLaunchToAddMode,
                onSelectBillingCycleStartDay = viewModel::setBillingCycleStartDay,
                onGetStorageStats = viewModel::getStorageStats,
                onCleanupStorage = viewModel::cleanupOrphanedFiles,
                onClearAllData = { viewModel.clearAllData {} },
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.SAVINGS_GOALS) {
            SavingsGoalsScreen(
                goals = savingsGoals,
                currencySymbol = prefs.currencySymbol,
                onSaveGoal = viewModel::saveSavingsGoal,
                onDeleteGoal = viewModel::deleteSavingsGoal,
                onContributeGoal = viewModel::contributeSavingsGoal,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.RULES) {
            RulesManagementScreen(
                merchantRules = merchantRules,
                categories = categories,
                accounts = accounts,
                parsingRuleSet = parsingRuleSet,
                onSaveMerchantRule = viewModel::saveMerchantRule,
                onDeleteMerchantRule = viewModel::deleteMerchantRule,
                onToggleParsingRule = viewModel::toggleParsingRule,
                onAddCustomParsingRule = viewModel::addCustomParsingRule,
                onDeleteParsingRule = viewModel::deleteParsingRule,
                onNavigateBack = { navController.popBackStack() },
            )
        }
    }
}
